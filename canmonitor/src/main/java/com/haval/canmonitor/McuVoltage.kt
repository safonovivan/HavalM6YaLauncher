package com.haval.canmonitor

import android.os.SystemClock
import com.adayo.mcucommproxy.McuCommManager

object McuVoltage {
    private const val GROUP_DEV_STATUS = 3
    private const val FRESH_MS = 15000L

    @Volatile
    private var voltage = Double.NaN

    @Volatile
    private var at = 0L

    @Volatile
    var onPush: Runnable? = null

    @Volatile
    var available = false
        private set

    private var started = false

    private val listener = object {
        @Suppress("unused")
        fun mcuCommCallback(data: ByteArray?, length: Char) {
            handle(data, length)
        }
    }

    private fun handle(data: ByteArray?, length: Char) {
        val bytes = data ?: return
        val n = minOf(bytes.size, length.code)
        if (n < 3) return
        if ((bytes[0].toInt() and 0xff) != 0x83) return
        if ((bytes[1].toInt() and 0xff) != 0x05) return
        val raw = bytes[2].toInt() and 0xff
        val value = raw / 10.0
        if (value < 6.0 || value > 20.0) return
        voltage = value
        at = SystemClock.elapsedRealtime()
        onPush?.run()
    }

    @Synchronized
    fun start() {
        if (started) return
        started = true
        try {
            System.loadLibrary("mcucommproxy_jni")
            val connected = McuCommManager.connectMcuCommServer()
            val registered = McuCommManager.registMcuCommCallback(listener, GROUP_DEV_STATUS.toByte())
            available = true
            McLog.d("mcu: connect=" + connected + " regist=" + registered)
        } catch (t: Throwable) {
            started = false
            available = false
            McLog.d("mcu: unavailable " + t.javaClass.simpleName + " " + t.message)
        }
    }

    fun volts(): Double {
        val age = SystemClock.elapsedRealtime() - at
        return if (at != 0L && age < FRESH_MS) voltage else Double.NaN
    }
}
