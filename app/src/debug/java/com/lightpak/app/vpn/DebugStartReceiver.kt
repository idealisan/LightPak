package com.lightpak.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Debug-only hook so adb can start the VPN service without UI interaction. */
class DebugStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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
}
