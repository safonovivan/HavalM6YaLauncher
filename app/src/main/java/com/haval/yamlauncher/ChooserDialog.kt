package com.haval.yamlauncher

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.roundToInt

data class ChooserItem(
    val label: String,
    val iconUrl: String? = null,
    val id: String? = null,
    val subtitle: String? = null,
    val logoId: Long? = null
)

class ChooserDialog(
    private val context: Context,
    private val p: Palette,
    private val title: String
) {
    private val dialog = Dialog(context)
    private val body = FrameLayout(context)
    private val density = context.resources.displayMetrics.density

    var favoriteIds: Set<String> = emptySet()
    var showSubtitles = false
    var onFavoriteToggle: ((String) -> Boolean)? = null
    var onDismiss: (() -> Unit)? = null

    init {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            background = round(p.card, 26, p.stroke)
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(text(title, 22f, p.text, 600), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))



        card.addView(header)

        val bodyLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        bodyLp.topMargin = dp(12)
        card.addView(body, bodyLp)

        dialog.setContentView(card)
        dialog.setOnDismissListener { onDismiss?.invoke() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(dp(780), dp(518))
            setGravity(Gravity.CENTER)
        }

        showLoading()
    }

    fun show() {
        dialog.show()
    }

    fun dismiss() {
        dialog.dismiss()
    }

    fun isShowing(): Boolean = dialog.isShowing

    fun showLoading() {
        body.removeAllViews()
        body.addView(DotsView(context, p.accent), FrameLayout.LayoutParams(dp(160), dp(70), Gravity.CENTER))
    }

    fun showEmpty(message: String) {
        body.removeAllViews()
        body.addView(text(message, 16f, p.muted).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    fun setItems(items: List<ChooserItem>, onPick: (Int) -> Unit) {
        body.removeAllViews()
        if (items.isEmpty()) {
            showEmpty("Пусто")
            return
        }

        val rows = minOf(items.size, 6)
        dialog.window?.setLayout(dp(Dimens.LIST_W), dp(Dimens.LIST_HEADER + rows * Dimens.ROW_H))

        val list = ListView(context).apply {
            divider = null
            dividerHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            adapter = Adapter(items)
        }
        list.setOnItemClickListener { _, _, position, _ ->
            onPick(position)
        }
        body.addView(list, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    fun setGridItems(items: List<ChooserItem>, onPick: (Int) -> Unit) {
        body.removeAllViews()
        if (items.isEmpty()) {
            showEmpty("Пусто")
            return
        }

        val rows = minOf((items.size + 1) / 2, 5)
        dialog.window?.setLayout(dp(Dimens.GRID_W), dp(Dimens.GRID_HEADER + rows * Dimens.GRID_ROW_H))

        val list = ListView(context).apply {
            divider = null
            dividerHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            adapter = GridAdapter(items, onPick)
        }
        body.addView(list, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private object Dimens {
        const val ROW_H = 88
        const val GRID_ROW_H = 96
        const val ICON = 64
        const val HEART = 48
        const val TEXT_PAD = 14
        const val TITLE_SP = 22f
        const val SUB_SP = 16f
        const val LIST_W = 780
        const val LIST_HEADER = 78
        const val GRID_W = 1000
        const val GRID_HEADER = 86
    }

    private inner class Adapter(private val items: List<ChooserItem>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = items[position]
            val row = convertView as? LinearLayout ?: buildEntry(showSubtitles, true).apply {
                layoutParams = android.widget.AbsListView.LayoutParams(
                    android.widget.AbsListView.LayoutParams.MATCH_PARENT,
                    dp(Dimens.ROW_H)
                )
                background = ripple(round(0x00000000, 18), 18)
            }
            fillEntry(row, item, R.drawable.ic_radio)
            return row
        }
    }

    private fun buildEntry(withSubtitle: Boolean, withHeart: Boolean): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Dimens.TEXT_PAD), dp(8), dp(Dimens.TEXT_PAD), dp(8))
        }

        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = round(p.cardHi, 14)
            setColorFilter(p.muted)
            tag = "entry_icon"
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(Dimens.ICON), dp(Dimens.ICON)))

        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Dimens.TEXT_PAD), 0, 0, 0)
        }
        labels.addView(text("", Dimens.TITLE_SP, p.text, 500).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            tag = "entry_title"
        })
        if (withSubtitle) {
            labels.addView(text("", Dimens.SUB_SP, p.muted, 400).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(3), 0, 0)
                tag = "entry_sub"
                visibility = View.GONE
            })
        }
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (withHeart) {
            val heart = ImageView(context).apply {
                setImageResource(R.drawable.ic_favorite_outline)
                setColorFilter(p.muted)
                visibility = View.GONE
                tag = "entry_heart"
            }
            row.addView(heart, LinearLayout.LayoutParams(dp(Dimens.HEART), dp(Dimens.HEART)))
        }
        return row
    }

    private fun fillEntry(row: LinearLayout, item: ChooserItem, fallbackIcon: Int) {
        row.findViewWithTag<TextView>("entry_title")?.text = item.label

        val sub = row.findViewWithTag<TextView>("entry_sub")
        if (sub != null) {
            val text = item.subtitle
            if (text.isNullOrBlank()) {
                sub.visibility = View.GONE
            } else {
                sub.visibility = View.VISIBLE
                sub.text = text
            }
        }

        val heart = row.findViewWithTag<ImageView>("entry_heart")
        if (heart != null) {
            val stationId = item.id
            if (stationId == null) {
                heart.visibility = View.GONE
                heart.setOnClickListener(null)
            } else {
                heart.visibility = View.VISIBLE
                paintHeart(heart, favoriteIds.contains(stationId))
                heart.setOnClickListener {
                    val now = onFavoriteToggle?.invoke(stationId) ?: return@setOnClickListener
                    favoriteIds = if (now) favoriteIds + stationId else favoriteIds - stationId
                    paintHeart(heart, now)
                }
            }
        }

        val icon = row.findViewWithTag<ImageView>("entry_icon") ?: return
        val logoId = item.logoId
        if (logoId != null) {
            icon.tag = logoId
            icon.setImageResource(fallbackIcon)
            icon.setColorFilter(p.muted)
            M6RadioCatalog.logoAsync(logoId, dp(Dimens.ICON)) { bitmap ->
                if (bitmap != null && icon.tag == logoId) {
                    icon.clearColorFilter()
                    icon.setImageBitmap(bitmap)
                }
            }
            return
        }
        icon.tag = item.iconUrl
        icon.setImageResource(fallbackIcon)
        icon.setColorFilter(p.muted)
        val url = item.iconUrl
        if (!url.isNullOrBlank()) {
            ImageCache.load(url) { bitmap ->
                if (bitmap != null && icon.tag == url) {
                    icon.clearColorFilter()
                    icon.setImageBitmap(bitmap)
                }
            }
        }
    }

    private inner class GridAdapter(
        private val items: List<ChooserItem>,
        private val onPick: (Int) -> Unit
    ) : BaseAdapter() {
        override fun getCount(): Int = (items.size + 1) / 2
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = android.widget.AbsListView.LayoutParams(
                    android.widget.AbsListView.LayoutParams.MATCH_PARENT,
                    dp(Dimens.GRID_ROW_H)
                )
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            row.removeAllViews()

            for (slot in 0..1) {
                val index = position * 2 + slot
                if (index >= items.size) {
                    row.addView(
                        View(context),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    )
                    continue
                }
                val cell = buildEntry(true, false).apply {
                    setPadding(dp(10), dp(8), dp(12), dp(8))
                    background = ripple(round(0x00000000, 16), 16)
                    isClickable = true
                    setOnClickListener { onPick(index) }
                }
                fillEntry(cell, items[index], R.drawable.ic_note)
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (slot > 0) marginStart = dp(8)
                })
            }
            return row
        }
    }


    private fun paintHeart(view: ImageView, on: Boolean) {
        view.setImageResource(if (on) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        view.setColorFilter(if (on) p.accent else p.muted)
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int = 400): TextView =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(context, weight)
            includeFontPadding = false
        }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private fun round(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun ripple(bg: Drawable, radiusDp: Int): Drawable =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(if (p.dark) 0xFFFFFFFF.toInt() else 0x00000000, 0x1F)),
            bg,
            round(0xFFFFFFFF.toInt(), radiusDp)
        )

    private class DotsView(context: Context, private val dotColor: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        private var phase = 0f

        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        init {
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val radius = height * 0.075f
            val gap = radius * 3.4f
            val centerX = width / 2f
            val centerY = height / 2f

            for (i in 0..2) {
                val wave = 0.5f + 0.5f * cos(2f * Math.PI.toFloat() * (phase - i * 0.18f))
                paint.alpha = (60 + 195 * wave).toInt()
                canvas.drawCircle(centerX + (i - 1) * gap, centerY, radius, paint)
            }
        }
    }
}
