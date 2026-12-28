package com.haval.yamlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class YmTrack(
    val id: String,
    val albumId: String?,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val coverUrl: String?,
    val batchId: String? = null,
    val liked: Boolean? = null
)

data class YmPlaylist(
    val kind: String,
    val title: String,
    val trackCount: Int,
    val coverUrl: String?
)

data class WavePage(val tracks: List<YmTrack>, val batchId: String?)

enum class WaveDiversity(val wire: String, val label: String) {
    FAVORITE("favorite", "Любимые"),
    DISCOVER("discover", "Новые"),
    POPULAR("popular", "Популярные"),
    ANY("default", "Любые")
}

enum class WaveMood(val wire: String, val label: String) {
    ACTIVE("active", "Бодрое"),
    FUN("fun", "Весёлое"),
    CALM("calm", "Спокойное"),
    SAD("sad", "Грустное"),
    ANY("all", "Любое")
}

enum class WaveLanguage(val wire: String, val label: String) {
    RUSSIAN("russian", "Русские"),
    FOREIGN("not-russian", "Зарубежные"),
    NO_WORDS("without-words", "Без слов"),
    ANY("any", "Любые")
}

data class WaveTuning(
    val diversity: WaveDiversity = WaveDiversity.ANY,
    val mood: WaveMood = WaveMood.ANY,
    val language: WaveLanguage = WaveLanguage.ANY
) {
    companion object {
        fun fromWire(diversity: String?, mood: String?, language: String?): WaveTuning = WaveTuning(
            WaveDiversity.entries.firstOrNull { it.wire == diversity } ?: WaveDiversity.ANY,
            WaveMood.entries.firstOrNull { it.wire == mood } ?: WaveMood.ANY,
            WaveLanguage.entries.firstOrNull { it.wire == language } ?: WaveLanguage.ANY
        )
    }
}

object YandexMusic {
    private const val API = "https://api.music.yandex.net"
    const val STATION = "user:onyourwave"
    private const val SALT = "XGRlBW9FXlekgbPrRHuSiA"
    private const val UA = "YandexMusic/2024.01.0 (Android)"
    private const val CLIENT = "YandexMusicAndroid/2024.01.0"

    private class OpenResult(val text: String?, val networkError: Boolean)

    private fun open(
        url: String,
        token: String?,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null
    ): String? = openResult(url, token, method, body, contentType).text

