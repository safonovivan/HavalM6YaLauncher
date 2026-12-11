package com.haval.yamlauncher

import android.app.Activity
import android.app.Dialog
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

class PermissionsDialog(
    private val host: Activity,
    private val p: Palette
) : Dialog(host) {

    private var homeState: TextView? = null
    private var accessState: TextView? = null
    private var notifyState: TextView? = null
    private var homeChip: TextView? = null
    private var accessChip: TextView? = null
    private var notifyChip: TextView? = null

    private val connectionListener: () -> Unit = { refresh() }
    private val notifyListener: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawable(ColorDrawable(0x00000000))
        build()
    }

    override fun onStart() {
        super.onStart()
        StockGuardService.addConnectionListener(connectionListener)
        MediaNotificationListener.addListener(notifyListener)
        refresh()
    }

    override fun onStop() {
        StockGuardService.removeConnectionListener(connectionListener)
        MediaNotificationListener.removeListener(notifyListener)
        super.onStop()
    }

    private fun build() {
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(14))
            background = rounded(p.card, 24, p.stroke)
        }

        card.addView(text("Права лаунчера", 24f, p.text, 700))

        val homeSub = text("", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        val homeButton = chip("Назначить") {
            LauncherPerms.openHomeSettings(host)
            refresh()
        }
        card.addView(row("Главный экран", homeSub, homeButton))

        val accessSub = text("", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        val accessButton = chip("Включить") { LauncherPerms.openAccessibility(host) }
        card.addView(row("Специальные возможности", accessSub, accessButton))

        val notifySub = text("", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        val notifyButton = chip("Открыть") { LauncherPerms.openNotifications(host) }
        card.addView(row("Доступ к уведомлениям", notifySub, notifyButton))

        val buttons = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        buttons.addView(text("Закрыть", 22f, p.muted, 500).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            isClickable = true
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        card.addView(buttons)

        setContentView(card)
        window?.setLayout(dp(780), ViewGroup.LayoutParams.WRAP_CONTENT)

        homeState = homeSub
        accessState = accessSub
        notifyState = notifySub
        homeChip = homeButton
        accessChip = accessButton
        notifyChip = notifyButton
        refresh()
    }

    private fun refresh() {
        val homeOk = LauncherPerms.isHome(host)
        homeState?.text = if (homeOk) "Лаунчер главный" else "Главным выбран другой лаунчер"
        homeState?.setTextColor(if (homeOk) p.accent else p.muted)
        paintChip(homeChip, if (homeOk) "Готово" else "Назначить", !homeOk)

        val access = LauncherPerms.accessibility(host)
        accessState?.text = LauncherPerms.accessibilityText(host)
        accessState?.setTextColor(if (access == LauncherPerms.ACCESS_ON) p.accent else p.muted)
        paintChip(accessChip, if (access == LauncherPerms.ACCESS_ON) "Готово" else "Включить",
            access != LauncherPerms.ACCESS_ON)

        val notify = LauncherPerms.notifications(host)
        notifyState?.text = LauncherPerms.notificationsText(host)
        notifyState?.setTextColor(if (notify == LauncherPerms.ACCESS_ON) p.accent else p.muted)
        paintChip(notifyChip, if (notify == LauncherPerms.ACCESS_ON) "Готово" else "Открыть",
            notify != LauncherPerms.ACCESS_ON)
    }

    private fun paintChip(view: TextView?, label: String, primary: Boolean) {
        view ?: return
        view.text = label
        view.setTextColor(if (primary) p.onAccent else p.muted)
        view.background = rounded(if (primary) p.accent else 0x00000000, 14, if (primary) null else p.stroke)
    }

    private fun row(title: String, sub: TextView, control: View): View {
        val cell = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labels = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(title, 22f, p.text, 600))
        labels.addView(sub)
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(control)
        (control.layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(24)
        cell.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)))
        cell.addView(View(host).apply { setBackgroundColor(p.stroke) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        return cell
    }

    private fun chip(label: String, action: () -> Unit): TextView =
        text(label, 22f, p.onAccent, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(22), 0, dp(22), 0)
            isClickable = true
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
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
