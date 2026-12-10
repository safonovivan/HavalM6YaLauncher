package com.haval.yamlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object LikesStore {
    private const val FILE = "likes.json"

    fun load(context: Context): List<YmTrack> = try {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) emptyList() else {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id")
                if (id.isBlank()) return@mapNotNull null
                YmTrack(
                    id = id,
                    albumId = item.optString("albumId").takeIf { it.isNotBlank() },
                    title = item.optString("title"),
                    artist = item.optString("artist"),
                    durationMs = item.optLong("durationMs"),
                    coverUrl = item.optString("coverUrl").takeIf { it.isNotBlank() },
                    liked = true
                )
            }
        }
    } catch (t: Throwable) {
        emptyList()
    }

    fun save(context: Context, tracks: List<YmTrack>) {
        try {
            val array = JSONArray()
            tracks.forEach { track ->
                array.put(JSONObject().apply {
                    put("id", track.id)
                    put("albumId", track.albumId ?: "")
                    put("title", track.title)
                    put("artist", track.artist)
                    put("durationMs", track.durationMs)
                    put("coverUrl", track.coverUrl ?: "")
                })
            }
            File(context.filesDir, FILE).writeText(array.toString())
        } catch (t: Throwable) {
        }
    }
}
