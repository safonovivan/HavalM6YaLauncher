package com.haval.yamlauncher

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil
import kotlin.math.roundToInt

class CarPresenter(
    private val activity: Activity,
    private val palette: () -> Palette,
    private val onGear: (String?) -> Unit,
    private val onValues: (CarValues) -> Unit
) {
    private enum class Chip(val caption: String, val icon: Int?, val key: String) {
        SPEED("км/ч", R.drawable.ic_speed, "speed"),
        COOLANT("°C", R.drawable.ic_engine, "coolant"),
        TRANS("°C", R.drawable.ic_gear_at, "atp"),
        OUTSIDE("°C", R.drawable.ic_sun, "outside"),
        VOLTAGE("В", R.drawable.ic_battery, "volt")
    }

    private val chips = HashMap<Chip, TextView>()
    private val views = HashMap<Chip, View>()
    private val icons = HashMap<Chip, View>()
    private val reserves = HashMap<Chip, Int>()

    var lastValues: CarValues? = null
        private set

    fun attach(strip: LinearLayout) {
        val p = palette()
        chips.clear()
        icons.clear()
        reserves.clear()
        views.clear()
        val manual = SettingsStore.manualTransmission(activity)
        val kinds = if (manual) {
            listOf(Chip.SPEED, Chip.COOLANT, Chip.OUTSIDE, Chip.VOLTAGE)
        } else {
            listOf(Chip.SPEED, Chip.COOLANT, Chip.TRANS, Chip.OUTSIDE, Chip.VOLTAGE)
        }

        kinds.forEachIndexed { index, kind ->
            val chip = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            }

            val iconRes = kind.icon
            if (iconRes != null) {
                val iconSize = if (kind == Chip.COOLANT) 52 else 40
                val holder = FrameLayout(activity)
                holder.addView(
                    icon(iconRes, iconSize, if (p.dark) p.muted else p.text),
                    FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER)
                )
                icons[kind] = holder
                chip.addView(holder, LinearLayout.LayoutParams(dp(iconSize), dp(52)))
            } else {
                chip.addView(View(activity), LinearLayout.LayoutParams(dp(1), dp(52)))
            }

            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val value = text("—", 30f, if (p.dark) p.muted else p.text, 700).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            val sample = when (kind) {
                Chip.OUTSIDE -> "-00"
                Chip.VOLTAGE -> "00.0"
                else -> "000"
            }
            val reserve = ceil(value.paint.measureText(sample)).toInt()
            value.minWidth = reserve
            reserves[kind] = reserve
            chips[kind] = value
            row.addView(value)

            row.addView(text(kind.caption, 30f, if (p.dark) p.muted else p.text, 700).apply {
                setPadding(dp(8), 0, 0, 0)
            })

            chip.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(90))
            lp.marginStart = if (index == 0) 0 else dp(16)
            strip.addView(chip, lp)
            views[kind] = chip
            centerIcon(kind)
        }

        strip.addView(View(activity), LinearLayout.LayoutParams(dp(40), 1, 1f))
        McuVoltage.setOnPush { activity.runOnUiThread { updateVoltage() } }
        updateVoltage()
        applyVisibility()
    }

    fun applyVisibility() {
        views.forEach { (kind, view) ->
            view.visibility = if (SettingsStore.canChipVisible(activity, kind.key)) View.VISIBLE else View.GONE
        }
    }

    fun show(values: CarValues) {
        lastValues = values
        chips[Chip.SPEED]?.text = values.speed?.toString() ?: "—"
        chips[Chip.COOLANT]?.text = values.coolant?.toString() ?: "—"
        chips[Chip.TRANS]?.text = values.transmission?.toString() ?: "—"
        chips[Chip.OUTSIDE]?.text = values.outside?.toString() ?: "—"
        updateVoltage()
        chips.keys.forEach { centerIcon(it) }
        onGear(values.gearRaw ?: values.gear)
        onValues(values)
    }

    private fun updateVoltage() {
        val v = McuVoltage.volts()
        chips[Chip.VOLTAGE]?.text = if (v.isNaN()) "—" else String.format(java.util.Locale.US, "%.1f", v)
        centerIcon(Chip.VOLTAGE)
    }

    fun reapply() {
        lastValues?.let { show(it) }
    }

    private fun centerIcon(kind: Chip) {
        val value = chips[kind] ?: return
        val holder = icons[kind] ?: return
        val reserve = reserves[kind] ?: return
        val textWidth = value.paint.measureText(value.text.toString())
        holder.translationX = ((reserve - textWidth) / 2f).coerceAtLeast(0f)
    }

    private fun icon(res: Int, sizeDp: Int, tint: Int): ImageView = ImageView(activity).apply {
        setImageResource(res)
        setColorFilter(tint)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(activity).apply {
            text = value
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(activity, weight)
            includeFontPadding = false
        }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).roundToInt()
}
