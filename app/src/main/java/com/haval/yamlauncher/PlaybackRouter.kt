package com.haval.yamlauncher

object PlaybackRouter {
    enum class Source { MUSIC, RADIO, M6_RADIO, OTHER }

    @Volatile
    private var lastActive: Source? = null

    fun noteActive(source: Source) {
        lastActive = source
    }

    fun next(): Boolean = dispatch(1)

    fun prev(): Boolean = dispatch(-1)

    private fun dispatch(delta: Int): Boolean {
        val source = activeSource() ?: return false
        lastActive = source
        when (source) {
            Source.MUSIC, Source.RADIO -> {
                val pc = PlayerHub.controller ?: return false
                if (delta > 0) pc.next() else pc.prev()
            }
            Source.M6_RADIO -> M6Radio.step(delta)
            Source.OTHER -> {
                val media = M6OtherHub.media() ?: return false
                if (delta > 0) media.next() else media.prev()
            }
        }
        return true
    }

    private fun activeSource(): Source? {
        val active = ArrayList<Source>(4)
        val pc = PlayerHub.controller
        if (pc?.music?.isPlaying() == true) active.add(Source.MUSIC)
        if (pc?.radio?.isPlaying() == true) active.add(Source.RADIO)
        if (M6Radio.isActive()) active.add(Source.M6_RADIO)
        if (M6OtherHub.media()?.isSelectedPlaying() == true) active.add(Source.OTHER)
        if (active.isEmpty()) return null
        if (active.size == 1) return active[0]
        lastActive?.takeIf { it in active }?.let { return it }
        return active[0]
    }
}
