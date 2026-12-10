package com.haval.yamlauncher

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class SearchActivity : Activity() {

    private lateinit var p: Palette
    private lateinit var resultsBox: LinearLayout
    private lateinit var status: TextView
    private var input: EditText? = null
    private val ui = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var generation = 0
    private var results: List<YmTrack> = emptyList()
    private val tasks = TaskScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        render()
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        ui.postDelayed({
            val field = input ?: return@postDelayed
            field.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }, 250L)
    }

    private fun hideSystemUi() {
        UiMode.apply(this)
    }

    private fun render() {
        p = palette(ThemeStore.mode(this), ThemeStore.accent(this))
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        hideSystemUi()
        setContentView(buildRoot())
    }

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(p.bg)
        }
        root.addView(buildRail(), LinearLayout.LayoutParams(dp(96 + SettingsStore.railWidth(this)), ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(buildContent(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return root
    }

    private fun buildRail(): View {
        return Rail.build(this, p, RailItem.SEARCH)
    }

    private fun buildContent(): View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("Поиск", 26f, p.text, 700))
        header.addView(text("Треки и исполнители", 17f, p.muted, 400)
            .apply { setPadding(dp(14), dp(2), 0, 0) })
        content.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val field = EditText(this).apply {
            hint = "Название трека или исполнитель"
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(p.text)
            setHintTextColor(p.muted)
            typeface = Fonts.of(this@SearchActivity, 500)
            setPadding(dp(18), 0, dp(18), 0)
            background = rounded(p.cardHi, 16, p.stroke)
            includeFontPadding = false
            inputType = InputType.TYPE_CLASS_TEXT
        }
        input = field
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                scheduleSearch(s?.toString().orEmpty())
            }
        })
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch(field.text.toString().trim())
                true
            } else {
                false
            }
        }
        content.addView(field, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ).apply { topMargin = dp(12) })

        status = text("Введите хотя бы два символа", 17f, p.muted, 400)
        content.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(resultsBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        content.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(10) })

        return content
    }

    private fun scheduleSearch(text: String) {
        pending?.let { ui.removeCallbacks(it) }
        val query = text.trim()
        if (query.length < 2) {
            generation++
            results = emptyList()
            resultsBox.removeAllViews()
            status.text = "Введите хотя бы два символа"
            return
        }
        val runnable = Runnable { performSearch(query) }
        pending = runnable
        ui.postDelayed(runnable, 400L)
    }

    private fun performSearch(query: String) {
        val token = YandexAuth.token(this)
        if (token.isNullOrBlank()) {
            status.text = "Войдите в аккаунт Яндекс Музыки в настройках"
            return
        }
        val gen = ++generation
        status.text = "Ищу…"
        tasks.launch {
            val found = YandexMusic.search(token, query)
            runOnUiThread {
                if (gen != generation) return@runOnUiThread
                showResults(found)
            }
        }
    }

    private fun showResults(found: List<YmTrack>) {
        results = found
        resultsBox.removeAllViews()
        found.forEach { track ->
            resultsBox.addView(buildRow(track))
        }
        status.text = when {
            found.isEmpty() -> "Ничего не найдено"
            else -> "Найдено: " + found.size
        }
    }

    private fun buildRow(track: YmTrack): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(12), dp(8))
            background = ripple(rounded(0x00000000, 16), 16)
            isClickable = true
            setOnClickListener { pick(track) }
        }

        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = rounded(p.cardHi, 12)
            setColorFilter(p.muted)
            setImageResource(R.drawable.ic_note)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(60), dp(60)))

        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(track.title.ifBlank { track.artist }, 22f, p.text, 500).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        labels.addView(text(track.artist, 17f, p.muted, 400).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(14)
        })

        val url = track.coverUrl
        if (!url.isNullOrBlank()) {
            cover.tag = url
            ImageCache.load(url) { bitmap ->
                if (bitmap != null && cover.tag == url) {
                    cover.clearColorFilter()
                    cover.setImageBitmap(bitmap)
                }
            }
        }

        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(84)
        )
        return row
    }

    private fun pick(track: YmTrack) {
        PendingPlayback.set(results, track.id)
        if (intent.getBooleanExtra(EXTRA_FROM_MAIN, false)) {
            setResult(RESULT_OK)
        } else {
            startActivity(Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            ))
        }
        finish()
    }

    private fun soon(what: String) {
        Toast.makeText(this, "$what — в работе", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        pending?.let { ui.removeCallbacks(it) }
        tasks.cancelAll()
        super.onDestroy()
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(this@SearchActivity, weight)
            includeFontPadding = false
        }

    private fun icon(res: Int, sizeDp: Int, tint: Int): ImageView = ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
    }

    private fun space(h: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun ripple(bg: Drawable, radiusDp: Int): Drawable =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(if (p.dark) 0xFFFFFFFF.toInt() else 0x00000000, 0x1F)),
            bg,
            rounded(0xFFFFFFFF.toInt(), radiusDp)
        )

    private fun rippleMask(radiusDp: Int): Drawable =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(if (p.dark) 0xFFFFFFFF.toInt() else 0x00000000, 0x1F)),
            null,
            rounded(0xFFFFFFFF.toInt(), radiusDp)
        )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_FROM_MAIN = "from_main"
    }
}
