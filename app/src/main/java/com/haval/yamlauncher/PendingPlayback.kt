package com.haval.yamlauncher

object PendingPlayback {
    private var tracks: List<YmTrack> = emptyList()
    private var trackId: String? = null

    fun set(items: List<YmTrack>, id: String) {
        tracks = items
        trackId = id
    }

    fun take(): Pair<List<YmTrack>, String>? {
        val id = trackId ?: return null
        if (tracks.isEmpty()) return null
        val result = tracks to id
        tracks = emptyList()
        trackId = null
        return result
    }
}
