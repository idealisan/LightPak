package com.lightpak.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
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
                    XrayController.emit("VPN 启动失败：${e.message}")
                    stopSelf()
                }
            }
            ACTION_STOP -> stopVpn()
        }
        return START_NOT_STICKY
    }

    private fun startVpn() {
        val json = Json { encodeDefaults = true }
        val appConfigJson = json.encodeToString(ConfigRepository(this).load())

        // xray on Android needs the real network interface name to keep its
        // own outbound sockets out of the tunnel.
        XrayController.setPhysicalInterface(physicalInterfaceName())

        val pfd = Builder()
            .setSession("LightPak")
            .setMtu(1500)
            .addAddress("10.111.222.2", 30)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("1.0.0.1")
            .establish()
            ?: throw IllegalStateException("未获得 VPN 权限")

        // xray duplicates the descriptor, so the original can be dropped.
        val fd = pfd.detachFd()
        XrayController.start(appConfigJson, fd)
        VpnState.connected.value = true
        VpnState.uplink.value = 0
        VpnState.downlink.value = 0
    }

    private fun stopVpn() {
        XrayController.stop()
        VpnState.connected.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun physicalInterfaceName(): String {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return ""
        val properties = manager.getLinkProperties(network) ?: return ""
        val name = properties.interfaceName ?: return ""
        // Never bind to our own tunnel interface.
        return if (name.startsWith("tun")) "" else name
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
