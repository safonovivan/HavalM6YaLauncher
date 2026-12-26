package com.haval.yamlauncher

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.view.KeyEvent

class M6OtherMedia(
    private val context: Context,
    private val onChanged: () -> Unit
) {
    class Item(
        val pkg: String,
        val label: String,
        val icon: android.graphics.drawable.Drawable?,
        val title: String,
        val artist: String,
        val playing: Boolean,
        val artwork: Bitmap?
    )

    private var controllers: List<MediaController> = emptyList()
    private var selected: MediaController? = null
    private var callback: MediaController.Callback? = null
    private val labels = HashMap<String, String>()
    private val icons = HashMap<String, android.graphics.drawable.Drawable?>()

    private val connectionListener: () -> Unit = { refresh() }

    fun start() {
        MediaNotificationListener.addListener(connectionListener)
        refresh()
    }

    fun stop() {
        MediaNotificationListener.removeListener(connectionListener)
        detach()
    }

    fun hasAccess(): Boolean = MediaNotificationListener.isConnected()

    fun refresh() {
        val sessions = MediaNotificationListener.instance?.sessions().orEmpty()
            .filter { isForeign(it.packageName ?: "") }
        controllers = sessions
        val current = selected
        val alive = current != null && sessions.any { it.sessionToken == current.sessionToken }
        if (!alive) {
            val playing = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            attach(playing ?: sessions.firstOrNull())
        }
        onChanged()
    }

    private fun isForeign(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        if (pkg == context.packageName) return false
        if (pkg == "com.haval.canpanel" || pkg == "com.haval.floating") return false
        if (pkg == "com.android.systemui" || pkg == "android") return false
        if (pkg == "com.adayo.ora.radio") return false
        return true
    }

    fun items(): List<Item> = controllers.map { item(it) }

    fun selectedItem(): Item? = selected?.let { item(it) }

    fun select(pkg: String) {
        val target = controllers.firstOrNull { it.packageName == pkg } ?: return
        if (target.sessionToken == selected?.sessionToken) return
        attach(target)
        onChanged()
    }

    fun isSelectedPlaying(): Boolean = try {
        selected?.playbackState?.state == PlaybackState.STATE_PLAYING
    } catch (t: Throwable) {
        false
    }

    fun toggle() {
        val c = selected ?: return
        try {
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                c.transportControls.pause()
            } else {
                c.transportControls.play()
                PlaybackRouter.noteActive(PlaybackRouter.Source.OTHER)
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 other toggle: " + t.javaClass.simpleName)
        }
    }

    fun playSelected(): Boolean {
        val c = selected ?: return false
        return try {
            c.transportControls.play()
            PlaybackRouter.noteActive(PlaybackRouter.Source.OTHER)
            true
        } catch (t: Throwable) {
            RadioLog.d("m6 other play: " + t.javaClass.simpleName)
            false
        }
    }

    fun pauseIfPlaying(): Boolean {
        val c = selected ?: return false
        return try {
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                c.transportControls.pause()
                true
            } else {
                false
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 other pause: " + t.javaClass.simpleName)
            false
        }
    }

    fun prev() {
        val c = selected ?: return
        try {
            val actions = c.playbackState?.actions ?: 0L
            if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) {
                c.transportControls.skipToPrevious()
            } else {
                sendKey(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
        } catch (t: Throwable) {
            sendKey(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun next() {
        val c = selected ?: return
        try {
            val actions = c.playbackState?.actions ?: 0L
            if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) {
                c.transportControls.skipToNext()
            } else {
                sendKey(c, KeyEvent.KEYCODE_MEDIA_NEXT)
            }
        } catch (t: Throwable) {
            sendKey(c, KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    private fun sendKey(c: MediaController, keyCode: Int) {
        try {
            c.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            c.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (t: Throwable) {
            RadioLog.d("m6 other key " + keyCode + ": " + t.javaClass.simpleName)
        }
    }

    private fun attach(target: MediaController?) {
        detach()
        selected = target ?: return
        val cb = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) = onChanged()

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                if (state?.state == PlaybackState.STATE_PLAYING) {
                    PlaybackRouter.noteActive(PlaybackRouter.Source.OTHER)
                }
                onChanged()
            }

            override fun onSessionDestroyed() {
                selected = null
                refresh()
            }
        }
        callback = cb
        try {
            target.registerCallback(cb)
        } catch (t: Throwable) {
            RadioLog.d("m6 other callback: " + t.javaClass.simpleName)
        }
    }

    private fun detach() {
        val c = selected
        val cb = callback
        if (c != null && cb != null) {
            try {
                c.unregisterCallback(cb)
            } catch (t: Throwable) {
            }
        }
        callback = null
    }

    private fun item(c: MediaController): Item {
        val pkg = c.packageName ?: ""
        val label = labels.getOrPut(pkg) {
            try {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (t: Throwable) {
                pkg
            }
        }
        val icon = if (icons.containsKey(pkg)) icons[pkg] else try {
            context.packageManager.getApplicationIcon(pkg).also { icons[pkg] = it }
        } catch (t: Throwable) {
            icons[pkg] = null
            null
        }
        val metadata = try {
            c.metadata
        } catch (t: Throwable) {
            null
        }
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val playing = try {
            c.playbackState?.state == PlaybackState.STATE_PLAYING
        } catch (t: Throwable) {
            false
        }
        val artwork = try {
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        } catch (t: Throwable) {
            null
        }
        return Item(pkg, label, icon, title, artist, playing, artwork)
    }
}
