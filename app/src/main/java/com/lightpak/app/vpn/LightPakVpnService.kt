package com.lightpak.app.vpn

import android.content.Intent
import android.net.VpnService
import android.os.IBinder

/** Android VpnService that owns the TUN interface. Wired up in P2. */
class LightPakVpnService : VpnService() {
    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
}
