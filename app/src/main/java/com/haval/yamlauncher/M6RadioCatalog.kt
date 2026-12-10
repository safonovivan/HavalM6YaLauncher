package com.haval.yamlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors

object M6RadioCatalog {
    data class Station(val name: String, val logoId: Long)

    private const val CACHE_BYTES = 4 * 1024 * 1024

    @Volatile
    var city: String? = null
        private set

    @Volatile
    var rows = 0
        private set

    @Volatile
    private var stations: Map<Int, Station> = emptyMap()

    @Volatile
    private var ambiguous: Set<Int> = emptySet()

    @Volatile
    private var loaded = false

    private val listeners = LinkedHashSet<() -> Unit>()

    private val main = Handler(Looper.getMainLooper())

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "M6RadioLogo").apply { isDaemon = true }
    }

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private var started = false

    fun init(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        city = M6StationStore.city(app)
        M6RadioDb.addListener { load() }
    }

    fun setCity(value: String?) {
        city = value
        load()
    }

    fun resolve(freqKhz: Int): Station? {
        if (ambiguous.contains(freqKhz)) return null
        return stations[freqKhz]
    }

    fun logoAsync(id: Long, size: Int, onReady: (Bitmap?) -> Unit) {
        if (size <= 0) {
            onReady(null)
            return
        }
        val key = id.toString() + "@" + size
        cache.get(key)?.let {
            onReady(it)
            return
        }
        executor.execute {
            val bitmap = loadLogo(id, size)
            if (bitmap != null) cache.put(key, bitmap)
            main.post { onReady(bitmap) }
        }
    }

    @Synchronized
    fun addListener(listener: () -> Unit) {
        if (loaded) {
            listener()
            return
        }
        listeners.add(listener)
    }

    @Synchronized
    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun load() {
        val selected = city
        val db = M6RadioDb.db()
        if (selected == null || db == null) {
            stations = emptyMap()
            ambiguous = emptySet()
            rows = 0
            loaded = true
            RadioLog.d("m6 catalog city=" + (selected ?: "-") + " rows=0")
            notifyListeners()
            return
        }
        val map = HashMap<Int, Station>()
        val duplicates = HashSet<Int>()
        try {
            db.rawQuery(
                "SELECT s.name, l.id, b.frequency FROM broadcasts b " +
                    "JOIN stations s ON s.id = b.station_id " +
                    "JOIN logos l ON l.id = s.logo_id " +
                    "WHERE b.city = ? AND b.band = 'FM'",
                arrayOf(selected)
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val logoId = cursor.getLong(1)
                    val key = Math.round(cursor.getDouble(2) * 100).toInt()
                    val old = map[key]
                    if (old == null) {
                        map[key] = Station(name, logoId)
                    } else if (old.name != name) {
                        duplicates.add(key)
                    }
                }
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 catalog: " + t.javaClass.simpleName + " " + t.message)
            stations = emptyMap()
            ambiguous = emptySet()
            rows = 0
            loaded = true
            notifyListeners()
            return
        }
        stations = map
        ambiguous = duplicates
        rows = map.size
        loaded = true
        RadioLog.d("m6 catalog city=" + selected + " rows=" + rows + " dup=" + duplicates.size)
        notifyListeners()
    }

    private fun loadLogo(id: Long, size: Int): Bitmap? {
        val db = M6RadioDb.db() ?: return null
        val bytes = try {
            db.rawQuery("SELECT image FROM logos WHERE id = ?", arrayOf(id.toString())).use { cursor ->
                if (cursor.moveToFirst()) cursor.getBlob(0) else null
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 logo: " + t.javaClass.simpleName + " " + t.message)
            null
        } ?: return null
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (decoded.width == size && decoded.height == size) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, size, size, true)
        if (scaled != decoded) decoded.recycle()
        return scaled
    }

    private fun notifyListeners() {
        val current = synchronized(this) { listeners.toList() }
        current.forEach { it() }
    }
}
