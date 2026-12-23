package com.haval.yamlauncher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import kotlin.math.roundToInt

object ClimateCard {
    fun build(context: Context, p: Palette): View = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(p.card, p.cardHi)
        ).apply {
            cornerRadius = dp(context, 26).toFloat()
            setStroke(dp(context, 1), p.stroke)
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
