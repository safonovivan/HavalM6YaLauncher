package com.haval.yamlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object M6StationStore {
    private const val FILE = "m6_radio"
    private const val KEY_STATIONS = "stations"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_CITY = "city"
    private const val KEY_LIST_ORIGIN = "list_origin"

    const val LIST_ALL = "all"
    const val LIST_FAVORITES = "favorites"

    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun key(band: Int, freqKhz: Int): String = band.toString() + ":" + freqKhz

    fun stations(c: Context): List<M6StationInfo> = try {
        val raw = prefs(c).getString(KEY_STATIONS, null) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val freq = item.optInt("freq")
            if (freq <= 0) return@mapNotNull null
            M6StationInfo(
                band = item.optInt("band"),
                freqKhz = freq,
                valid = 1
            )
        }
    } catch (t: Throwable) {
        emptyList()
    }

    fun saveStations(c: Context, stations: List<M6StationInfo>) {
        try {
            val array = JSONArray()
            stations.forEach { info ->
                array.put(JSONObject().apply {
                    put("band", info.band)
                    put("freq", info.freqKhz)
                })
            }
            prefs(c).edit().putString(KEY_STATIONS, array.toString()).commit()
        } catch (t: Throwable) {
        }
    }

    fun favorites(c: Context): Set<String> = try {
        val raw = prefs(c).getString(KEY_FAVORITES, null) ?: return emptySet()
        val array = JSONArray(raw)
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }.toSet()
    } catch (t: Throwable) {
        emptySet()
    }

    fun isFavorite(c: Context, band: Int, freqKhz: Int): Boolean =
        favorites(c).contains(key(band, freqKhz))

    fun toggleFavorite(c: Context, band: Int, freqKhz: Int): Boolean {
        val current = favorites(c).toMutableSet()
        val k = key(band, freqKhz)
        val now = if (current.contains(k)) {
            current.remove(k)
            false
        } else {
            current.add(k)
            true
        }
        try {
            val array = JSONArray()
            current.forEach { array.put(it) }
            prefs(c).edit().putString(KEY_FAVORITES, array.toString()).commit()
        } catch (t: Throwable) {
        }
        return now
    }

    fun clearFavorites(c: Context) {
        try {
            prefs(c).edit().remove(KEY_FAVORITES).commit()
        } catch (t: Throwable) {
        }
    }

    fun listOrigin(c: Context): String =
        prefs(c).getString(KEY_LIST_ORIGIN, LIST_ALL) ?: LIST_ALL

    fun setListOrigin(c: Context, origin: String) {
        prefs(c).edit().putString(KEY_LIST_ORIGIN, origin).commit()
    }

    fun city(c: Context): String? =
        prefs(c).getString(KEY_CITY, null)?.takeIf { it.isNotBlank() }

    fun setCity(c: Context, city: String?) {
        prefs(c).edit().apply {
            if (city.isNullOrBlank()) remove(KEY_CITY) else putString(KEY_CITY, city)
        }.commit()
    }
}
