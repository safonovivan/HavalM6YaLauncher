package com.haval.yamlauncher

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Activity
import android.app.AlertDialog
import android.util.Log
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        @Volatile
        var launcherVisible = false
    }

    private lateinit var p: Palette
    private var dateView: TextClock? = null
    private var statusIcons: StatusIcons? = null
    private lateinit var pc: PlayerController
    private var provider: CarStateProvider? = null
    private val carValuesListener: (CarValues) -> Unit = { values -> applyValues(values) }
    private var carPresenter: CarPresenter? = null
    private var clockView: TextClock? = null
    private var appliedMode: ThemeMode? = null
    private var appliedAccent: Accent? = null
    private var appliedTiles: String? = null
    private var appliedManual: Boolean? = null
    private var trackLikeIcon: ImageView? = null
    private lateinit var musicUi: MusicActions
    private lateinit var bridge: CarBridge
    private val REQ_SEARCH = 202

    private var likeIcon: ImageView? = null
    private var coverImage: ImageView? = null
    private var coverBox: View? = null
    private var trackTitle: TextView? = null
    private var trackSubtitle: TextView? = null
    private var playIcon: ImageView? = null
    private var reverse: ReverseController? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tasks = TaskScope()
    private var micAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RadioLog.init(this)
        CanLog.init(this)
        ImageCache.init(this)
        SettingsStore.refreshLmodSupport(this)
        SettingsStore.applyLmod(this)
        statusIcons = StatusIcons(this, { p }, ::toggleWifi, ::toggleBt, ::handleVoiceAssistant)
        statusIcons?.register()
        carPresenter = CarPresenter(this, { p }, ::handleGear) { values -> bridge.broadcastCan(values) }
        pc = PlayerController(
            this,
            onRender = { render() },
            onReverseCancel = { cancelReverseRestore() },
            onEmptyMusic = { musicUi.playWave() },
            onNoStation = { musicUi.showStations() },
            onStationStep = { delta -> musicUi.switchStation(delta) }
        )
        musicUi = MusicActions(
            this,
            pc,
            tasks,
            { p },
            { render() },
            { st -> applyStation(st) },
            { refreshLikeIcon() },
            { updateTrackLikeIcon() }
        )
        PlayerHub.controller = pc
        bridge = CarBridge(this, pc) { carPresenter?.lastValues }
        bridge.musicUi = musicUi
        bridge.register()
        reverse = ReverseController(
            handler,
            currentSource = { pc.source },
            isPlaying = { s -> if (s == 1) pc.radio.wantsPlayback() else pc.music.isPlaying() },
            pause = { s -> if (s == 1) pc.radio.pause() else pc.music.pause() },
            resume = { s -> if (s == 1) pc.radio.resume() else pc.music.resume() },
            onPlayingIcon = { playing -> updatePlayIcon(playing) }
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        UiMode.policy(this)
        render()

        provider = CarStateProvider.shared(this)
        provider?.addListener(carValuesListener)
        provider?.acquire()

        pc.radio.onPlayingChanged = { playing ->
            updatePlayIcon(playing)
            if (playing) {
                SettingsStore.setM6WasPlaying(this@MainActivity, false)
                M6Radio.yieldToOwn()
                ImageCache.retryPending()
            }
        }
        tasks.launch { FmPlayApi.stations() }

        pc.music.apply {
            token = YandexAuth.token(this@MainActivity)
            onTrack = { track ->
                pc.musicTrack = track
                if (pc.source == 0) showMusicTrack(track)
                updateTrackLikeIcon()
                if (!pc.restoringPlayback) pc.savePlaybackState(0L)
            }
            onPlaying = { playing ->
                if (pc.source == 0) updatePlayIcon(playing)
                if (playing) {
                    SettingsStore.setM6WasPlaying(this@MainActivity, false)
                    M6Radio.yieldToOwn()
                    ImageCache.retryPending()
                }
            }
            onFeedback = { type, track, played -> musicUi.sendWaveFeedback(type, track, played) }
            onError = { message -> Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show() }
        }

        pc.restorePlayback()
        pc.updateMediaSession()
        pc.logSessionState("start")
        LauncherPerms.ensureAccessibility(this)
        maybeShowPermissions()
    }

    private fun maybeShowPermissions() {
        if (SettingsStore.permsShown(this)) return
        val homeMissing = !LauncherPerms.isHome(this)
        val accessMissing = LauncherPerms.accessibility(this) != LauncherPerms.ACCESS_ON
        val notifyMissing = LauncherPerms.notifications(this) != LauncherPerms.ACCESS_ON
        if (!homeMissing && !accessMissing && !notifyMissing) return
        SettingsStore.setPermsShown(this, true)
        PermissionsDialog(this, p).show()
    }

    private fun currentTileSignature(): String =
        (0 until 4).joinToString("|") {
            SettingsStore.tilePackage(this, it) + ":" + SettingsStore.tileGroup(this, it)
        }

    private fun railSignature(): String =
        SettingsStore.railWidth(this).toString() + ":" + SettingsStore.railButton(this) + ":" + SettingsStore.railIcon(this)

    private var appliedRail = ""
    private var appliedClimate = false

    private fun render() {
        RadioLog.d("render: source=" + pc.source + " station=" + pc.radio.currentStation()?.name + " playing=" + pc.radio.isPlaying())
        val mode = ThemeStore.mode(this)
        val accent = ThemeStore.accent(this)
        appliedMode = mode
        appliedAccent = accent
        appliedTiles = currentTileSignature()
        appliedManual = SettingsStore.manualTransmission(this)
        appliedRail = railSignature()
        appliedClimate = SettingsStore.climateEnabled(this)
        p = palette(mode, accent)
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        setContentView(buildRoot())
        refreshStatusIcons()
        updatePlayIcon(pc.isPlayingCurrent())
        if (pc.source == 1) {
            refreshLikeIcon()
            val st = pc.radio.currentStation()
            if (st != null) {
                applyStation(st)
            } else {
                trackTitle?.text = "Радио"
                trackSubtitle?.text = "Выберите станцию"
            }
        }
        if (pc.source == 0) {
            val track = pc.musicTrack
            if (track != null) {
                showMusicTrack(track)
            }
        }
        carPresenter?.reapply()
    }

    private fun hideSystemUi() {
        UiMode.apply(this)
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
        return Rail.build(
            this,
            p,
            RailItem.HOME,
            onSearch = {
                startActivityForResult(
                    Intent(this, SearchActivity::class.java).putExtra(SearchActivity.EXTRA_FROM_MAIN, true),
                    REQ_SEARCH
                )
            },
            onLogoLongPress = { toggleTheme() }
        )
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
        val playerLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        playerLp.topMargin = dp(7)
        playerLp.bottomMargin = dp(7)
        body.addView(buildPlayer(), playerLp)

        if (SettingsStore.climateEnabled(this)) {
            val climateLp = LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.MATCH_PARENT)
            climateLp.marginStart = dp(14)
            climateLp.topMargin = dp(7)
            climateLp.bottomMargin = dp(7)
            body.addView(ClimateCard.build(this, p), climateLp)
        }

        val rightLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        rightLp.marginStart = dp(7)
        body.addView(buildRightColumn(), rightLp)

        content.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(10)
        })
        return content
    }

    private fun applyValues(values: CarValues) {
        carPresenter?.show(values)
        CarStateHub.publish(values)
    }

    private fun handleGear(gear: String?) {
        reverse?.handle(gear)
    }

    private fun cancelReverseRestore() {
        reverse?.cancel()
    }

    override fun onDestroy() {
        RadioLog.d("onDestroy")
        if (PlayerHub.controller === pc) PlayerHub.controller = null
        tasks.cancelAll()
        pc.release()
        pc.savePlaybackState()
        super.onDestroy()
        bridge.unregister()
        try {
            statusIcons?.unregister()
        } catch (_: Exception) {
        }
        cancelReverseRestore()
        provider?.removeListener(carValuesListener)
        provider?.release()
        provider = null
        pc.radio.release()
        pc.music.release()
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
            typeface = Fonts.of(this@MainActivity, 700, 14)
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }
        clockView = clock
        clock.setFormat24Hour("HH:mm")
        clock.setFormat12Hour("HH:mm")
        clockBox.addView(clock)

        val dv = TextClock(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(p.muted)
            typeface = Fonts.of(this@MainActivity, 500)
            includeFontPadding = false
            setFormat24Hour("EEEE, d MMMM")
            setFormat12Hour("EEEE, d MMMM")
        }
        dateView = dv
        clockBox.addView(dv)
        clockBox.setOnClickListener { startActivity(Intent(this@MainActivity, NightActivity::class.java)) }

        strip.addView(clockBox, LinearLayout.LayoutParams(dp(230), ViewGroup.LayoutParams.WRAP_CONTENT))
        strip.addView(View(this), LinearLayout.LayoutParams(dp(40), 1))

        carPresenter?.attach(strip)

        statusIcons?.attach(strip)
        return strip
    }

    private fun refreshStatusIcons() {
        statusIcons?.refresh()
    }


    @Suppress("DEPRECATION")
    private fun toggleWifi() {
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifi.isWifiEnabled = !wifi.isWifiEnabled
        } catch (t: Throwable) {
            Toast.makeText(this, "Нет доступа к Wi-Fi", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleBt() {
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
            if (adapter.isEnabled) adapter.disable() else adapter.enable()
        } catch (t: Throwable) {
            Toast.makeText(this, "Нет доступа к Bluetooth", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleVoiceAssistant() {
        if (!SettingsStore.voiceAssistant(this)) {
            statusIcons?.flash(statusIcons?.mic)
            Toast.makeText(this, "Включите голосового помощника в Настройках", Toast.LENGTH_SHORT).show()
            return
        }
        startMicPulse()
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

    private fun startMicPulse() {
        stopMicPulse()
        statusIcons?.mic?.let { v ->
            micAnimator = ObjectAnimator.ofPropertyValuesHolder(
                v,
                PropertyValuesHolder.ofFloat("scaleX", 1f, 1.2f),
                PropertyValuesHolder.ofFloat("scaleY", 1f, 1.2f)
            ).apply {
                duration = 600
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                start()
            }
        }
        handler.postDelayed({ stopMicPulse() }, 3000)
    }

    private fun stopMicPulse() {
        micAnimator?.cancel()
        micAnimator = null
        statusIcons?.mic?.scaleX = 1f
        statusIcons?.mic?.scaleY = 1f
    }

    private fun buildPlayer(): View {
        val view = PlayerCardView(this) { p }
        val middle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        middle.addView(view.actionGrid(
            pc.source == 1,
            pc.isLiked(pc.musicTrack),
            pc.musicOrigin,
            ::onCardItem,
            ::onCardLongItem
        ), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(208)
        ))
        middle.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        middle.addView(view.sourceSwitch(pc.source) {
            val target = 1 - pc.source
            RadioLog.d("switch tap: " + target + " (was " + pc.source + ")")
            pc.switchSource(target)
        }, LinearLayout.LayoutParams(
            dp(146),
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val built = view.build(middle, buildTransport(view))
        trackLikeIcon = view.trackLikeIcon
        trackTitle = view.title
        trackSubtitle = view.subtitle
        coverImage = view.coverImage
        coverBox = view.coverBox
        return built
    }

    private fun onCardItem(name: String) {
        when (name) {
            "Моя волна" -> musicUi.playWave()
            "Мне нравится" -> musicUi.playLiked()
            "Лайк" -> musicUi.toggleTrackLike()
            "Плейлисты" -> {
                RadioLog.d("playlists clicked, source=" + pc.source)
                if (pc.source == 1) musicUi.showStations() else musicUi.showPlaylists()
            }
            else -> soon(name)
        }
    }

    private fun onCardLongItem(name: String) {
        when (name) {
            "Моя волна" -> musicUi.showWaveSettings()
            "Мне нравится" -> musicUi.showLikesList()
        }
    }

    private fun updatePlayIcon(playing: Boolean) {
        playIcon?.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        bridge.publishNowPlaying()
    }

    private fun applyStation(st: FmStation) {
        RadioLog.d("applyStation: " + st.name)
        trackTitle?.text = st.name
        trackSubtitle?.text = "\u00A0"
        trackSubtitle?.visibility = View.INVISIBLE
        showCover(st.logoUrl)
        bridge.publishNowPlaying()
    }

    private fun showCover(url: String?) {
        if (url.isNullOrBlank()) {
            coverImage?.tag = null
            coverImage?.setImageDrawable(null)
            forceCoverRedraw()
            return
        }
        val request = url
        coverImage?.tag = request
        ImageCache.load(request) { bitmap ->
            val target = coverImage
            if (target?.tag != request) return@load
            if (bitmap == null) {
                target.setImageDrawable(null)
                forceCoverRedraw()
                return@load
            }
            target.setImageBitmap(bitmap)
            forceCoverRedraw()
        }
    }

    private fun forceCoverRedraw() {
        coverImage?.let {
            it.requestLayout()
            it.invalidate()
        }
        coverBox?.let {
            it.requestLayout()
            it.invalidate()
        }
        coverBox?.post {
            coverImage?.invalidate()
            coverBox?.invalidate()
        }
    }

    private fun reapplyCover() {
        if (pc.source == 1) {
            val station = pc.radio.currentStation() ?: return
            showCover(station.logoUrl)
        } else {
            val track = pc.musicTrack ?: return
            showCover(track.coverUrl)
        }
    }

    private fun showMusicTrack(track: YmTrack?) {
        if (track == null) return
        trackTitle?.text = if (track.title.isNotBlank()) track.title else track.artist
        val hasArtist = track.artist.isNotBlank()
        trackSubtitle?.text = if (hasArtist) track.artist else "\u00A0"
        trackSubtitle?.visibility = if (hasArtist) View.VISIBLE else View.INVISIBLE
        showCover(track.coverUrl)
        bridge.publishNowPlaying()
    }

    private fun updateTrackLikeIcon() {
        bridge.publishNowPlaying()
        val view = trackLikeIcon ?: return
        val liked = pc.isLiked(pc.musicTrack)
        view.setImageResource(if (liked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        view.setColorFilter(if (liked) p.accent else p.muted)
    }

    private fun refreshLikeIcon() {
        bridge.publishNowPlaying()
        val station = pc.radio.currentStation()
        val favorite = station != null && FavoritesStore.isFavorite(this, station.id)
        RadioLog.d("likeIcon: station=" + station?.id + " favorite=" + favorite)
        likeIcon?.setImageResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        likeIcon?.setColorFilter(if (favorite) p.accent else p.muted)
    }

    private fun favoriteControl(): View {
        val station = pc.radio.currentStation()
        val favorite = station != null && FavoritesStore.isFavorite(this, station.id)

        val box = FrameLayout(this)
        box.background = rippleMask(32, p.dark)
        box.isClickable = true

        val heart = icon(
            if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline,
            48,
            if (favorite) p.accent else p.muted
        )
        likeIcon = heart
        RadioLog.d("favoriteControl: station=" + station?.id + " favorite=" + favorite)
        box.addView(heart, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        box.layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))

        box.setOnClickListener {
            val st = pc.radio.currentStation()
            if (st == null) {
                Toast.makeText(this, "Сначала выберите станцию", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FavoritesStore.toggle(this, st.id)
            refreshLikeIcon()
        }

        return box
    }

    private fun buildTransport(view: PlayerCardView): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
        }

        if (pc.source == 1) {
            row.addView(favoriteControl())
        } else {
            row.addView(view.plainControl(
                if (pc.repeatMode == 2) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                !pc.waveActive && pc.repeatMode > 0
            ) {
                if (pc.waveActive) {
                    Toast.makeText(this, "Для «Моей волны» повтор не действует", Toast.LENGTH_SHORT).show()
                    return@plainControl
                }
                pc.repeatMode = (pc.repeatMode + 1) % 3
                pc.music.setRepeatMode(pc.repeatMode)
                render()
            })
        }

        row.addView(view.iconButton(R.drawable.ic_prev, 64, 48, if (p.dark) p.muted else p.text) {
            pc.prev()
        }, LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })

        val playView = view.circleButton(R.drawable.ic_play, 80, 48, p.accent, p.onAccent) { pc.playPause() }
        playIcon = (playView as FrameLayout).getChildAt(0) as ImageView
        row.addView(playView,
            LinearLayout.LayoutParams(dp(80), dp(80)).apply {
                marginStart = dp(28)
                marginEnd = dp(28)
            })

        row.addView(view.iconButton(R.drawable.ic_next, 64, 48, if (p.dark) p.muted else p.text) {
            pc.next()
        })

        if (pc.source == 1) {
            row.addView(view.plainControl(R.drawable.ic_yam_like, false) { musicUi.showFavorites() },
                LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })
        } else {
            row.addView(view.plainControl(R.drawable.ic_shuffle, !pc.waveActive && pc.shuffleOn) {
                if (pc.waveActive) {
                    Toast.makeText(this, "Для «Моей волны» шафл не действует", Toast.LENGTH_SHORT).show()
                    return@plainControl
                }
                pc.shuffleOn = !pc.shuffleOn
                pc.music.setShuffle(pc.shuffleOn)
                render()
            }, LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginStart = dp(18) })
        }

        return row
    }

    private fun buildRightColumn(): View = TilesView(this, { p }, { pkg, label -> launch(pkg, label) }).build()


    private fun toggleTheme() {
        val next = if (ThemeStore.mode(this) == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        ThemeStore.setMode(this, next)
        render()
    }

    private fun soon(what: String) {
        Toast.makeText(this, "$what — в работе", Toast.LENGTH_SHORT).show()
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SEARCH && resultCode == RESULT_OK) {
            PendingPlayback.take()?.let { (tracks, trackId) ->
                musicUi.startSearchQueue(tracks, trackId)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        launcherVisible = true
        if (!pc.restoringPlayback) {
            PendingPlayback.take()?.let { (tracks, trackId) ->
                musicUi.startSearchQueue(tracks, trackId)
            }
        }
        if (ThemeStore.mode(this) != appliedMode || ThemeStore.accent(this) != appliedAccent ||
            currentTileSignature() != appliedTiles || railSignature() != appliedRail ||
            SettingsStore.manualTransmission(this) != appliedManual ||
            SettingsStore.climateEnabled(this) != appliedClimate) {
            render()
        }
        reapplyCover()
        ImageCache.retryPending()
        carPresenter?.applyVisibility()
        hideSystemUi()
        refreshStatusIcons()
        provider?.refresh()
    }

    override fun onPause() {
        super.onPause()
        launcherVisible = false
        pc.updateMediaSession()
        pc.logSessionState("pause")
        pc.savePlaybackState()
    }

    override fun onStop() {
        super.onStop()
        pc.savePlaybackState()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) &&
            M6Radio.desired
        ) {
            if ((event?.repeatCount ?: 0) > 0) return true
            val dir = if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) 1 else -1
            RadioLog.d("media: " + (if (dir > 0) "next" else "prev") + " radio")
            M6Radio.step(dir)
            return true
        }
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                RadioLog.d("media: next source=" + pc.source)
                pc.next()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                RadioLog.d("media: prev source=" + pc.source)
                pc.prev()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                RadioLog.d("media: play_pause")
                pc.playPause()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onBackPressed() {
    }
}
