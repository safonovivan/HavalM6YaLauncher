package com.haval.yamlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PlaylistsStore {
    private const val FILE = "playlists.json"

    fun load(context: Context): List<YmPlaylist> = try {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) emptyList() else {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val kind = item.optString("kind")
                if (kind.isBlank()) return@mapNotNull null
                YmPlaylist(
                    kind = kind,
                    title = item.optString("title"),
                    trackCount = item.optInt("trackCount"),
                    coverUrl = item.optString("coverUrl").takeIf { it.isNotBlank() }
                )
            }
        }
    } catch (t: Throwable) {
        emptyList()
    }

    fun save(context: Context, playlists: List<YmPlaylist>) {
        try {
            val array = JSONArray()
            playlists.forEach { playlist ->
                array.put(JSONObject().apply {
                    put("kind", playlist.kind)
                    put("title", playlist.title)
                    put("trackCount", playlist.trackCount)
                    put("coverUrl", playlist.coverUrl ?: "")
                })
            }
            File(context.filesDir, FILE).writeText(array.toString())
        } catch (t: Throwable) {
        }
    }
}
