package com.lightpak.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.lightpak.app.data.AppConfig
import com.lightpak.app.data.ConfigRepository
import com.lightpak.app.data.ServerConfig

/** Debug-only hook so adb can drive the VPN service without UI interaction. */
class DebugStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TEST_CONFIG -> {
                // A no-server config is useless for a tunnel smoke test.
                val server = ServerConfig(id = "freedom-test", name = "直连测试", protocol = "freedom")
                ConfigRepository(context).save(
                    AppConfig(servers = listOf(server), activeId = server.id),
                )
                XrayController.emit("测试配置已写入")
                return
            }
        }

        val serviceIntent = Intent(context, LightPakVpnService::class.java).apply {
            action = if (intent.action == "com.lightpak.app.action.STOP") {
                LightPakVpnService.ACTION_STOP
            } else {
                LightPakVpnService.ACTION_START
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }

    companion object {
        const val ACTION_TEST_CONFIG = "com.lightpak.app.action.TEST_CONFIG"
    }
}
