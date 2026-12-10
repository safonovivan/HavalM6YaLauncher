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
    var ready = false
        private set
    var station: M6StationInfo? = null
        private set
    var stations: List<M6StationInfo> = emptyList()
        private set

    private var audioFocus = false
    private var oemFocus = false
    private var transient = false

    private val listeners = LinkedHashSet<() -> Unit>()

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        M6RadioDb.init(app)
        M6RadioCatalog.init(app)
        stations = M6StationStore.stations(app)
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

    fun play() {
        if (desired) return
        desired = true
        transient = false
        RadioLog.d("m6 radio play")
        requestAudioFocus()
        requestTuner()
        notifyChanged()
    }

    fun pause() {
        RadioLog.d("m6 radio pause desired=" + desired + " audible=" + audible)
        desired = false
        transient = false
        stopAudio()
        abandonAudioFocus()
        notifyChanged()
    }

    fun toggle() {
        if (desired) pause() else play()
    }

    fun yieldToOwn() {
        if (!desired && !audible) return
        RadioLog.d("m6 radio yieldToOwn desired=" + desired + " audible=" + audible)
        desired = false
        transient = false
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
        client?.autoSearch()
    }

    fun stopScan() {
        client?.stopSearch()
    }

    fun tune(info: M6StationInfo) {
        if (!desired) play()
        client?.setBandAndFreq(info.band, info.freqKhz)
        station = info
        notifyChanged()
    }

    fun setMute(mute: Boolean) {
        client?.setMute(mute)
    }

    fun loadStations(onDone: ((List<M6StationInfo>) -> Unit)? = null) {
        client?.loadStations { list ->
            val app = appContext ?: return@loadStations
            val merged = merge(list)
            RadioLog.d("m6 stations merged fresh=" + list.size + " result=" + merged.size)
            stations = merged
            M6StationStore.saveStations(app, merged)
            onDone?.invoke(merged)
            notifyChanged()
        }
    }

    fun toggleFavorite(band: Int, freqKhz: Int): Boolean {
        val app = appContext ?: return false
        val now = M6StationStore.toggleFavorite(app, band, freqKhz)
        notifyChanged()
        return now
    }

    fun isFavorite(band: Int, freqKhz: Int): Boolean {
        val app = appContext ?: return false
        return M6StationStore.isFavorite(app, band, freqKhz)
    }

    private fun merge(fresh: List<M6StationInfo>): List<M6StationInfo> {
        val result = LinkedHashMap<String, M6StationInfo>()
        stations.forEach { result[M6StationStore.key(it.band, it.freqKhz)] = it }
        fresh.filter { it.freqKhz > 0 }.forEach {
            result[M6StationStore.key(it.band, it.freqKhz)] = it.copy(valid = 1)
        }
        return result.values.sortedWith(compareBy({ it.band }, { it.freqKhz }))
    }

    private fun onStation(info: M6StationInfo) {
        RadioLog.d("m6 station push band=" + info.band + " freq=" + info.freqKhz)
        station = info
        notifyChanged()
    }

    private fun onReady() {
        ready = true
        client?.setMute(!audible)
        notifyChanged()
        loadStations()
    }

    private fun handleFocusChange(change: Int) {
        RadioLog.d("m6 radio focus change=" + change + " desired=" + desired + " audible=" + audible)
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioFocus = true
                transient = false
                if (desired) requestTuner()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                audioFocus = false
                desired = false
                transient = false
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
                client?.setMute(false)
                audible = true
            } else {
                if (granted) tuner.abandonRadioFocus()
                oemFocus = false
                audible = false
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
    }
}
