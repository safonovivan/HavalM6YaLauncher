package com.haval.yamlauncher

import android.app.Activity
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
import java.util.Locale
import kotlin.math.roundToInt

object ClimateCard {
    fun create(activity: Activity, p: Palette): View {
        val normal = if (p.dark) p.muted else p.text
        val root = FrameLayout(activity)
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(p.card, p.cardHi)
            ).apply {
                cornerRadius = dp(activity, 26).toFloat()
                setStroke(dp(activity, 1), p.stroke)
            }
        }
        root.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val temp = TextView(activity).apply {
            text = "—"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            setTextColor(normal)
            typeface = Fonts.of(activity, 600, 32)
            includeFontPadding = false
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
            isClickable = true
            setOnLongClickListener {
                ClimateHub.enableAuto()
                true
            }
        }
        column.addView(
            temp,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 12)
            }
        )

        val plusIcon = icon(activity, R.drawable.ic_climate_temp_plus, 36, normal)
        column.addView(
            box(activity, plusIcon, 36, p) { ClimateHub.tempUp() },
            LinearLayout.LayoutParams(dp(activity, 100), dp(activity, 72)).apply { topMargin = dp(activity, 8) }
        )

        val minusIcon = icon(activity, R.drawable.ic_climate_temp_minus, 36, normal)
        column.addView(
            box(activity, minusIcon, 36, p) { ClimateHub.tempDown() },
            LinearLayout.LayoutParams(dp(activity, 100), dp(activity, 72)).apply { topMargin = dp(activity, 8) }
        )

        val blowIcon = icon(activity, R.drawable.ic_climate_air_feet_glass, 56, normal)
        val blowBox = box(activity, blowIcon, 56, p) { ClimateHub.nextBlow() }.apply {
            setOnLongClickListener {
                ClimateHub.enableAuto()
                true
            }
        }
        column.addView(
            blowBox,
            LinearLayout.LayoutParams(dp(activity, 100), dp(activity, 84)).apply { topMargin = dp(activity, 12) }
        )

        val recircIcon = icon(activity, R.drawable.ic_climate_recirc_outside, 56, normal)
        column.addView(
            box(activity, recircIcon, 56, p) { ClimateHub.toggleLoop() },
            LinearLayout.LayoutParams(dp(activity, 100), dp(activity, 84)).apply { topMargin = dp(activity, 12) }
        )

        val dotDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(normal)
        }
        val dot = View(activity).apply { background = dotDrawable }
        root.addView(
            dot,
            FrameLayout.LayoutParams(dp(activity, 12), dp(activity, 12), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(activity, 10)
                marginEnd = dp(activity, 10)
            }
        )

        val render = {
            val state = ClimateHub.state
            temp.text = state?.temp?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
            blowIcon.setImageResource(blowIconRes(state?.blow))
            recircIcon.setImageResource(
                if (state?.loop == HvacClient.LOOP_INTER) R.drawable.ic_climate_recirc_cabin
                else R.drawable.ic_climate_recirc_outside
            )
            dotDrawable.setColor(if (state?.auto == false) p.accent else normal)
        }
        val listener: () -> Unit = { render() }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ClimateHub.addListener(listener)
                ClimateHub.refresh()
                render()
            }

            override fun onViewDetachedFromWindow(v: View) {
                ClimateHub.removeListener(listener)
            }
        })
        render()
        return root
    }

    private fun blowIconRes(blow: Int?): Int = when (blow) {
        HvacClient.AIRFLOW_FACE -> R.drawable.ic_climate_air_body
        HvacClient.AIRFLOW_FEET -> R.drawable.ic_climate_air_feet
        HvacClient.AIRFLOW_FACE_FEET -> R.drawable.ic_climate_air_feet_body
        HvacClient.AIRFLOW_WIND_FEET -> R.drawable.ic_climate_air_feet_glass
        HvacClient.AIRFLOW_WIND -> R.drawable.ic_climate_air_glass
        else -> R.drawable.ic_climate_air_feet_glass
    }

    private fun icon(activity: Activity, res: Int, sizeDp: Int, tint: Int): ImageView =
        ImageView(activity).apply {
            setImageResource(res)
            setColorFilter(tint)
        }

    private fun box(activity: Activity, icon: ImageView, sizeDp: Int, p: Palette, onClick: () -> Unit): FrameLayout {
        val box = FrameLayout(activity).apply {
            background = activity.rippleMask(24, p.dark)
            isClickable = true
            setOnClickListener { onClick() }
        }
        box.addView(icon, FrameLayout.LayoutParams(dp(activity, sizeDp), dp(activity, sizeDp), Gravity.CENTER))
        return box
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
