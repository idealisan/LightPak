package com.lightpak.app.vpn

import android.util.Log
import gobridge.Engine
import gobridge.Gobridge

/**
 * Kotlin façade over the gomobile AAR. All JNI calls happen here so the rest
 * of the app never depends on the generated Java package directly.
 */
object XrayController {
    private var engine: Engine? = null

    /** Receives xray log lines; the caller must hop to the UI thread. */
    var onLog: ((String) -> Unit)? = null

    fun setPhysicalInterface(name: String) {
        Gobridge.setPhysicalInterface(name)
    }

    @Synchronized
    fun start(appConfigJson: String, tunFd: Int) {
        if (engine == null) {
            engine = Engine().apply {
                setLogSink(object : gobridge.LogSink {
                    override fun onLog(line: String) {
                        emit(line)
                    }
                })
            }
        }
        engine!!.startWithAppConfig(appConfigJson, tunFd.toLong())
    }

    @Synchronized
    fun stop() {
        engine?.stop()
        engine = null
    }

    fun uplink(): Long = engine?.uplink() ?: 0L

    fun downlink(): Long = engine?.downlink() ?: 0L

    fun emit(line: String) {
        Log.i("XrayBridge", line)
        onLog?.invoke(line)
    }
}
