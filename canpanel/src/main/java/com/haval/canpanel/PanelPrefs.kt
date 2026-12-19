package com.haval.canpanel

import android.content.Context

object PanelPrefs {
    private const val FILE = "panel_ui"

    const val ITEM_CLOCK = "clock"
    const val ITEM_GEAR = "gear"
    const val ITEM_SPEED = "speed"
    const val ITEM_COOLANT = "coolant"
    const val ITEM_ATP = "atp"
    const val ITEM_OUTSIDE = "outside"
    const val ITEM_VOLT = "volt"
    const val ITEM_TRACK = "track"

    const val MIN_WIDTH = 600
    const val MAX_WIDTH = 1920

    val ITEMS: List<String> = listOf(
        ITEM_CLOCK, ITEM_GEAR, ITEM_SPEED, ITEM_COOLANT, ITEM_ATP, ITEM_OUTSIDE, ITEM_VOLT, ITEM_TRACK
    )

    fun itemLabel(item: String): String = when (item) {
        ITEM_CLOCK -> "Часы"
        ITEM_GEAR -> "Положение селектора"
        ITEM_SPEED -> "Скорость"
        ITEM_COOLANT -> "Температура двигателя"
        ITEM_ATP -> "Температура АКПП"
        ITEM_OUTSIDE -> "Температура за бортом"
        ITEM_VOLT -> "Напряжение АКБ"
        ITEM_TRACK -> "Трек и артист"
        else -> item
    }

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun width(c: Context): Int = prefs(c).getInt("width", 1600).coerceIn(MIN_WIDTH, MAX_WIDTH)

    fun setWidth(c: Context, value: Int) {
        prefs(c).edit().putInt("width", value.coerceIn(MIN_WIDTH, MAX_WIDTH)).commit()
    }

    fun autoHide(c: Context): Int = prefs(c).getInt("auto_hide", 7)

    fun setAutoHide(c: Context, value: Int) {
        prefs(c).edit().putInt("auto_hide", value.coerceIn(5, 10)).commit()
    }

    fun alpha(c: Context): Int = prefs(c).getInt("alpha", 100).coerceIn(20, 100)

    fun setAlpha(c: Context, value: Int) {
        prefs(c).edit().putInt("alpha", value.coerceIn(20, 100)).commit()
    }

    fun manual(c: Context): Boolean = prefs(c).getBoolean("manual_transmission", false)

    fun setManual(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("manual_transmission", on).commit()
    }

    fun itemOn(c: Context, item: String): Boolean = prefs(c).getBoolean("item_$item", true)

    fun setItem(c: Context, item: String, on: Boolean) {
        val edit = prefs(c).edit().putBoolean("item_$item", on)
        if (item == ITEM_CLOCK && !on) edit.putBoolean("back_on_clock", false)
        edit.commit()
    }

    fun backOnClock(c: Context): Boolean = prefs(c).getBoolean("back_on_clock", false)

    fun setBackOnClock(c: Context, on: Boolean) {
        val edit = prefs(c).edit().putBoolean("back_on_clock", on)
        if (on) edit.putBoolean("item_$ITEM_CLOCK", true)
        edit.commit()
    }

    fun clockOn(c: Context): Boolean = backOnClock(c) || itemOn(c, ITEM_CLOCK)

    fun logging(c: Context): Boolean = prefs(c).getBoolean("logging", true)

    fun setLogging(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("logging", on).commit()
    }
}