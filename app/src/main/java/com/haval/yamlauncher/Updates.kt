package com.haval.yamlauncher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest

object Updates {
    private const val API = "https://api.github.com/repos/safonovivan/HavalM6YaLauncher/releases"
    private const val TAG_PREFIX = "yamlauncher-"
    private const val DIR = "updates"
    private const val UA = "HavalM6YaLauncher"

    data class ReleaseInfo(
        val version: String,
        val url: String,
        val size: Long,
        val digest: String?
    )

    data class Snapshot(
        val status: String,
        val actionLabel: String,
        val actionEnabled: Boolean,
        val canUpdate: Boolean,
        val done: Long,
        val total: Long
    )

    @Volatile
    private var checking = false

    @Volatile
    private var downloading = false

    @Volatile
    private var installing = false

    @Volatile
    private var available: ReleaseInfo? = null

    @Volatile
    private var status: String = ""

    @Volatile
    private var total: Long = 0L

    @Volatile
    private var activeFile: File? = null

    fun installedVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (t: Throwable) {
        "?"
    }

    fun isNewer(remote: String, installed: String): Boolean {
        val a = parseVersion(remote) ?: return false
        val b = parseVersion(installed) ?: return false
        val size = maxOf(a.size, b.size)
        for (index in 0 until size) {
            val x = a.getOrElse(index) { 0 }
            val y = b.getOrElse(index) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parseVersion(value: String): List<Int>? {
        val parts = value.trim().split(".")
        if (parts.isEmpty()) return null
        val out = ArrayList<Int>()
        for (part in parts) {
            val number = part.toIntOrNull() ?: return null
            out.add(number)
        }
        return out
    }

    fun snapshot(context: Context): Snapshot {
        val installed = installedVersion(context)
        val info = available
        val canUpdate = info != null && isNewer(info.version, installed)
        val label: String
        val enabled: Boolean
        when {
            checking -> {
                label = "Проверяю…"
                enabled = false
            }
            downloading -> {
                label = "Загрузка…"
                enabled = false
            }
            installing -> {
                label = "Установка…"
                enabled = false
            }
            canUpdate -> {
                label = "Обновить"
                enabled = true
            }
            else -> {
                label = "Проверить"
                enabled = true
            }
        }
        val message = when {
            status.isNotBlank() -> status
            canUpdate -> "Доступна версия " + info!!.version
            else -> "Установлена " + installed
        }
        return Snapshot(message, label, enabled, canUpdate, activeFile?.length() ?: 0L, total)
    }

    fun startCheck(context: Context) {
        if (checking || downloading || installing) return
        val app = context.applicationContext
        checking = true
        status = "Проверяю…"
        available = null
        total = 0L
        Bg.pool.submit {
            try {
                doCheck(app)
            } catch (t: Throwable) {
                RadioLog.d("updates: check " + t.javaClass.simpleName + " " + t.message)
                status = "Не удалось проверить обновления"
            } finally {
                checking = false
            }
        }
    }

    private fun doCheck(context: Context) {
        val body = httpGet(API)
        if (body == null) {
            status = "Не удалось проверить обновления"
            return
        }
        val releases = try {
            JSONArray(body)
        } catch (t: Throwable) {
            status = "Не удалось проверить обновления"
            return
        }
        var release: JSONObject? = null
        for (index in 0 until releases.length()) {
            val item = releases.optJSONObject(index) ?: continue
            if (item.optBoolean("draft") || item.optBoolean("prerelease")) continue
            val tag = item.optString("tag_name")
            if (!tag.startsWith(TAG_PREFIX)) continue
            release = item
            break
        }
        if (release == null) {
            status = "Релиз не найден"
            return
        }
        val version = release.optString("tag_name").removePrefix(TAG_PREFIX)
        val assets = release.optJSONArray("assets")
        var asset: JSONObject? = null
        if (assets != null) {
            for (index in 0 until assets.length()) {
                val item = assets.optJSONObject(index) ?: continue
                if (item.optString("name").endsWith(".apk")) {
                    asset = item
                    break
                }
            }
        }
        val url = asset?.optString("browser_download_url").orEmpty()
        if (asset == null || url.isBlank()) {
            status = "В релизе нет APK"
            return
        }
        val digest = asset.optString("digest").takeIf { it.isNotBlank() }
        val info = ReleaseInfo(version, url, asset.optLong("size"), digest)
        available = info
        val installed = installedVersion(context)
        val newer = isNewer(version, installed)
        status = if (newer) "Доступна версия " + version else "Обновлений нет"
        RadioLog.d("updates: latest=" + version + " installed=" + installed + " newer=" + newer)
    }

    fun startUpdate(context: Context) {
        if (checking || downloading || installing) return
        val info = available ?: return
        val app = context.applicationContext
        if (!isNewer(info.version, installedVersion(app))) return
        downloading = true
        status = "Скачивание…"
        total = info.size
        activeFile = null
        Bg.pool.submit {
            try {
                val file = downloadAndVerify(app, info)
                if (file == null) {
                    status = "Не удалось скачать обновление"
                    return@submit
                }
                downloading = false
                installing = true
                status = "Ожидает подтверждения установки"
                if (!launchInstaller(app, file)) {
                    installing = false
                    status = "Не удалось запустить установку"
                }
            } catch (t: Throwable) {
                RadioLog.d("updates: update " + t.javaClass.simpleName + " " + t.message)
                status = "Не удалось скачать обновление"
            } finally {
                downloading = false
                activeFile = null
                total = 0L
            }
        }
    }

    private fun downloadAndVerify(context: Context, info: ReleaseInfo): File? {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val target = File(dir, "yamlauncher-" + info.version + ".apk")
        if (target.exists() && target.length() == info.size && digestMatches(target, info.digest)) return target
        val temp = File(dir, target.name + ".tmp")
        temp.delete()
        val connection = URL(info.url).openConnection() as HttpURLConnection
        connection.connectTimeout = 12000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", UA)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                RadioLog.d("updates: download http " + code)
                return null
            }
            if (connection.contentLengthLong > 0) total = connection.contentLengthLong
            activeFile = temp
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } finally {
            connection.disconnect()
        }
        if (info.size > 0 && temp.length() != info.size) {
            RadioLog.d("updates: size mismatch " + temp.length() + " != " + info.size)
            temp.delete()
            return null
        }
        if (!digestMatches(temp, info.digest)) {
            RadioLog.d("updates: digest mismatch")
            temp.delete()
            return null
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            return null
        }
        return target
    }

