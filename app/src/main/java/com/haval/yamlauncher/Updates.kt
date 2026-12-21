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
    private const val DIR = "updates"
    private const val UA = "HavalM6YaLauncher"
    const val EXTRA_COMPONENT = "component"

    enum class Component(
        val key: String,
        val packageName: String,
        val tagPrefixes: List<String>,
        val filePrefix: String
    ) {
        LAUNCHER("launcher", "com.haval.yamlauncher", listOf("yamlauncher-"), "yamlauncher"),
        PANEL("panel", "com.haval.canpanel", listOf("canpanel-"), "canpanel"),
        BUTTON("button", "com.haval.floating", listOf("floating-", "backbutton-"), "floating")
    }

    data class ReleaseInfo(
        val version: String,
        val url: String,
        val size: Long,
        val digest: String?
    )

    data class TargetSnapshot(
        val installed: String?,
        val status: String,
        val installEnabled: Boolean,
        val downloading: Boolean,
        val installing: Boolean,
        val done: Long,
        val total: Long
    )

    data class CheckSnapshot(
        val enabled: Boolean,
        val status: String
    )

    private class TargetState {
        @Volatile var available: ReleaseInfo? = null
        @Volatile var status: String = ""
        @Volatile var downloading: Boolean = false
        @Volatile var installing: Boolean = false
        @Volatile var activeFile: File? = null
        @Volatile var total: Long = 0L
    }

    private val states = Component.values().associateWith { TargetState() }

    @Volatile
    private var checking = false

    @Volatile
    private var checkMessage = "Проверьте наличие новых версий"

    fun byKey(key: String?): Component? = Component.values().firstOrNull { it.key == key }

    private fun state(component: Component): TargetState = states.getValue(component)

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

    private fun installedVersion(context: Context, component: Component): String? = try {
        val pkg = if (component == Component.LAUNCHER) context.packageName else component.packageName
        context.packageManager.getPackageInfo(pkg, 0).versionName ?: "?"
    } catch (t: Throwable) {
        null
    }

    private fun updateAvailable(installed: String?, info: ReleaseInfo?): Boolean =
        info != null && (installed == null || isNewer(info.version, installed))

    fun checkSnapshot(): CheckSnapshot {
        val busy = Component.values().any {
            val st = state(it)
            st.downloading || st.installing
        }
        return CheckSnapshot(!checking && !busy, if (checking) "Проверяю…" else checkMessage)
    }

    fun snapshot(context: Context, component: Component): TargetSnapshot {
        val st = state(component)
        val installed = installedVersion(context, component)
        val info = st.available
        val hasUpdate = updateAvailable(installed, info)
        val downloading = st.downloading
        val installing = st.installing
        val done = st.activeFile?.length() ?: 0L
        val total = st.total
        val status = when {
            checking -> "Проверяю…"
            downloading -> {
                if (total > 0) {
                    val pct = ((done * 100L) / total).coerceIn(0L, 100L)
                    "Скачивание… $pct%"
                } else {
                    "Скачивание…"
                }
            }
            installing -> "Ожидает подтверждения установки"
            st.status.isNotBlank() -> st.status
            else -> if (installed == null) "Не установлено" else "Обновления не проверялись"
        }
        return TargetSnapshot(
            installed = installed,
            status = status,
            installEnabled = hasUpdate && !checking && !downloading && !installing,
            downloading = downloading,
            installing = installing,
            done = if (downloading) done else 0L,
            total = if (downloading) total else 0L
        )
    }

    fun startCheck(context: Context) {
        if (checking) return
        if (Component.values().any {
                val st = state(it)
                st.downloading || st.installing
            }) return
        val app = context.applicationContext
        checking = true
        checkMessage = "Проверяю…"
        for (component in Component.values()) {
            val st = state(component)
            st.available = null
            st.status = ""
            st.activeFile = null
            st.total = 0L
        }
        Bg.pool.submit {
            try {
                doCheck(app)
            } catch (t: Throwable) {
                RadioLog.d("updates: check " + t.javaClass.simpleName + " " + t.message)
                failCheck()
            } finally {
                checking = false
            }
        }
    }

    private fun failCheck() {
        checkMessage = "Не удалось проверить обновления"
        for (component in Component.values()) {
            val st = state(component)
            st.available = null
            st.status = "Не удалось проверить"
        }
    }

    private fun doCheck(context: Context) {
        val body = httpGet(API)
        if (body == null) {
            failCheck()
            return
        }
        val releases = try {
            JSONArray(body)
        } catch (t: Throwable) {
            failCheck()
            return
        }
        for (component in Component.values()) {
            val st = state(component)
            var matched: JSONObject? = null
            var matchedVersion: String? = null
            for (index in 0 until releases.length()) {
                val item = releases.optJSONObject(index) ?: continue
                if (item.optBoolean("draft") || item.optBoolean("prerelease")) continue
                val tag = item.optString("tag_name")
                val prefix = component.tagPrefixes.firstOrNull { tag.startsWith(it) } ?: continue
                matched = item
                matchedVersion = tag.removePrefix(prefix)
                break
            }
            val release = matched
            if (release == null || matchedVersion.isNullOrEmpty()) {
                st.status = "Релиз не найден"
                RadioLog.d("updates: " + component.key + " release not found")
                continue
            }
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
                st.status = "В релизе нет APK"
                RadioLog.d("updates: " + component.key + " no apk in " + matchedVersion)
                continue
            }
            val digest = asset.optString("digest").takeIf { it.isNotBlank() }
            val info = ReleaseInfo(matchedVersion, url, asset.optLong("size"), digest)
            st.available = info
            val installed = installedVersion(context, component)
            val newer = updateAvailable(installed, info)
            st.status = when {
                installed == null -> "Доступна версия " + matchedVersion
                newer -> "Доступна версия " + matchedVersion
                else -> "Обновлений нет"
            }
            RadioLog.d(
                "updates: " + component.key + " latest=" + matchedVersion +
                    " installed=" + (installed ?: "none") + " newer=" + newer
            )
        }
        checkMessage = "Проверка завершена"
    }

    fun startInstall(context: Context, component: Component) {
        if (checking) return
        val app = context.applicationContext
        val st = state(component)
        if (st.downloading || st.installing) return
        val info = st.available ?: return
        val installed = installedVersion(app, component)
        if (!updateAvailable(installed, info)) return
        st.downloading = true
        st.status = "Скачивание…"
        st.total = info.size
        st.activeFile = null
        Bg.pool.submit {
            try {
                val file = downloadAndVerify(app, component, info)
                if (file == null) {
                    st.status = "Не удалось скачать обновление"
                    return@submit
                }
                st.downloading = false
                st.installing = true
                st.status = "Ожидает подтверждения установки"
                st.activeFile = null
                st.total = 0L
                if (!launchInstaller(app, component, file)) {
                    st.installing = false
                    st.status = "Не удалось запустить установку"
                }
            } catch (t: Throwable) {
                RadioLog.d("updates: " + component.key + " update " + t.javaClass.simpleName + " " + t.message)
                st.downloading = false
                st.installing = false
                st.status = "Не удалось скачать обновление"
            } finally {
                st.downloading = false
                st.activeFile = null
                st.total = 0L
            }
        }
    }

    private fun downloadAndVerify(context: Context, component: Component, info: ReleaseInfo): File? {
        val st = state(component)
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val target = File(dir, component.filePrefix + "-" + info.version + ".apk")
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
            if (connection.contentLengthLong > 0) st.total = connection.contentLengthLong
            st.activeFile = temp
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

    private fun launchInstaller(context: Context, component: Component, apk: File): Boolean {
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
                    .putExtra(EXTRA_COMPONENT, component.key)
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT)
                session.commit(pending.intentSender)
            } finally {
                session.close()
            }
            RadioLog.d("updates: " + component.key + " install session " + sessionId)
            true
        } catch (t: Throwable) {
            RadioLog.d("updates: " + component.key + " install failed " + t.javaClass.simpleName + " " + t.message)
            false
        }
    }

    fun onInstallPending(componentKey: String?) {
        val component = byKey(componentKey) ?: Component.LAUNCHER
        val st = state(component)
        st.installing = true
        st.status = "Ожидает подтверждения установки"
    }

    fun onInstallFinished(componentKey: String?, message: String) {
        val component = byKey(componentKey) ?: Component.LAUNCHER
        val st = state(component)
        st.installing = false
        st.status = message
        RadioLog.d("updates: " + component.key + " " + message)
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
