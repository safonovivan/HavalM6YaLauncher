package com.haval.canmonitor

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object McLog {
    private const val FILE = "canmon.log"
    private const val PREFS = "canmonitor"
    private const val KEY_LOGGING = "logging"
    private const val MAX_BYTES = 5L * 1024 * 1024

    private var file: File? = null
    private var dir: File? = null

    @Volatile
    private var enabled = true

    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun isEnabled(): Boolean = enabled

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        dir = base
        val target = File(base, FILE)
        if (target.length() > MAX_BYTES) {
            val old = File(base, FILE + ".1")
            if (old.exists()) old.delete()
            target.renameTo(old)
        }
        file = target
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOGGING, true)
        if (enabled) append("==== " + stamp.format(Date()) + " session canmonitor")
    }

    @Synchronized
    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LOGGING, on).commit()
        if (on) append("==== " + stamp.format(Date()) + " logging on")
    }

    @Synchronized
    fun clear() {
        try {
            file?.delete()
            dir?.let { File(it, FILE + ".1").delete() }
        } catch (t: Throwable) {
        }
        if (enabled) append("==== " + stamp.format(Date()) + " log cleared")
    }

    @Synchronized
    fun d(message: String) {
        if (!enabled) return
        append(time.format(Date()) + "  " + message)
    }

    private fun append(line: String) {
        val target = file ?: return
        try {
            target.appendText(line + "\n")
        } catch (t: Throwable) {
        }
    }
}
