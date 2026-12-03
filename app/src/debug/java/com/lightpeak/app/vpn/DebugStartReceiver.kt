package com.lightpeak.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.lightpeak.app.data.ConfigRepository
import com.lightpeak.app.data.ServerConfig

/** Debug-only hook so adb can drive the VPN service without UI interaction. */
class DebugStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TEST_CONFIG -> {
                // A no-server config is useless for a tunnel smoke test.
                val server = ServerConfig(id = "freedom-test", name = "直连测试", protocol = "freedom")
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    ConfigRepository(context).run {
                        upsertServer(server)
                        setActive(server.id)
                    }
                }
                XrayController.emit("测试配置已写入")
                return
            }
        }

        val serviceIntent = Intent(context, LightPeakVpnService::class.java).apply {
            action = if (intent.action == "com.lightpeak.app.action.STOP") {
                LightPeakVpnService.ACTION_STOP
            } else {
                LightPeakVpnService.ACTION_START
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }

    companion object {
        const val ACTION_TEST_CONFIG = "com.lightpeak.app.action.TEST_CONFIG"
    }
}
