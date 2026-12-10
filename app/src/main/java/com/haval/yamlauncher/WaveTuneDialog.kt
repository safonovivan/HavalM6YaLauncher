package com.haval.yamlauncher

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class WaveTuneDialog(
    private val host: Activity,
    private val p: Palette,
    initial: WaveTuning,
    private val onApply: (WaveTuning) -> Unit
) : Dialog(host) {

    private var tuning = initial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawable(ColorDrawable(0x00000000))
        render()
    }

    private fun render() {
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(14))
            background = rounded(p.card, 24, p.stroke)
        }

        card.addView(text("Моя волна", 24f, p.text, 700))

        addGroup(card, "Характер", WaveDiversity.entries.map { it.label },
            WaveDiversity.entries.indexOf(tuning.diversity)) { index ->
            tuning = tuning.copy(diversity = WaveDiversity.entries[index])
            render()
        }

        addGroup(card, "Настроение", WaveMood.entries.map { it.label },
            WaveMood.entries.indexOf(tuning.mood)) { index ->
            tuning = tuning.copy(mood = WaveMood.entries[index])
            render()
        }

        addGroup(card, "Язык", WaveLanguage.entries.map { it.label },
            WaveLanguage.entries.indexOf(tuning.language)) { index ->
            tuning = tuning.copy(language = WaveLanguage.entries[index])
            render()
        }

        val buttons = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        buttons.addView(text("Отмена", 22f, p.muted, 500).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            isClickable = true
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))

        buttons.addView(text("Готово", 22f, p.onAccent, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(26), 0, dp(26), 0)
            background = rounded(p.accent, 14)
            isClickable = true
            setOnClickListener {
                onApply(tuning)
                dismiss()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginStart = dp(12)
        })

        val buttonsRow = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        buttonsRow.addView(buttons)
        card.addView(buttonsRow)

        setContentView(card)
        window?.setLayout(dp(780), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun addGroup(
        card: LinearLayout,
        title: String,
        options: List<String>,
        selected: Int,
        onPick: (Int) -> Unit
    ) {
        val label = text(title, 22f, p.muted, 600).apply {
            letterSpacing = 0.06f
            setPadding(0, dp(12), 0, dp(6))
        }
        card.addView(label)

        val seg = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x0A), 12, p.stroke)
        }

        options.forEachIndexed { index, option ->
            val on = index == selected
            val chip = text(option, 22f, if (on) p.onAccent else p.muted, if (on) 600 else 500).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                background = rounded(if (on) p.accent else 0x00000000, 9)
                isClickable = true
                setOnClickListener { onPick(index) }
            }
            seg.addView(chip, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                if (index > 0) marginStart = dp(3)
            })
        }

        card.addView(seg, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(host).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(host, weight)
            includeFontPadding = false
        }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun dp(value: Int): Int = (value * host.resources.displayMetrics.density).roundToInt()
}
