package com.haval.yamlauncher

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class MusicPlayer(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(20_000, 60_000, 2_500, 4_000)
        .setTargetBufferBytes(24 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    private val player = ExoPlayer.Builder(app)
        .setMediaSourceFactory(DefaultMediaSourceFactory(StreamCache.dataSourceFactory(app)))
        .setLoadControl(loadControl)
        .build()
    private val fileSources = DefaultMediaSourceFactory(FileDataSource.Factory())
    private val urlCache = HashMap<String, String>()
    private val localFailed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    var token: String? = null
    var onTrack: ((YmTrack?) -> Unit)? = null
    var onPlaying: ((Boolean) -> Unit)? = null
    var onFeedback: ((String, YmTrack, Double?) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onQueueEnd: (() -> Boolean)? = null

    private var queue: List<YmTrack> = emptyList()
    private var index = -1
    private var awaitingAppend = false
    private var generation = 0
    private var repeatMode = 0
    private var shuffle = false
    private var current: YmTrack? = null
    private var startedAt = 0L
    private var startSent = false
    private var retriedOnPlayError: String? = null
    private var failedInARow = 0
    private var pendingPlay = true
    private var pendingPosition = 0L
    private var awaitingNetwork = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var effectSession = 0
    private var effectSessionOpen = false
    private var announceOnStart = false
    private var ourPause = false
    private var externalPaused = false

    companion object {
        private const val MAX_FAILED_IN_A_ROW = 3
    }

    private val bufferLogger = object : Runnable {
        override fun run() {
            if (!player.isPlaying) return
            RadioLog.d("buf: ahead=" + aheadSeconds() + "s pos=" + (player.currentPosition / 1000) + "s")
            main.postDelayed(this, 5000)
        }
    }

    init {
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (announceOnStart) {
                        announceOnStart = false
                        closeEffectSession()
                    }
                    if (externalPaused) {
                        externalPaused = false
                        closeEffectSession()
                        openEffectSession()
                        RadioLog.d("fx session REOPEN after external pause")
                    } else {
                        openEffectSession()
                    }
                } else {
                    if (ourPause) {
                        ourPause = false
                    } else if (player.playbackState == Player.STATE_READY) {
                        externalPaused = true
                    }
                }
                onPlaying?.invoke(isPlaying)
                main.removeCallbacks(bufferLogger)
                if (isPlaying) {
                    sendStarted()
                    main.postDelayed(bufferLogger, 5000)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                RadioLog.d("state=" + state + " ahead=" + aheadSeconds())
                if (state == Player.STATE_ENDED) {
                    current?.let { onFeedback?.invoke("trackFinished", it, playedSeconds()) }
                    if (repeatMode == 2) {
                        player.seekTo(0)
                        player.play()
                    } else {
                        advance(1, user = false)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                RadioLog.d("error: " + error.errorCodeName + " " + (error.message ?: "").take(140))
                val track = current ?: return
                val url = urlCache[track.id]
                val host = url?.let { Uri.parse(it).host } ?: "-"
                var cause = error.cause
                while (cause?.cause != null) cause = cause.cause
                RadioLog.d(
                    "error: host=" + host + " cause=" +
                        (cause?.javaClass?.simpleName ?: "-") + " " + (cause?.message ?: "").take(120)
                )
                if (url != null && url.startsWith("file:") && localFailed.add(track.id)) {
                    urlCache.remove(track.id)
                    retriedOnPlayError = null
                    RadioLog.d("local failed, stream " + track.id)
                    loadCurrent()
                    return
                }
                if (url == null || retriedOnPlayError == track.id) return
                retriedOnPlayError = track.id
                urlCache.remove(track.id)
                RadioLog.d("error: re-resolve " + track.id)
                loadCurrent()
            }
        })
        watchNetwork()
    }

    private fun openEffectSession() {
        val session = try {
            player.audioSessionId
        } catch (t: Throwable) {
            0
        }
        if (session <= 0) return
        if (effectSessionOpen && session == effectSession) return
        if (effectSessionOpen) closeEffectSession()
        effectSession = session
        effectSessionOpen = true
        try {
            app.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, app.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            })
            RadioLog.d("fx session OPENED " + session)
        } catch (t: Throwable) {
            RadioLog.d("fx session open: " + t.message)
        }
    }

    private fun closeEffectSession() {
        if (!effectSessionOpen) return
        effectSessionOpen = false
        val session = effectSession
        try {
            app.sendBroadcast(Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, app.packageName)
            })
            RadioLog.d("fx session CLOSED " + session)
        } catch (t: Throwable) {
            RadioLog.d("fx session close: " + t.message)
        }
    }

    fun dropEffectSession() {
        announceOnStart = false
        closeEffectSession()
    }

    fun refreshEffectSession() {
        announceOnStart = true
    }

    private fun aheadSeconds(): Int = try {
        ((player.bufferedPosition - player.currentPosition) / 1000L).toInt()
    } catch (t: Throwable) {
        -1
    }

    private fun sendStarted() {
        if (startSent) return
        val track = current ?: return
        startSent = true
        startedAt = SystemClock.elapsedRealtime()
        onFeedback?.invoke("trackStarted", track, null)
    }

    private fun playedSeconds(): Double =
        if (startedAt == 0L) 0.0 else (SystemClock.elapsedRealtime() - startedAt) / 1000.0

    fun hasQueue(): Boolean = queue.isNotEmpty()

    fun mediaPlayer(): androidx.media3.common.Player? = player

    fun isPlaying(): Boolean = player.isPlaying

    fun audioSessionId(): Int = try {
        player.audioSessionId
    } catch (t: Throwable) {
        0
    }

    fun currentTrack(): YmTrack? = current

    fun onQualityChanged() {
        main.post {
            urlCache.clear()
            val track = current ?: return@post
            if (track.id !in localFailed && Downloads.localFile(app, track.id) != null) return@post
            val state = player.playbackState
            if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) return@post
            val position = positionMs()
            val play = player.playWhenReady
            RadioLog.d("quality changed: reload " + track.id + " q=" + SettingsStore.audioQuality(app).wire)
            generation++
            loadCurrent(play = play, position = position, notify = false)
        }
    }

    fun play(tracks: List<YmTrack>, start: Int) {
        if (tracks.isEmpty()) return
        queue = if (shuffle) tracks.shuffled() else tracks
        awaitingAppend = false
        index = start.coerceIn(0, queue.lastIndex)
        failedInARow = 0
        generation++
        loadCurrent()
    }

    fun playFrom(tracks: List<YmTrack>, trackId: String) {
        val startIndex = tracks.indexOfFirst { it.id == trackId }
        if (startIndex < 0) return

        if (shuffle) {
            val rest = tracks.filterIndexed { index, _ -> index != startIndex }.toMutableList()
            rest.shuffle()
            queue = listOf(tracks[startIndex]) + rest
            index = 0
        } else {
            queue = tracks
            index = startIndex
        }
        awaitingAppend = false
        generation++
        loadCurrent()
    }

    fun restore(tracks: List<YmTrack>, index: Int, positionMs: Long, autoplay: Boolean) {
        if (tracks.isEmpty()) return
        queue = tracks
        awaitingAppend = false
        this.index = index.coerceIn(0, tracks.lastIndex)
        failedInARow = 0
        generation++
        loadCurrent(play = autoplay, position = positionMs)
    }

    fun queueTracks(): List<YmTrack> = queue

    fun append(tracks: List<YmTrack>) {
        if (tracks.isEmpty()) return
        queue = queue + tracks
        RadioLog.d("queue append: +" + tracks.size + " size=" + queue.size)
        if (!awaitingAppend) return
        awaitingAppend = false
        index++
        generation++
        loadCurrent()
    }

    fun finishQueue() {
        awaitingAppend = false
        try {
            player.stop()
        } catch (t: Throwable) {
        }
        onPlaying?.invoke(false)
    }

    fun currentIndex(): Int = index

    fun positionMs(): Long = try {
        player.currentPosition.coerceAtLeast(0)
    } catch (t: Throwable) {
        0L
    }

    fun toggle() {
        when {
            player.isPlaying -> pause()
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            player.playbackState == Player.STATE_IDLE -> loadCurrent()
            else -> player.play()
        }
    }

    fun pause() {
        if (player.isPlaying) ourPause = true else ourPause = false
        externalPaused = false
        player.pause()
    }

    fun resume() {
        if (queue.isEmpty()) return
        when {
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            player.playbackState == Player.STATE_IDLE -> loadCurrent()
            else -> player.play()
        }
    }

    fun next() = advance(1, user = true)

    fun prev() {
        if (player.currentPosition > 3000) {
            player.seekTo(0)
        } else {
            advance(-1, user = true)
        }
    }

    fun setRepeatMode(mode: Int) {
        repeatMode = mode
    }

    fun setShuffle(on: Boolean) {
        if (on == shuffle) return
        shuffle = on
        if (queue.isEmpty()) return
        val currentTrack = queue.getOrNull(index)
        val rest = queue.filterIndexed { i, _ -> i != index }.toMutableList()
        if (on) rest.shuffle()
        queue = listOfNotNull(currentTrack) + rest
        index = if (currentTrack != null) 0 else -1
    }

    private fun advance(delta: Int, user: Boolean) {
        if (queue.isEmpty()) return
        if (user) current?.let { onFeedback?.invoke("skip", it, playedSeconds()) }

        var next = index + delta
        if (next > queue.lastIndex) {
            if (repeatMode == 1) {
                next = 0
            } else {
                if (onQueueEnd?.invoke() == true) {
                    awaitingAppend = true
                    RadioLog.d("queue end: waiting for more")
                    return
                }
                player.stop()
                onPlaying?.invoke(false)
                return
            }
        }
        if (next < 0) {
            next = if (repeatMode == 1) queue.lastIndex else 0
        }
        if (next == index && delta != 0) {
            player.seekTo(0)
            player.play()
            return
        }
        index = next
        failedInARow = 0
        generation++
        loadCurrent()
    }

    private fun loadCurrent(play: Boolean = true, position: Long = 0L, notify: Boolean = true) {
        pendingPlay = play
        pendingPosition = position
        awaitingNetwork = false
        val track = queue.getOrNull(index) ?: return
        current = track
        startSent = false
        startedAt = 0L
        externalPaused = false
        if (notify) onTrack?.invoke(track)

        val cached = urlCache[track.id]
        if (cached != null) {
            playUrl(cached, play, position)
            return
        }

        val local = localUrl(track)
        if (local != null) {
            urlCache[track.id] = local
            playUrl(local, play, position)
            return
        }

        if (!networkReady()) {
            awaitingNetwork = true
            RadioLog.d("YM wait net: " + track.id)
            return
        }

        val gen = generation
        val currentToken = token
        worker.execute {
            val lookup = sourceUrl(currentToken, track)
            val url = lookup.url
            if (url != null) urlCache[track.id] = url
            main.post {
                if (gen != generation) return@post
                if (url == null) {
                    resolveFailed(track, lookup.networkError)
                } else {
                    playUrl(url, play, position)
                }
            }
        }
    }

    private fun resolveFailed(track: YmTrack, network: Boolean) {
        urlCache.remove(track.id)
        if (network) {
            awaitingNetwork = true
            RadioLog.d("YM wait net: " + track.id)
            return
        }
        failedInARow++
        if (failedInARow < MAX_FAILED_IN_A_ROW) {
            attemptNext()
        } else {
            failedInARow = 0
            RadioLog.d("YM stop: several tracks failed")
            try {
                player.stop()
            } catch (t: Throwable) {
            }
            onPlaying?.invoke(false)
            onError?.invoke("Не удалось включить музыку")
        }
    }

    private fun attemptNext() {
        if (queue.isEmpty()) return
        var next = index + 1
        if (next > queue.lastIndex) {
            if (repeatMode == 1) next = 0 else return
        }
        index = next
        generation++
        loadCurrent(play = pendingPlay)
    }

    private fun localUrl(track: YmTrack): String? {
        if (track.id in localFailed) return null
        return Downloads.localFile(app, track.id)?.let { file ->
            Uri.fromFile(file).toString()
        }
    }

    private fun sourceUrl(token: String?, track: YmTrack): YandexMusic.StreamLookup =
        YandexMusic.streamUrlResult(token, track, SettingsStore.audioQuality(app))

    private fun watchNetwork() {
        if (networkCallback != null) return
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val watcher = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post { onNetworkEvent() }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
                main.post { onNetworkEvent() }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                main.post { onNetworkEvent() }
            }
        }
        networkCallback = watcher
        try {
            manager.registerDefaultNetworkCallback(watcher)
        } catch (t: Throwable) {
            networkCallback = null
        }
    }

    private fun networkReady(): Boolean {
        if (networkCallback == null) return true
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return try {
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            true
        }
    }

    private fun onNetworkEvent() {
        if (networkCallback == null) return
        if (!awaitingNetwork) return
        if (!networkReady()) return
        awaitingNetwork = false
        RadioLog.d("YM net ready")
        val track = queue.getOrNull(index) ?: return
        if (current?.id != track.id) return
        loadCurrent(play = pendingPlay, position = pendingPosition, notify = false)
    }

    private fun playUrl(url: String, play: Boolean = true, position: Long = 0L) {
        pendingPlay = play
        try {
            val item = MediaItem.fromUri(url)
            if (url.startsWith("file:")) {
                player.setMediaSource(fileSources.createMediaSource(item))
            } else {
                player.setMediaItem(item)
            }
            if (position > 0) player.seekTo(position)
            player.prepare()
            player.playWhenReady = play
        } catch (t: Throwable) {
            onError?.invoke("Ошибка плеера")
        }
    }

    fun release() {
        closeEffectSession()
        main.removeCallbacks(bufferLogger)
        networkCallback?.let { watcher ->
            try {
                (app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.unregisterNetworkCallback(watcher)
            } catch (t: Throwable) {
            }
        }
        networkCallback = null
        try {
            player.release()
        } catch (t: Throwable) {
        }
        worker.shutdownNow()
    }
}
