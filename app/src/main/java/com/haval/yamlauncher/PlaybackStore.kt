package com.haval.yamlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PlaybackStore {
    private const val FILE = "playback.json"

    const val LIST_ALL = "all"
    const val LIST_FAVORITES = "favorites"

    data class RadioState(val id: String, val name: String, val logoUrl: String, val streamUrl: String)

    data class MusicState(
        val origin: String,
        val tracks: List<YmTrack>,
        val index: Int,
        val positionMs: Long
    )

    data class State(val source: Int, val radio: RadioState?, val music: MusicState?, val radioList: String = LIST_ALL)

    fun load(context: Context): State? = try {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) null else {
            val root = JSONObject(file.readText())

            val radioJson = root.optJSONObject("radio")
            val radio = radioJson?.let {
                val id = it.optString("id")
                if (id.isBlank()) null else RadioState(
                    id,
                    it.optString("name"),
                    it.optString("logoUrl"),
                    it.optString("streamUrl")
                )
            }

            val musicJson = root.optJSONObject("music")
            val music = musicJson?.let {
                val array = it.optJSONArray("tracks") ?: JSONArray()
                val tracks = (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val id = item.optString("id")
                    if (id.isBlank()) return@mapNotNull null
                    YmTrack(
                        id = id,
                        albumId = item.optString("albumId").takeIf { value -> value.isNotBlank() },
                        title = item.optString("title"),
                        artist = item.optString("artist"),
                        durationMs = item.optLong("durationMs"),
                        coverUrl = item.optString("coverUrl").takeIf { value -> value.isNotBlank() },
                        batchId = item.optString("batchId").takeIf { value -> value.isNotBlank() },
                        liked = if (item.has("liked")) item.optBoolean("liked") else null
                    )
                }
                MusicState(
                    it.optString("origin", "wave"),
                    tracks,
                    it.optInt("index"),
                    it.optLong("positionMs")
                )
            }

            if (radio == null && (music == null || music.tracks.isEmpty())) {
                null
            } else {
                val list = root.optString("radio_list", LIST_ALL)
                State(root.optInt("source", 0), radio, music, if (list == LIST_FAVORITES) LIST_FAVORITES else LIST_ALL)
            }
        }
    } catch (t: Throwable) {
        null
    }

    fun save(context: Context, state: State) {
        try {
            val root = JSONObject()
            root.put("source", state.source)
            root.put("radio_list", state.radioList)

            state.radio?.let { radio ->
                root.put("radio", JSONObject().apply {
                    put("id", radio.id)
                    put("name", radio.name)
                    put("logoUrl", radio.logoUrl)
                    put("streamUrl", radio.streamUrl)
                })
            }

            state.music?.let { music ->
                val array = JSONArray()
                music.tracks.forEach { track ->
                    array.put(JSONObject().apply {
                        put("id", track.id)
                        put("albumId", track.albumId ?: "")
                        put("title", track.title)
                        put("artist", track.artist)
                        put("durationMs", track.durationMs)
                        put("coverUrl", track.coverUrl ?: "")
                        put("batchId", track.batchId ?: "")
                        track.liked?.let { put("liked", it) }
                    })
                }
                root.put("music", JSONObject().apply {
                    put("origin", music.origin)
                    put("index", music.index)
                    put("positionMs", music.positionMs)
                    put("tracks", array)
                })
            }

            File(context.filesDir, FILE).writeText(root.toString())
        } catch (t: Throwable) {
        }
    }
}
