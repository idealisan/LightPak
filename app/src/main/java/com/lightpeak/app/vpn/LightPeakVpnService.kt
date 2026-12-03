package com.lightpeak.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Locale
import androidx.core.app.NotificationCompat
import com.lightpeak.app.MainActivity
import com.lightpeak.app.R
import com.lightpeak.app.data.AppConfig
import com.lightpeak.app.data.ConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Owns the optional TUN interface and the in-process xray core. */
class LightPeakVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.lightpeak.app.action.START"
        const val ACTION_RESTART = "com.lightpeak.app.action.RESTART"
        const val ACTION_STOP = "com.lightpeak.app.action.STOP"
        /** ViewModel 在写成功后携带的 DB 最新快照，服务无需在主线程读库。 */
        const val EXTRA_CONFIG_JSON = "com.lightpeak.app.extra.CONFIG_JSON"
        private const val CHANNEL_ID = "lightpak-vpn"
        private const val FOREGROUND_ID = 1
        private val configJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    }

    private val speedHandler = Handler(Looper.getMainLooper())
    private val repository by lazy { ConfigRepository(this) }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reconcileJob: Job? = null
    private var speedEnabled = false
    private var useTrafficStats = false
    private var upWindow = SpeedWindow()
    private var downWindow = SpeedWindow()
    private var stopping = false

    private val speedRunnable = object : Runnable {
        override fun run() {
            if (!speedEnabled) return
            val up: Long
            val down: Long
            if (useTrafficStats) {
                val tx = TrafficStats.getTotalTxBytes()
                val rx = TrafficStats.getTotalRxBytes()
                up = if (tx > 0) tx else 0
                down = if (rx > 0) rx else 0
            } else {
                up = XrayController.uplink()
                down = XrayController.downlink()
            }
            val upSpeed = upWindow.add(up)
            val downSpeed = downWindow.add(down)
            val text = "↑ ${formatSpeed(upSpeed)}   ↓ ${formatSpeed(downSpeed)}"
            try {
                getSystemService(NotificationManager::class.java)
                    .notify(FOREGROUND_ID, buildNotification(text))
            } finally {
                speedHandler.postDelayed(this, 1000)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_RESTART -> {
                stopping = false
                // 前台通知必须在主线程同步调用，避免 5s 超时被杀。
                startForeground(FOREGROUND_ID, buildNotification())
                reconcileJob?.cancel()
                reconcileJob = serviceScope.launch {
                    // 优先用 VM 在写成功后传入的快照；否则在 IO 读库，绝不阻塞主线程。
                    val config = intent.getStringExtra(EXTRA_CONFIG_JSON)?.let { json ->
                        runCatching { configJson.decodeFromString<AppConfig>(json) }.getOrNull()
                    } ?: withContext(Dispatchers.IO) { repository.currentConfig() }
                    try {
                        reconcile(config)
                    } catch (e: Exception) {
                        val message = "启动失败：${e.message}"
                        VpnState.lastError.value = message
                        XrayController.emit(message)
                        stopAll()
                    }
                }
            }
            ACTION_STOP -> {
                reconcileJob?.cancel()
                stopAll()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * VPN and the port proxy are independent. Reconcile the core with the
     * current flags: neither -> stop, either -> (re)start with only the
     * requested inbounds.
     */
    private fun reconcile(config: AppConfig) {
        var wantVpn = config.global.tunEnabled
        val wantProxy = config.global.proxyEnabled
        val wantSpeed = config.global.speedNotification
        if (wantVpn && config.routeMode == "app-whitelist" &&
            (config.appWhitelist - packageName).isEmpty()
        ) {
            // 空白名单若照常 establish，会使除本应用外所有流量都进隧道（退化全量代理）。
            val message = "应用白名单为空，VPN 未建立"
            VpnState.lastError.value = message
            XrayController.emit(message)
            wantVpn = false
        }
        if (!wantVpn && !wantProxy && !wantSpeed) {
            stopAll()
            return
        }

        XrayController.stop()
        speedHandler.removeCallbacks(speedRunnable)

        val appConfigJson = configJson.encodeToString(config)
        useTrafficStats = !wantVpn && !wantProxy
        if (wantVpn) {
            val builder = Builder()
                .setSession("LightPeak")
                .setMtu(1500)
                .addAddress("10.111.222.2", 30)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
            configureAppFilter(builder, config)
            when (config.global.dnsPreset) {
                "ali" -> {
                    builder.addDnsServer("223.5.5.5")
                    builder.addDnsServer("223.6.6.6")
                }
                "cf" -> {
                    builder.addDnsServer("1.1.1.1")
                    builder.addDnsServer("1.0.0.1")
                }
            }
            val pfd = builder.establish() ?: throw IllegalStateException("未获得 VPN 权限")
            try {
                XrayController.start(appConfigJson, pfd.fd)
            } finally {
                // xray 在 Start 时复制了该描述符；原描述符必须立即关闭，否则
                // 内核停止后 TUN 仍被本应用的 fd 持有，系统无法断开连接。
                pfd.close()
            }
        } else if (wantProxy) {
            XrayController.start(appConfigJson, 0)
        }

        if (wantVpn || wantProxy) VpnState.lastError.value = null
        VpnState.connected.value = wantVpn
        VpnState.proxyConnected.value = wantProxy
        VpnState.uplink.value = 0
        VpnState.downlink.value = 0

        speedEnabled = wantSpeed
        upWindow = SpeedWindow()
        downWindow = SpeedWindow()
        if (speedEnabled) speedHandler.post(speedRunnable)
        else getSystemService(NotificationManager::class.java)
            .notify(FOREGROUND_ID, buildNotification(statusText(wantVpn, wantProxy)))
    }

    /**
     * 按 routeMode 设置 TUN 的应用过滤。Android 的 Builder 只允许 allowed / disallowed
     * 二选一，混用会抛 UnsupportedOperationException，因此：
     * - app-whitelist：只对名单调 addAllowedApplication，并剔除本应用自身（不在 allowed
     *   集合中的应用天然绕过 TUN，同样避免回环）；名单为空时由 reconcile 跳过 establish；
     * - app-blacklist：名单与本应用一起 disallow，按 Set 去重；
     * - dest-*：不做应用过滤，只让本应用绕过 TUN。
     */
    private fun configureAppFilter(builder: Builder, config: AppConfig) {
        when (config.routeMode) {
            "app-whitelist" -> {
                val allowed = config.appWhitelist - packageName
                var added = 0
                allowed.forEach { pkg ->
                    if (builder.tryAddAllowed(pkg)) added++
                }
                if (added == 0) {
                    // 兜底：不能用空的 allowed 集合（会把本应用也纳入隧道导致回环）。
                    builder.tryAddDisallowed(packageName)
                }
            }
            "app-blacklist" -> {
                (config.appBlacklist + packageName).forEach { pkg ->
                    builder.tryAddDisallowed(pkg)
                }
            }
            else -> builder.tryAddDisallowed(packageName)
        }
    }

    /** 卸载/禁用期内不存在的包直接跳过，避免整个 VPN 起不来。 */
    private fun Builder.tryAddAllowed(packageName: String): Boolean = try {
        addAllowedApplication(packageName)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        XrayController.emit("应用 $packageName 未安装，已跳过白名单")
        false
    }

    private fun Builder.tryAddDisallowed(packageName: String) {
        try {
            addDisallowedApplication(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            XrayController.emit("应用 $packageName 未安装，已跳过黑名单")
        }
    }

    private fun stopAll() {
        if (stopping) return
        stopping = true
        speedHandler.removeCallbacks(speedRunnable)
        speedEnabled = false
        useTrafficStats = false
        XrayController.stop()
        VpnState.connected.value = false
        VpnState.proxyConnected.value = false
        VpnState.uplink.value = 0
        VpnState.downlink.value = 0
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun statusText(vpn: Boolean, proxy: Boolean): String = when {
        vpn && proxy -> "VPN + 端口代理已启动"
        vpn -> "VPN 已连接 · 流量受保护"
        proxy -> "端口代理已启动"
        else -> "服务空闲"
    }

    private fun buildNotification(detail: String? = null): Notification {
        createChannel()
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentText(detail ?: "正在启动…")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "VPN 服务",
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0) return "0 B/s"
        val units = listOf("B/s", "KB/s", "MB/s", "GB/s")
        var value = bytesPerSecond.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) {
            "${value.toLong()} B/s"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unit])
        }
    }

    /** 3-second integer-average speed window, mirroring sun-ray's liveSpeedWindow. */
    private class SpeedWindow(private val size: Int = 3) {
        private val samples = mutableListOf<Long>()
        private var last: Long? = null

        fun add(total: Long): Long {
            val previous = last
            last = total
            if (previous == null) return 0
            samples.add((total - previous).coerceAtLeast(0))
            if (samples.size > size) samples.removeAt(0)
            return samples.sum() / samples.size
        }
    }

    override fun onDestroy() {
        reconcileJob?.cancel()
        serviceScope.cancel()
        stopAll()
        super.onDestroy()
    }
}
