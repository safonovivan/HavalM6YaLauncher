package com.haval.yamlauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

enum class RailItem { HOME, NAV, APPS, SOON, SEARCH, SETTINGS }

private class RailEntry(val item: RailItem, val iconRes: Int?, val glyph: String?)

object Rail {

    fun build(
        activity: Activity,
        p: Palette,
        active: RailItem,
        onSearch: (() -> Unit)? = null,
        onLogoLongPress: (() -> Unit)? = null
    ): View {
        val rail = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(activity, 12), dp(activity, 18), dp(activity, 12), dp(activity, 16))
            setBackgroundColor(p.rail)
        }

        val logo = FrameLayout(activity).apply { background = rounded(activity, p.accent, 16) }
        if (onLogoLongPress != null) {
            logo.setOnLongClickListener {
                onLogoLongPress()
                true
            }
        }
        logo.addView(icon(activity, R.drawable.ic_nav, 0xFFFFFFFF.toInt()),
            FrameLayout.LayoutParams(dp(activity, 26), dp(activity, 26), Gravity.CENTER))
        rail.addView(logo, LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)))
        rail.addView(View(activity), LinearLayout.LayoutParams(1, dp(activity, 18)))

        val items = listOf(
            RailEntry(RailItem.HOME, R.drawable.ic_rail_home, null),
            RailEntry(RailItem.NAV, R.drawable.ic_rail_nav, null),
            RailEntry(RailItem.APPS, R.drawable.ic_rail_apps, null),
            RailEntry(RailItem.SOON, R.drawable.ic_media_hub, null),
            RailEntry(RailItem.SEARCH, R.drawable.ic_rail_search, null)
        )
        items.forEach { entry ->
            val on = entry.item == active
            rail.addView(entryView(activity, p, entry, on) {
                if (!on) navigate(activity, entry.item, onSearch)
            })
        }

        rail.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
        val settingsActive = active == RailItem.SETTINGS
        rail.addView(itemView(activity, p, R.drawable.ic_rail_settings, settingsActive) {
            if (!settingsActive) {
                activity.startActivity(Intent(activity, SettingsActivity::class.java))
            }
        })
        return rail
    }

    private fun navigate(activity: Activity, item: RailItem, onSearch: (() -> Unit)?) {
        when (item) {
            RailItem.HOME -> if (activity !is MainActivity) {
                activity.startActivity(
                    Intent(activity, MainActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
            }
            RailItem.NAV -> launch(activity, SettingsStore.railNavPackage(activity))
            RailItem.APPS -> if (activity !is AppsActivity) {
                activity.startActivity(Intent(activity, AppsActivity::class.java))
            }
            RailItem.SOON -> if (activity !is M6Activity) {
                activity.startActivity(Intent(activity, M6Activity::class.java))
            }
            RailItem.SEARCH -> if (activity !is SearchActivity) {
                if (onSearch != null) {
                    onSearch()
                } else {
                    activity.startActivity(Intent(activity, SearchActivity::class.java))
                }
            }
            RailItem.SETTINGS -> if (activity !is SettingsActivity) {
                activity.startActivity(Intent(activity, SettingsActivity::class.java))
            }
        }
    }

    private fun launch(activity: Activity, pkg: String) {
        val intent = activity.packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
        } catch (t: Throwable) {
        }
    }

    private fun entryView(
        activity: Activity,
        p: Palette,
        entry: RailEntry,
        active: Boolean,
        action: () -> Unit
    ): View {
        val box = itemBox(activity, p, active, action)
        val size = 48 * SettingsStore.railIcon(activity) / 100
        val tint = if (active) p.accent else p.icon
        if (entry.glyph != null) {
            val glyph = TextView(activity).apply {
                text = entry.glyph
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size * 0.62f)
                setTextColor(tint)
                typeface = Fonts.of(activity, 600)
                includeFontPadding = false
            }
            box.addView(glyph, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(activity, size),
                Gravity.CENTER
            ))
        } else if (entry.iconRes != null) {
            box.addView(icon(activity, entry.iconRes, tint),
                FrameLayout.LayoutParams(dp(activity, size), dp(activity, size), Gravity.CENTER))
        }
        return box
    }

    private fun itemView(
        activity: Activity,
        p: Palette,
        iconRes: Int,
        active: Boolean,
        action: () -> Unit
    ): View {
        val box = itemBox(activity, p, active, action)
        val size = 48 * SettingsStore.railIcon(activity) / 100
        box.addView(icon(activity, iconRes, if (active) p.accent else p.icon),
            FrameLayout.LayoutParams(dp(activity, size), dp(activity, size), Gravity.CENTER))
        return box
    }

    private fun itemBox(activity: Activity, p: Palette, active: Boolean, action: () -> Unit): FrameLayout {
        val box = FrameLayout(activity).apply {
            background = rounded(activity, if (active) p.accentDim else 0x00000000, 22)
            foreground = rippleMask(activity, 22, p.dark)
            isClickable = true
            isFocusable = false
            setOnClickListener { action() }
        }
        val side = 72 + SettingsStore.railButton(activity)
        box.layoutParams = LinearLayout.LayoutParams(dp(activity, side), dp(activity, side)).apply {
            topMargin = dp(activity, 4)
        }
        return box
    }

    private fun icon(context: Context, res: Int, tint: Int): ImageView = ImageView(context).apply {
        setImageResource(res)
        setColorFilter(tint)
    }

    private fun rounded(context: Context, color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    private fun rippleMask(context: Context, radiusDp: Int, dark: Boolean): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(if (dark) 0x1FFFFFFF else 0x1F000000),
        null,
        rounded(context, 0xFFFFFFFF.toInt(), radiusDp)
    )

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()
}
