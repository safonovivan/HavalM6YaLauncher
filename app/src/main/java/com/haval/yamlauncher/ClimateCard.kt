package com.haval.yamlauncher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

object ClimateCard {
    fun build(context: Context, p: Palette): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(p.card, p.cardHi)
            ).apply {
                cornerRadius = dp(context, 26).toFloat()
                setStroke(dp(context, 1), p.stroke)
            }
        }
        val normal = if (p.dark) p.muted else p.text

        val temp = TextView(context).apply {
            text = "22"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            setTextColor(normal)
            typeface = Fonts.of(context, 600, 32)
            includeFontPadding = false
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
        }
        root.addView(
            temp,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        root.addView(
            button(context, R.drawable.ic_climate_temp_plus, 36, normal),
            LinearLayout.LayoutParams(dp(context, 100), dp(context, 72)).apply { topMargin = dp(context, 8) }
        )
        root.addView(
            button(context, R.drawable.ic_climate_temp_minus, 36, normal),
            LinearLayout.LayoutParams(dp(context, 100), dp(context, 72)).apply { topMargin = dp(context, 8) }
        )
        root.addView(
            button(context, R.drawable.ic_climate_air_feet_glass, 56, normal),
            LinearLayout.LayoutParams(dp(context, 100), dp(context, 84)).apply { topMargin = dp(context, 12) }
        )
        root.addView(
            button(context, R.drawable.ic_climate_recirc_outside, 56, normal),
            LinearLayout.LayoutParams(dp(context, 100), dp(context, 84)).apply { topMargin = dp(context, 12) }
        )
        return root
    }

    private fun button(context: Context, res: Int, iconDp: Int, tint: Int): View {
        val box = FrameLayout(context)
        box.addView(
            ImageView(context).apply {
                setImageResource(res)
                setColorFilter(tint)
            },
            FrameLayout.LayoutParams(dp(context, iconDp), dp(context, iconDp), Gravity.CENTER)
        )
        return box
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
