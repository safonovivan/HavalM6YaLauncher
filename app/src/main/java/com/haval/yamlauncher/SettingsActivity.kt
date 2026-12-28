package com.haval.yamlauncher

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class SettingsActivity : Activity() {

    private lateinit var p: Palette
    private var section = 0
    private var lastSection = -1
    private var keepScroll = 0
    private val LIST_ID = 0x0A550001
    private val uiHandler = Handler(Looper.getMainLooper())
    private var downloadsTicker: Runnable? = null
    private var updatesTicker: Runnable? = null
    private val tasks = TaskScope()
    private var accessStateSeen = -1
    private var homeStateSeen = false
    private var lmodStateSeen = false
    private val accessListener: () -> Unit = {
        runOnUiThread {
            val state = LauncherPerms.accessibility(this)
            if (state != accessStateSeen) {
                accessStateSeen = state
                render()
            }
        }
    }
    private var notifyStateSeen = -1
    private val notifyListener: () -> Unit = {
        runOnUiThread {
            val state = LauncherPerms.notifications(this)
            if (state != notifyStateSeen) {
                notifyStateSeen = state
                render()
            }
        }
    }

    private data class Section(val title: String, val subtitle: String, val icon: Int)

    private val sections = listOf(
        Section("Экран", "Экран и оформление", R.drawable.ic_monitor),
        Section("Быстрый доступ", "Плитки на главном", R.drawable.ic_apps),
        Section("Автомобиль", "Данные автомобиля", R.drawable.ic_car),
        Section("Музыка", "Аккаунт и воспроизведение", R.drawable.ic_headphones),
        Section("Система", "Интерфейс и программа", R.drawable.ic_sun),
        Section("Эксперименты", "Проверка возможностей", R.drawable.ic_speed),
        Section("Обновления", "Обновление лаунчера", R.drawable.ic_tile_store)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lmodStateSeen = SettingsStore.refreshLmodSupport(this)
        render()
    }

    private fun hideSystemUi() {
        UiMode.apply(this)
    }

    private fun render() {
        downloadsTicker?.let { uiHandler.removeCallbacks(it) }
        downloadsTicker = null
        updatesTicker?.let { uiHandler.removeCallbacks(it) }
        updatesTicker = null
        keepScroll = if (section == lastSection) {
            findViewById<ScrollView>(LIST_ID)?.scrollY ?: 0
        } else {
            0
        }
        p = palette(ThemeStore.mode(this), ThemeStore.accent(this))
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        hideSystemUi()
        homeStateSeen = LauncherPerms.isHome(this)
        setContentView(buildRoot())
        lastSection = section
        val list = findViewById<ScrollView>(LIST_ID)
        if (list != null && keepScroll > 0) {
            list.viewTreeObserver.addOnGlobalLayoutListener(
                object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        list.viewTreeObserver.removeOnGlobalLayoutListener(this)
                        list.scrollTo(0, keepScroll)
                    }
                })
        }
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
        return Rail.build(this, p, RailItem.SETTINGS)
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
        header.addView(text("Настройки", 26f, p.text, 700))
        header.addView(text(sections[section].subtitle, 17f, p.muted, 400)
            .apply { setPadding(dp(14), dp(2), 0, 0) })
        content.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        body.addView(buildSectionsCard(), LinearLayout.LayoutParams(dp(330), ViewGroup.LayoutParams.MATCH_PARENT))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            background = rounded(p.card, 18, p.stroke)
        }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            id = LIST_ID
            isVerticalScrollBarEnabled = false
            addView(inner, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        panel.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        fillPanel(inner)
        body.addView(panel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(16)
        })

        content.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(14)
        })
        return content
    }

    private fun buildSectionsCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(p.card, 18, p.stroke)
        }

        sections.forEachIndexed { index, item ->
            val active = index == section
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(16), 0)
                background = ripple(rounded(if (active) p.accentDim else 0x00000000, 13), 13)
                isClickable = true
                setOnClickListener {
                    if (section != index) {
                        section = index
                        render()
                    }
                }
            }
            val tint = if (active) p.accent else p.muted
            row.addView(icon(item.icon, 24, tint), LinearLayout.LayoutParams(dp(24), dp(24)))
            row.addView(text(item.title, 22f, if (active) p.accent else p.text, 600)
                .apply { setPadding(dp(14), 0, 0, 0) })
            card.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(66)
            ).apply { if (index > 0) topMargin = dp(2) })
        }

        card.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        return card
    }

    private fun fillPanel(panel: LinearLayout) {
        when (section) {
            0 -> {
                val themeIndex = ThemeStore.mode(this).ordinal
                addRow(panel, "Тема", "Оформление всех экранов",
                    segmented(listOf("Тёмная", "Светлая"), themeIndex) { index ->
                        ThemeStore.setMode(this, ThemeMode.entries[index])
                        render()
                    })

                addRow(panel, "Акцент", "Цвет активных элементов",
                    swatches(ThemeStore.accent(this)) { accent ->
                        ThemeStore.setAccent(this, accent)
                        render()
                    })

                addRow(panel, "Ширина сайдбара", "Штатная — 0, далее +8 dp",
                    dropdown(listOf("Штатная", "+8 dp", "+16 dp", "+24 dp"), SettingsStore.railWidth(this) / 8) { pick ->
                        SettingsStore.setRailWidth(this, pick * 8)
                        render()
                    })

                addRow(panel, "Кнопки сайдбара", "Штатные или увеличенные",
                    segmented(listOf("Штатные", "Увеличенные"), if (SettingsStore.railButton(this) > 0) 1 else 0) { index ->
                        SettingsStore.setRailButton(this, if (index == 1) 8 else 0)
                        render()
                    })

                addRow(panel, "Иконки сайдбара", "Масштаб рисунка в кнопке",
                    dropdown(listOf("100%", "110%", "120%", "130%"), (SettingsStore.railIcon(this) - 100) / 10) { pick ->
                        SettingsStore.setRailIcon(this, 100 + pick * 10)
                        render()
                    })

                val navApps = navigationApps()
                if (navApps.isEmpty()) {
                    addRow(panel, "Навигатор в сайдбаре", "Нет доступных приложений",
                        text("—", 22f, p.muted, 600), last = true)
                } else {
                    addRow(panel, "Навигатор в сайдбаре", "Какое приложение открывать",
                        dropdown(navApps.map { it.second },
                            navApps.indexOfFirst { it.first == SettingsStore.railNavPackage(this) }) { pick ->
                            SettingsStore.setRailNavPackage(this, navApps[pick].first)
                            render()
                        }, last = true)
                }
            }

            1 -> {
                val installed = launchableApps()
                for (index in 0 until 4) {
                    addTileRow(panel, index, installed, last = index == 3)
                }
            }

            2 -> {
                addRow(panel, "Коробка передач", "Робот или механика",
                    segmented(listOf("Робот", "Механика"), if (SettingsStore.manualTransmission(this)) 1 else 0) { index ->
                        SettingsStore.setManualTransmission(this, index == 1)
                        render()
                    })

                addCanRow(panel, "Скорость", "speed")
                addCanRow(panel, "Температура двигателя", "coolant")
                addCanRow(panel, "Температура АКПП", "atp", SettingsStore.manualTransmission(this))
                addCanRow(panel, "Температура за бортом", "outside")
                addCanRow(panel, "Напряжение АКБ", "volt")

                addRow(panel, "Автомобиль", "Данные с шины CAN",
                    text("Haval M6", 22f, p.text, 600), last = true)
            }

            3 -> {
                val authorized = YandexAuth.isAuthorized(this)
                val status = if (authorized)
                    "Вы вошли" + (YandexAuth.login(this)?.let { ": $it" } ?: "")
                else "Вход не выполнен"

                addRow(panel, "Яндекс Музыка", status,
                    chip(if (authorized) "Выйти" else "Войти", !authorized) {
                        if (authorized) {
                            YandexAuth.logout(this)
                            render()
                        } else {
                            startActivityForResult(Intent(this, AuthActivity::class.java), REQ_AUTH)
                        }
                    })

                val quality = SettingsStore.audioQuality(this)
                addRow(panel, "Качество звучания", quality.hint,
                    dropdown(AudioQuality.entries.map { it.label }, AudioQuality.entries.indexOf(quality)) { pick ->
                        SettingsStore.setAudioQuality(this, AudioQuality.entries[pick])
                        PlayerHub.controller?.music?.onQualityChanged()
                        render()
                    })

                addDownloadsRow(panel)

                addRow(panel, "Автозапуск", "Продолжать воспроизведение при старте",
                    toggle(SettingsStore.autoResume(this)) { on ->
                        SettingsStore.setAutoResume(this, on)
                        render()
                    }, last = true)
            }

            5 -> {
                val mode = HvacClient.loopMode()
                val state = when (mode) {
                    HvacClient.LOOP_INTER -> "Салон"
                    HvacClient.LOOP_OUTER -> "Улица"
                    else -> "Недоступно"
                }
                addRow(panel, "Рециркуляция", state,
                    chip("Переключить", mode != null) {
                        val next = if (mode == HvacClient.LOOP_INTER) HvacClient.LOOP_OUTER else HvacClient.LOOP_INTER
                        if (!HvacClient.setLoopMode(next)) {
                            Toast.makeText(this, "HVAC не ответил", Toast.LENGTH_SHORT).show()
                        }
                        render()
                    }, last = false)
                addRow(panel, "Вентилятор +", "Увеличить скорость",
                    chip("+", true) {
                        if (!HvacClient.fanUp()) {
                            Toast.makeText(this, "HVAC не ответил", Toast.LENGTH_SHORT).show()
                        }
                        render()
                    }, last = false)
                addRow(panel, "Вентилятор −", "Уменьшить скорость",
                    chip("−", true) {
                        if (!HvacClient.fanDown()) {
                            Toast.makeText(this, "HVAC не ответил", Toast.LENGTH_SHORT).show()
                        }
                        render()
                    }, last = true)
            }

            6 -> {
                addUpdatesRow(panel)
            }

            else -> {
                addRow(panel, "Главный экран",
                    if (homeStateSeen) "Выбран по умолчанию" else "Не выбран",
                    chip(if (homeStateSeen) "Готово" else "Назначить", !homeStateSeen) { setAsHome() })

                val accessOn = LauncherPerms.accessibility(this) == LauncherPerms.ACCESS_ON
                addRow(panel, "Специальные возможности", LauncherPerms.accessibilityText(this),
                    chip(if (accessOn) "Готово" else "Включить", !accessOn) {
                        LauncherPerms.openAccessibility(this)
                    })

                val notifyOn = LauncherPerms.notifications(this) == LauncherPerms.ACCESS_ON
                addRow(panel, "Доступ к уведомлениям", LauncherPerms.notificationsText(this),
                    chip(if (notifyOn) "Готово" else "Открыть", !notifyOn) {
                        LauncherPerms.openNotifications(this)
                    })

                addRow(panel, "Во весь экран", "Приложение занимает весь экран",
                    toggle(SettingsStore.fullscreen(this)) { on ->
                        SettingsStore.setFullscreen(this, on)
                        render()
                    })

                addRow(panel, "Скрывать панели", "Во всей системе",
                    toggle(SettingsStore.hideBars(this)) { on ->
                        SettingsStore.setHideBars(this, on)
                        applySystemBars(on)
                        render()
                    })

                addRow(panel, "Штатный плеер", "Убирать при запуске или всегда",
                    segmented(listOf("При запуске", "Всегда"),
                        if (SettingsStore.stockPlayerMode(this) == SettingsStore.STOCK_ALWAYS) 1 else 0) { index ->
                        SettingsStore.setStockPlayerMode(
                            this,
                            if (index == 1) SettingsStore.STOCK_ALWAYS else SettingsStore.STOCK_AFTER_BOOT
                        )
                        render()
                    })

                addRow(panel, "Штатное радио", "Убирать при запуске или всегда",
                    segmented(listOf("При запуске", "Всегда"),
                        if (SettingsStore.stockRadioMode(this) == SettingsStore.STOCK_ALWAYS) 1 else 0) { index ->
                        SettingsStore.setStockRadioMode(
                            this,
                            if (index == 1) SettingsStore.STOCK_ALWAYS else SettingsStore.STOCK_AFTER_BOOT
                        )
                        render()
                    })

                addRow(panel, "Голосовой помощник", "Кнопка микрофона на главном экране",
                    toggle(SettingsStore.voiceAssistant(this)) { on ->
                        SettingsStore.setVoiceAssistant(this, on)
                        render()
                    })

                val lmodOk = SettingsStore.lmodSupported()
                val lmodReason = "Недоступно: нужен патч LocalAdapterService"
                addRow(panel, "Выключать звук при движении задним ходом",
                    if (lmodOk) "Как в штатной системе; выкл — держать звук" else lmodReason,
                    toggle(SettingsStore.rvcStock(this), lmodOk) { on ->
                        SettingsStore.setRvcStock(this, on)
                        if (!SettingsStore.applyLmod(this)) {
                            Toast.makeText(this, "Не удалось сохранить настройку", Toast.LENGTH_SHORT).show()
                        }
                        render()
                    })

                addRow(panel, "Панель управления климат-контролем",
                    if (lmodOk) "На Главном экране и экране с эфирным радио" else lmodReason,
                    toggle(SettingsStore.climateEnabled(this), lmodOk) { on ->
                        SettingsStore.setClimateEnabled(this, on)
                        render()
                    })

                val logBox = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                logBox.addView(chip("Очистить", false) { RadioLog.clear(); CanLog.clear() })
                logBox.addView(View(this), LinearLayout.LayoutParams(dp(14), 1))
                logBox.addView(toggle(SettingsStore.logging(this)) { on ->
                    RadioLog.setEnabled(this, on)
                    CanLog.setEnabled(this, on)
                    render()
                })
                addRow(panel, "Логирование", "radio.log и can.log для диагностики", logBox)

                addRow(panel, "Лаунчер", "Перезапустить интерфейс",
                    chip("Перезапустить", false) {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        ))
                        finish()
                    }, last = true)
            }
        }
    }

    private fun addCanRow(panel: LinearLayout, label: String, key: String, disabled: Boolean = false) {
        if (disabled) {
            addRow(panel, label, "н/д для МКПП", text("—", 22f, p.muted, 600))
            return
        }
        addRow(panel, label, "Показывать в инфобаре",
            toggle(SettingsStore.canChipVisible(this, key)) { on ->
                SettingsStore.setCanChipVisible(this, key, on)
                render()
            })
    }

    private fun addDownloadsRow(panel: LinearLayout) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text("Скачивание «Мне нравится»", 22f, p.text, 600))
        val status = text("Не начато", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        labels.addView(status)
        header.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val action = text("Скачать", 22f, p.onAccent, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            background = rounded(p.accent, 11)
            isClickable = true
        }
        action.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
        header.addView(action)

        val remove = text("Удалить", 22f, p.text, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            background = rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x0A), 11, p.stroke)
            isClickable = true
            setOnClickListener {
                tasks.launch {
                    Downloads.removeAll(this@SettingsActivity)
                    uiHandler.post { render() }
                }
            }
        }
        header.addView(remove, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginStart = dp(10)
        })

        cell.addView(header)

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fill = View(this).apply { background = rounded(p.accent, 3) }
        val rest = View(this).apply { background = rounded(p.track, 3) }
        bar.addView(fill, LinearLayout.LayoutParams(0, dp(5), 0.001f))
        bar.addView(rest, LinearLayout.LayoutParams(0, dp(5), 0.999f))
        cell.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)).apply {
            topMargin = dp(10)
        })

        action.setOnClickListener {
            val state = Downloads.snapshot(this)
            if (state.running && !state.paused) {
                Downloads.pause()
            } else {
                Downloads.start(this)
            }
        }

        panel.addView(cell, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        downloadsTicker?.let { uiHandler.removeCallbacks(it) }
        val ticker = object : Runnable {
            override fun run() {
                val state = Downloads.snapshot(this@SettingsActivity)
                val done = state.done
                val total = state.total

                status.text = when {
                    state.running && state.paused -> "Пауза · $done из $total"
                    state.running -> "Скачивается $done из $total"
                    total > 0 -> "Скачано $done из $total"
                    done > 0 -> "Скачано: $done"
                    else -> "Не начато"
                }

                action.text = when {
                    state.running && !state.paused -> "Пауза"
                    state.running -> "Продолжить"
                    done > 0 && total > 0 && done >= total -> "Готово"
                    done > 0 -> "Продолжить"
                    else -> "Скачать"
                }
                action.alpha = if (action.text == "Готово") 0.5f else 1f
                action.isEnabled = action.text != "Готово"

                val fraction = if (total > 0) done.toFloat() / total else 0f
                val safe = fraction.coerceIn(0.001f, 0.999f)
                (fill.layoutParams as? LinearLayout.LayoutParams)?.let {
                    it.weight = safe
                    fill.layoutParams = it
                }
                (rest.layoutParams as? LinearLayout.LayoutParams)?.let {
                    it.weight = 1f - safe
                    rest.layoutParams = it
                }

                uiHandler.postDelayed(this, 700L)
            }
        }
        downloadsTicker = ticker
        uiHandler.post(ticker)
    }

    private fun addUpdatesRow(panel: LinearLayout) {
        val refreshRows = ArrayList<() -> Unit>()

        val checkCell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }
        val checkHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val checkLabels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        checkLabels.addView(text("Обновления", 22f, p.text, 600))
        val checkStatus = text("", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
        checkLabels.addView(checkStatus)
        checkHeader.addView(checkLabels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val checkAction = chip("Проверить", true) { onCheckAction() }
        checkHeader.addView(checkAction)
        checkCell.addView(checkHeader)
        panel.addView(checkCell, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        refreshRows.add {
            val snap = Updates.checkSnapshot()
            checkStatus.text = snap.status
            checkAction.isEnabled = snap.enabled
            checkAction.alpha = if (snap.enabled) 1f else 0.5f
        }

        for (component in Updates.Component.values()) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(12), dp(24), dp(12))
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val title = text("", 22f, p.text, 600)
            val status = text("", 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) }
            labels.addView(title)
            labels.addView(status)
            row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val install = chip("Установить", true) { onInstallAction(component) }
            row.addView(install)
            cell.addView(row)

            val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val fill = View(this).apply { background = rounded(p.accent, 3) }
            val rest = View(this).apply { background = rounded(p.track, 3) }
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(5), 0.001f))
            bar.addView(rest, LinearLayout.LayoutParams(0, dp(5), 0.999f))
            cell.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)).apply {
                topMargin = dp(10)
            })

            panel.addView(cell, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            refreshRows.add {
                val snap = Updates.snapshot(this@SettingsActivity, component)
                val label = when (component) {
                    Updates.Component.LAUNCHER ->
                        "Версия лаунчера " + (snap.installed ?: "не установлена")
                    Updates.Component.PANEL ->
                        if (snap.installed != null) "Версия панели " + snap.installed else "Панель не установлена"
                    Updates.Component.BUTTON ->
                        if (snap.installed != null) "Версия кнопки " + snap.installed else "Кнопка не установлена"
                }
                title.text = label
                status.text = snap.status
                install.isEnabled = snap.installEnabled
                install.alpha = if (snap.installEnabled) 1f else 0.5f

                val fraction = if (snap.total > 0) snap.done.toFloat() / snap.total else 0f
                val safe = if (snap.downloading) fraction.coerceIn(0.001f, 0.999f) else 0.001f
                (fill.layoutParams as? LinearLayout.LayoutParams)?.let {
                    it.weight = safe
                    fill.layoutParams = it
                }
                (rest.layoutParams as? LinearLayout.LayoutParams)?.let {
                    it.weight = 1f - safe
                    rest.layoutParams = it
                }
            }
        }

        refreshRows.forEach { it() }
        updatesTicker?.let { uiHandler.removeCallbacks(it) }
        val ticker = object : Runnable {
            override fun run() {
                refreshRows.forEach { it() }
                uiHandler.postDelayed(this, 700L)
            }
        }
        updatesTicker = ticker
        uiHandler.post(ticker)
    }

    private fun onCheckAction() {
        val snap = Updates.checkSnapshot()
        if (!snap.enabled) return
        Updates.startCheck(this)
    }

    private fun onInstallAction(component: Updates.Component) {
        val snap = Updates.snapshot(this, component)
        if (!snap.installEnabled) return
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Разрешите установку приложений для лаунчера", Toast.LENGTH_LONG).show()
            try {
                startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:" + packageName))
                )
            } catch (t: Throwable) {
                Toast.makeText(this, "Раздел настроек недоступен", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Updates.startInstall(this, component)
    }

    private fun setAsHome() {
        if (LauncherPerms.isHome(this)) {
            Toast.makeText(this, "Лаунчер уже главный", Toast.LENGTH_SHORT).show()
            return
        }
        LauncherPerms.openHomeSettings(this)
    }

    private fun applySystemBars(on: Boolean) {
        try {
            if (on) {
                android.provider.Settings.Global.putString(
                    contentResolver,
                    "policy_control",
                    "immersive.full=" + packageName + ",ru.yandex.yandexnavi"
                )
                android.provider.Settings.Secure.putString(
                    contentResolver,
                    "immersive_mode_confirmations",
                    "confirmed"
                )
            } else {
                android.provider.Settings.Global.putString(contentResolver, "policy_control", null)
            }
        } catch (t: Throwable) {
            Toast.makeText(this, "Нет права WRITE_SECURE_SETTINGS", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rowActionOf(v: View?): Runnable? {
        if (v == null) return null
        (v.tag as? Runnable)?.let { return it }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                rowActionOf(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun addRow(
        panel: LinearLayout,
        label: String,
        sub: String?,
        control: View?,
        last: Boolean = false,
        weight: Float? = null
    ) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val action = rowActionOf(control)
            if (action != null) {
                isClickable = true
                isFocusable = false
                descendantFocusability = LinearLayout.FOCUS_BLOCK_DESCENDANTS
                background = ripple(rounded(0x00000000, 18), 18)
                setOnClickListener { action.run() }
            }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
        }

        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(label, 22f, p.text, 600))
        if (sub != null) {
            labels.addView(text(sub, 17f, p.muted, 400).apply { setPadding(0, dp(4), 0, 0) })
        }
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (control != null) {
            row.addView(control)
            (control.layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(24)
        }

        cell.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (!last) {
            cell.addView(View(this).apply { setBackgroundColor(p.stroke) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }

        val lp = if (weight != null)
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight)
        else
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(82))
        panel.addView(cell, lp)
    }

    private fun addTileRow(panel: LinearLayout, index: Int, installed: List<Pair<String, String>>, last: Boolean) {
        val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(10), dp(24), dp(12))
        }
        body.addView(text("Плитка ${index + 1}", 22f, p.text, 600))

        val appLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appLine.addView(text("Выберите приложение", 22f, p.text, 600),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (installed.isEmpty()) {
            appLine.addView(text("—", 22f, p.muted, 600))
        } else {
            val current = SettingsStore.tilePackage(this, index)
            val picker = dropdown(installed.map { it.second }, installed.indexOfFirst { it.first == current }) { pick ->
                SettingsStore.setTilePackage(this, index, installed[pick].first)
                render()
            }
            appLine.addView(picker)
            (picker.layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(12)
        }
        body.addView(appLine, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ).apply { topMargin = dp(8) })

        val designLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        designLine.addView(text("Выберите оформление", 22f, p.text, 600),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val design = dropdown(
            TileGroups.ALL.map { it.label },
            TileGroups.indexOf(SettingsStore.tileGroup(this, index))
        ) { pick ->
            SettingsStore.setTileGroup(this, index, TileGroups.ALL[pick].id)
            render()
        }
        designLine.addView(design)
        (design.layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(12)
        body.addView(designLine, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ).apply { topMargin = dp(4) })

        cell.addView(body)
        if (!last) {
            cell.addView(View(this).apply { setBackgroundColor(p.stroke) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
        panel.addView(cell, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun segmented(options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x0A), 12, p.stroke)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        options.forEachIndexed { index, label ->
            val on = index == selected
            val item = text(label, 22f, if (on) p.onAccent else p.muted, if (on) 600 else 500).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), 0, dp(18), 0)
                background = ripple(rounded(if (on) p.accent else 0x00000000, 9), 9)
                isClickable = true
                setOnClickListener { onPick(index) }
            }
            seg.tag = Runnable { onPick(1 - selected) }
        seg.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)
            ).apply { if (index > 0) marginStart = dp(3) })
        }
        return seg
    }

    private fun swatches(selected: Accent, onPick: (Accent) -> Unit): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        Accent.entries.forEachIndexed { index, accent ->
            val on = accent == selected
            val box = FrameLayout(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (p.dark) accent.argb else accent.light)
                    cornerRadius = dp(11).toFloat()
                    if (on) setStroke(dp(3), if (p.dark) 0xFFFFFFFF.toInt() else 0xFF14171C.toInt())
                    else setStroke(dp(1), p.stroke)
                }
                isClickable = true
                setOnClickListener { onPick(accent) }
            }
            wrap.addView(box, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                if (index > 0) marginStart = dp(10)
            })
        }
        return wrap
    }

    private fun toggle(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit): View {
        val box = FrameLayout(this).apply {
            if (enabled) {
                background = ripple(
                    rounded(if (on) p.accent else withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x1F), 99),
                    99
                )
                isClickable = true
                tag = Runnable { onChange(!on) }
                setOnClickListener { onChange(!on) }
            } else {
                background = rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x1F), 99)
                alpha = 0.45f
            }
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

    private fun dropdown(options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            background = ripple(rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x0A), 11, p.stroke), 11)
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)
            )
        }
        val currentLabel = if (selected in options.indices) options[selected] else "Не установлено"
        chip.addView(text(currentLabel, 22f, p.text, 500))
        chip.addView(icon(R.drawable.ic_chevron, 16, p.muted),
            LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(12) })
        chip.setOnClickListener { showOptions(chip, options, selected, onPick) }
        return chip
    }

    private fun showOptions(anchor: View, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = rounded(p.cardHi, 12, p.stroke)
        }
        var popup: PopupWindow? = null
        options.forEachIndexed { index, label ->
            val item = text(label, 22f, if (index == selected) p.accent else p.text,
                if (index == selected) 600 else 500).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(14), 0)
                background = ripple(rounded(if (index == selected) p.accentDim else 0x00000000, 8), 8)
                isClickable = true
                setOnClickListener {
                    popup?.dismiss()
                    onPick(index)
                }
            }
            list.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
            ))
        }
        val scroll = ScrollView(this).apply { addView(list) }
        val height = minOf(dp(12) + options.size * dp(48), dp(460))
        val pw = PopupWindow(scroll, dp(320), height, true)
        pw.elevation = dp(10).toFloat()
        pw.setBackgroundDrawable(ColorDrawable(0x00000000))
        pw.isOutsideTouchable = true
        pw.showAsDropDown(anchor, anchor.width - dp(320), dp(6))
        popup = pw
    }

    private fun chip(label: String, primary: Boolean, action: () -> Unit): View {
        val tv = text(label, 22f, if (primary) p.onAccent else p.text, 600)
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(18), 0, dp(18), 0)
        tv.background = ripple(
            if (primary) rounded(p.accent, 11) else rounded(withAlpha(if (p.dark) 0xFFFFFF else 0x000000, 0x0A), 11, p.stroke),
            11
        )
        tv.isClickable = true
        tv.setOnClickListener { action() }
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)
        )
        return tv
    }

    private fun launchableApps(): List<Pair<String, String>> = try {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(java.util.Locale("ru")) }
    } catch (t: Throwable) {
        emptyList()
    }

    private fun navigationApps(): List<Pair<String, String>> {
        val found = LinkedHashMap<String, String>()
        try {
            val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
            packageManager.queryIntentActivities(geo, 0).forEach {
                found[it.activityInfo.packageName] = it.loadLabel(packageManager).toString()
            }
        } catch (t: Throwable) {
        }
        try {
            val maps = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS)
            packageManager.queryIntentActivities(maps, 0).forEach {
                found[it.activityInfo.packageName] = it.loadLabel(packageManager).toString()
            }
        } catch (t: Throwable) {
        }
        val current = SettingsStore.railNavPackage(this)
        if (!found.containsKey(current)) {
            val label = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(current, 0)).toString()
            } catch (t: Throwable) {
                current
            }
            found[current] = label
        }
        val list = if (found.isEmpty()) launchableApps() else found.map { it.key to it.value }
        return list.sortedBy { it.second.lowercase(java.util.Locale("ru")) }
    }

    private fun soon(what: String) {
        Toast.makeText(this, "$what — в работе", Toast.LENGTH_SHORT).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_AUTH && resultCode == RESULT_OK) {
            val token = YandexAuth.token(this)
            if (token != null) {
                tasks.launch {
                    val login = YandexAuth.fetchLogin(token)
                    YandexAuth.saveLogin(this, login)
                    runOnUiThread { render() }
                }
            } else {
                render()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        val lmodOk = SettingsStore.refreshLmodSupport(this)
        if (LauncherPerms.isHome(this) != homeStateSeen) {
            lmodStateSeen = lmodOk
            render()
        } else if (lmodOk != lmodStateSeen) {
            lmodStateSeen = lmodOk
            render()
        }
        accessStateSeen = LauncherPerms.accessibility(this)
        StockGuardService.addConnectionListener(accessListener)
        notifyStateSeen = LauncherPerms.notifications(this)
        MediaNotificationListener.addListener(notifyListener)
    }

    override fun onPause() {
        super.onPause()
        StockGuardService.removeConnectionListener(accessListener)
        MediaNotificationListener.removeListener(notifyListener)
        downloadsTicker?.let { uiHandler.removeCallbacks(it) }
        updatesTicker?.let { uiHandler.removeCallbacks(it) }
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(this@SettingsActivity, weight)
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

    private fun ring(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(0)
        setStroke(dp(2), withAlpha(color, 0x8C))
    }

    private fun dashedRing(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(0)
        setStroke(dp(1), withAlpha(p.muted, 0x66), dp(3).toFloat(), dp(2).toFloat())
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

    override fun onDestroy() {
        tasks.cancelAll()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val REQ_AUTH = 101
    }
}
