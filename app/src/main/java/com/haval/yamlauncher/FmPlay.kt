package com.haval.yamlauncher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class FmStation(
    val id: String,
    val name: String,
    val logoUrl: String,
    val streamUrl: String
)

object FmPlayApi {
    private const val STATIONS_URL = "https://fmplay.ru/stations_mobile.php"
    private const val IMAGE_BASE = "https://fmplay.ru/"

    @Volatile
    private var cache: List<FmStation>? = null

    private fun get(url: String): String? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        if (connection.responseCode == 200) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            null
        }
    } catch (t: Throwable) {
        null
    }

    fun stations(): List<FmStation> {
        cache?.let { return it }
        val body = get(STATIONS_URL) ?: return emptyList()
        val result = ArrayList<FmStation>()
        try {
            val json = JSONObject(body)
            val keys = json.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val o = json.optJSONObject(id) ?: continue
                val name = o.optString("name", id)
                val logo = o.optString("logo", "")
                var stream = o.optString("url_hi", "")
                if (stream.isBlank()) stream = o.optString("url_low", "")
                if (stream.isBlank()) stream = o.optString("url", "")
                if (stream.isBlank()) continue

                val logoUrl = when {
                    logo.startsWith("http") -> logo.replace("http://", "https://")
                    logo.isBlank() -> ""
                    else -> IMAGE_BASE + logo
                }
                result.add(FmStation(id, name, logoUrl, stream))
            }
        } catch (t: Throwable) {
            return emptyList()
        }
        result.sortBy { it.name.lowercase() }
        cache = result
        return result
    }


}

class FmPlayPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var exo: ExoPlayer? = null
    private var station: FmStation? = null
    private var desired = false
    private var effectSession = 0
    private var effectSessionOpen = false
    private var announceOnStart = false
    private var ourPause = false
    private var externalPaused = false

    var onPlayingChanged: ((Boolean) -> Unit)? = null

    fun mediaPlayer(): androidx.media3.common.Player? = exo

    fun isPlaying(): Boolean = exo?.isPlaying == true

    fun wantsPlayback(): Boolean = desired

    fun currentStation(): FmStation? = station

    fun restore(st: FmStation) {
        station = st
    }

    fun play(st: FmStation) {
        val player = ensurePlayer()
        station = st
        desired = true
        ourPause = false
        externalPaused = false
        player.setMediaItem(MediaItem.fromUri(st.streamUrl))
        player.prepare()
        player.playWhenReady = true
    }

    fun toggle() {
        val player = exo
        if (player == null) {
            station?.let { play(it) }
            return
        }
        RadioLog.d("toggle: playing=" + player.isPlaying + " state=" + player.playbackState)
        if (player.isPlaying) pause() else resume()
    }

    fun pause() {
        RadioLog.d("pause")
        desired = false
        ourPause = if (exo?.isPlaying == true) true else false
        externalPaused = false
        exo?.pause()
    }

    fun resume() {
        val st = station ?: return
        val player = exo
        if (player == null) {
            play(st)
            return
        }
        RadioLog.d("resume")
        desired = true
        player.play()
    }



    fun release() {
        desired = false
        closeEffectSession()
        exo?.release()
        exo = null
    }

    private fun openEffectSession() {
        val session = try {
            exo?.audioSessionId ?: 0
        } catch (t: Throwable) {
            0
        }
        if (session <= 0) return
        if (effectSessionOpen && session == effectSession) return
        if (effectSessionOpen) closeEffectSession()
        effectSession = session
        effectSessionOpen = true
        try {
            appContext.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            })
            RadioLog.d("fx radio OPENED " + session)
        } catch (t: Throwable) {
            RadioLog.d("fx radio open: " + t.message)
        }
    }

    private fun closeEffectSession() {
        if (!effectSessionOpen) return
        effectSessionOpen = false
        val session = effectSession
        try {
            appContext.sendBroadcast(Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
            })
            RadioLog.d("fx radio CLOSED " + session)
        } catch (t: Throwable) {
            RadioLog.d("fx radio close: " + t.message)
        }
    }

    fun dropEffectSession() {
        announceOnStart = false
        closeEffectSession()
    }

    fun refreshEffectSession() {
        announceOnStart = true
    }

    private fun ensurePlayer(): ExoPlayer {
        exo?.let { return it }
        val player = ExoPlayer.Builder(appContext).build()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (announceOnStart) {
                        announceOnStart = false
                        closeEffectSession()
                    }
                    if (externalPaused) {
                        externalPaused = false
                        closeEffectSession()
                        openEffectSession()
                        RadioLog.d("fx radio REOPEN after external pause")
                    } else {
                        openEffectSession()
                    }
                } else {
                    if (ourPause) {
                        ourPause = false
                    } else if (player.playbackState == androidx.media3.common.Player.STATE_READY) {
                        externalPaused = true
                    }
                }
                onPlayingChanged?.invoke(isPlaying)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                RadioLog.d("player error: " + error.errorCodeName + " / " + error.message)
                handler.postDelayed({
                    if (station != null) {
                        exo?.prepare()
                        exo?.play()
                    }
                }, 2500L)
            }
        })
        exo = player
        return player
    }


}

