package com.haval.yamlauncher

import android.content.Context

object M6OtherHub {
    @Volatile
    private var media: M6OtherMedia? = null
    private val listeners = LinkedHashSet<() -> Unit>()
    private val changed: () -> Unit = { listeners.toList().forEach { it() } }

    fun init(context: Context): M6OtherMedia {
        media?.let { return it }
        synchronized(this) {
            media?.let { return it }
            val instance = M6OtherMedia(context.applicationContext) { changed() }
            instance.start()
            media = instance
            return instance
        }
    }

    fun media(): M6OtherMedia? = media

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }
}
