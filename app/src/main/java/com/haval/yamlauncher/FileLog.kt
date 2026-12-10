package com.haval.yamlauncher

import android.content.Context
import android.provider.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

class FileLog(private val fileName: String) {
    private val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val headerFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private val writer = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue<Runnable>(QUEUE_LIMIT),
        { runnable -> Thread(runnable, "FileLog").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy()
    )

    @Volatile
    private var dir: File? = null

    @Volatile
    private var enabled = false

    fun init(context: Context) {
        enabled = SettingsStore.logging(context)
        dir = externalDir(context)
        val folder = dir
        if (folder == null || !enabled) return
        val line = sessionLine(context)
        writer.execute { appendLocked(File(folder, fileName), line) }
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        if (on && dir == null) dir = externalDir(context)
        val folder = dir
        if (on && folder != null) {
            val line = sessionLine(context)
            writer.execute { appendLocked(File(folder, fileName), line) }
        }
    }

    fun ready(): Boolean = enabled && dir != null

    fun clear() {
        val folder = dir ?: return
        writer.execute {
            try {
                File(folder, fileName).writeText("")
                for (index in 1 until MAX_FILES) rotated(folder, index).delete()
            } catch (t: Throwable) {
            }
        }
    }

    fun d(message: String) {
        if (!enabled) return
        val folder = dir ?: return
        val line = synchronized(format) { format.format(Date()) } + "  " + message + "\n"
        writer.execute { appendLocked(File(folder, fileName), line) }
    }

    private fun appendLocked(file: File, line: String) {
        try {
            if (file.length() + line.length > MAX_BYTES) rotateLocked(file)
            file.appendText(line)
        } catch (t: Throwable) {
        }
    }

    private fun rotateLocked(file: File) {
        val folder = file.parentFile ?: return
        try {
            rotated(folder, MAX_FILES - 1).delete()
            for (index in MAX_FILES - 2 downTo 1) {
                val from = rotated(folder, index)
                if (from.exists()) from.renameTo(rotated(folder, index + 1))
            }
            if (file.exists()) file.renameTo(rotated(folder, 1))
        } catch (t: Throwable) {
        }
    }

    private fun rotated(folder: File, index: Int): File = File(folder, fileName + "." + index)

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

    private fun externalDir(context: Context): File? = try {
        context.getExternalFilesDir(null)
    } catch (t: Throwable) {
        null
    }

    private companion object {
        const val QUEUE_LIMIT = 1024
        const val MAX_BYTES = 5L * 1024L * 1024L
        const val MAX_FILES = 10
    }
}
