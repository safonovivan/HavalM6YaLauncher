package com.haval.canpanel

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class PanelSettingsActivity : Activity() {

    private val bg = 0xFF0B0D11.toInt()
    private val card = 0xFF161A20.toInt()
    private val text = 0xFFF3F5F8.toInt()
    private val muted = 0xFF8A93A1.toInt()
    private val accent = 0xFF8A93A1.toInt()

    private val sliderColumns = mutableListOf<LinearLayout>()
    private var listScroll: ScrollView? = null
    private var backSubView: TextView? = null
    private var backSwitchView: ToggleView? = null
    private var clockTitleView: TextView? = null
    private var clockNoteView: TextView? = null
    private var clockSwitchView: ToggleView? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private var resumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(bg))
        render()
    }

    override fun onResume() {
        super.onResume()
        if (resumedOnce) updateBackUi() else resumedOnce = true
    }

    private fun render() {
        sliderColumns.clear()
        val keepScroll = listScroll?.scrollY ?: 0
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("CAN панель", 30f, text, 700))
        header.addView(text("Поверх навигатора", 18f, muted, 400)
            .apply { setPadding(dp(14), dp(2), 0, 0) })
        root.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            background = rounded(card, 18, 0x1FFFFFFF)
        }
        scroll.addView(panel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(8) })

        val serviceEnabled = isServiceRunning()
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(8))
        }
        labels.addView(text("Панель", 26f, text, 700))
        panel.addView(labels, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val st = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val statusView = text(if (serviceEnabled) "Работает" else "Остановлена", 18f,
            if (serviceEnabled) accent else muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        st.addView(text("Служба", 24f, text, 600))
        st.addView(statusView)
        row.addView(st, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val btn = text(if (serviceEnabled) "Остановить" else "Запустить", 18f, text, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            background = ripple(rounded(withAlpha(accent, 0x22), 11), 11)
            setOnClickListener {
                val running = isServiceRunning()
                if (running) stopPanel() else startPanel()
                val nowRunning = !running
                text = if (nowRunning) "Остановить" else "Запустить"
                statusView.text = if (nowRunning) "Работает" else "Остановлена"
                statusView.setTextColor(if (nowRunning) accent else muted)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
        }
        row.addView(btn)
        panel.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(84)
        ))
        divider(panel)

        addAlphaRow(panel)
        addAutoHideRow(panel)
        alignSliderColumns()
        divider(panel)

        PanelPrefs.ITEMS.forEachIndexed { index, item ->
            addToggleRow(panel, item, index == PanelPrefs.ITEMS.lastIndex)
            if (item == PanelPrefs.ITEM_CLOCK) {
                addBackRow(panel)
                divider(panel)
            }
        }

        divider(panel)
        addLogRow(panel)

        setContentView(root)
        listScroll = scroll
        if (keepScroll > 0) {
            scroll.scrollTo(0, keepScroll)
            scroll.post { scroll.scrollTo(0, keepScroll) }
        }
    }

    private fun divider(panel: LinearLayout) {
        panel.addView(View(this).apply { setBackgroundColor(0x1FFFFFFF) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun addWidthRow(panel: LinearLayout) {
        val valueView = text(PanelPrefs.width(this).toString() + " px", 22f, accent, 700).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(this).apply {
            max = PanelPrefs.MAX_WIDTH - PanelPrefs.MIN_WIDTH
            progress = PanelPrefs.width(this@PanelSettingsActivity) - PanelPrefs.MIN_WIDTH
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(text)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val px = PanelPrefs.MIN_WIDTH + progress
                    valueView.text = "$px px"
                    PanelPrefs.setWidth(this@PanelSettingsActivity, px)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) { refresh() }
            })
        }
        panel.addView(sliderRow("Ширина", "От 600 до 1920 px", seek, valueView),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)))
    }

    private fun addAutoHideRow(panel: LinearLayout) {
        val valueView = text(PanelPrefs.autoHide(this).toString() + " с", 22f, accent, 700).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(this).apply {
            max = 5
            progress = PanelPrefs.autoHide(this@PanelSettingsActivity) - 5
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(text)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = 5 + progress
                    valueView.text = "$v с"
                    PanelPrefs.setAutoHide(this@PanelSettingsActivity, v)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) { refresh() }
            })
        }
        panel.addView(sliderRow("Автоскрытие миниплеера", "От 5 до 10 секунд", seek, valueView),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)))
    }
    private fun addAlphaRow(panel: LinearLayout) {
        val valueView = text(PanelPrefs.alpha(this).toString() + "%", 22f, accent, 700).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(this).apply {
            max = 80
            progress = PanelPrefs.alpha(this@PanelSettingsActivity) - 20
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(text)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = 20 + progress
                    valueView.text = "$v%"
                    PanelPrefs.setAlpha(this@PanelSettingsActivity, v)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) { refresh() }
            })
        }
        panel.addView(sliderRow("Прозрачность", "Видимость панели", seek, valueView),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)))
    }

    private fun sliderRow(label: String, sub: String, seek: SeekBar, valueView: TextView): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(label, 24f, text, 600).apply { setSingleLine(true) })
        labels.addView(text(sub, 18f, muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        sliderColumns.add(labels)
        row.addView(labels, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(seek, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(10) })
        row.addView(valueView, LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10)
        })
        return row
    }

    private fun alignSliderColumns() {
        if (sliderColumns.isEmpty()) return
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        var width = 0
        for (c in sliderColumns) {
            c.measure(spec, spec)
            if (c.measuredWidth > width) width = c.measuredWidth
        }
        if (width <= 0) return
        for (c in sliderColumns) {
            c.layoutParams = LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun addBackRow(panel: LinearLayout) {
        val clockOn = PanelPrefs.itemOn(this, PanelPrefs.ITEM_CLOCK)
        val backOn = PanelPrefs.backOnClock(this) && clockOn
        val access = accessibilityEnabled()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text("Назад на часах", 24f, text, 600))
        val sub = when {
            !clockOn -> "Сначала включите часы"
            !backOn -> "Тап по часам — кнопка «Назад»"
            access -> "Служба доступности включена"
            else -> "Включите службу доступности"
        }
        val subView = text(sub, 18f, if (clockOn && backOn && !access) 0xFFFFB300.toInt() else muted, 400)
            .apply { setPadding(0, dp(4), 0, 0) }
        backSubView = subView
        labels.addView(subView)
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val switch = toggleSwitch(backOn) { isOn ->
            if (!PanelPrefs.itemOn(this, PanelPrefs.ITEM_CLOCK)) return@toggleSwitch
            PanelPrefs.setBackOnClock(this, isOn)
            refresh()
            updateBackUi()
            if (isOn && !accessibilityEnabled()) {
                toast(this@PanelSettingsActivity, "Включите службу «CAN панель» в специальных возможностях")
                openAccessibilitySettings()
            }
        }
        switch.setState(backOn, clockOn)
        backSwitchView = switch
        row.addView(switch)
        row.isClickable = true
        row.background = ripple(rounded(0x00000000, 18), 18)
        row.setOnClickListener {
            if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_CLOCK)) switch.performClick()
        }
        panel.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(68)
        ))
    }

    private fun updateBackUi() {
        val clockOn = PanelPrefs.itemOn(this, PanelPrefs.ITEM_CLOCK)
        val backOn = PanelPrefs.backOnClock(this) && clockOn
        val access = accessibilityEnabled()
        val sub = when {
            !clockOn -> "Сначала включите часы"
            !backOn -> "Тап по часам — кнопка «Назад»"
            access -> "Служба доступности включена"
            else -> "Включите службу доступности"
        }
        backSubView?.text = sub
        backSubView?.setTextColor(if (clockOn && backOn && !access) 0xFFFFB300.toInt() else muted)
        backSwitchView?.setState(backOn, clockOn)
        clockTitleView?.setTextColor(if (clockOn) text else muted)
        clockSwitchView?.setState(clockOn, !backOn)
        clockNoteView?.text = "нужны для «Назад»"
        clockNoteView?.visibility = if (backOn) View.VISIBLE else View.GONE
    }

    private fun rowLocked(item: String): Boolean = when (item) {
        PanelPrefs.ITEM_CLOCK -> PanelPrefs.backOnClock(this)
        PanelPrefs.ITEM_ATP -> PanelPrefs.manual(this)
        else -> false
    }

    private fun accessibilityEnabled(): Boolean = try {
        val raw = android.provider.Settings.Secure.getString(
            contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        val name = PanelAccessService::class.java.simpleName
        raw.split(':').any { it.startsWith(packageName) && it.endsWith(name) }
    } catch (t: Throwable) {
        false
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (t: Throwable) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            } catch (e: Throwable) {
            }
        }
    }

    private fun addLogRow(panel: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text("Логирование", 24f, text, 600))
        labels.addView(text("panel.log", 18f, muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clear = text("Очистить", 18f, text, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            background = ripple(rounded(withAlpha(accent, 0x22), 11), 11)
            setOnClickListener { PanelLog.clear(this@PanelSettingsActivity) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                marginEnd = dp(14)
            }
        }
        row.addView(clear)
        val logSwitch = toggleSwitch(PanelPrefs.logging(this)) { on ->
            PanelLog.setEnabled(this, on)
        }
        row.addView(logSwitch)
        row.isClickable = true
        row.background = ripple(rounded(0x00000000, 18), 18)
        row.setOnClickListener { logSwitch.performClick() }
        panel.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)))
    }

    private fun addToggleRow(panel: LinearLayout, item: String, last: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        val backLocked = item == PanelPrefs.ITEM_CLOCK && PanelPrefs.backOnClock(this)
        val locked = rowLocked(item)
        val on = if (backLocked) true else PanelPrefs.itemOn(this, item) && !locked
        val tv = text(PanelPrefs.itemLabel(item), 24f, if (on) text else muted, 600)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val note = text(if (backLocked) "нужны для «Назад»" else "н/д для МКПП", 18f, muted, 500)
        note.setPadding(0, 0, dp(14), 0)
        note.visibility = if (locked) View.VISIBLE else View.GONE
        row.addView(note)
        val switch = ToggleView(on) { isOn ->
            PanelPrefs.setItem(this, item, isOn)
            tv.setTextColor(if (isOn) text else muted)
            refresh()
            if (item == PanelPrefs.ITEM_CLOCK) updateBackUi()
        }
        switch.setState(on, !locked)
        if (item == PanelPrefs.ITEM_CLOCK) {
            clockTitleView = tv
            clockNoteView = note
            clockSwitchView = switch
        }
        row.addView(switch)
        row.isClickable = true
        row.background = ripple(rounded(0x00000000, 18), 18)
        row.setOnClickListener {
            if (!rowLocked(item)) switch.performClick()
        }
        panel.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(68)
        ))
        if (!last) divider(panel)
    }

    private inner class ToggleView(initial: Boolean, private val onChange: (Boolean) -> Unit) :
        LinearLayout(this@PanelSettingsActivity) {
        private var on = initial
        private val knob = View(this@PanelSettingsActivity)

        init {
            orientation = HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(26))
            knob.background = ovalDrawable(knobColor(on))
            addView(knob)
            place()
            background = ripple(rounded(if (on) accent else 0x1FFFFFFF, 99), 99)
            isClickable = true
            setOnClickListener {
                if (!isEnabled) return@setOnClickListener
                setVisual(!on)
                onChange(on)
            }
        }

        private fun place() {
            knob.layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginStart = if (on) dp(23) else dp(3)
                topMargin = dp(3)
            }
        }

        private fun setVisual(value: Boolean) {
            on = value
            background = ripple(rounded(if (on) accent else 0x1FFFFFFF, 99), 99)
            knob.background = ovalDrawable(knobColor(on))
            place()
        }

        fun setState(value: Boolean, enabled: Boolean) {
            setVisual(value)
            isClickable = enabled
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.35f
        }
    }

    private fun toggleSwitch(initial: Boolean, onChange: (Boolean) -> Unit): ToggleView =
        ToggleView(initial, onChange)

    private fun knobColor(on: Boolean): Int = if (on) 0xFF0B0D11.toInt() else 0xFFB9BEC7.toInt()

    private fun ovalDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun refresh() {
        sendBroadcast(Intent(CanPanelService.ACTION_REFRESH).setPackage(packageName))
    }

    private fun startPanel() {
        val intent = Intent(this, CanPanelService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopPanel() {
        stopService(Intent(this, CanPanelService::class.java))
    }

    private fun isServiceRunning(): Boolean = try {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        @Suppress("DEPRECATION")
        am.getRunningServices(Int.MAX_VALUE).any { it.service.className == CanPanelService::class.java.name }
    } catch (t: Throwable) {
        false
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(sizeSp)
            setTextColor(color)
            typeface = Fonts.of(this@PanelSettingsActivity, weight)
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

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    companion object {
        private fun toast(a: Activity, msg: String) = Toast.makeText(a, msg, Toast.LENGTH_SHORT).show()
    }
}
