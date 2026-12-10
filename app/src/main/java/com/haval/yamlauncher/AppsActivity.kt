package com.haval.yamlauncher

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class AppsActivity : Activity() {

    private data class AppEntry(
        val label: String,
        val pkg: String,
        val icon: Drawable,
        val system: Boolean
    )

    private lateinit var p: Palette
    private var showAll = false
    private var apps: List<AppEntry> = emptyList()
    private val tasks = TaskScope()
    private lateinit var grid: LinearLayout
    private lateinit var countView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showAll = SettingsStore.appsShowAll(this)
        render()
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
    }

    private fun hideSystemUi() {
        UiMode.apply(this)
    }

    private fun render() {
        p = palette(ThemeStore.mode(this), ThemeStore.accent(this))
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        hideSystemUi()
        setContentView(buildRoot())
        renderGrid()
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
        return Rail.build(this, p, RailItem.APPS)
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

        header.addView(text("Приложения", 26f, p.text, 700))
        countView = text("Загрузка…", 17f, p.muted, 400).apply {
            setPadding(dp(14), dp(2), 0, 0)
        }
        header.addView(countView)

        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val toggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toggleRow.addView(text("Показать все", 17f, p.muted, 500).apply {
            setPadding(0, 0, dp(10), 0)
        })
        toggleRow.addView(toggle(showAll) { on ->
            showAll = on
            SettingsStore.setAppsShowAll(this, on)
            render()
        })
        header.addView(toggleRow)

        content.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        content.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(10) })

        return content
    }

    private fun renderHeaderToggle() {
        countView.text = if (apps.isEmpty()) {
            "Загрузка…"
        } else {
            val shown = apps.count { showAll || !it.system }
            val system = apps.count { it.system }
            "$shown ${plural(shown, "приложение", "приложения", "приложений")} · $system ${plural(system, "системное", "системных", "системных")}"
        }
    }

    private fun renderGrid() {
        if (!::grid.isInitialized) return
        grid.removeAllViews()

        val shown = apps.filter { showAll || !it.system }
        renderHeaderToggle()

        if (apps.isEmpty()) {
            grid.addView(text("Загрузка…", 17f, p.muted, 400).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)))
            return
        }
        if (shown.isEmpty()) {
            grid.addView(text("Приложений нет", 17f, p.muted, 400).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)))
            return
        }

        shown.chunked(COLUMNS).forEach { chunk ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { app ->
                row.addView(buildTile(app), LinearLayout.LayoutParams(0, dp(150), 1f).apply {
                    val m = dp(5)
                    setMargins(m, m, m, m)
                })
            }
            repeat(COLUMNS - chunk.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(150), 1f).apply {
                    val m = dp(5)
                    setMargins(m, m, m, m)
                })
            }
            grid.addView(row)
        }
    }

    private fun buildTile(app: AppEntry): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = ripple(rounded(p.card, 16, p.stroke), 16)
            isClickable = true
            setOnClickListener { launch(app.pkg, app.label) }
        }

        val iconView = ImageView(this).apply {
            setImageDrawable(app.icon)
        }
        tile.addView(iconView, LinearLayout.LayoutParams(dp(56), dp(56)))

        tile.addView(text(app.label, 12.5f, if (app.system) p.muted else p.text, 500).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        return tile
    }

    private fun loadApps() {
        tasks.launch {
            val list = try {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val infos = packageManager.queryIntentActivities(intent, 0)
                val seen = HashSet<String>()
                infos.mapNotNull { info ->
                    val pkg = info.activityInfo.packageName
                    if (pkg == packageName || !seen.add(pkg)) return@mapNotNull null
                    val system = (info.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    AppEntry(
                        label = info.loadLabel(packageManager).toString().ifBlank { pkg },
                        pkg = pkg,
                        icon = info.loadIcon(packageManager),
                        system = system
                    )
                }.sortedBy { it.label.lowercase(Locale("ru")) }
            } catch (t: Throwable) {
                emptyList<AppEntry>()
            }

            runOnUiThread {
                apps = list
                renderGrid()
            }
        }
    }

    private fun toggle(on: Boolean, onChange: (Boolean) -> Unit): View {
        val box = FrameLayout(this).apply {
            background = ripple(
                rounded(if (on) p.accent else withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x1F), 99),
                99
            )
            isClickable = true
            setOnClickListener { onChange(!on) }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(24))
        }
        val knob = View(this).apply {
            background = oval(if (on) p.onAccent else 0xFFB9BEC7.toInt())
        }
        val lp = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER_VERTICAL or (if (on) Gravity.END else Gravity.START))
        val m = dp(3)
        lp.setMargins(m, 0, m, 0)
        box.addView(knob, lp)
        return box
    }

    private fun plural(n: Int, one: String, few: String, many: String): String {
        val mod10 = n % 10
        val mod100 = n % 100
        return when {
            mod10 == 1 && mod100 != 11 -> one
            mod10 in 2..4 && mod100 !in 12..14 -> few
            else -> many
        }
    }

    private fun launch(pkg: String, label: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, "Не найдено: $label", Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось открыть: $label", Toast.LENGTH_SHORT).show()
        }
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(this@AppsActivity, weight)
            includeFontPadding = false
        }

    private fun icon(res: Int, sizeDp: Int, tint: Int): ImageView = ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
    }

    private fun space(h: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun oval(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun ripple(bg: Drawable, radiusDp: Int): Drawable =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(0xFFFFFFFF.toInt(), 0x1F)),
            bg,
            rounded(0xFFFFFFFF.toInt(), radiusDp)
        )

    private fun rippleMask(radiusDp: Int): Drawable =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(0xFFFFFFFF.toInt(), 0x1F)),
            null,
            rounded(0xFFFFFFFF.toInt(), radiusDp)
        )

    override fun onDestroy() {
        tasks.cancelAll()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val COLUMNS = 8
    }
}
