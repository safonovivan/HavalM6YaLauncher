package com.haval.yamlauncher

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class TilesView(
    private val activity: Activity,
    private val palette: () -> Palette,
    private val onOpen: (String, String) -> Unit
) {

    fun build(): View {
        val p = palette()
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val apps = (0 until 4).map { index ->
            val group = TileGroups.byId(SettingsStore.tileGroup(activity, index))
            Triple(SettingsStore.tilePackage(activity, index), group.label, group.icon)
        }

        val m = dp(7)
        val startSize = if (lastSize > 0) lastSize else dp(140)
        val tiles = ArrayList<View>()
        for (rowIndex in 0 until 2) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (colIndex in 0 until 2) {
                val item = apps[rowIndex * 2 + colIndex]
                val tileView = tile(item.first, item.second, item.third, p)
                tiles.add(tileView)
                row.addView(tileView, LinearLayout.LayoutParams(startSize, startSize).apply {
                    setMargins(m, m, if (colIndex == 1) 0 else m, m)
                })
            }
            grid.addView(row)
        }

        col.addView(grid)
        col.post {
            val h = col.height
            if (h > 0) {
                val size = ((h - 4 * m) / 2).coerceAtLeast(dp(120))
                lastSize = size
                tiles.forEach { v ->
                    val lp = v.layoutParams as LinearLayout.LayoutParams
                    if (lp.width != size || lp.height != size) {
                        lp.width = size
                        lp.height = size
                        v.layoutParams = lp
                    }
                }
            }
        }
        return col
    }

    private fun tile(pkg: String, label: String, res: Int, p: Palette): View {
        val tile = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ripple(activity, gradient(p.card, p.cardHi, 20, p.stroke), 20)
        }
        val tint = if (p.dark) p.muted else p.icon
        tile.addView(icon(res, 64, tint), LinearLayout.LayoutParams(dp(64), dp(64)))
        tile.addView(text(label, 20f, if (p.dark) p.muted else p.text, 500).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        tile.isClickable = true
        tile.setOnClickListener { onOpen(pkg, label) }
        return tile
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

    private fun gradient(top: Int, bottom: Int, radiusDp: Int, stroke: Int?): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun ripple(context: Context, bg: Drawable, radiusDp: Int): Drawable {
        val mask = GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = dp(radiusDp).toFloat()
        }
        return RippleDrawable(
            ColorStateList.valueOf(if (palette().dark) 0x1FFFFFFF else 0x1F000000),
            bg,
            mask
        )
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).roundToInt()

    companion object {
        private var lastSize = 0

        fun tileSize(): Int = lastSize
    }
}
