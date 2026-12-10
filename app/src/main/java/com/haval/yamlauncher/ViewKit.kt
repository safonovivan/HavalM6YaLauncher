package com.haval.yamlauncher

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

fun Activity.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

fun Activity.medium(): Typeface = Fonts.of(this, 600)

fun Activity.text(
    value: String,
    sizeSp: Float,
    color: Int,
    tf: Typeface? = null,
    letterSpacing: Float = 0f
): TextView = TextView(this).apply {
    text = value
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    typeface = tf ?: Fonts.of(this@text, 400, if (sizeSp >= 28f) 32 else 14)
    includeFontPadding = false
    this.letterSpacing = letterSpacing
}

fun Activity.icon(res: Int, sizeDp: Int, tint: Int): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(tint)
}

fun Activity.space(h: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(1, dp(h))
}

fun Activity.rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

fun Activity.roundedGradient(top: Int, bottom: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply {
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

fun rippleOverlay(dark: Boolean): ColorStateList =
    ColorStateList.valueOf(withAlpha(if (dark) 0xFFFFFFFF.toInt() else 0x00000000, 0x1F))

fun Activity.ripple(bg: Drawable, radiusDp: Int, dark: Boolean): Drawable =
    RippleDrawable(rippleOverlay(dark), bg, rounded(0xFFFFFFFF.toInt(), radiusDp))

fun Activity.rippleMask(radiusDp: Int, dark: Boolean): Drawable =
    RippleDrawable(rippleOverlay(dark), null, rounded(0xFFFFFFFF.toInt(), radiusDp))
