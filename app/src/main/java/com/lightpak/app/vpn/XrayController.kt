package com.lightpak.app.vpn

/**
 * Thin Kotlin wrapper over the gomobile AAR. The real JNI wiring lands in
 * the MVP phase; the UI shell keeps this surface stable.
 */
object XrayController {
    fun start(configJson: String, tunFd: Int) {
        // Implemented in P2: engine.setTunFd(fd); engine.start(configJson)
    }

    fun stop() {
    }

    fun uplink(): Long = 0L

    fun downlink(): Long = 0L
}
