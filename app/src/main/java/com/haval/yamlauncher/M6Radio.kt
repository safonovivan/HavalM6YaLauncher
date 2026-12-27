package com.haval.yamlauncher

import android.content.Context
import android.media.AudioManager

object M6Radio {
    private var appContext: Context? = null
    private var client: M6RadioClient? = null
    private var source: M6SourceManager? = null
    private var audioManager: AudioManager? = null
    private var focusListener: AudioManager.OnAudioFocusChangeListener? = null

    var desired = false
        private set
    var audible = false
        private set
    var externalPlaying = false
        private set
    var ready = false
        private set
    var station: M6StationInfo? = null
        private set
    var stations: List<M6StationInfo> = emptyList()
        private set

    var stationsVersion = 0
        private set

    private var scanning = false
    private var scanRose = false
    private var scanBand: Int? = null
    private var scanFreq: Int? = null
    private var lastPush: M6StationInfo? = null

    private var audioFocus = false
    private var oemFocus = false
    private var transient = false
    private var takeoverPush = false
    private var takeoverRetryDone = false

    private val listeners = LinkedHashSet<() -> Unit>()

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        M6RadioDb.init(app)
        M6RadioCatalog.init(app)
        stations = M6StationStore.stations(app)
        RadioLog.d("m6 list restore rows=" + stations.size)
        audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        focusListener = AudioManager.OnAudioFocusChangeListener { change ->
            handleFocusChange(change)
        }
        client = M6RadioClient(app, ::onStation, ::onReady)
        source = M6SourceManager(app)
        client?.bind()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        listeners.toList().forEach { it() }
    }

    private fun persistPlaying(playing: Boolean) {
        appContext?.let { SettingsStore.setM6WasPlaying(it, playing) }
    }

    fun isActive(): Boolean = desired || audible || externalPlaying

    fun isPlayingNow(): Boolean = audible || externalPlaying

    fun play() {
        if (desired) {
            if (audible || transient) return
            takeoverPush = false
            takeoverRetryDone = false
            RadioLog.d("m6 radio play retry")
            requestAudioFocus()
            requestTuner()
            notifyChanged()
            return
        }
        desired = true
        externalPlaying = false
        transient = false
        takeoverPush = false
        takeoverRetryDone = false
        PlaybackRouter.noteActive(PlaybackRouter.Source.M6_RADIO)
        persistPlaying(true)
        RadioLog.d("m6 radio play")
        requestAudioFocus()
        requestTuner()
        notifyChanged()
    }

    fun pauseIfActive(): Boolean {
        if (!isActive()) return false
        pause()
        return true
    }

    fun pause() {
        RadioLog.d("m6 radio pause desired=" + desired + " audible=" + audible + " external=" + externalPlaying)
        val wasOurs = desired
        desired = false
        transient = false
        externalPlaying = false
        if (wasOurs) persistPlaying(false)
        stopAudio()
        abandonAudioFocus()
        notifyChanged()
    }

    fun toggle() {
        if (audible || externalPlaying || (desired && transient)) pause() else play()
    }

    fun yieldToOwn() {
        if (!desired && !audible && !externalPlaying) return
        RadioLog.d("m6 radio yieldToOwn desired=" + desired + " audible=" + audible + " external=" + externalPlaying)
        desired = false
        transient = false
        externalPlaying = false
        stopAudio()
        abandonAudioFocus()
        notifyChanged()
    }

    fun seekUp() {
        client?.seekUp()
    }

    fun seekDown() {
        client?.seekDown()
    }

    fun startScan() {
        if (scanning) return
        scanning = true
        scanRose = false
        scanBand = null
        scanFreq = null
        val app = appContext
        RadioLog.d(
            "m6 scan start list=" + stations.size +
                " fav=" + (app?.let { M6StationStore.favorites(it).size } ?: 0)
        )
        stations = emptyList()
        stationsVersion++
        if (app != null) {
            M6StationStore.saveStations(app, emptyList())
            M6StationStore.clearFavorites(app)
            M6StationStore.setListOrigin(app, M6StationStore.LIST_ALL)
        }
        notifyChanged()
        client?.autoSearch()
    }

    fun stopScan() {
        if (!scanning) return
        scanning = false
        scanRose = false
        scanBand = null
        scanFreq = null
        notifyChanged()
        client?.stopSearch()
        client?.loadStations { list ->
            val app = appContext ?: return@loadStations
            val fresh = list.filter { it.freqKhz > 0 }
                .map { it.copy(valid = 1) }
                .distinctBy { M6StationStore.key(it.band, it.freqKhz) }
                .sortedWith(compareBy({ it.band }, { it.freqKhz }))
            RadioLog.d("m6 scan stop service_list=" + list.size)
            stations = fresh
            stationsVersion++
            M6StationStore.saveStations(app, fresh)
            RadioLog.d("m6 scan applied list=" + fresh.size + " fav=0")
            notifyChanged()
        }
    }

    fun step(dir: Int) {
        val all = stations.sortedWith(compareBy({ it.band }, { it.freqKhz }))
        if (all.isEmpty()) {
            RadioLog.d("m6 step empty dir=" + dir)
            return
        }
        val app = appContext
        val favoritesMode = app != null && M6StationStore.listOrigin(app) == M6StationStore.LIST_FAVORITES
        val current = station
        var items = all
        if (favoritesMode && app != null) {
            val favorites = M6StationStore.favorites(app)
            items = all.filter { favorites.contains(M6StationStore.key(it.band, it.freqKhz)) }
            val currentInFavorites = current != null && items.any { it.band == current.band && it.freqKhz == current.freqKhz }
            if (items.isEmpty() || !currentInFavorites) {
                M6StationStore.setListOrigin(app, M6StationStore.LIST_ALL)
                items = all
            }
        }
        if (items.size <= 1) {
            RadioLog.d("m6 step single dir=" + dir + " size=" + items.size)
            return
        }
        if (current == null) {
            val target = if (dir > 0) items.first() else items.last()
            RadioLog.d("m6 step dir=" + dir + " from=- to=" + M6StationStore.key(target.band, target.freqKhz))
            tune(target)
            return
        }
        val index = items.indexOfFirst { it.band == current.band && it.freqKhz == current.freqKhz }
        val target = if (index >= 0) {
            items[(index + dir + items.size) % items.size]
        } else if (dir > 0) {
            items.firstOrNull { it.band > current.band || (it.band == current.band && it.freqKhz > current.freqKhz) } ?: items.first()
        } else {
            items.lastOrNull { it.band < current.band || (it.band == current.band && it.freqKhz < current.freqKhz) } ?: items.last()
        }
        if (target.band == current.band && target.freqKhz == current.freqKhz) {
            RadioLog.d("m6 step same dir=" + dir + " key=" + M6StationStore.key(target.band, target.freqKhz))
            return
        }
        RadioLog.d(
            "m6 step dir=" + dir +
                " from=" + M6StationStore.key(current.band, current.freqKhz) +
                " to=" + M6StationStore.key(target.band, target.freqKhz)
        )
        tune(target)
    }

    fun tune(info: M6StationInfo, origin: String? = null) {
        origin?.let { appContext?.let { ctx -> M6StationStore.setListOrigin(ctx, it) } }
        play()
        client?.setBandAndFreq(info.band, info.freqKhz)
        station = info
        notifyChanged()
    }

    fun setMute(mute: Boolean) {
        client?.setMute(mute)
    }

    fun scanActive(): Boolean = scanning

    fun toggleFavorite(band: Int, freqKhz: Int): Boolean {
        val app = appContext ?: return false
        val now = M6StationStore.toggleFavorite(app, band, freqKhz)
        if (M6StationStore.listOrigin(app) == M6StationStore.LIST_FAVORITES) {
            val favorites = M6StationStore.favorites(app)
            val cur = station
            if (favorites.isEmpty() || cur == null || !favorites.contains(M6StationStore.key(cur.band, cur.freqKhz))) {
                M6StationStore.setListOrigin(app, M6StationStore.LIST_ALL)
            }
        }
        RadioLog.d("m6 fav band=" + band + " freq=" + freqKhz + " on=" + now)
        notifyChanged()
        return now
    }

    fun isFavorite(band: Int, freqKhz: Int): Boolean {
        val app = appContext ?: return false
        return M6StationStore.isFavorite(app, band, freqKhz)
    }

    private fun onStation(info: M6StationInfo) {
        val takeover = desired && !transient && !takeoverRetryDone
        if (takeover) takeoverPush = true
        if (!samePush(lastPush, info)) {
            lastPush = info
            RadioLog.d("m6 station push band=" + info.band + " freq=" + info.freqKhz)
            station = info
            if (scanning) detectScanEnd(info)
            notifyChanged()
        }
        if (takeover) {
            if (audible) retryTakeover()
        } else if (desired && audible && !transient) {
            refreshTunerState()
        }
    }

    private fun retryTakeover() {
        if (takeoverRetryDone || !desired || transient) return
        takeoverRetryDone = true
        takeoverPush = false
        RadioLog.d("m6 radio takeover retry")
        requestTuner()
    }

    private fun samePush(a: M6StationInfo?, b: M6StationInfo): Boolean =
        a != null && a.band == b.band && a.freqKhz == b.freqKhz && a.name == b.name &&
            a.valid == b.valid && a.stereo == b.stereo && a.searchStatus == b.searchStatus

    private fun detectScanEnd(info: M6StationInfo) {
        if (info.band != 0) return
        val band = scanBand
        val freq = scanFreq
        if (band != null && freq != null && band == info.band) {
            if (info.freqKhz > freq) {
                scanRose = true
            } else if (info.freqKhz < freq && scanRose) {
                RadioLog.d(
                    "m6 scan wrap band=" + info.band +
                        " last=" + freq + " freq=" + info.freqKhz + " auto stop"
                )
                stopScan()
                return
            }
        }
        scanBand = info.band
        scanFreq = info.freqKhz
    }

    private fun onReady() {
        ready = true
        RadioLog.d("m6 radio ready")
        if (desired && !transient) requestTuner() else refreshTunerState()
        notifyChanged()
    }

    fun refreshTunerState() {
        val c = client ?: return
        c.getTunerState { muted, band, freqKhz -> applyTunerState(muted, band, freqKhz) }
    }

    private fun applyTunerState(muted: Boolean?, band: Int, freqKhz: Int) {
        RadioLog.d(
            "m6 radio tuner muted=" + muted + " band=" + band + " freq=" + freqKhz + " desired=" + desired +
                " audible=" + audible + " external=" + externalPlaying
        )
        if (muted == null) return
        if (!desired && !transient) {
            var changed = false
            if (freqKhz > 0) {
                val cur = station
                if (cur == null || cur.band != band || cur.freqKhz != freqKhz) {
                    station = M6StationInfo(band = band, freqKhz = freqKhz, valid = 1)
                    changed = true
                }
            }
            val external = !muted
            if (externalPlaying != external) {
                externalPlaying = external
                changed = true
            }
            if (changed) notifyChanged()
            return
        }
        if (desired && !transient && muted) requestTuner()
    }

    private fun handleFocusChange(change: Int) {
        RadioLog.d("m6 radio focus change=" + change + " desired=" + desired + " audible=" + audible)
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioFocus = true
                transient = false
                if (desired) requestTuner() else refreshTunerState()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                audioFocus = false
                desired = false
                transient = false
                persistPlaying(false)
                stopAudio()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                audioFocus = false
                transient = true
                stopAudio()
            }
        }
        notifyChanged()
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val listener = focusListener ?: return
        val result = manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        audioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        RadioLog.d("m6 focus: granted=" + audioFocus)
    }

    private fun abandonAudioFocus() {
        if (!audioFocus) return
        audioFocus = false
        val manager = audioManager ?: return
        val listener = focusListener ?: return
        manager.abandonAudioFocus(listener)
    }

    private fun requestTuner() {
        if (!desired || transient) return
        val tuner = source ?: return
        tuner.requestRadioFocus { granted ->
            RadioLog.d("m6 tuner granted=" + granted + " desired=" + desired + " transient=" + transient)
            if (granted && desired && !transient) {
                oemFocus = true
                externalPlaying = false
                client?.setMute(false)
                audible = true
                if (takeoverPush && !takeoverRetryDone) retryTakeover()
            } else {
                if (granted) tuner.abandonRadioFocus()
                oemFocus = false
                audible = false
                externalPlaying = false
                client?.setMute(true)
            }
            notifyChanged()
        }
    }

    private fun stopAudio() {
        client?.setMute(true)
        if (oemFocus) source?.abandonRadioFocus()
        oemFocus = false
        audible = false
        externalPlaying = false
        takeoverPush = false
        takeoverRetryDone = false
    }
}
