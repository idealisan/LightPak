package com.lightpeak.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.lightpeak.app.MainActivity
import com.lightpeak.app.R
import com.lightpeak.app.data.ConfigRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Owns the optional TUN interface and the in-process xray core. */
class LightPeakVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.lightpeak.app.action.START"
        const val ACTION_RESTART = "com.lightpeak.app.action.RESTART"
        const val ACTION_STOP = "com.lightpeak.app.action.STOP"
        private const val CHANNEL_ID = "lightpak-vpn"
        private const val FOREGROUND_ID = 1
    }

    private val speedHandler = Handler(Looper.getMainLooper())
    private var speedEnabled = false
    private var lastUp = 0L
    private var lastDown = 0L
    private var tunPfd: ParcelFileDescriptor? = null
    private var stopping = false

    private val speedRunnable = object : Runnable {
        override fun run() {
            if (!speedEnabled) return
            val up = XrayController.uplink()
            val down = XrayController.downlink()
            val upSpeed = (up - lastUp).coerceAtLeast(0)
            val downSpeed = (down - lastDown).coerceAtLeast(0)
            lastUp = up
            lastDown = down
            val text = "↑ ${formatSpeed(upSpeed)}   ↓ ${formatSpeed(downSpeed)}"
            getSystemService(NotificationManager::class.java)
                .notify(FOREGROUND_ID, buildNotification(text))
            speedHandler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_RESTART -> {
                stopping = false
                startForeground(FOREGROUND_ID, buildNotification())
                try {
                    reconcile()
                } catch (e: Exception) {
                    val message = "启动失败：${e.message}"
                    VpnState.lastError.value = message
                    XrayController.emit(message)
                    stopAll()
                }
            }
            ACTION_STOP -> stopAll()
        }
        return START_NOT_STICKY
    }

    /**
     * VPN and the port proxy are independent. Reconcile the core with the
     * current flags: neither -> stop, either -> (re)start with only the
     * requested inbounds.
     */
    private fun reconcile() {
        val config = ConfigRepository(this).load()
        val wantVpn = config.global.tunEnabled
        val wantProxy = config.global.proxyEnabled
        if (!wantVpn && !wantProxy) {
            stopAll()
            return
        }

        XrayController.stop()
        speedHandler.removeCallbacks(speedRunnable)
        tunPfd?.close()
        tunPfd = null

        var fd = 0
        if (wantVpn) {
            val builder = Builder()
                .setSession("LightPeak")
                .setMtu(1500)
                .addAddress("10.111.222.2", 30)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                // 本应用绕过隧道，xray 出方向 socket 不会回环进 TUN。
                .addDisallowedApplication(packageName)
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
            tunPfd = builder.establish() ?: throw IllegalStateException("未获得 VPN 权限")
            fd = tunPfd!!.fd
        }

        val appConfigJson = Json { encodeDefaults = true }.encodeToString(config)
        XrayController.start(appConfigJson, fd)

        VpnState.lastError.value = null
        VpnState.connected.value = wantVpn
        VpnState.proxyConnected.value = wantProxy
        VpnState.uplink.value = 0
        VpnState.downlink.value = 0

        speedEnabled = config.global.speedNotification
        lastUp = 0
        lastDown = 0
        if (speedEnabled) speedHandler.post(speedRunnable)
        else getSystemService(NotificationManager::class.java)
            .notify(FOREGROUND_ID, buildNotification(statusText(wantVpn, wantProxy)))
    }

    private fun stopAll() {
        if (stopping) return
        stopping = true
        speedHandler.removeCallbacks(speedRunnable)
        speedEnabled = false
        XrayController.stop()
        tunPfd?.close()
        tunPfd = null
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
        else -> "LightPeak"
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
            .setContentTitle("LightPeak")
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
        return "%.1f %s".format(value, units[unit])
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }
}
