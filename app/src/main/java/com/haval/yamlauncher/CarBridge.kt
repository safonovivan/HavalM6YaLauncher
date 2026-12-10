package com.haval.yamlauncher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

class CarBridge(
    private val activity: Activity,
    private val pc: PlayerController,
    private val lastValues: () -> CarValues?
) {

    var musicUi: MusicActions? = null

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getStringExtra("cmd")) {
                "play_pause" -> pc.playPause()
                "source_music" -> pc.switchSource(0)
                "source_radio" -> pc.switchSource(1)
                "radio_stations" -> musicUi?.playRandomStation(false)
                "radio_favorites" -> musicUi?.playRandomStation(true)
                "music_wave" -> musicUi?.playWave()
                "music_liked" -> musicUi?.playLiked()
                "music_playlist" -> musicUi?.playRandomPlaylist()
                "like" -> musicUi?.toggleLikeCurrent()
                "state_request" -> {
                    lastValues()?.let { broadcastCan(it) }
                    publishNowPlaying()
                }
            }
        }
    }

    fun register() {
        activity.registerReceiver(controlReceiver, IntentFilter(ACTION_CONTROL))
    }

    fun unregister() {
        try {
            activity.unregisterReceiver(controlReceiver)
        } catch (t: Throwable) {
        }
    }

    fun broadcastCan(values: CarValues) {
        try {
            activity.sendBroadcast(
                Intent("com.haval.candata").apply {
                    setPackage(PANEL_PACKAGE)
                    putExtra("speed", values.speed ?: -1)
                    putExtra("coolant", values.coolant ?: -1)
                    putExtra("transmission", values.transmission ?: Int.MIN_VALUE)
                    putExtra("outside", values.outside ?: Int.MIN_VALUE)
                    putExtra("volt", McuVoltage.volts().toFloat())
                    putExtra("gear", values.gear.orEmpty())
                    putExtra("manual", SettingsStore.manualTransmission(activity))
                }
            )
        } catch (t: Throwable) {
            RadioLog.d("can broadcast: " + t.message)
        }
    }

    fun publishNowPlaying() {
        try {
            val isRadio = pc.source == 1
            val station = if (isRadio) pc.radio.currentStation() else null
            val track = if (isRadio) null else pc.musicTrack
            val title = when {
                isRadio -> station?.name.orEmpty()
                track == null -> ""
                track.title.isNotBlank() -> track.title
                else -> track.artist
            }
            val artist = if (isRadio) "" else track?.artist.orEmpty()
            val cover = if (isRadio) station?.logoUrl.orEmpty() else track?.coverUrl.orEmpty()
            val playing = if (isRadio) pc.radio.isPlaying() else pc.music.isPlaying()
            val liked = if (isRadio) {
                station != null && FavoritesStore.isFavorite(activity, station.id)
            } else {
                pc.isLiked(track)
            }
            activity.sendBroadcast(
                Intent("com.haval.nowplaying").apply {
                    setPackage(PANEL_PACKAGE)
                    putExtra("title", title)
                    putExtra("artist", artist)
                    putExtra("cover", cover)
                    putExtra("source", pc.source)
                    putExtra("playing", playing)
                    putExtra("liked", liked)
                }
            )
        } catch (t: Throwable) {
            RadioLog.d("track broadcast: " + t.message)
        }
    }

    companion object {
        private const val ACTION_CONTROL = "com.haval.control"
        private const val PANEL_PACKAGE = "com.haval.canpanel"
    }
}
