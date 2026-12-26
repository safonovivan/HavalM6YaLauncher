package com.haval.yamlauncher

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.session.MediaSession
import java.util.UUID

class PlayerController(
    private val context: Context,
    private val onRender: () -> Unit,
    private val onReverseCancel: () -> Unit,
    private val onEmptyMusic: () -> Unit,
    private val onNoStation: () -> Unit,
    private val onStationStep: (Int) -> Unit
) {

    val radio = FmPlayPlayer(context)
    val music = MusicPlayer(context)

    var source = 0
    var radioListOrigin: String = PlaybackStore.LIST_ALL
    var musicTrack: YmTrack? = null
    var waveActive = false
    var repeatMode = 0
    var shuffleOn = false
    var musicOrigin: String? = null

    @Volatile
    var likesCache: List<YmTrack> = emptyList()

    @Volatile
    var playlistsCache: List<YmPlaylist> = emptyList()

    var ymUid: String? = null

    private val likedOverrides = HashMap<String, Boolean>()

    var restoringPlayback = false
        private set

    private var mediaSession: MediaSession? = null
    private var sessionPlayer: Any? = null
    private val main = Handler(Looper.getMainLooper())
    private var waveRequest = false
    private var waveFailures = 0

    var released = false
        private set

    init {
        music.onQueueEnd = { requestWaveExtension() }
        likesCache = LikesStore.load(context)
    }

    fun isPlayingCurrent(): Boolean =
        if (source == 1) radio.isPlaying() else music.isPlaying()

    fun ensureUid(token: String): String? {
        var uid = ymUid
        if (uid == null) {
            uid = YandexMusic.uid(token)
            if (uid != null) ymUid = uid
        }
        return uid
    }

    fun loadLikes(token: String, force: Boolean = false): List<YmTrack> {
        if (!force) {
            val fromMemory = likesCache
            if (fromMemory.isNotEmpty()) return fromMemory

            val fromDisk = LikesStore.load(context)
            if (fromDisk.isNotEmpty()) {
                likesCache = fromDisk
                return fromDisk
            }
        }

        val uid = ensureUid(token)
        val tracks = if (uid == null) emptyList() else YandexMusic.liked(token, uid)
        if (tracks.isNotEmpty()) {
            likesCache = tracks
            LikesStore.save(context, tracks)
        }
        return tracks
    }

    fun loadPlaylists(token: String): List<YmPlaylist> {
        val uid = ensureUid(token)
        val fresh = if (uid == null) emptyList() else YandexMusic.playlists(token, uid)
        if (fresh.isNotEmpty()) {
            playlistsCache = fresh
            PlaylistsStore.save(context, fresh)
        }
        return fresh
    }

    fun startMusic(
        origin: String,
        tracks: List<YmTrack>,
        token: String,
        wave: Boolean,
        trackId: String? = null
    ) {
        if (tracks.isEmpty()) return
        source = 0
        radio.pause()
        waveActive = wave
        musicOrigin = origin
        music.token = token
        music.setShuffle(if (wave) false else shuffleOn)
        music.setRepeatMode(if (wave) 0 else repeatMode)
        if (wave) waveFailures = 0
        onRender()
        if (trackId != null) music.playFrom(tracks, trackId) else music.play(tracks, 0)
    }

    private fun requestWaveExtension(): Boolean {
        if (released) return false
        if (musicOrigin != "wave" || !waveActive) return false
        if (waveRequest) return true
        if (waveFailures >= 2) return false
        val token = YandexAuth.token(context) ?: return false
        val lastTrackId = music.queueTracks().lastOrNull()?.id ?: return false
        waveRequest = true
        RadioLog.d("wave: extend after " + lastTrackId)
        Bg.pool.submit {
            val collected = LinkedHashMap<String, YmTrack>()
            var cursor: String? = lastTrackId
            var step = 0
            while (step < 3 && collected.size < 10) {
                val tracks = try {
                    YandexMusic.wave(token, cursor)?.tracks.orEmpty()
                } catch (t: Throwable) {
                    RadioLog.d("wave: extend error " + t.javaClass.simpleName)
                    emptyList()
                }
                if (tracks.isEmpty()) break
                tracks.forEach { collected.putIfAbsent(it.id, it) }
                cursor = tracks.last().id
                step++
            }
            if (collected.isEmpty()) {
                RadioLog.d("wave: continue empty, ask from start")
                val tracks = try {
                    YandexMusic.wave(token, null)?.tracks.orEmpty()
                } catch (t: Throwable) {
                    RadioLog.d("wave: restart error " + t.javaClass.simpleName)
                    emptyList()
                }
                tracks.forEach { collected.putIfAbsent(it.id, it) }
            }
            val fresh = collected.values.toList()
            main.post {
                waveRequest = false
                if (released) return@post
                val known = music.queueTracks().mapTo(HashSet()) { it.id }
                val added = fresh.filterNot { it.id in known }
                if (added.isEmpty()) {
                    waveFailures++
                    RadioLog.d("wave: extend failed, attempt=" + waveFailures)
                    music.finishQueue()
                } else {
                    waveFailures = 0
                    music.append(added)
                }
            }
        }
        return true
    }

    fun isLiked(track: YmTrack?): Boolean {
        track ?: return false
        likedOverrides[track.id]?.let { return it }
        return likesCache.any { it.id == track.id }
    }

    fun applyLike(track: YmTrack, liked: Boolean) {
        likedOverrides[track.id] = liked
        if (likesCache.isEmpty()) return
        likesCache = if (liked) {
            listOf(track.copy(liked = true)) + likesCache.filterNot { it.id == track.id }
        } else {
            likesCache.filterNot { it.id == track.id }
        }
        LikesStore.save(context, likesCache)
    }

    fun pauseForExternal() {
        music.pause()
        radio.pause()
        music.dropEffectSession()
        radio.dropEffectSession()
        music.refreshEffectSession()
        radio.refreshEffectSession()
        savePlaybackState()
    }

    fun playPause() {
        if (source == 0) {
            if (music.hasQueue()) {
                music.toggle()
                savePlaybackState()
            } else {
                onEmptyMusic()
            }
            return
        }
        if (radio.currentStation() == null) {
            onNoStation()
        } else {
            radio.toggle()
            savePlaybackState()
        }
    }

    fun next() {
        if (source == 1) onStationStep(1) else music.next()
    }

    fun prev() {
        if (source == 1) onStationStep(-1) else music.prev()
    }

    fun switchSource(index: Int) {
        if (source == index) return
        val previous = source
        source = index
        onReverseCancel()
        if (previous == 1 && index == 0) {
            radio.pause()
            radio.dropEffectSession()
            music.refreshEffectSession()
            music.resume()
        }
        if (previous == 0 && index == 1) {
            music.pause()
            music.dropEffectSession()
            radio.refreshEffectSession()
            radio.resume()
        }
        savePlaybackState()
        onRender()
        updateMediaSession()
    }

    fun restorePlayback() {
        val state = PlaybackStore.load(context) ?: return
        val autoplay = SettingsStore.autoResume(context) && !SettingsStore.m6WasPlaying(context)
        restoringPlayback = true

        source = state.source
        radioListOrigin = state.radioList

        val station = state.radio?.let {
            FmStation(it.id, it.name, it.logoUrl, it.streamUrl)
        }
        station?.let { radio.restore(it) }

        val token = YandexAuth.token(context)
        state.music?.let { saved ->
            if (saved.tracks.isNotEmpty() && !token.isNullOrBlank()) {
                musicOrigin = saved.origin
                waveActive = saved.origin == "wave"
                music.token = token
                music.restore(
                    saved.tracks,
                    saved.index,
                    saved.positionMs,
                    autoplay && state.source == 0
                )
            }
        }

        onRender()

        if (autoplay && state.source == 1) {
            station?.let { radio.play(it) }
        }

        restoringPlayback = false
    }

    fun savePlaybackState(positionOverride: Long? = null) {
        val station = radio.currentStation()
        val player = music

        val radioState = station?.let {
            PlaybackStore.RadioState(it.id, it.name, it.logoUrl, it.streamUrl)
        }
        val musicState = if (player.hasQueue()) {
            val origin = musicOrigin ?: "wave"
            val queue = player.queueTracks()
            val index = player.currentIndex()
            val start = if (origin == "wave") (index - WAVE_TAIL_TRACKS).coerceAtLeast(0) else 0
            PlaybackStore.MusicState(
                origin,
                if (start > 0) queue.subList(start, queue.size).toList() else queue,
                index - start,
                positionOverride ?: player.positionMs()
            )
        } else null

        if (radioState == null && musicState == null) return
        PlaybackStore.save(context, PlaybackStore.State(source, radioState, musicState, radioListOrigin))
    }

    fun updateMediaSession() {
        val player = if (source == 1) radio.mediaPlayer() else music.mediaPlayer()
        if (player === sessionPlayer && mediaSession != null) return
        releaseSession()
        player ?: return
        mediaSession = MediaSession.Builder(context, player)
            .setId("m6-" + UUID.randomUUID())
            .setCallback(object : MediaSession.Callback {
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                    if (event.action != KeyEvent.ACTION_DOWN) return false
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            RadioLog.d("media: session next source=" + source)
                            PlaybackRouter.next()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            RadioLog.d("media: session prev source=" + source)
                            PlaybackRouter.prev()
                            return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                            RadioLog.d("media: session play_pause")
                            playPause()
                            return true
                        }
                    }
                    return false
                }
            })
            .build()
        sessionPlayer = player
    }

    fun logSessionState(where: String) {
        val current = if (source == 1) radio.mediaPlayer() else music.mediaPlayer()
        RadioLog.d(
            "media: session@" + where + " exists=" + (mediaSession != null) +
                " same=" + (sessionPlayer === current) + " source=" + source
        )
    }

    fun releaseSession() {
        mediaSession?.release()
        mediaSession = null
        sessionPlayer = null
    }

    fun release() {
        released = true
        releaseSession()
    }

    private companion object {
        const val WAVE_TAIL_TRACKS = 5
    }
}