object ImageCache {
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val io = Executors.newFixedThreadPool(2)
    private val handler = Handler(Looper.getMainLooper())
    private val inFlight = HashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private val pending = LinkedHashMap<String, MutableList<(Bitmap?) -> Unit>>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var networkWatcher: ConnectivityManager.NetworkCallback? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        watchNetwork()
    }

    fun load(url: String?, onBitmap: (Bitmap?) -> Unit) {
        if (url.isNullOrBlank()) {
            onBitmap(null)
            return
        }
        cache.get(url)?.let {
            onBitmap(it)
            return
        }
        synchronized(this) {
            pending.remove(url)
            val running = inFlight[url]
            if (running != null) {
                running.add(onBitmap)
                return
            }
            inFlight[url] = mutableListOf(onBitmap)
        }
        fetch(url)
    }

    fun retryPending() {
        handler.post { retryPendingUrls("ui") }
    }

    private fun fetch(url: String) {
        io.execute {
            val bitmap = try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } catch (t: Throwable) {
                null
            }
            handler.post {
                val callbacks = synchronized(this) { inFlight.remove(url) } ?: return@post
                if (bitmap != null) {
                    cache.put(url, bitmap)
                    RadioLog.d("cover ok: " + host(url))
                    callbacks.forEach { it(bitmap) }
                    return@post
                }
                RadioLog.d("cover failed: " + host(url))
                callbacks.forEach { it(null) }
                synchronized(this) { pending[url] = callbacks }
                watchNetwork()
            }
        }
    }

    private fun watchNetwork() {
        if (networkWatcher != null) return
        val context = appContext ?: return
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val watcher = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handler.post { retryPendingUrls("net") }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                handler.post { retryPendingUrls("validated") }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                handler.post { retryPendingUrls("link") }
            }
        }
        networkWatcher = watcher
        try {
            manager.registerDefaultNetworkCallback(watcher)
        } catch (t: Throwable) {
            networkWatcher = null
        }
    }

    private fun retryPendingUrls(reason: String) {
        val urls = synchronized(this) { pending.keys.toList() }
        urls.forEach { url ->
            val callbacks = synchronized(this) { pending.remove(url) } ?: return@forEach
            RadioLog.d("cover retry: " + host(url) + " " + reason)
            var start = false
            synchronized(this) {
                val running = inFlight[url]
                if (running != null) {
                    running.addAll(callbacks)
                } else {
                    inFlight[url] = callbacks
                    start = true
                }
            }
            if (start) fetch(url)
        }
    }

    private fun host(url: String): String = url.substringAfter("//").substringBefore("/")
}
