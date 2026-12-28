package com.haval.yamlauncher

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object SettingsStore {
    private const val FILE = "launcher_ui"
    private const val LADAPTER_PKG = "com.adayo.localadapter.service"
    private const val LMOD_SHA256 = "2C2D97DDC24E5B76355781B04142C2B6E98A10E25BBB4647C6689D1426D70438"
    private val TILE_DEFAULTS = arrayOf(
        "ru.yandex.yandexnavi",
        "com.yandex.browser",
        "com.cxinventor.file.explorer",
        "com.android.settings"
    )
    private val TILE_LABELS = arrayOf("Навигатор", "Браузер", "Файлы", "Настройки")
    private val TILE_GROUPS = arrayOf("nav", "browser", "files", "settings")
    private const val KEY_WAVE_DIVERSITY = "wave_diversity"
    private const val KEY_WAVE_MOOD = "wave_mood"
    private const val KEY_WAVE_LANGUAGE = "wave_language"
    private const val KEY_AUTO_RESUME = "auto_resume"
    private const val KEY_AUDIO_QUALITY = "audio_quality"
    private const val KEY_FULLSCREEN = "fullscreen"
    private const val KEY_HIDE_BARS = "hide_bars"
    private const val KEY_APPS_SHOW_ALL = "apps_show_all"
    private const val KEY_VOICE_ASSISTANT = "voice_assistant"
    private const val KEY_LOGGING = "logging"
    private const val KEY_RAIL_WIDTH = "rail_width"
    private const val KEY_RAIL_BUTTON = "rail_button"
    private const val KEY_RAIL_ICON = "rail_icon"
    private const val KEY_MANUAL_TRANSMISSION = "manual_transmission"
    private const val KEY_STOCK_PLAYER_MODE = "stock_player_mode"
    private const val KEY_STOCK_RADIO_MODE = "stock_radio_mode"
    private const val KEY_RAIL_NAV_PACKAGE = "rail_nav_pkg"
    private const val KEY_PERMS_SHOWN = "perms_shown"
    private const val KEY_M6_TAB = "m6_tab"
    private const val KEY_M6_WAS_PLAYING = "m6_was_playing"
    private const val KEY_RVC_STOCK = "rvc_stock"
    private const val KEY_CLIMATE_ENABLED = "climate_enabled"
    private const val DEFAULT_RVC_STOCK = true
    private const val DEFAULT_CLIMATE_ENABLED = false

    private const val DEFAULT_NAV_PACKAGE = "ru.yandex.yandexnavi"

    const val STOCK_AFTER_BOOT = "after_boot"
    const val STOCK_ALWAYS = "always"

    fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun appsShowAll(c: Context): Boolean = prefs(c).getBoolean(KEY_APPS_SHOW_ALL, false)

    fun setAppsShowAll(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_APPS_SHOW_ALL, on).commit()
    }

    fun voiceAssistant(c: Context): Boolean = prefs(c).getBoolean(KEY_VOICE_ASSISTANT, false)

    fun setVoiceAssistant(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_VOICE_ASSISTANT, on).commit()
    }

    fun railWidth(c: Context): Int = prefs(c).getInt(KEY_RAIL_WIDTH, 0)

    fun setRailWidth(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_RAIL_WIDTH, v).commit()
    }

    fun railButton(c: Context): Int = prefs(c).getInt(KEY_RAIL_BUTTON, 0).coerceIn(0, 8)

    fun setRailButton(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_RAIL_BUTTON, v).commit()
    }

    fun manualTransmission(c: Context): Boolean = prefs(c).getBoolean(KEY_MANUAL_TRANSMISSION, false)

    fun setManualTransmission(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_MANUAL_TRANSMISSION, on).commit()
    }

    fun railIcon(c: Context): Int = prefs(c).getInt(KEY_RAIL_ICON, 100)

    fun setRailIcon(c: Context, v: Int) {
        prefs(c).edit().putInt(KEY_RAIL_ICON, v).commit()
    }

    fun logging(c: Context): Boolean = prefs(c).getBoolean(KEY_LOGGING, false)

    fun setLogging(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_LOGGING, on).commit()
    }

    fun stockPlayerMode(c: Context): String =
        prefs(c).getString(KEY_STOCK_PLAYER_MODE, STOCK_AFTER_BOOT) ?: STOCK_AFTER_BOOT

    fun setStockPlayerMode(c: Context, mode: String) {
        prefs(c).edit().putString(KEY_STOCK_PLAYER_MODE, mode).commit()
    }

    fun stockRadioMode(c: Context): String =
        prefs(c).getString(KEY_STOCK_RADIO_MODE, STOCK_ALWAYS) ?: STOCK_ALWAYS

    fun setStockRadioMode(c: Context, mode: String) {
        prefs(c).edit().putString(KEY_STOCK_RADIO_MODE, mode).commit()
    }

    fun fullscreen(c: Context): Boolean = prefs(c).getBoolean(KEY_FULLSCREEN, true)

    fun setFullscreen(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_FULLSCREEN, on).commit()
    }

    fun hideBars(c: Context): Boolean = prefs(c).getBoolean(KEY_HIDE_BARS, true)

    fun setHideBars(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_HIDE_BARS, on).commit()
    }

    fun autoResume(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_RESUME, false)

    fun setAutoResume(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_AUTO_RESUME, on).commit()
    }

    fun audioQuality(c: Context): AudioQuality =
        AudioQuality.fromWire(prefs(c).getString(KEY_AUDIO_QUALITY, null))

    fun setAudioQuality(c: Context, value: AudioQuality) {
        prefs(c).edit().putString(KEY_AUDIO_QUALITY, value.wire).commit()
    }

    fun waveTuning(c: Context): WaveTuning = WaveTuning.fromWire(
        prefs(c).getString(KEY_WAVE_DIVERSITY, null),
        prefs(c).getString(KEY_WAVE_MOOD, null),
        prefs(c).getString(KEY_WAVE_LANGUAGE, null)
    )

    fun setWaveTuning(c: Context, tuning: WaveTuning) {
        prefs(c).edit()
            .putString(KEY_WAVE_DIVERSITY, tuning.diversity.wire)
            .putString(KEY_WAVE_MOOD, tuning.mood.wire)
            .putString(KEY_WAVE_LANGUAGE, tuning.language.wire)
            .commit()
    }

    fun tilePackage(c: Context, index: Int): String {
        val fallback = TILE_DEFAULTS.getOrElse(index) { TILE_DEFAULTS[0] }
        return prefs(c).getString("tile_pkg_$index", fallback) ?: fallback
    }

    fun setTilePackage(c: Context, index: Int, pkg: String) {
        prefs(c).edit().putString("tile_pkg_$index", pkg).commit()
    }

    fun tileGroup(c: Context, index: Int): String {
        val fallback = TILE_GROUPS.getOrElse(index) { TILE_GROUPS[0] }
        return prefs(c).getString("tile_group_$index", fallback) ?: fallback
    }

    fun setTileGroup(c: Context, index: Int, id: String) {
        prefs(c).edit().putString("tile_group_$index", id).commit()
    }

    fun railNavPackage(c: Context): String =
        prefs(c).getString(KEY_RAIL_NAV_PACKAGE, DEFAULT_NAV_PACKAGE) ?: DEFAULT_NAV_PACKAGE

    fun setRailNavPackage(c: Context, pkg: String) {
        prefs(c).edit().putString(KEY_RAIL_NAV_PACKAGE, pkg).commit()
    }

    fun canChipVisible(c: Context, key: String): Boolean = prefs(c).getBoolean("can_$key", true)

    fun setCanChipVisible(c: Context, key: String, on: Boolean) {
        prefs(c).edit().putBoolean("can_$key", on).commit()
    }

    fun permsShown(c: Context): Boolean = prefs(c).getBoolean(KEY_PERMS_SHOWN, false)

    fun setPermsShown(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_PERMS_SHOWN, on).commit()
    }

    fun m6Tab(c: Context): Int = prefs(c).getInt(KEY_M6_TAB, 1).coerceIn(0, 1)

    fun setM6Tab(c: Context, tab: Int) {
        prefs(c).edit().putInt(KEY_M6_TAB, tab.coerceIn(0, 1)).commit()
    }

    fun m6WasPlaying(c: Context): Boolean = prefs(c).getBoolean(KEY_M6_WAS_PLAYING, false)

    fun setM6WasPlaying(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_M6_WAS_PLAYING, on).commit()
    }

    fun rvcStock(c: Context): Boolean = prefs(c).getBoolean(KEY_RVC_STOCK, DEFAULT_RVC_STOCK)

    fun setRvcStock(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_RVC_STOCK, on).commit()
    }

    fun climateEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_CLIMATE_ENABLED, DEFAULT_CLIMATE_ENABLED)

    fun setClimateEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_CLIMATE_ENABLED, on).commit()
    }

    @Volatile private var lmodOk = false

    fun lmodSupported(): Boolean = lmodOk

    fun refreshLmodSupport(c: Context): Boolean {
        val ok = detectLmodSupport(c)
        lmodOk = ok
        if (!ok) resetLmodPrefs(c)
        return ok
    }

    private fun resetLmodPrefs(c: Context) {
        val p = prefs(c)
        val editor = p.edit()
        var changed = false
        if (p.getBoolean(KEY_RVC_STOCK, DEFAULT_RVC_STOCK) != DEFAULT_RVC_STOCK) {
            editor.putBoolean(KEY_RVC_STOCK, DEFAULT_RVC_STOCK)
            changed = true
        }
        if (p.getBoolean(KEY_CLIMATE_ENABLED, DEFAULT_CLIMATE_ENABLED) != DEFAULT_CLIMATE_ENABLED) {
            editor.putBoolean(KEY_CLIMATE_ENABLED, DEFAULT_CLIMATE_ENABLED)
            changed = true
        }
        if (changed) {
            editor.commit()
            applyLmod(c)
        }
    }

    private fun detectLmodSupport(c: Context): Boolean = try {
        val dir = c.packageManager.getPackageInfo(LADAPTER_PKG, 0).applicationInfo?.sourceDir
        if (dir == null) false else {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(dir).use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            val hex = md.digest().joinToString("") { "%02X".format(it) }
            hex == LMOD_SHA256
        }
    } catch (t: Throwable) {
        false
    }

    fun applyLmod(c: Context): Boolean {
        return try {
            val dir = c.getExternalFilesDir(null) ?: return false
            File(dir, "lmod_rvc_mute").writeText(if (rvcStock(c)) "1" else "0")
            true
        } catch (t: Throwable) {
            false
        }
    }

    fun tileLabel(index: Int): String = TILE_LABELS.getOrElse(index) { TILE_LABELS[0] }
}
