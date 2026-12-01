package com.lightpeak.app.vpn

import kotlinx.coroutines.flow.MutableStateFlow

/** Process-wide VPN state shared between the service and the UI. */
object VpnState {
    val connected = MutableStateFlow(false)
    val proxyConnected = MutableStateFlow(false)
    val uplink = MutableStateFlow(0L)
    val downlink = MutableStateFlow(0L)
    val lastError = MutableStateFlow<String?>(null)
}