    private fun openResult(
        url: String,
        token: String?,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null
    ): OpenResult {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 12000
            connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", UA)
            connection.setRequestProperty("X-Yandex-Music-Client", CLIENT)
            connection.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrBlank()) {
                connection.setRequestProperty("Authorization", "OAuth $token")
            }
            if (contentType != null) {
                connection.setRequestProperty("Content-Type", contentType)
            }
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code in 200..299) OpenResult(text, false) else {
                RadioLog.d("YM http $code $url: " + text.take(300))
                OpenResult(null, false)
            }
        } catch (t: Throwable) {
            RadioLog.d("YM error $url: " + t.message)
            OpenResult(null, t is IOException)
        }
    }

    fun uid(token: String): String? {
        val body = open("$API/account/status", token) ?: return null
        return try {
            val account = JSONObject(body).optJSONObject("result")?.optJSONObject("account")
            account?.opt("uid")?.toString()
        } catch (t: Throwable) {
            null
        }
    }

    private fun cover(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        val full = if (uri.startsWith("http")) uri else "https://$uri"
        return if (full.contains("%%")) full.replace("%%", "400x400") else full
    }

    private fun parseTrack(track: JSONObject, batchId: String?, liked: Boolean? = null): YmTrack? {
        val id = track.opt("id")?.toString() ?: return null
        val title = track.optString("title")
        val artists = track.optJSONArray("artists")?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optString("name") }
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }.orEmpty()
        val albumId = track.optJSONArray("albums")?.optJSONObject(0)?.opt("id")?.toString()
        val coverUri = track.optString("coverUri").takeIf { it.isNotBlank() }
        val duration = track.optLong("durationMs", 0L)
        return YmTrack(id, albumId, title, artists, duration, cover(coverUri), batchId, liked)
    }

    fun wave(token: String, queue: String?): WavePage? {
        val base = "$API/rotor/station/$STATION/tracks?settings2=true"
        val url = if (queue.isNullOrBlank()) base else "$base&queue=$queue"
        val body = open(url, token) ?: return null
        return try {
            val result = JSONObject(body).optJSONObject("result") ?: return null
            val batchId = result.optString("batchId").takeIf { it.isNotBlank() }
            val sequence = result.optJSONArray("sequence") ?: JSONArray()
            val tracks = (0 until sequence.length()).mapNotNull { index ->
                val item = sequence.optJSONObject(index) ?: return@mapNotNull null
                val track = item.optJSONObject("track") ?: return@mapNotNull null
                val liked = if (item.has("liked")) item.optBoolean("liked") else null
                parseTrack(track, batchId, liked)
            }
            WavePage(tracks, batchId)
        } catch (t: Throwable) {
            RadioLog.d("YM wave parse: " + t.message)
            null
        }
    }

    fun waveSettings(token: String): WaveTuning? {
        val body = open("$API/rotor/station/$STATION/info", token) ?: return null
        return try {
            val first = JSONObject(body).optJSONArray("result")?.optJSONObject(0) ?: return null
            val settings = first.optJSONObject("settings2") ?: return null
            WaveTuning.fromWire(
                settings.optString("diversity").takeIf { it.isNotBlank() },
                settings.optString("moodEnergy").takeIf { it.isNotBlank() },
                settings.optString("language").takeIf { it.isNotBlank() }
            )
        } catch (t: Throwable) {
            null
        }
    }

    fun saveWaveSettings(token: String, tuning: WaveTuning): Boolean {
        val json = JSONObject()
            .put("diversity", tuning.diversity.wire)
            .put("moodEnergy", tuning.mood.wire)
            .put("language", tuning.language.wire)
            .put("type", "rotor")
        return open(
            "$API/rotor/station/$STATION/settings2",
            token,
            method = "POST",
            body = json.toString(),
            contentType = "application/json"
        ) != null
    }

    fun feedback(token: String, type: String, track: YmTrack, playedSeconds: Double?) {
        val batch = track.batchId ?: return
        val json = JSONObject()
            .put("type", type)
            .put("timestamp", timestamp())
            .put("from", "radio-user-onyourwave")
            .put("trackId", if (track.albumId.isNullOrEmpty()) track.id else track.id + ":" + track.albumId)
        if (playedSeconds != null) json.put("totalPlayedSeconds", playedSeconds)
        open(
            "$API/rotor/station/$STATION/feedback?batch-id=$batch",
            token,
            method = "POST",
            body = json.toString(),
            contentType = "application/json"
        )
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())

    fun liked(token: String, uid: String): List<YmTrack> {
        val body = open("$API/users/$uid/likes/tracks?rich-tracks=true", token) ?: return emptyList()
        return try {
            val result = JSONObject(body).optJSONObject("result") ?: return emptyList()
            val library = result.optJSONObject("library")
            val array = library?.optJSONArray("tracks") ?: result.optJSONArray("tracks") ?: return emptyList()

            val direct = mutableListOf<YmTrack>()
            val ids = mutableListOf<String>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val track = item.optJSONObject("track")
                if (track != null) {
                    parseTrack(track, null, true)?.let { direct += it }
                    continue
                }
                val id = item.opt("trackId")?.toString()?.takeIf { it != "null" }
                    ?: item.opt("id")?.toString()?.takeIf { it != "null" }
                if (id != null) ids += id
            }
            RadioLog.d("YM likes array=" + array.length() + " rich=" + direct.size + " ids=" + ids.size)
            direct + tracksByIds(token, ids).map { it.copy(liked = true) }
        } catch (t: Throwable) {
            RadioLog.d("YM likes parse: " + t.message)
            emptyList()
        }
    }

    private fun tracksByIds(token: String, ids: List<String>): List<YmTrack> {
        if (ids.isEmpty()) return emptyList()
        val body = ids.joinToString("&") { "track-ids=$it" }
        val response = open(
            "$API/tracks",
            token,
            method = "POST",
            body = body,
            contentType = "application/x-www-form-urlencoded"
        ) ?: return emptyList()
        return try {
            val array = JSONObject(response).optJSONArray("result") ?: return emptyList()
            val tracks = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { parseTrack(it, null) }
            }
            RadioLog.d("YM tracks-by-ids " + tracks.size + "/" + ids.size)
            tracks
        } catch (t: Throwable) {
            RadioLog.d("YM tracks-by-ids parse: " + t.message)
            emptyList()
        }
    }

    fun playlists(token: String, uid: String): List<YmPlaylist> {
        val body = open("$API/users/$uid/playlists/list", token) ?: return emptyList()
        return try {
            val array = JSONObject(body).optJSONArray("result") ?: return emptyList()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val kind = item.opt("kind")?.toString()?.takeIf { it != "null" } ?: return@mapNotNull null
                if (kind == "3") return@mapNotNull null
                val count = item.optInt("trackCount", 0)
                if (count <= 0) return@mapNotNull null
                val cover = item.optJSONObject("cover")
                val uri = cover?.optString("uri")?.takeIf { it.isNotBlank() }
                    ?: cover?.optJSONArray("itemsUri")?.optString(0)?.takeIf { it.isNotBlank() }
                    ?: item.optString("ogImage").takeIf { it.isNotBlank() }
                YmPlaylist(kind, item.optString("title"), count, cover(uri))
            }
        } catch (t: Throwable) {
            RadioLog.d("YM playlists parse: " + t.message)
            emptyList()
        }
    }

    fun playlistTracks(token: String, uid: String, kind: String): List<YmTrack> {
        val body = open("$API/users/$uid/playlists/$kind", token) ?: return emptyList()
        return try {
            val result = JSONObject(body).optJSONObject("result") ?: return emptyList()
            val array = result.optJSONArray("tracks") ?: return emptyList()
            val order = mutableListOf<String>()
            val known = HashMap<String, YmTrack>()
            val missing = mutableListOf<String>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val track = item.optJSONObject("track")
                if (track != null) {
                    val parsed = parseTrack(track, null) ?: continue
                    known[parsed.id] = parsed
                    order += parsed.id
                } else {
                    val id = item.opt("id")?.toString()?.takeIf { it != "null" } ?: continue
                    order += id
                    missing += id
                }
            }
            val fetched = if (missing.isEmpty()) emptyMap()
                else tracksByIds(token, missing.distinct()).associateBy { it.id }
            order.mapNotNull { known[it] ?: fetched[it] }
        } catch (t: Throwable) {
            RadioLog.d("YM playlist tracks parse: " + t.message)
            emptyList()
        }
    }

    fun search(token: String, text: String): List<YmTrack> {
        val query = URLEncoder.encode(text, "UTF-8")
        val body = open("$API/search?text=$query&type=all&page=0", token) ?: return emptyList()
        return try {
            val result = JSONObject(body).optJSONObject("result") ?: return emptyList()
            val array = result.optJSONObject("tracks")?.optJSONArray("results") ?: return emptyList()
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { parseTrack(it, null) }
            }
        } catch (t: Throwable) {
            RadioLog.d("YM search parse: " + t.message)
            emptyList()
        }
    }

    fun setLiked(token: String, uid: String, trackId: String, liked: Boolean): Boolean {
        val action = if (liked) "add-multiple" else "remove"
        val ok = open(
            "$API/users/$uid/likes/tracks/$action",
            token,
            method = "POST",
            body = "track-ids=$trackId",
            contentType = "application/x-www-form-urlencoded"
        ) != null
        RadioLog.d("YM like track=$trackId liked=$liked ok=$ok")
        return ok
    }

    class StreamLookup(val url: String?, val networkError: Boolean)

    fun streamUrlResult(token: String?, track: YmTrack, quality: AudioQuality = AudioQuality.AUTO): StreamLookup {
        val head = openResult("$API/tracks/${track.id}/download-info", token)
        if (head.networkError) return StreamLookup(null, true)
        val body = head.text ?: return StreamLookup(null, false)
        return try {
            val array = JSONObject(body).optJSONArray("result") ?: return StreamLookup(null, false)
            data class Variant(val codec: String, val bitrate: Int, val preview: Boolean, val url: String)

            val variants = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val codec = item.optString("codec").lowercase()
                val url = item.optString("downloadInfoUrl")
                if (url.isBlank()) null else Variant(codec, item.optInt("bitrateInKbps"), item.optBoolean("preview"), url)
            }
            val preferHigh = compareByDescending<Variant> { it.bitrate }
                .thenBy { if (it.codec == "aac") 0 else 1 }
            val preferLow = compareBy<Variant> { if (it.bitrate > 0) it.bitrate else Int.MAX_VALUE }
                .thenBy { if (it.codec == "aac") 0 else 1 }
            val playable = variants.filter { !it.preview && it.codec in listOf("aac", "mp3") }
            val pool = playable.ifEmpty { variants.filter { !it.preview }.ifEmpty { variants } }
            if (pool.isEmpty()) return StreamLookup(null, false)
            val ceiling = when (quality) {
                AudioQuality.HIGH -> 320
                AudioQuality.STANDARD -> 192
                AudioQuality.ECONOMY -> 96
                AudioQuality.AUTO -> Int.MAX_VALUE
            }
            val within = pool.filter { it.bitrate in 1..ceiling }
            val best = if (within.isNotEmpty()) within.sortedWith(preferHigh).first()
            else if (quality == AudioQuality.AUTO) pool.sortedWith(preferHigh).first()
            else pool.sortedWith(preferLow).first()
            RadioLog.d("YM stream q=" + quality.wire + " codec=" + best.codec + " bitrate=" + best.bitrate)

            val xmlResult = openResult(best.url, token)
            if (xmlResult.networkError) return StreamLookup(null, true)
            val xml = xmlResult.text ?: return StreamLookup(null, false)
            val host = tag(xml, "host") ?: return StreamLookup(null, false)
            val path = tag(xml, "path") ?: return StreamLookup(null, false)
            val ts = tag(xml, "ts") ?: return StreamLookup(null, false)
            val s = tag(xml, "s") ?: return StreamLookup(null, false)

            val cleanPath = path.removePrefix("/")
            val hash = md5(SALT + cleanPath + s)
            val prefix = if (host.startsWith("http")) host else "https://$host"
            StreamLookup("$prefix/get-${best.codec}/$hash/$ts$path", false)
        } catch (t: Throwable) {
            RadioLog.d("YM stream: " + t.message)
            StreamLookup(null, false)
        }
    }

    fun streamUrl(token: String?, track: YmTrack, quality: AudioQuality = AudioQuality.AUTO): String? =
        streamUrlResult(token, track, quality).url

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>([^<]*)</$name>").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun md5(input: String): String =
        MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