    private fun digestMatches(file: File, digest: String?): Boolean {
        if (digest.isNullOrBlank()) return true
        if (!digest.startsWith("sha256:")) return true
        val expected = digest.removePrefix("sha256:")
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            DigestInputStream(file.inputStream(), md).use { input ->
                input.copyTo(NullSink)
            }
            val actual = md.digest().joinToString("") { "%02x".format(it) }
            actual.equals(expected, ignoreCase = true)
        } catch (t: Throwable) {
            false
        }
    }

    private object NullSink : OutputStream() {
        override fun write(b: Int) {
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
        }
    }

    private fun launchInstaller(context: Context, apk: File): Boolean {
        return try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(apk.length())
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                apk.inputStream().use { input ->
                    session.openWrite("launcher-update", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val intent = Intent(context, UpdateInstallReceiver::class.java)
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT)
                session.commit(pending.intentSender)
            } finally {
                session.close()
            }
            RadioLog.d("updates: install session " + sessionId)
            true
        } catch (t: Throwable) {
            RadioLog.d("updates: install failed " + t.javaClass.simpleName + " " + t.message)
            false
        }
    }

    fun onInstallPending() {
        installing = true
        status = "Ожидает подтверждения установки"
    }

    fun onInstallFinished(message: String) {
        installing = false
        status = message
        RadioLog.d("updates: " + message)
    }

    private fun httpGet(url: String): String? {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 12000
            connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", UA)
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()
            if (code in 200..299) text else {
                RadioLog.d("updates: http " + code)
                null
            }
        } catch (t: Throwable) {
            RadioLog.d("updates: http error " + t.message)
            null
        }
    }
}
