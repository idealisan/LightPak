package com.lightpak.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.lightpak.app.MainActivity
import com.lightpak.app.R
import com.lightpak.app.data.ConfigRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Android VpnService that owns the TUN interface and hands its fd to xray. */
class LightPakVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.lightpak.app.action.START"
        const val ACTION_STOP = "com.lightpak.app.action.STOP"
        private const val CHANNEL_ID = "lightpak-vpn"
        private const val FOREGROUND_ID = 1
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // 必须先调用：内核加载较慢，否则系统会杀掉服务。
                startForeground(FOREGROUND_ID, buildNotification())
                try {
                    startVpn()
                } catch (e: Exception) {
                    val message = "VPN 启动失败：${e.message}"
                    VpnState.lastError.value = message
                    XrayController.emit(message)
                    stopSelf()
                }
            }
            ACTION_STOP -> stopVpn()
        }
        return START_NOT_STICKY
    }

    private fun startVpn() {
        val json = Json { encodeDefaults = true }
        val appConfig = ConfigRepository(this).load()
        val appConfigJson = json.encodeToString(appConfig)

        val builder = Builder()
            .setSession("LightPak")
            .setMtu(1500)
            .addAddress("10.111.222.2", 30)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            // Android VPN API: exclude our own process from the tunnel so
            // xray's outbound sockets never loop back through TUN and we
            // do not need netlink/interface binding tricks.
            .addDisallowedApplication(packageName)

        // 按用户 DNS 预设设置：system 不添加自定义 DNS，沿用系统默认。
        when (appConfig.global.dnsPreset) {
            "ali" -> {
                builder.addDnsServer("223.5.5.5")
                builder.addDnsServer("223.6.6.6")
            }
            "cf" -> {
                builder.addDnsServer("1.1.1.1")
                builder.addDnsServer("1.0.0.1")
            }
        }

        val pfd = builder.establish()
            ?: throw IllegalStateException("未获得 VPN 权限")

        // xray duplicates the descriptor during Start; the original must be
        // closed afterwards or the TUN interface survives a disconnect.
        val fd = pfd.fd
        try {
            XrayController.start(appConfigJson, fd)
            VpnState.lastError.value = null
            VpnState.connected.value = true
            VpnState.uplink.value = 0
            VpnState.downlink.value = 0
        } finally {
            pfd.close()
        }
    }

    private fun stopVpn() {
        XrayController.stop()
        VpnState.connected.value = false
        VpnState.uplink.value = 0L
        VpnState.downlink.value = 0L
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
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
            .setContentTitle("LightPak")
            .setContentText("VPN 已连接 · 流量受保护")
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

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
