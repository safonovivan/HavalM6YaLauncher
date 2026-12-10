package com.haval.yamlauncher

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextClock

class NightActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = palette(ThemeStore.mode(this), ThemeStore.accent(this))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            isClickable = true
            setOnClickListener { finish() }
        }

        val clock = TextClock(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 50f)
            setTextColor(if (p.dark) p.muted else p.text)
            typeface = Fonts.of(this@NightActivity, 700, 14)
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setFormat24Hour("HH:mm")
            setFormat12Hour("HH:mm")
        }
        val date = TextClock(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(p.muted)
            typeface = Fonts.of(this@NightActivity, 500)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setFormat24Hour("EEEE, d MMMM")
            setFormat12Hour("EEEE, d MMMM")
        }

        root.addView(clock, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(date, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        setContentView(root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        UiMode.apply(this)
    }
}
