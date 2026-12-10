package com.haval.yamlauncher

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

object M6RadioDb {
    private const val ASSET = "radio/radio-stations-russia.db"
    private const val NAME = "radio_catalog.db"

    @Volatile
    var ready = false
        private set

    @Volatile
    var version = -1
        private set

    @Volatile
    var failed = false
        private set

    @Volatile
    private var database: SQLiteDatabase? = null

    private val listeners = LinkedHashSet<() -> Unit>()

    private var started = false

    fun init(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        Thread({ open(app) }, "M6RadioDb").start()
    }

    fun db(): SQLiteDatabase? = database

    @Synchronized
    fun addListener(listener: () -> Unit) {
        if (ready || failed) {
            listener()
            return
        }
        listeners.add(listener)
    }

    @Synchronized
    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        val current = synchronized(this) { listeners.toList() }
        current.forEach { it() }
    }

    private fun open(context: Context) {
        try {
            val assetVersion = assetVersion(context)
            if (assetVersion <= 0) {
                failed = true
                RadioLog.d("m6 db asset missing")
                notifyListeners()
                return
            }
            val target = context.getDatabasePath(NAME)
            target.parentFile?.mkdirs()
            val installed = if (target.exists()) fileVersion(target) else -1
            if (installed != assetVersion) copy(context, target)
            val db = SQLiteDatabase.openDatabase(target.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            database = db
            version = db.version
            ready = true
            RadioLog.d("m6 db ready v=" + version)
            notifyListeners()
        } catch (t: Throwable) {
            failed = true
            RadioLog.d("m6 db failed: " + t.javaClass.simpleName + " " + t.message)
            notifyListeners()
        }
    }

    private fun copy(context: Context, target: File) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        context.assets.open(ASSET).use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output)
            }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        RadioLog.d("m6 db copied v=" + fileVersion(target))
    }

    private fun assetVersion(context: Context): Int = try {
        context.assets.open(ASSET).use { input -> headerVersion(input) }
    } catch (t: Throwable) {
        -1
    }

    private fun fileVersion(file: File): Int = try {
        file.inputStream().use { input -> headerVersion(input) }
    } catch (t: Throwable) {
        -1
    }

    private fun headerVersion(input: InputStream): Int {
        val header = ByteArray(64)
        var read = 0
        while (read < header.size) {
            val count = input.read(header, read, header.size - read)
            if (count <= 0) break
            read += count
        }
        if (read < header.size) return -1
        return ((header[60].toInt() and 0xFF) shl 24) or
            ((header[61].toInt() and 0xFF) shl 16) or
            ((header[62].toInt() and 0xFF) shl 8) or
            (header[63].toInt() and 0xFF)
    }
}
