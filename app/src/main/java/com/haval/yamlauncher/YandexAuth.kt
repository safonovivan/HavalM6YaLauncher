package com.haval.yamlauncher

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object YandexAuth {
    private const val FILE = "launcher_ui"
    private const val KEY_TOKEN = "ym_token"
    private const val KEY_LOGIN = "ym_login"

    const val CLIENT_ID = "23cabbbdc6cd418abb4b39c32c41195d"
    const val AUTH_URL = "https://oauth.yandex.ru/authorize?response_type=token&client_id=$CLIENT_ID"

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun token(c: Context): String? = prefs(c).getString(KEY_TOKEN, null)

    fun isAuthorized(c: Context): Boolean = !token(c).isNullOrBlank()

    fun login(c: Context): String? = prefs(c).getString(KEY_LOGIN, null)

    fun save(c: Context, token: String) {
        prefs(c).edit().putString(KEY_TOKEN, token).apply()
    }

    fun saveLogin(c: Context, login: String?) {
        prefs(c).edit().putString(KEY_LOGIN, login).apply()
    }

    fun logout(c: Context) {
        prefs(c).edit().remove(KEY_TOKEN).remove(KEY_LOGIN).apply()
    }

    fun extractToken(url: String?): String? {
        if (url == null) return null
        val hash = url.indexOf('#')
        if (hash < 0) return null
        val fragment = url.substring(hash + 1)
        for (pair in fragment.split("&")) {
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2 && parts[0] == "access_token" && parts[1].isNotBlank()) {
                return parts[1]
            }
        }
        return null
    }

    fun fetchLogin(token: String): String? {
        return try {
            val connection = URL("https://api.music.yandex.net/account/status").openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("Authorization", "OAuth $token")
            connection.setRequestProperty("User-Agent", "Yandex-Music-API")
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            if (connection.responseCode != 200) {
                null
            } else {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val account = JSONObject(body).optJSONObject("result")?.optJSONObject("account")
                val display = account?.optString("displayName", "")?.trim().orEmpty()
                val login = account?.optString("login", "")?.trim().orEmpty()
                when {
                    display.isNotEmpty() -> display
                    login.isNotEmpty() -> login
                    else -> null
                }
            }
        } catch (t: Throwable) {
            null
        }
    }
}
