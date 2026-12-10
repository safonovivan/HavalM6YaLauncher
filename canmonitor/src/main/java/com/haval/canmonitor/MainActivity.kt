package com.haval.canmonitor

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    private lateinit var statusView: TextView
    private lateinit var powerView: TextView
    private lateinit var gearView: TextView
    private lateinit var sequenceView: TextView
    private lateinit var logView: TextView
    private lateinit var logToggle: TextView

    private val rows = LinkedHashMap<String, Row>()
    private val last = HashMap<String, Int>()
    private val transitions = ArrayList<String>()
    private val logLines = StringBuilder()

    private var reader: BcmReader? = null

    private class Row(val value: TextView, val source: TextView, val time: TextView)

    private val labels = linkedMapOf(
        "BCM_SystemPower_R" to "Питание",
        "BCM_VCU_GearSts_R" to "Передача",
        "VCU_VehSpd" to "Скорость",
        "BCM_Coolant_R" to "ДВС",
        "BCM_Ext_Temp_R" to "Улица",
        "BCM_TRANS_OIL_TEMP_R" to "АКПП",
        "BCM_DriverDoorSts" to "Дверь водителя",
        "BCM_PassengerDoorSts" to "Дверь пассажира",
        "BCM_LRDoorSts" to "Дверь з/л",
        "BCM_RRDoorSts" to "Дверь з/п",
        "BCM_RearLidSts" to "Багажник",
        "MCU_VOLT" to "Напряжение АКБ"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        McLog.init(this)
        McLog.d("activity create")
        setContentView(buildRoot())
        McuVoltage.onPush = Runnable { main.post { updateVoltage() } }
        McuVoltage.start()
        updateVoltage()
        reader = BcmReader(this, ::onLink, ::onSignal)
        reader?.start()
    }

    override fun onDestroy() {
        reader?.stop()
        reader = null
        McuVoltage.onPush = null
        McLog.d("activity destroy")
        super.onDestroy()
    }

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(24), dp(14), dp(24), dp(12))
        }

        root.addView(text("CAN Monitor M6", 26f, TEXT, 600))
        statusView = text("BCM: подключение…", 15f, MUTED, 400)
        root.addView(statusView)

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        logToggle = text("", 15f, ACCENT, 500).apply {
            isClickable = true
            setPadding(0, dp(4), dp(26), dp(4))
            setOnClickListener { toggleLogging() }
        }
        val clearChip = text("Очистить", 15f, ACCENT, 500).apply {
            isClickable = true
            setPadding(0, dp(4), dp(26), dp(4))
            setOnClickListener { clearLog() }
        }
        tools.addView(logToggle)
        tools.addView(clearChip)
        root.addView(tools)
        updateLogLabel()

        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(4))
        }
        tiles.addView(tile("Питание") { powerView = it }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        tiles.addView(tile("Передача") { gearView = it }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginStart = dp(12) })
        root.addView(tiles)

        sequenceView = text("", 15f, MUTED, 400).apply {
            setPadding(0, dp(6), 0, dp(8))
        }
        root.addView(sequenceView)

        val header = headerRow().apply {
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(header)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isFocusable = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        labels.forEach { (key, label) -> content.addView(signalRow(key, label)) }
        content.addView(text("Журнал", 18f, TEXT, 600).apply {
            setPadding(0, dp(14), 0, dp(6))
        })
        logView = text("", 14f, MUTED, 400)
        content.addView(logView)
        scroll.addView(content, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        return root
    }

    private fun tile(title: String, out: (TextView) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(12))
            background = rounded(CARD, 18)
        }
        box.addView(text(title, 14f, MUTED, 500))
        val value = text("—", 40f, TEXT, 700)
        box.addView(value)
        out(value)
        return box
    }

    private fun headerRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(cell("Сигнал", 0.36f, MUTED, 500))
        row.addView(cell("Значение", 0.18f, MUTED, 500))
        row.addView(cell("Источник", 0.14f, MUTED, 500))
        row.addView(cell("Время", 0.32f, MUTED, 500))
        return row
    }

    private fun signalRow(key: String, label: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(5), 0, dp(5))
        }
        row.addView(cell(label, 0.36f, TEXT, 500))
        val value = cell("—", 0.18f, TEXT, 600)
        val source = cell("", 0.14f, MUTED, 400)
        val time = cell("", 0.32f, MUTED, 400)
        row.addView(value)
        row.addView(source)
        row.addView(time)
        rows[key] = Row(value, source, time)
        return row
    }

    private fun cell(value: String, weight: Float, color: Int, typeface: Int): TextView =
        text(value, 15f, color, typeface).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }

    private fun onLink(message: String) {
        statusView.text = message
        McLog.d("link: " + message)
    }

    private fun onSignal(key: String, value: Int, source: String) {
        val now = clock.format(Date())
        val known = rows.containsKey(key)
        val changed = last[key] != value
        last[key] = value

        if (!known) {
            appendLog(now + "  " + key + "=" + value + " [" + source + "]")
            McLog.d(key + "=" + value + " [" + source + "]")
            return
        }

        rows[key]?.let { row ->
            row.value.text = display(key, value)
            row.source.text = source
            row.time.text = now
        }

        when (key) {
            "BCM_SystemPower_R" -> {
                powerView.text = powerName(value)
                if (changed) addTransition(now + " " + powerName(value) + " (" + value + ")")
            }
            "BCM_VCU_GearSts_R" -> {
                gearView.text = gearName(value) + " (" + value + ")"
            }
        }

        if (changed) {
            appendLog(now + "  " + key + "=" + value + " [" + source + "]")
            McLog.d(key + "=" + value + " [" + source + "]")
        }
        updateVoltage()
    }

    private fun addTransition(line: String) {
        transitions.add(line)
        sequenceView.text = transitions.joinToString("  →  ")
    }

    private fun updateVoltage() {
        val row = rows["MCU_VOLT"] ?: return
        val volts = McuVoltage.volts()
        row.value.text = if (volts.isNaN()) "—" else String.format(Locale.US, "%.1f В", volts)
        row.source.text = "mcu"
        row.time.text = clock.format(Date())
    }

    private fun appendLog(line: String) {
        if (!McLog.isEnabled()) return
        logLines.append(line).append('\n')
        logView.text = logLines
    }

    private fun updateLogLabel() {
        logToggle.text = "Логирование: " + if (McLog.isEnabled()) "вкл" else "выкл"
    }

    private fun toggleLogging() {
        McLog.setEnabled(this, !McLog.isEnabled())
        updateLogLabel()
    }

    private fun clearLog() {
        logLines.setLength(0)
        logView.text = ""
        McLog.clear()
    }

    private fun display(key: String, value: Int): String = when (key) {
        "BCM_SystemPower_R" -> powerName(value) + " (" + value + ")"
        "BCM_VCU_GearSts_R" -> gearName(value) + " (" + value + ")"
        "VCU_VehSpd" -> value.toString() + " км/ч"
        "BCM_Coolant_R", "BCM_TRANS_OIL_TEMP_R", "BCM_Ext_Temp_R" -> value.toString() + " °C"
        "BCM_DriverDoorSts", "BCM_PassengerDoorSts", "BCM_LRDoorSts", "BCM_RRDoorSts", "BCM_RearLidSts" ->
            if (value != 0) "открыто" else "закрыто"
        else -> value.toString()
    }

    private fun powerName(value: Int): String = when (value) {
        0 -> "OFF"
        1 -> "ACC"
        2 -> "IGN"
        3 -> "RUN"
        else -> "?"
    }

    private fun gearName(value: Int): String = when (value) {
        0 -> "P"
        5 -> "D"
        6 -> "N"
        7 -> "R"
        8 -> "M"
        else -> "?"
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            setTypeface(android.graphics.Typeface.create(
                "sans-serif",
                if (weight >= 600) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            ))
            includeFontPadding = false
            isFocusable = false
            isFocusableInTouchMode = false
        }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private val BG = 0xFF0E1216.toInt()
        private val CARD = 0xFF151C24.toInt()
        private val TEXT = 0xFFE6EAF0.toInt()
        private val MUTED = 0xFF8A94A6.toInt()
        private val ACCENT = 0xFF4DA3FF.toInt()
    }
}
