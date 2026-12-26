package com.haval.yamlauncher

import android.app.Activity
import android.widget.Toast

class MusicActions(
    private val activity: Activity,
    private val pc: PlayerController,
    private val tasks: TaskScope,
    private val palette: () -> Palette,
    private val render: () -> Unit,
    private val applyStationView: (FmStation) -> Unit,
    private val refreshLikeIcon: () -> Unit,
    private val updateTrackLikeIcon: () -> Unit
) {

    private var loading = false
    var waveTuning: WaveTuning = SettingsStore.waveTuning(activity)
        private set

    private fun requireToken(): String? {
        val token = YandexAuth.token(activity)
        if (token.isNullOrBlank()) {
            Toast.makeText(activity, "Войдите в Яндекс Музыку: Настройки → Система", Toast.LENGTH_LONG).show()
            return null
        }
        return token
    }

    fun playWave() {
        val token = requireToken() ?: return
        if (loading) return
        loading = true
        Toast.makeText(activity, "Загружаю волну…", Toast.LENGTH_SHORT).show()
        tasks.launch {
            val page = YandexMusic.wave(token, null)
            activity.runOnUiThread {
                loading = false
                if (page == null || page.tracks.isEmpty()) {
                    Toast.makeText(activity, "Волна не загрузилась", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                pc.startMusic("wave", page.tracks, token, wave = true)
            }
        }
    }

    fun playLiked() {
        val player = pc.music
        if (pc.musicOrigin == "likes" && player.hasQueue()) {
            player.toggle()
            return
        }
        val token = requireToken() ?: return

        if (loading) return
        loading = true
        Toast.makeText(activity, "Загружаю «Мне нравится»…", Toast.LENGTH_SHORT).show()
        tasks.launch {
            val tracks = pc.loadLikes(token, force = true)
            activity.runOnUiThread {
                loading = false
                if (tracks.isEmpty()) {
                    Toast.makeText(activity, "В «Мне нравится» пока пусто", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                pc.startMusic("likes", tracks, token, wave = false)
            }
        }
    }

    fun showLikesList() {
        val token = requireToken() ?: return
        val dialog = ChooserDialog(activity, palette(), "Мне нравится")
        dialog.show()

        tasks.launch {
            val tracks = pc.loadLikes(token, force = true)
            activity.runOnUiThread {
                if (!dialog.isShowing()) return@runOnUiThread
                if (tracks.isEmpty()) {
                    dialog.showEmpty("В «Мне нравится» пока пусто")
                } else {
                    fillLikesDialog(dialog, tracks)
                }
            }
        }
    }

    private fun fillLikesDialog(dialog: ChooserDialog, tracks: List<YmTrack>) {
        dialog.setGridItems(
            tracks.map { ChooserItem(it.title.ifBlank { it.artist }, it.coverUrl, it.id, it.artist) }
        ) { index ->
            dialog.dismiss()
            playLikedFrom(tracks[index])
        }
    }

    private fun playLikedFrom(track: YmTrack) {
        val token = YandexAuth.token(activity) ?: return
        val tracks = pc.likesCache.ifEmpty { listOf(track) }
        pc.startMusic("likes", tracks, token, wave = false, trackId = track.id)
    }

    fun showPlaylists() {
        val token = requireToken() ?: return
        val dialog = ChooserDialog(activity, palette(), "Плейлисты")
        dialog.show()

        var shown = pc.playlistsCache
        if (shown.isEmpty()) {
            shown = PlaylistsStore.load(activity)
            if (shown.isNotEmpty()) pc.playlistsCache = shown
        }
        if (shown.isNotEmpty()) {
            fillPlaylistsDialog(dialog, shown)
        }

        tasks.launch {
            val fresh = pc.loadPlaylists(token)
            activity.runOnUiThread {
                if (!dialog.isShowing()) return@runOnUiThread
                if (fresh.isNotEmpty()) {
                    fillPlaylistsDialog(dialog, fresh)
                } else if (shown.isEmpty()) {
                    dialog.showEmpty("Плейлистов нет")
                }
            }
        }
    }

    private fun fillPlaylistsDialog(dialog: ChooserDialog, playlists: List<YmPlaylist>) {
        dialog.setGridItems(
            playlists.map {
                ChooserItem(it.title.ifBlank { "Плейлист" }, it.coverUrl, it.kind, tracksLabel(it.trackCount))
            }
        ) { index ->
            dialog.dismiss()
            playPlaylist(playlists[index])
        }
    }

    private fun tracksLabel(count: Int): String {
        val mod10 = count % 10
        val mod100 = count % 100
        val word = when {
            mod10 == 1 && mod100 != 11 -> "трек"
            mod10 in 2..4 && mod100 !in 12..14 -> "трека"
            else -> "треков"
        }
        return "$count $word"
    }

    private fun playPlaylist(playlist: YmPlaylist) {
        val token = requireToken() ?: return
        Toast.makeText(activity, "Загружаю «${playlist.title}»…", Toast.LENGTH_SHORT).show()
        tasks.launch {
            val uid = pc.ensureUid(token)
            val tracks = if (uid == null) emptyList() else YandexMusic.playlistTracks(token, uid, playlist.kind)
            pc.loadLikes(token, force = true)
            activity.runOnUiThread {
                if (tracks.isEmpty()) {
                    Toast.makeText(activity, "Не удалось загрузить плейлист", Toast.LENGTH_SHORT).show()
                } else {
                    pc.startMusic("playlist", tracks, token, wave = false)
                }
            }
        }
    }

    fun startSearchQueue(tracks: List<YmTrack>, trackId: String) {
        val token = YandexAuth.token(activity) ?: return
        pc.startMusic("search", tracks, token, wave = false, trackId = trackId)
        pc.savePlaybackState(0L)
    }

    fun sendWaveFeedback(type: String, track: YmTrack, playedSeconds: Double?) {
        if (track.batchId == null) return
        val token = YandexAuth.token(activity) ?: return
        tasks.launch { YandexMusic.feedback(token, type, track, playedSeconds) }
    }

    fun toggleTrackLike() {
        val token = requireToken() ?: return
        val track = pc.musicTrack ?: run {
            Toast.makeText(activity, "Сейчас ничего не играет", Toast.LENGTH_SHORT).show()
            return
        }
        val wasLiked = pc.isLiked(track)
        tasks.launch {
            val uid = pc.ensureUid(token)
            val ok = uid != null && YandexMusic.setLiked(token, uid, track.id, !wasLiked)
            activity.runOnUiThread {
                if (!ok) {
                    Toast.makeText(activity, "Не удалось изменить лайк", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                pc.applyLike(track, !wasLiked)
                updateTrackLikeIcon()
                Toast.makeText(
                    activity,
                    if (wasLiked) "Убрано из «Мне нравится»" else "Добавлено в «Мне нравится»",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun showWaveSettings() {
        WaveTuneDialog(activity, palette(), waveTuning) { tuning ->
            waveTuning = tuning
            SettingsStore.setWaveTuning(activity, tuning)
            val token = YandexAuth.token(activity)
            if (token != null) {
                tasks.launch {
                    val ok = YandexMusic.saveWaveSettings(token, tuning)
                    if (!ok) activity.runOnUiThread {
                        Toast.makeText(activity, "Не удалось сохранить настройки волны", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (pc.waveActive) playWave()
        }.show()
    }

    fun showStations() {
        val chooser = ChooserDialog(activity, palette(), "Радиостанции")
        chooser.show()
        tasks.launch {
            val stations = FmPlayApi.stations()
            activity.runOnUiThread {
                if (stations.isEmpty()) {
                    chooser.showEmpty("Не удалось загрузить станции")
                } else {
                    chooser.favoriteIds = FavoritesStore.ids(activity)
                    chooser.onFavoriteToggle = { id ->
                        val now = FavoritesStore.toggle(activity, id)
                        syncRadioListOrigin()
                        refreshLikeIcon()
                        now
                    }
                    chooser.setItems(stations.map { ChooserItem(it.name, it.logoUrl, it.id) }) { index ->
                        chooser.dismiss()
                        playStation(stations[index], PlaybackStore.LIST_ALL)
                    }
                }
            }
        }
    }

    fun playStation(st: FmStation, origin: String = PlaybackStore.LIST_ALL) {
        RadioLog.d("playStation: " + st.id + " " + st.name + " " + st.streamUrl)
        pc.source = 1
        pc.radioListOrigin = if (origin == PlaybackStore.LIST_FAVORITES) PlaybackStore.LIST_FAVORITES else PlaybackStore.LIST_ALL
        pc.music.pause()
        pc.radio.play(st)
        render()
        applyStationView(st)
        pc.savePlaybackState()
    }

    private fun syncRadioListOrigin() {
        if (pc.radioListOrigin != PlaybackStore.LIST_FAVORITES) return
        val favorites = FavoritesStore.ids(activity)
        val current = pc.radio.currentStation()
        if (favorites.isEmpty() || current == null || current.id !in favorites) {
            pc.radioListOrigin = PlaybackStore.LIST_ALL
            pc.savePlaybackState()
        }
    }

    fun showFavorites() {
        val chooser = ChooserDialog(activity, palette(), "Мне нравится")
        chooser.show()
        val app = activity
        tasks.launch {
            val stations = FmPlayApi.stations().filter { FavoritesStore.isFavorite(app, it.id) }
            activity.runOnUiThread {
                if (stations.isEmpty()) {
                    chooser.showEmpty("Пока нет избранных станций")
                } else {
                    chooser.favoriteIds = FavoritesStore.ids(app)
                    chooser.onFavoriteToggle = { id ->
                        val now = FavoritesStore.toggle(app, id)
                        syncRadioListOrigin()
                        refreshLikeIcon()
                        now
                    }
                    chooser.setItems(stations.map { ChooserItem(it.name, it.logoUrl, it.id) }) { index ->
                        chooser.dismiss()
                        playStation(stations[index], PlaybackStore.LIST_FAVORITES)
                    }
                }
            }
        }
    }

    fun playRandomStation(favoritesOnly: Boolean) {
        tasks.launch {
            val all = FmPlayApi.stations()
            val list = if (favoritesOnly) all.filter { FavoritesStore.isFavorite(activity, it.id) } else all
            if (list.isEmpty()) {
                activity.runOnUiThread { Toast.makeText(activity, "Нет станций", Toast.LENGTH_SHORT).show() }
                return@launch
            }
            val station = list.random()
            activity.runOnUiThread {
                playStation(
                    station,
                    if (favoritesOnly) PlaybackStore.LIST_FAVORITES else PlaybackStore.LIST_ALL
                )
            }
        }
    }

    fun playRandomPlaylist() {
        val token = requireToken() ?: return
        tasks.launch {
            val list = pc.loadPlaylists(token)
            if (list.isEmpty()) {
                activity.runOnUiThread {
                    Toast.makeText(activity, "Плейлисты не загрузились", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val playlist = list.random()
            activity.runOnUiThread { playPlaylist(playlist) }
        }
    }

    fun toggleLikeCurrent() {
        if (pc.source == 1) {
            val station = pc.radio.currentStation() ?: return
            FavoritesStore.toggle(activity, station.id)
            syncRadioListOrigin()
            refreshLikeIcon()
        } else {
            toggleTrackLike()
        }
    }

    fun switchStation(delta: Int) {
        val player = pc.radio
        val current = player.currentStation() ?: return
        tasks.launch {
            val stations = FmPlayApi.stations()
            if (stations.isEmpty()) return@launch
            val favoritesIds = FavoritesStore.ids(activity)
            val favorites = stations.filter { it.id in favoritesIds }
            val useFavorites = pc.radioListOrigin == PlaybackStore.LIST_FAVORITES &&
                favorites.isNotEmpty() &&
                favorites.any { it.id == current.id }
            val list = if (useFavorites) favorites else stations
            val nextOrigin = if (useFavorites) PlaybackStore.LIST_FAVORITES else PlaybackStore.LIST_ALL
            if (list.size <= 1) {
                if (pc.radioListOrigin != nextOrigin) {
                    activity.runOnUiThread {
                        pc.radioListOrigin = nextOrigin
                        pc.savePlaybackState()
                    }
                }
                return@launch
            }
            val index = list.indexOfFirst { it.id == current.id }
            if (index < 0) {
                activity.runOnUiThread {
                    pc.radioListOrigin = nextOrigin
                    pc.savePlaybackState()
                }
                return@launch
            }
            val next = list[(index + delta + list.size) % list.size]
            activity.runOnUiThread { playStation(next, nextOrigin) }
        }
    }
}
