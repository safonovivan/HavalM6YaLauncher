package com.haval.yamlauncher

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.wifi.WifiManager
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class M6Activity : Activity() {

    private lateinit var p: Palette
    private var tab = 1
    private var scanning = false
    private var loading = false
    private var appliedVersion = -1
    private var appliedClimate = false

    private var titleView: TextView? = null
    private var subView: TextView? = null
    private var playView: ImageView? = null
    private var searchIcon: ImageView? = null
    private var favoriteIcon: ImageView? = null
    private var coverImage: ImageView? = null
    private var coverNote: ImageView? = null
    private var coverBox: FrameLayout? = null
    private var listBox: LinearLayout? = null
    private var listScroll: ScrollView? = null
    private var listSignature: String? = null
    private val heartViews = HashMap<String, ImageView>()
    private var rightColumn: LinearLayout? = null
    private var statusIcons: StatusIcons? = null
    private var carPresenter: CarPresenter? = null
    private var other: M6OtherMedia? = null
    private val otherListener: () -> Unit = { onOtherChanged() }
    private val carListener: (CarValues) -> Unit = { values -> carPresenter?.show(values) }
    private val radioListener: () -> Unit = { onRadioChanged() }
    private val catalogListener: () -> Unit = {
        runOnUiThread {
            if (!isFinishing && !isDestroyed && tab == 1) {
                rebuildList("catalog")
                updateHeader()
                updateCover()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tab = SettingsStore.m6Tab(this)
        RadioLog.d("m6 act create id=" + System.identityHashCode(this) + " tab=" + tab)
        M6Radio.init(this)
        ClimateHub.init(this)
        scanning = M6Radio.scanActive()
        M6RadioCatalog.addListener(catalogListener)
        statusIcons = StatusIcons(this, { p }, ::toggleWifi, ::toggleBt, ::handleVoice)
        carPresenter = CarPresenter(this, { p }, {}, {})
        other = M6OtherHub.init(this)
        statusIcons?.register()
        render()
        M6Radio.addListener(radioListener)
    }

    override fun onResume() {
        super.onResume()
        RadioLog.d("m6 act resume id=" + System.identityHashCode(this) + " stations=" + M6Radio.stations.size)
        M6Radio.refreshTunerState()
        ClimateHub.init(this)
        UiMode.apply(this)
        CarStateHub.addListener(carListener)
        CarStateHub.values?.let { carPresenter?.show(it) }
        carPresenter?.applyVisibility()
        statusIcons?.refresh()
        M6OtherHub.addListener(otherListener)
        other?.refresh()
        if (appliedVersion != M6Radio.stationsVersion) rebuildList("resume")
        if (appliedClimate != SettingsStore.climateEnabled(this)) render()
    }

    override fun onPause() {
        super.onPause()
        CarStateHub.removeListener(carListener)
        M6OtherHub.removeListener(otherListener)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        RadioLog.d("m6 key code=" + event.keyCode + " action=" + event.action + " repeat=" + event.repeatCount)
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            if ((event?.repeatCount ?: 0) > 0) return true
            val dir = if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) 1 else -1
            RadioLog.d("media: " + (if (dir > 0) "next" else "prev"))
            if (dir > 0) PlaybackRouter.next() else PlaybackRouter.prev()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        RadioLog.d("m6 act destroy id=" + System.identityHashCode(this))
        M6Radio.removeListener(radioListener)
        M6RadioCatalog.removeListener(catalogListener)
        M6OtherHub.removeListener(otherListener)
        other = null
        statusIcons?.unregister()
        statusIcons = null
        carPresenter = null
        super.onDestroy()
    }

    private fun render() {
        appliedClimate = SettingsStore.climateEnabled(this)
        p = palette(ThemeStore.mode(this), ThemeStore.accent(this))
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        UiMode.apply(this)
        titleView = null
        subView = null
        playView = null
        searchIcon = null
        favoriteIcon = null
        coverImage = null
        coverNote = null
        coverBox = null
        listBox = null
        listScroll = null
        listSignature = null
        rightColumn = null
        setContentView(buildRoot())
        CarStateHub.values?.let { carPresenter?.show(it) }
        carPresenter?.applyVisibility()
        statusIcons?.refresh()
        updateHeader()
        updatePlayIcon()
        updateCover()
        rebuildList("render")
    }

    private fun buildRoot(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(p.bg)
        }
        root.addView(
            Rail.build(this, p, RailItem.SOON),
            LinearLayout.LayoutParams(dp(96 + SettingsStore.railWidth(this)), ViewGroup.LayoutParams.MATCH_PARENT)
        )
        root.addView(buildContent(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return root
    }

    private fun buildContent(): View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }

        content.addView(buildTopStrip(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(120)
        ))

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val leftLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        leftLp.topMargin = dp(7)
        leftLp.bottomMargin = dp(7)
        body.addView(buildCard(), leftLp)

        if (SettingsStore.climateEnabled(this)) {
            val climateLp = LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.MATCH_PARENT)
            climateLp.marginStart = dp(14)
            climateLp.topMargin = dp(7)
            climateLp.bottomMargin = dp(7)
            body.addView(ClimateCard.create(this, p), climateLp)
        }

        val m = dp(7)
        val tile = TilesView.tileSize()
        val rightLp = LinearLayout.LayoutParams(
            if (tile > 0) 2 * tile + 3 * m else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        rightLp.marginStart = dp(7)
        body.addView(buildRightColumn(), rightLp)

        content.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(10)
        })
        return content
    }

    private fun buildTopStrip(): View {
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(8))
            background = rounded(p.card, 24, p.stroke)
        }

        val clockBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val clock = TextClock(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 50f)
            setTextColor(if (p.dark) p.muted else p.text)
            typeface = Fonts.of(this@M6Activity, 700, 14)
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            setFormat24Hour("HH:mm")
            setFormat12Hour("HH:mm")
        }
        clockBox.addView(clock)

        clockBox.addView(TextClock(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(p.muted)
            typeface = Fonts.of(this@M6Activity, 500)
            includeFontPadding = false
            setFormat24Hour("EEEE, d MMMM")
            setFormat12Hour("EEEE, d MMMM")
        })
        clockBox.setOnClickListener {
            startActivity(Intent(this@M6Activity, NightActivity::class.java))
        }

        strip.addView(clockBox, LinearLayout.LayoutParams(dp(230), ViewGroup.LayoutParams.WRAP_CONTENT))
        strip.addView(View(this), LinearLayout.LayoutParams(dp(40), 1))

        carPresenter?.attach(strip)
        statusIcons?.attach(strip)
        return strip
    }

    private fun toggleWifi() {
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifi.isWifiEnabled = !wifi.isWifiEnabled
        } catch (t: Throwable) {
            Toast.makeText(this, "Нет доступа к Wi-Fi", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleBt() {
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
            @Suppress("DEPRECATION")
            if (adapter.isEnabled) adapter.disable() else adapter.enable()
        } catch (t: Throwable) {
            Toast.makeText(this, "Нет доступа к Bluetooth", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleVoice() {
        if (!SettingsStore.voiceAssistant(this)) {
            Toast.makeText(this, "Включите голосового помощника в Настройках", Toast.LENGTH_SHORT).show()
            return
        }
        val started = try {
            startActivity(Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (t: Throwable) {
            false
        }
        if (!started) {
            try {
                startActivity(Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (t: Throwable) {
                Toast.makeText(this, "Голосовой помощник не найден", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun buildCard(): View {
        val view = PlayerCardView(this) { p }
        titleView = null
        subView = null
        playView = null

        val middle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(208)
        }
        if (tab == 1) {
            val utilities = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val searchButton = framedIcon(R.drawable.ic_search, if (scanning) p.accent else p.muted) {
                toggleScan()
            }
            searchIcon = firstImage(searchButton)
            utilities.addView(searchButton, LinearLayout.LayoutParams(dp(99), dp(99)))
            utilities.addView(View(this), LinearLayout.LayoutParams(1, dp(10)))
            utilities.addView(
                framedIcon(R.drawable.ic_city, if (p.dark) p.muted else p.text) { openCityDialog() },
                LinearLayout.LayoutParams(dp(99), dp(99))
            )
            middle.addView(utilities, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10) })
        }
        middle.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        middle.addView(
            view.sourceSwitch(tab, listOf("Плеер", "Радио М6")) { switchTo(1 - tab) },
            LinearLayout.LayoutParams(dp(146), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val built = view.build(middle, buildTransport(view))
        titleView = view.title
        subView = view.subtitle
        coverImage = view.coverImage
        coverNote = view.coverNote
        coverBox = view.coverBox
        coverBox?.post { if (tab == 1 && !isFinishing && !isDestroyed) updateCover() }
        if (tab == 0) {
            view.coverNote?.visibility = View.VISIBLE
        }
        updateHeader()
        updatePlayIcon()
        updateCover()
        return built
    }

    private fun buildTransport(view: PlayerCardView): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
        }
        if (tab == 0) {
            row.addView(view.plainControl(R.drawable.ic_apps, false) { openSelectedApp() })
            row.addView(view.iconButton(R.drawable.ic_prev, 64, 48, if (p.dark) p.muted else p.text) {
                other?.prev()
            }, LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })

            val playButton = view.circleButton(R.drawable.ic_play, 80, 48, p.accent, p.onAccent) {
                toggleOther()
            }
            findPlayView(playButton)
            row.addView(playButton, LinearLayout.LayoutParams(dp(80), dp(80)).apply {
                marginStart = dp(28)
                marginEnd = dp(28)
            })

            row.addView(view.iconButton(R.drawable.ic_next, 64, 48, if (p.dark) p.muted else p.text) {
                other?.next()
            })
            row.addView(View(this), LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })
            return row
        }

        val favoriteButton = view.iconButton(
            if (isCurrentFavorite()) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline,
            64,
            48,
            if (isCurrentFavorite()) p.accent else p.muted
        ) { toggleCurrentFavorite() }
        favoriteIcon = firstImage(favoriteButton)
        row.addView(favoriteButton, LinearLayout.LayoutParams(dp(64), dp(64)))

        row.addView(view.iconButton(R.drawable.ic_prev, 64, 48, if (p.dark) p.muted else p.text) {
            M6Radio.step(-1)
        }, LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })

        val playButton = view.circleButton(R.drawable.ic_play, 80, 48, p.accent, p.onAccent) {
            toggleRadio()
        }
        playButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> RadioLog.d("m6 touch down x=" + event.x.toInt() + " y=" + event.y.toInt())
                MotionEvent.ACTION_UP -> RadioLog.d("m6 touch up x=" + event.x.toInt() + " y=" + event.y.toInt())
            }
            false
        }
        playButton.setOnFocusChangeListener { _, hasFocus -> RadioLog.d("m6 focus play=" + hasFocus) }
        findPlayView(playButton)
        row.addView(playButton, LinearLayout.LayoutParams(dp(80), dp(80)).apply {
            marginStart = dp(28)
            marginEnd = dp(28)
        })

        row.addView(view.iconButton(R.drawable.ic_next, 64, 48, if (p.dark) p.muted else p.text) {
            M6Radio.step(1)
        })

        row.addView(view.plainControl(R.drawable.ic_yam_like, false) { showFavorites() },
            LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })
        return row
    }

    private fun framedIcon(res: Int, tint: Int, action: () -> Unit): View {
        val box = FrameLayout(this)
        box.background = ripple(rounded(p.cardHi, 20, p.stroke), 20)
        box.addView(ImageView(this).apply {
            setImageResource(res)
            setColorFilter(tint)
        }, FrameLayout.LayoutParams(dp(49), dp(49), Gravity.CENTER))
        box.isClickable = true
        box.setOnClickListener { action() }
        return box
    }

    private fun findPlayView(container: View) {
        val box = container as? ViewGroup ?: return
        for (i in 0 until box.childCount) {
            val child = box.getChildAt(i)
            if (child is ImageView) {
                playView = child
                return
            }
        }
    }

    private fun firstImage(view: View): ImageView? {
        if (view is ImageView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                firstImage(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun isCurrentFavorite(): Boolean {
        val info = M6Radio.station ?: return false
        return M6Radio.isFavorite(info.band, info.freqKhz)
    }

    private fun updateFavorite() {
        val icon = favoriteIcon ?: return
        val favorite = isCurrentFavorite()
        icon.setImageResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        icon.setColorFilter(if (favorite) p.accent else p.muted)
    }

    private fun toggleCurrentFavorite() {
        val info = M6Radio.station ?: return
        M6Radio.toggleFavorite(info.band, info.freqKhz)
        updateFavorite()
        syncHeart(M6StationStore.key(info.band, info.freqKhz))
    }

    private fun syncHeart(key: String) {
        val heart = heartViews[key] ?: return
        val band = key.substringBefore(":").toIntOrNull() ?: return
        val freq = key.substringAfter(":").toIntOrNull() ?: return
        val favorite = M6Radio.isFavorite(band, freq)
        heart.setImageResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        heart.setColorFilter(if (favorite) p.accent else p.muted)
    }

    private fun showFavorites() {
        val favorites = M6Radio.stations.filter { M6Radio.isFavorite(it.band, it.freqKhz) }
        RadioLog.d("m6 fav open stations=" + M6Radio.stations.size + " favorites=" + favorites.size)
        val chooser = ChooserDialog(this, p, "Избранное")
        chooser.showSubtitles = true
        chooser.favoriteIds = favorites.map { M6StationStore.key(it.band, it.freqKhz) }.toSet()
        val changed = LinkedHashSet<String>()
        chooser.onFavoriteToggle = { id ->
            val band = id.substringBefore(":").toIntOrNull() ?: 0
            val freq = id.substringAfter(":").toIntOrNull() ?: 0
            M6Radio.toggleFavorite(band, freq)
            updateFavorite()
            changed.add(id)
            M6Radio.isFavorite(band, freq)
        }
        chooser.onDismiss = { changed.forEach { syncHeart(it) } }
        chooser.show()
        if (favorites.isEmpty()) {
            chooser.showEmpty("Нет избранных частот")
        } else {
            chooser.setItems(favorites.map {
                val match = M6RadioCatalog.resolve(it.freqKhz)
                ChooserItem(
                    label = match?.name ?: bandFreq(it),
                    id = M6StationStore.key(it.band, it.freqKhz),
                    subtitle = if (match != null) bandFreq(it) else null,
                    logoId = match?.logoId
                )
            }) { index ->
                val key = M6StationStore.key(favorites[index].band, favorites[index].freqKhz)
                val picked = M6Radio.stations.firstOrNull { M6StationStore.key(it.band, it.freqKhz) == key }
                RadioLog.d("m6 fav pick key=" + key + " found=" + (picked != null) + " stations=" + M6Radio.stations.size)
                chooser.dismiss()
                RadioLog.d("m6 fav dismiss")
                if (picked != null) tune(picked, M6StationStore.LIST_FAVORITES)
            }
        }
    }

    private fun buildRightColumn(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(p.card, 20, p.stroke)
        }
        val title = text(if (tab == 0) "Чужие плееры" else "Станции", 20f, if (p.dark) p.muted else p.text, 600).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        card.addView(title)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(box, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val m = dp(7)
        col.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ).apply { setMargins(m, m, 0, m) })
        listBox = box
        listScroll = scroll

        if (TilesView.tileSize() <= 0) {
            col.post {
                val h = col.height
                val width = if (h > 0) {
                    val inner = (h - 4 * m) / 2
                    2 * inner + 3 * m
                } else 0
                if (width > 0 && rightColumn == null) {
                    (col.layoutParams as? LinearLayout.LayoutParams)?.let {
                        it.width = width
                        col.layoutParams = it
                    }
                    rightColumn = col
                }
            }
        }
        rebuildList("render")
        return col
    }

    private fun radioSignature(): String {
        val sb = StringBuilder()
        M6Radio.stations.forEach { info ->
            sb.append(M6StationStore.key(info.band, info.freqKhz))
            if (M6Radio.isFavorite(info.band, info.freqKhz)) sb.append('*')
            val match = M6RadioCatalog.resolve(info.freqKhz)
            sb.append('=').append(match?.name ?: "-").append('@').append(match?.logoId ?: "-")
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun rebuildList(src: String) {
        val box = listBox
        if (box == null) {
            RadioLog.d("m6 list: no box tab=" + tab + " src=" + src)
            return
        }
        if (tab == 1) {
            val signature = M6Radio.stationsVersion.toString() + "|" + radioSignature()
            if (signature == listSignature) {
                RadioLog.d("m6 list skip tab=1 src=" + src)
                return
            }
            listSignature = signature
            appliedVersion = M6Radio.stationsVersion
        }
        val scrollY = listScroll?.scrollY ?: 0
        box.removeAllViews()
        heartViews.clear()
        if (tab == 1) {
            val items = M6Radio.stations
            if (items.isEmpty()) {
                val hint = when {
                    loading -> "Загрузка…"
                    M6Radio.ready -> "Нет станций"
                    else -> "Радио не отвечает"
                }
                box.addView(emptyRow(hint))
                RadioLog.d("m6 list build tab=1 rows=0 hint=" + hint + " src=" + src)
                return
            }
            val favorites = items.filter { M6Radio.isFavorite(it.band, it.freqKhz) }
            items.forEach { info -> box.addView(stationRow(info)) }
            RadioLog.d("m6 list build tab=1 rows=" + items.size + " favorites=" + favorites.size + " src=" + src)
        } else {
            if (other?.hasAccess() != true) {
                box.addView(emptyRow("Нет доступа к уведомлениям"))
                box.addView(actionRow("Открыть настройки") { openNotificationSettings() })
                RadioLog.d("m6 list build tab=0 no access src=" + src)
                return
            }
            val items = other?.items().orEmpty()
            if (items.isEmpty()) {
                box.addView(emptyRow("Нет активных сессий"))
                RadioLog.d("m6 list build tab=0 sessions=0 src=" + src)
                return
            }
            val selected = other?.selectedItem()?.pkg
            items.forEach { item -> box.addView(otherRow(item, item.pkg == selected)) }
            RadioLog.d("m6 list build tab=0 sessions=" + items.size + " src=" + src)
            return
        }
        if (tab == 1 && scrollY > 0) {
            val scroll = listScroll ?: return
            scroll.post { scroll.scrollTo(0, scrollY) }
        }
    }

    private fun actionRow(label: String, action: () -> Unit): View =
        text(label, 17f, p.accent, 600).apply {
            setPadding(dp(14), dp(10), dp(14), dp(12))
            isClickable = true
            setOnClickListener { action() }
        }

    private fun otherRow(item: M6OtherMedia.Item, active: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = ripple(rounded(if (active) p.accentDim else 0x00000000, 14), 14)
            isClickable = true
            setOnClickListener { other?.select(item.pkg) }
        }
        val iconView = ImageView(this).apply {
            item.icon?.let { setImageDrawable(it) }
        }
        row.addView(iconView, LinearLayout.LayoutParams(dp(40), dp(40)))
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        labels.addView(text(item.label, 19f, p.text, 600).apply { maxLines = 1 })
        val state = if (item.playing) "играет" else "пауза"
        val line = when {
            item.artist.isNotBlank() -> item.artist
            item.title.isNotBlank() -> item.title
            else -> state
        }
        labels.addView(text(line, 16f, p.muted, 400).apply { maxLines = 1 })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun emptyRow(hint: String): View =
        text(hint, 17f, p.muted, 400).apply {
            setPadding(dp(14), dp(16), dp(14), dp(16))
        }

    private fun stationRow(info: M6StationInfo): View {
        val favorite = M6Radio.isFavorite(info.band, info.freqKhz)
        val match = M6RadioCatalog.resolve(info.freqKhz)
        val logoSize = dp(32)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = ripple(rounded(0x00000000, 14), 14)
            isClickable = true
            setOnClickListener { tune(info) }
        }
        if (match != null) {
            val logo = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = rounded(p.cardHi, 8)
                val key = match.logoId.toString() + "@" + logoSize
                tag = key
                M6RadioCatalog.logoAsync(match.logoId, logoSize) { bitmap ->
                    if (bitmap != null && tag == key) setImageBitmap(bitmap)
                }
            }
            row.addView(logo, LinearLayout.LayoutParams(logoSize, logoSize))
        } else {
            row.addView(View(this), LinearLayout.LayoutParams(logoSize, logoSize))
        }
        row.addView(text(bandFreq(info), 20f, p.text, 600).apply { maxLines = 1 },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(10)
            })
        if (match != null) {
            row.addView(text(match.name, 18f, p.muted, 500).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            })
        } else {
            row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val key = M6StationStore.key(info.band, info.freqKhz)
        val heart = ImageView(this).apply {
            tag = key
            setImageResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
            setColorFilter(if (favorite) p.accent else p.muted)
            isClickable = true
            setOnClickListener {
                M6Radio.toggleFavorite(info.band, info.freqKhz)
                syncHeart(key)
            }
        }
        heartViews[key] = heart
        row.addView(heart, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(10) })
        return row
    }

    private fun bandFreq(info: M6StationInfo): String {
        val band = if (info.band == 1) "AM" else "FM"
        val freq = if (info.band == 1) info.freqKhz.toString() else M6FmProtocol.mhz(info.freqKhz)
        return band + " " + freq
    }

    private fun onRadioChanged() {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            updateHeader()
            updatePlayIcon()
            updateFavorite()
            updateCover()
            scanning = M6Radio.scanActive()
            searchIcon?.setColorFilter(if (scanning) p.accent else p.muted)
            if (tab == 1 && appliedVersion != M6Radio.stationsVersion) rebuildList("radio")
        }
    }

    private fun updateHeader() {
        if (tab == 0) {
            if (other?.hasAccess() != true) {
                titleView?.text = "Нет доступа"
                subView?.text = "Доступ к уведомлениям не выдан"
                return
            }
            val item = other?.selectedItem()
            if (item == null) {
                titleView?.text = "Ничего не играет"
                subView?.text = "Нет активных сессий"
                return
            }
            titleView?.text = if (item.title.isNotBlank()) item.title else item.label
            val second = if (item.artist.isNotBlank()) item.artist else item.label
            subView?.text = second + if (item.playing) "" else " · пауза"
            return
        }
        val info = M6Radio.station
        if (info == null) {
            titleView?.text = "Радио М6"
            subView?.text = if (M6Radio.ready) "" else "Подключение…"
            return
        }
        val match = M6RadioCatalog.resolve(info.freqKhz)
        if (match != null) {
            titleView?.text = match.name
            subView?.text = bandFreq(info)
        } else {
            titleView?.text = bandFreq(info)
            subView?.text = ""
        }
    }

    private fun updatePlayIcon() {
        val active = if (tab == 1) M6Radio.isPlayingNow() else other?.selectedItem()?.playing == true
        playView?.setImageResource(if (active) R.drawable.ic_pause else R.drawable.ic_play)
        playView?.setColorFilter(p.onAccent)
    }

    private fun updateCover() {
        val image = coverImage ?: return
        val note = coverNote
        if (tab == 0) {
            val bitmap = other?.selectedItem()?.artwork
            if (bitmap == null) {
                resetCover(image)
                image.setImageDrawable(null)
                image.visibility = View.GONE
                note?.visibility = View.VISIBLE
                return
            }
            resetCover(image)
            image.tag = other?.selectedItem()?.pkg
            image.setImageBitmap(bitmap)
            image.visibility = View.VISIBLE
            note?.visibility = View.GONE
            return
        }
        val info = M6Radio.station
        val match = info?.let { M6RadioCatalog.resolve(it.freqKhz) }
        if (match == null) {
            resetCover(image)
            image.setImageDrawable(null)
            image.visibility = View.GONE
            note?.visibility = View.VISIBLE
            return
        }
        val size = coverBox?.width?.takeIf { it > 0 } ?: dp(340)
        val key = match.logoId.toString() + "@" + size
        val lp = image.layoutParams as? FrameLayout.LayoutParams
        if (lp != null) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.CENTER
            image.layoutParams = lp
        }
        image.background = rounded(p.cardHi, 22, p.stroke)
        image.clipToOutline = true
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        image.tag = key
        image.setImageDrawable(null)
        image.visibility = View.VISIBLE
        note?.visibility = View.GONE
        M6RadioCatalog.logoAsync(match.logoId, size) { bitmap ->
            if (bitmap != null && image.tag == key) image.setImageBitmap(bitmap)
        }
    }

    private fun resetCover(image: ImageView) {
        image.background = null
        image.clipToOutline = false
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        val lp = image.layoutParams as? FrameLayout.LayoutParams
        if (lp != null) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.TOP or Gravity.START
            image.layoutParams = lp
        }
        image.tag = null
    }

    private fun onOtherChanged() {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (tab != 0) return@runOnUiThread
            updateHeader()
            updatePlayIcon()
            updateCover()
            rebuildList("other")
        }
    }

    private fun openSelectedApp() {
        val pkg = other?.selectedItem()?.pkg ?: return
        try {
            packageManager.getLaunchIntentForPackage(pkg)?.let {
                startActivity(it)
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 other open: " + t.javaClass.simpleName)
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (t: Throwable) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            } catch (e: Throwable) {
            }
        }
    }

    private fun toggleOther() {
        val media = other ?: return
        val wasPlaying = media.isSelectedPlaying()
        media.toggle()
        if (!wasPlaying) M6Radio.pauseIfActive()
    }

    private fun toggleRadio() {
        RadioLog.d("m6 click play desired=" + M6Radio.desired + " audible=" + M6Radio.audible + " external=" + M6Radio.externalPlaying)
        if (!M6Radio.isPlayingNow()) {
            other?.pauseIfPlaying()
            PlayerHub.controller?.pauseForExternal()
        }
        M6Radio.toggle()
        RadioLog.d("m6 toggle -> " + (if (M6Radio.desired) "play" else "pause"))
        updatePlayIcon()
    }

    private fun switchTo(target: Int) {
        if (tab == target) return
        RadioLog.d("m6 tab=" + target)
        tab = target
        SettingsStore.setM6Tab(this, target)
        render()
        if (target == 0) {
            other?.refresh()
            if (other?.selectedItem() != null) {
                M6Radio.pauseIfActive()
                if (other?.isSelectedPlaying() != true) other?.playSelected()
            }
        } else if (M6Radio.station != null) {
            other?.pauseIfPlaying()
            if (!M6Radio.desired) {
                PlayerHub.controller?.pauseForExternal()
                M6Radio.play()
            }
        }
    }

    private fun tune(info: M6StationInfo, origin: String = M6StationStore.LIST_ALL) {
        RadioLog.d("m6 tune request band=" + info.band + " freq=" + info.freqKhz + " desired=" + M6Radio.desired + " audible=" + M6Radio.audible + " external=" + M6Radio.externalPlaying + " stations=" + M6Radio.stations.size)
        if (!M6Radio.desired) {
            other?.pauseIfPlaying()
            PlayerHub.controller?.pauseForExternal()
        }
        M6Radio.tune(info, origin)
        updateHeader()
        updatePlayIcon()
        RadioLog.d("m6 tune done desired=" + M6Radio.desired + " audible=" + M6Radio.audible + " stations=" + M6Radio.stations.size + " listBox=" + (listBox?.let { System.identityHashCode(it) } ?: 0))
    }

    private fun toggleScan() {
        if (scanning) {
            scanning = false
            M6Radio.stopScan()
        } else {
            scanning = true
            M6Radio.startScan()
        }
        render()
    }

    private fun openCityDialog() {
        CityDialog(this, p, M6StationStore.city(this)) { city ->
            M6StationStore.setCity(this, city)
            M6RadioCatalog.setCity(city)
            RadioLog.d("m6 city=" + (city ?: "-"))
        }.show()
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(this@M6Activity, weight)
            includeFontPadding = false
        }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun ripple(bg: Drawable, radiusDp: Int): Drawable {
        val mask = GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = dp(radiusDp).toFloat()
        }
        return RippleDrawable(
            ColorStateList.valueOf(if (p.dark) 0x1FFFFFFF else 0x1F000000),
            bg,
            mask
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
