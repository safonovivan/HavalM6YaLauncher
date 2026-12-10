package com.haval.yamlauncher

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object Downloads {
    private const val DIR = "tracks"
    private const val KEY_TOTAL = "dl_total"

    data class Snapshot(val total: Int, val done: Int, val running: Boolean, val paused: Boolean)

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var paused = false

    @Volatile
    private var stopRequested = false

    private val lock = Any()

    @Volatile
    private var migrated = false

    fun folder(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(base, DIR).apply { mkdirs() }
        migrate(context, dir)
        return dir
    }

    private fun migrate(context: Context, external: File) {
        if (migrated) return
        migrated = true
        val internal = File(context.filesDir, DIR)
        if (!internal.exists() || internal.absolutePath == external.absolutePath) return
        internal.listFiles()?.forEach { file ->
            val target = File(external, file.name)
            if (!target.exists()) {
                file.renameTo(target)
            } else {
                file.delete()
            }
        }
        internal.delete()
    }

    fun localFile(context: Context, trackId: String): File? {
        val file = File(folder(context), "$trackId.mp3")
        return if (file.exists() && file.length() > 0) file else null
    }

    fun downloadedCount(context: Context): Int =
        folder(context).listFiles()?.count { it.extension == "mp3" && it.length() > 0 } ?: 0

    fun snapshot(context: Context): Snapshot {
        val total = SettingsStore.prefs(context).getInt(KEY_TOTAL, 0)
        val thread = worker
        return Snapshot(total, downloadedCount(context), thread != null && thread.isAlive, paused)
    }

    fun start(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            val thread = worker
            if (thread != null && thread.isAlive) {
                paused = false
                return
            }
            paused = false
            stopRequested = false
            val started = Thread { run(app) }
            started.isDaemon = true
            worker = started
            started.start()
        }
    }

    fun pause() {
        paused = true
    }

    fun removeAll(context: Context) {
        stopRequested = true
        paused = false
        val app = context.applicationContext
        try {
            worker?.join(3000)
        } catch (t: Throwable) {
        }
        folder(app).listFiles()?.forEach { it.delete() }
        SettingsStore.prefs(app).edit().putInt(KEY_TOTAL, 0).apply()
    }

    private fun run(context: Context) {
        try {
            val token = YandexAuth.token(context) ?: return

            var tracks = LikesStore.load(context)
            if (tracks.isEmpty()) {
                val uid = YandexMusic.uid(token) ?: return
                tracks = YandexMusic.liked(token, uid)
                if (tracks.isNotEmpty()) LikesStore.save(context, tracks)
            }
            if (tracks.isEmpty()) return

            SettingsStore.prefs(context).edit().putInt(KEY_TOTAL, tracks.size).apply()

            for (track in tracks) {
                if (stopRequested) break
                while (paused && !stopRequested) {
                    Thread.sleep(250)
                }
                if (stopRequested) break
                if (localFile(context, track.id) != null) continue

                val url = YandexMusic.streamUrl(token, track) ?: continue
                download(context, track.id, url)
            }
        } catch (t: Throwable) {
            RadioLog.d("Downloads: " + t.message)
        } finally {
            worker = null
            paused = false
            stopRequested = false
        }
    }

    private fun download(context: Context, trackId: String, url: String) {
        val folder = folder(context)
        val temp = File(folder, "$trackId.tmp")
        val target = File(folder, "$trackId.mp3")
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 12000
            connection.readTimeout = 30000
            connection.setRequestProperty("User-Agent", "YandexMusic/2024.01.0 (Android)")
            if (connection.responseCode !in 200..299) {
                temp.delete()
                return
            }
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output)
                }
            }
            if (temp.length() <= 0 || !temp.renameTo(target)) {
                temp.delete()
            }
        } catch (t: Throwable) {
            RadioLog.d("Downloads track " + trackId + ": " + t.message)
            temp.delete()
        }
    }
}
