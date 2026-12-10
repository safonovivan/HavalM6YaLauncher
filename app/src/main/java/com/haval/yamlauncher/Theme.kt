package com.haval.yamlauncher

import android.content.Context
import android.graphics.Color

enum class Accent(val argb: Int, val light: Int) {
    ORANGE(0xFFFF5722.toInt(), 0xFFC2410C.toInt()),
    BLUE(0xFF2196F3.toInt(), 0xFF1565C0.toInt()),
    AMBER(0xFFFFB300.toInt(), 0xFFB45309.toInt()),
    CYAN(0xFF00E5FF.toInt(), 0xFF00838F.toInt()),
    EMERALD(0xFF00E676.toInt(), 0xFF047857.toInt());

    companion object {
        fun of(name: String?): Accent = entries.firstOrNull { it.name == name } ?: ORANGE
        fun next(current: Accent): Accent {
            val all = entries
            return all[(all.indexOf(current) + 1) % all.size]
        }
    }
}

enum class ThemeMode { DARK, LIGHT }

data class Palette(
    val dark: Boolean,
    val bg: Int,
    val rail: Int,
    val card: Int,
    val cardHi: Int,
    val stroke: Int,
    val text: Int,
    val muted: Int,
    val icon: Int,
    val accent: Int,
    val accentDim: Int,
    val onAccent: Int,
    val track: Int,
    val shadow: Int
)

fun withAlpha(color: Int, alpha: Int): Int =
    (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

fun palette(mode: ThemeMode, accent: Accent): Palette =
    if (mode == ThemeMode.DARK) {
        Palette(
            dark = true,
            bg = 0xFF090B0E.toInt(),
            rail = 0xFF0C0E12.toInt(),
            card = 0xFF161A20.toInt(),
            cardHi = 0xFF1D2229.toInt(),
            stroke = 0x1FFFFFFF,
            text = 0xFFF3F5F8.toInt(),
            muted = 0xFF8A93A1.toInt(),
            icon = 0xFFCBD2DC.toInt(),
            accent = accent.argb,
            accentDim = withAlpha(accent.argb, 0x2A),
            onAccent = 0xFF160D05.toInt(),
            track = 0x1FFFFFFF,
            shadow = 0x66000000
        )
    } else {
        Palette(
            dark = false,
            bg = 0xFFE7EAF0.toInt(),
            rail = 0xFFDFE3EA.toInt(),
            card = 0xFFF6F7F9.toInt(),
            cardHi = 0xFFFFFFFF.toInt(),
            stroke = 0x14000000,
            text = 0xFF14171C.toInt(),
            muted = 0xFF6E7783.toInt(),
            icon = 0xFF3B424C.toInt(),
            accent = accent.light,
            accentDim = withAlpha(accent.light, 0x1F),
            onAccent = 0xFFFFFFFF.toInt(),
            track = 0x1A000000,
            shadow = 0x33000000
        )
    }

object ThemeStore {
    private const val FILE = "launcher_ui"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_ACCENT = "accent"

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(c: Context): ThemeMode =
        if (prefs(c).getString(KEY_MODE, ThemeMode.DARK.name) == ThemeMode.LIGHT.name)
            ThemeMode.LIGHT else ThemeMode.DARK

    fun accent(c: Context): Accent = Accent.of(prefs(c).getString(KEY_ACCENT, Accent.ORANGE.name))

    fun setMode(c: Context, mode: ThemeMode) {
        prefs(c).edit().putString(KEY_MODE, mode.name).commit()
    }

    fun setAccent(c: Context, accent: Accent) {
        prefs(c).edit().putString(KEY_ACCENT, accent.name).commit()
    }
}
