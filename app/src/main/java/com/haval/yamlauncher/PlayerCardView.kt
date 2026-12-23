package com.haval.yamlauncher

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class PlayerCardView(
    private val activity: Activity,
    private val palette: () -> Palette
) {
    var title: TextView? = null
        private set
    var subtitle: TextView? = null
        private set
    var coverImage: ImageView? = null
        private set
    var coverNote: ImageView? = null
        private set
    var coverBox: FrameLayout? = null
        private set
    var trackLikeIcon: ImageView? = null
        private set

    fun actionGrid(
        radio: Boolean,
        liked: Boolean,
        origin: String?,
        onItem: (String) -> Unit,
        onLongItem: (String) -> Unit
    ): View {
        val p = palette()
        val grid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val likeIconRes = if (liked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline
        val items = if (radio) {
            listOf(R.drawable.ic_playlist to "Плейлисты")
        } else {
            listOf(
                R.drawable.ic_yam_wave to "Моя волна",
                R.drawable.ic_yam_like to "Мне нравится",
                R.drawable.ic_playlist to "Плейлисты",
                likeIconRes to "Лайк"
            )
        }
        trackLikeIcon = null

        val rows = (items.size + 1) / 2
        for (rowIndex in 0 until rows) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (colIndex in 0 until 2) {
                val index = rowIndex * 2 + colIndex
                val lp = LinearLayout.LayoutParams(dp(99), dp(99)).apply {
                    marginStart = if (colIndex == 0) 0 else dp(10)
                    topMargin = if (rowIndex == 0) 0 else dp(10)
                }

                if (index >= items.size) {
                    row.addView(View(activity), lp)
                    continue
                }

                val item = items[index]
                val box = FrameLayout(activity).apply {
                    background = activity.ripple(activity.rounded(p.cardHi, 20, p.stroke), 20, p.dark)
                    isClickable = true
                    setOnClickListener { onItem(item.second) }
                    if (item.second == "Моя волна" || item.second == "Мне нравится") {
                        setOnLongClickListener {
                            onLongItem(item.second)
                            true
                        }
                    }
                }
                val iconView = icon(
                    item.first,
                    49,
                    if (item.second == "Лайк" && liked) p.accent else if (p.dark) p.muted else p.text
                )
                if (item.second == "Лайк") trackLikeIcon = iconView
                box.addView(iconView, FrameLayout.LayoutParams(dp(49), dp(49), Gravity.CENTER))
                val sourceKey = when (item.second) {
                    "Моя волна" -> "wave"
                    "Мне нравится" -> "likes"
                    "Плейлисты" -> "playlist"
                    else -> null
                }
                if (!radio && sourceKey != null && sourceKey == origin) {
                    val dot = View(activity).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(if (p.dark) p.muted else p.text)
                        }
                    }
                    box.addView(dot, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP or Gravity.END).apply {
                        topMargin = dp(10)
                        marginEnd = dp(10)
                    })
                }
                row.addView(box, lp)
            }
            grid.addView(row)
        }

        return grid
    }

    fun sourceSwitch(
        source: Int,
        labels: List<String> = listOf("Музыка", "Радио"),
        onSwitch: () -> Unit
    ): View {
        val p = palette()
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rounded(p.cardHi, 31, p.stroke)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        labels.forEachIndexed { index, label ->
            val active = source == index
            val tv = text(
                label,
                22f,
                if (active) p.onAccent else p.muted,
                if (active) 600 else 500
            )
            tv.gravity = Gravity.CENTER
            tv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62))
            tv.background = if (active) activity.rounded(p.accent, 26) else activity.rounded(0x00000000, 26)
            tv.isClickable = false
            tv.isFocusable = false
            wrap.addView(tv)
        }
        wrap.isClickable = true
        wrap.setOnClickListener { onSwitch() }

        return wrap
    }

    fun plainControl(res: Int, active: Boolean, action: () -> Unit): View {
        val p = palette()
        val box = FrameLayout(activity)
        box.background = activity.rippleMask(32, p.dark)
        box.isClickable = true
        box.setOnClickListener { action() }
        box.addView(icon(res, 48, if (active) p.accent else p.muted),
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        box.layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        return box
    }

    fun iconButton(res: Int, size: Int, iconSize: Int, tint: Int, action: () -> Unit): View {
        val box = FrameLayout(activity)
        box.background = activity.rippleMask(size / 2, palette().dark)
        box.isClickable = true
        box.setOnClickListener { action() }
        box.addView(icon(res, iconSize, tint),
            FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER))
        box.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        return box
    }

    fun circleButton(res: Int, size: Int, iconSize: Int, bgColor: Int, tint: Int, action: () -> Unit): View {
        val box = FrameLayout(activity)
        box.background = activity.ripple(activity.rounded(bgColor, size / 2), size / 2, palette().dark)
        box.addView(icon(res, iconSize, tint), FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER))
        box.isClickable = true
        box.setOnClickListener { action() }
        box.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        return box
    }

    fun build(middle: View, transport: View): View {
        val p = palette()
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(22), dp(14), 0, dp(14))
            background = gradient(p.card, p.cardHi, 26, p.stroke)
        }

        val cover = FrameLayout(activity).apply { clipToOutline = true }
        cover.background = gradient(p.cardHi, p.accentDim, 22, p.stroke)
        coverBox = cover
        val note = icon(R.drawable.ic_note, 96, withAlpha(p.text, 0x66))
        coverNote = note
        cover.addView(note, FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER))
        val img = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        coverImage = img
        cover.addView(img, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val start = if (lastCoverSize > 0) lastCoverSize else dp(340)
        card.addView(cover, LinearLayout.LayoutParams(start, start).apply { gravity = Gravity.CENTER_VERTICAL })
        card.post {
            val inner = card.height - card.paddingTop - card.paddingBottom
            if (inner > 0) {
                val side = (inner * 0.8f).toInt()
                lastCoverSize = side
                val lp = cover.layoutParams as LinearLayout.LayoutParams
                if (lp.width != side) {
                    lp.width = side
                    lp.height = side
                    cover.layoutParams = lp
                }
            }
        }

        val info = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }

        val titleView = text("Ничего не играет", 28f, if (p.dark) p.muted else p.text, 700).apply {
            setPadding(dp(28), dp(10), dp(26), 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        title = titleView
        info.addView(titleView)

        val subView = text("Выберите трек или станцию", 21f, p.muted, 500).apply {
            setPadding(dp(28), dp(8), dp(26), 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        subtitle = subView
        info.addView(subView)

        info.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
        middle.setPadding(dp(28), middle.paddingTop, dp(26), middle.paddingBottom)
        info.addView(middle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        info.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
        info.addView(transport, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })

        val wrap = FrameLayout(activity)
        wrap.addView(info, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(wrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun icon(res: Int, sizeDp: Int, tint: Int): ImageView = ImageView(activity).apply {
        setImageResource(res)
        setColorFilter(tint)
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

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).roundToInt()

    companion object {
        private var lastCoverSize = 0
    }
}
