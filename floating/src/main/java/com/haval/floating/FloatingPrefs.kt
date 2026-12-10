package com.haval.floating

import android.content.Context

object FloatingPrefs {
    private const val FILE = "floating_ui"

    const val ACTION_NONE = 0
    const val ACTION_BACK = 1
    const val ACTION_HOME = 2
    const val ACTION_RECENTS = 3
    const val ACTION_APP = 4

    const val ACTION_UPDATE = "com.haval.floating.UPDATE"

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    const val ACCENT_ORANGE = "orange"
    const val ACCENT_BLUE = "blue"
    const val ACCENT_AMBER = "amber"
    const val ACCENT_CYAN = "cyan"
    const val ACCENT_EMERALD = "emerald"

    val ACCENTS: List<Pair<String, Int>> = listOf(
        ACCENT_ORANGE to 0xFFFF5722.toInt(),
        ACCENT_BLUE to 0xFF2196F3.toInt(),
        ACCENT_AMBER to 0xFFFFB300.toInt(),
        ACCENT_CYAN to 0xFF00E5FF.toInt(),
        ACCENT_EMERALD to 0xFF00E676.toInt()
    )

    private const val KEY_ACCENT = "accent"

    fun accent(c: Context): String = prefs(c).getString(KEY_ACCENT, ACCENT_ORANGE) ?: ACCENT_ORANGE

    fun setAccent(c: Context, name: String) {
        prefs(c).edit().putString(KEY_ACCENT, name).apply()
    }

    fun accentArgb(c: Context): Int =
        ACCENTS.firstOrNull { it.first == accent(c) }?.second ?: 0xFFFF5722.toInt()

    fun enabled(c: Context): Boolean = prefs(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("enabled", on).apply()
    }

    fun sizeDp(c: Context): Int = prefs(c).getInt("size_dp", 64)
    fun setSizeDp(c: Context, value: Int) {
        prefs(c).edit().putInt("size_dp", value).apply()
    }

    fun alpha(c: Context): Int = prefs(c).getInt("alpha", 100)
    fun setAlpha(c: Context, value: Int) {
        prefs(c).edit().putInt("alpha", value).apply()
    }

    fun x(c: Context, def: Int): Int = prefs(c).getInt("x", def)
    fun y(c: Context, def: Int): Int = prefs(c).getInt("y", def)

    fun setPosition(c: Context, x: Int, y: Int) {
        prefs(c).edit().putInt("x", x).putInt("y", y).apply()
    }

    fun action(c: Context, which: String): Int = when (which) {
        "double" -> prefs(c).getInt("action_double", ACTION_RECENTS)
        "long" -> prefs(c).getInt("action_long", ACTION_HOME)
        else -> prefs(c).getInt("action_single", ACTION_BACK)
    }

    fun setAction(c: Context, which: String, value: Int) {
        prefs(c).edit().putInt("action_$which", value).apply()
    }

    fun actionLabel(value: Int): String = when (value) {
        ACTION_NONE -> "Ничего"
        ACTION_HOME -> "Домой"
        ACTION_RECENTS -> "Недавние"
        ACTION_APP -> "Приложение"
        else -> "Назад"
    }

    fun actionLabel(c: Context, value: Int): String =
        if (value == ACTION_APP) appName(c) else actionLabel(value)

    fun appPackage(c: Context): String? = prefs(c).getString("action_app_pkg", null)

    fun setAppPackage(c: Context, pkg: String) {
        prefs(c).edit().putString("action_app_pkg", pkg).apply()
    }

    fun appName(c: Context): String {
        val pkg = appPackage(c) ?: return "Приложение"
        return try {
            val pm = c.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (t: Throwable) {
            "Приложение"
        }
    }
}