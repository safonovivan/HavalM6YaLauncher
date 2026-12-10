package com.haval.canpanel

import android.content.Context
import android.provider.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

object PanelLog {
    private val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val headerFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val writer = Executors.newSingleThreadExecutor()
    private var file: File? = null

    @Volatile
    private var enabled = true

    fun init(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        val target = File(dir, "panel.log")
        file = target
        enabled = PanelPrefs.logging(context)
        if (!enabled) return
        val line = sessionLine(context)
        writer.execute { appendLocked(target, line) }
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        PanelPrefs.setLogging(context, on)
        if (!on) return
        val target = file ?: return
        val line = sessionLine(context)
        writer.execute { appendLocked(target, line) }
    }

    fun clear(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        val target = file ?: File(dir, "panel.log").also { file = it }
        writer.execute {
            try {
                target.writeText("")
                for (index in 1 until MAX_FILES) rotated(dir, index).delete()
            } catch (t: Throwable) {
            }
        }
    }

    fun d(message: String) {
        if (!enabled) return
        val target = file ?: return
        val line = synchronized(format) { format.format(Date()) } + "  " + message + "\n"
        writer.execute { appendLocked(target, line) }
    }

    private fun appendLocked(target: File, line: String) {
        try {
            if (target.length() + line.length > MAX_BYTES) rotateLocked(target)
            target.appendText(line)
        } catch (t: Throwable) {
        }
    }

    private fun rotateLocked(target: File) {
        val dir = target.parentFile ?: return
        try {
            rotated(dir, MAX_FILES - 1).delete()
            for (index in MAX_FILES - 2 downTo 1) {
                val from = rotated(dir, index)
                if (from.exists()) from.renameTo(rotated(dir, index + 1))
            }
            if (target.exists()) target.renameTo(rotated(dir, 1))
        } catch (t: Throwable) {
        }
    }

    private fun rotated(dir: File, index: Int): File = File(dir, "panel.log." + index)

    private fun sessionLine(context: Context): String {
        val stamp = synchronized(headerFormat) { headerFormat.format(Date()) }
        return "==== " + stamp + "  session " + version(context) + " boot=" + bootCount(context) + "\n"
    }

    private fun version(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName + "/" + info.versionCode
    } catch (t: Throwable) {
        "?"
    }

    private fun bootCount(context: Context): String = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT).toString()
    } catch (t: Throwable) {
        "-"
    }

    private const val MAX_BYTES = 5L * 1024L * 1024L
    private const val MAX_FILES = 10
}
