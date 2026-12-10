package com.haval.floating

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class FloatingSettingsActivity : Activity() {

    private val bg = 0xFF0B0D11.toInt()
    private val card = 0xFF161A20.toInt()
    private val cardHi = 0xFF1D2229.toInt()
    private val stroke = 0x1FFFFFFF
    private val text = 0xFFF3F5F8.toInt()
    private val muted = 0xFF8A93A1.toInt()
    private val accent: Int get() = FloatingPrefs.accentArgb(this)

    private var panel: LinearLayout? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(bg))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("Плавающая кнопка", 26f, text, 700))
        header.addView(text("Поверх других приложений", 16f, muted, 400)
            .apply { setPadding(dp(14), dp(2), 0, 0) })
        root.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            background = rounded(card, 18, stroke)
        }
        panel = content
        scroll.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(8) })

        fill(content)

        setContentView(root)
    }

    private fun renderPanel() {
        panel?.let { p ->
            p.removeAllViews()
            fill(p)
        }
    }

    private fun fill(panel: LinearLayout) {
        addRow(panel, "Показывать кнопку", "Поверх всех приложений",
            toggle(FloatingPrefs.enabled(this)) { on ->
                FloatingPrefs.setEnabled(this, on)
                notifyUpdate()
                renderPanel()
            })

        addSeekRow(panel, "Размер", "Диаметр кнопки",
            FloatingPrefs.sizeDp(this), 40, 120, { it } , { v ->
                FloatingPrefs.setSizeDp(this, v)
                notifyUpdate()
            }, "%d dp")

        addSeekRow(panel, "Прозрачность", "Видимость кнопки",
            FloatingPrefs.alpha(this), 30, 100, { it }, { v ->
                FloatingPrefs.setAlpha(this, v)
                notifyUpdate()
            }, "%d%%")

        addColorRow(panel, "Цвет", "Акцент кнопки")

        addDropRow(panel, "Тап", "Одно касание",
            FloatingPrefs.action(this, "single")) { value ->
            FloatingPrefs.setAction(this, "single", value)
            notifyUpdate()
        }

        addDropRow(panel, "Двойной тап", "Два быстрых касания",
            FloatingPrefs.action(this, "double")) { value ->
            FloatingPrefs.setAction(this, "double", value)
            notifyUpdate()
        }

        addDropRow(panel, "Долгое нажатие", "Удержание кнопки",
            FloatingPrefs.action(this, "long")) { value ->
            FloatingPrefs.setAction(this, "long", value)
            notifyUpdate()
        }

        val serviceEnabled = isServiceEnabled()
        val accRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(8))
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text("Служба доступности", 20f, text, 600))
        labels.addView(text(if (serviceEnabled) "Включена" else "Не включена — кнопка не показывается", 16f,
            if (serviceEnabled) accent else muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        accRow.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        accRow.addView(chip(if (serviceEnabled) "Готово" else "Включить", !serviceEnabled) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        panel.addView(accRow, viewLp(true))
    }

    private fun isServiceEnabled(): Boolean = try {
        val expected = "$packageName/$packageName.FloatingService"
        val value = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: ""
        value.split(':').any { it.equals(expected, ignoreCase = true) || it.endsWith(".FloatingService") }
    } catch (t: Throwable) {
        false
    }

    private fun notifyUpdate() {
        sendBroadcast(Intent(FloatingPrefs.ACTION_UPDATE).setPackage(packageName))
    }

    private fun addRow(panel: LinearLayout, label: String, sub: String, control: View, last: Boolean = false) {
        val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(label, 20f, text, 600))
        labels.addView(text(sub, 16f, muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(control)
        (control.layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(20)
        cell.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (!last) {
            cell.addView(View(this).apply { setBackgroundColor(stroke) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
        panel.addView(cell, viewLp(false))
    }

    private fun addSeekRow(
        panel: LinearLayout,
        label: String,
        sub: String,
        initial: Int,
        min: Int,
        max: Int,
        display: (Int) -> Int,
        onChange: (Int) -> Unit,
        fmt: String
    ) {
        val valueView = text(fmt.format(display(initial)), 18f, accent, 700).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (display(initial) - min).coerceIn(0, this.max)
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(text)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    valueView.text = fmt.format(display(min + progress))
                    onChange(min + progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(label, 20f, text, 600))
        labels.addView(text(sub, 16f, muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(labels, LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(seek, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(10) })
        row.addView(valueView, LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10)
        })
        cell.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        cell.addView(View(this).apply { setBackgroundColor(stroke) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        panel.addView(cell, viewLp(false))
    }

    private fun pickApp(onPicked: (String) -> Unit) {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("Приложение")
            .setItems(apps.map { it.second }.toTypedArray()) { _, which ->
                onPicked(apps[which].first)
            }
            .show()
    }

    private fun addDropRow(panel: LinearLayout, label: String, sub: String, selected: Int, onPick: (Int) -> Unit) {
        val options = listOf(
            FloatingPrefs.ACTION_BACK,
            FloatingPrefs.ACTION_HOME,
            FloatingPrefs.ACTION_RECENTS,
            FloatingPrefs.ACTION_APP,
            FloatingPrefs.ACTION_NONE
        )
        val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
        val tv = text(FloatingPrefs.actionLabel(this, selected), 16f, text, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            background = ripple(rounded(withAlpha(accent, 0x22), 11), 11)
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
        }
        tv.setOnClickListener {
            showOptions(tv, options.map { FloatingPrefs.actionLabel(this, it) }, selectedIndex) { pick ->
                val value = options[pick]
                if (value == FloatingPrefs.ACTION_APP) {
                    pickApp { pkg ->
                        FloatingPrefs.setAppPackage(this, pkg)
                        onPick(FloatingPrefs.ACTION_APP)
                        tv.text = FloatingPrefs.actionLabel(this, FloatingPrefs.ACTION_APP)
                    }
                } else {
                    onPick(value)
                    tv.text = FloatingPrefs.actionLabel(value)
                }
            }
        }
        addRow(panel, label, sub, tv)
    }

    private fun showOptions(anchor: View, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = rounded(cardHi, 12, stroke)
        }
        var popup: PopupWindow? = null
        options.forEachIndexed { index, label ->
            val item = text(label, 16f, if (index == selected) accent else text,
                if (index == selected) 600 else 500).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(14), 0)
                background = ripple(rounded(if (index == selected) withAlpha(accent, 0x22) else 0x00000000, 8), 8)
                isClickable = true
                setOnClickListener {
                    popup?.dismiss()
                    onPick(index)
                }
            }
            list.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)
            ))
        }
        val scroll = ScrollView(this).apply { addView(list) }
        val height = minOf(dp(12) + options.size * dp(42), dp(420))
        val pw = PopupWindow(scroll, dp(240), height, true)
        pw.elevation = dp(10).toFloat()
        pw.setBackgroundDrawable(ColorDrawable(0x00000000))
        pw.isOutsideTouchable = true
        pw.showAsDropDown(anchor, anchor.width - dp(240), dp(6))
        popup = pw
    }

    private fun viewLp(last: Boolean): LinearLayout.LayoutParams =
        if (last) LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84))

    private fun addColorRow(panel: LinearLayout, label: String, sub: String) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        FloatingPrefs.ACCENTS.forEachIndexed { index, entry ->
            val selected = FloatingPrefs.accent(this) == entry.first
            val box = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(entry.second)
                    cornerRadius = dp(11).toFloat()
                    if (selected) setStroke(dp(3), 0xFFFFFFFF.toInt()) else setStroke(dp(1), stroke)
                }
                isClickable = true
                setOnClickListener {
                    FloatingPrefs.setAccent(this@FloatingSettingsActivity, entry.first)
                    notifyUpdate()
                    renderPanel()
                }
            }
            wrap.addView(box, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                if (index > 0) marginStart = dp(10)
            })
        }
        addRow(panel, label, sub, wrap)
    }

    private fun chip(label: String, primary: Boolean, action: () -> Unit): TextView {
        val tv = text(label, 16f, if (primary) text else muted, 600)
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(18), 0, dp(18), 0)
        tv.background = ripple(
            if (primary) rounded(withAlpha(accent, 0x22), 11) else rounded(0x14FFFFFF, 11, stroke),
            11
        )
        tv.isClickable = true
        tv.setOnClickListener { action() }
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)
        )
        return tv
    }

    private fun toggle(on: Boolean, onChange: (Boolean) -> Unit): View {
        val box = LinearLayout(this).apply {
            background = ripple(
                rounded(if (on) accent else 0x1FFFFFFF, 99), 99
            )
            isClickable = true
            setOnClickListener { onChange(!on) }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(26))
        }
        val knob = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) 0xFF1A1206.toInt() else 0xFFB9BEC7.toInt())
            }
        }
        val lp = LinearLayout.LayoutParams(dp(20), dp(20))
        lp.marginStart = if (on) dp(23) else dp(3)
        lp.topMargin = dp(3)
        box.addView(knob, lp)
        return box
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(sizeSp)
            setTextColor(color)
            typeface = android.graphics.Typeface.create("sans-serif-medium", weight)
        }

    private fun rounded(fill: Int, radius: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(fill)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun ripple(content: GradientDrawable, radius: Int): RippleDrawable =
        RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), content, null)

    companion object {
        private fun toast(a: Activity, msg: String) = Toast.makeText(a, msg, Toast.LENGTH_SHORT).show()
    }
}
