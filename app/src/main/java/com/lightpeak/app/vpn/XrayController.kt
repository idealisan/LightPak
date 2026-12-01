package com.lightpeak.app.vpn

import android.os.Handler
import android.os.Looper
import android.util.Log
import gobridge.Engine

/**
 * Kotlin façade over the gomobile AAR. All JNI calls happen here so the rest
 * of the app never depends on the generated Java package directly.
 */
object XrayController {
    private var engine: Engine? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Receives xray log lines; always invoked on the main thread. */
    var onLog: ((String) -> Unit)? = null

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
        // JNI 回调发生在 Go 线程，写 Compose 可变状态必须切回主线程。
        mainHandler.post { onLog?.invoke(line) }
    }
}
