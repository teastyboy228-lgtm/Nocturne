package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/** Ключ Last.fm отклонён. */
internal class LastFmKeyRejected : IOException("ключ Last.fm отклонён")

/**
 * Теги Last.fm: сначала трека, и отдельно исполнителя. Работает только с личным ключом из настроек, без него
 * ничего не запрашивается. Ключ хранится на устройстве и уходит только на ws.audioscrobbler.com.
 */
internal object LastFm {
    private var appContext: Context? = null
    private val artistCache = ConcurrentHashMap<String, List<String>>()

    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun prefs() = appContext?.getSharedPreferences("nocturne_lastfm", Context.MODE_PRIVATE)

    fun key(): String = prefs()?.getString("key", "").orEmpty()

    fun setKey(value: String) {
        prefs()?.edit()?.putString("key", value.trim())?.apply()
        clear()
    }

    /** Ключ отклонён: сбрасывается при смене ключа. */
    @Volatile
    var rejected = false

    fun clear() {
        artistCache.clear()
        rejected = false
    }

    /** null — такого трека или исполнителя нет. Ошибки Last.fm приходят в теле ответа с полем «error». */
    private fun call(method: String, params: String, key: String): JSONObject? {
        val url = "https://ws.audioscrobbler.com/2.0/?format=json&method=$method&$params&api_key=" + Uri.encode(key)
        val body = try {
            JSONObject(httpGet(url))
        } catch (e: HttpError) {
            if (e.code == 401 || e.code == 403) throw LastFmKeyRejected()
            if (e.code == 400 || e.code == 404) return null
            throw e
        }

        return when (body.optInt("error")) {
            0 -> body
            6, 7 -> null
            4, 10, 26 -> throw LastFmKeyRejected()
            else -> throw IOException("Last.fm: " + body.optString("message"))
        }
    }

    private fun tags(method: String, params: String, artist: String, key: String): List<String> {
        val array = call(method, params, key)?.optJSONObject("toptags")?.optJSONArray("tag") ?: return emptyList()

        return GenreTags.pick(array.objects().map { it.optString("name") to it.optInt("count") }, artist)
    }

    fun trackGenres(artist: String, title: String): List<String> {
        val key = key()
        val base = OnlineMatch.baseTitle(title)

        if (key.isEmpty() || artist.isBlank() || base.isBlank()) return emptyList()

        val params = "autocorrect=1&artist=" + Uri.encode(artist) + "&track=" + Uri.encode(base)

        return tags("track.getTopTags", params, artist, key)
    }

    fun artistGenres(artist: String): List<String> {
        val key = key()

        if (key.isEmpty() || artist.isBlank()) return emptyList()

        val id = Genres.squash(artist)

        return artistCache[id]
            ?: tags("artist.getTopTags", "autocorrect=1&artist=" + Uri.encode(artist), artist, key)
                .also { artistCache[id] = it }
    }

    /** Проверка ключа одним заведомо существующим запросом. */
    fun verify(key: String) {
        call("artist.getTopTags", "artist=Muse", key)
    }
}

/** Жанры альбома на Deezer. Общие («Rock», «Electro»), поэтому это подтверждающий голос. Ключ не нужен. */
internal object DeezerGenres {
    private val albums = ConcurrentHashMap<Long, List<String>>()
    private val english = mapOf("Accept-Language" to "en")
    private const val MIN_SCORE = 0.75

    fun clear() = albums.clear()

    /** Ошибки Deezer приходят с кодом 200 в поле «error»; 800 — «нет данных». */
    private fun get(url: String): JSONObject? {
        val body = JSONObject(httpGet(url, english))
        val error = body.optJSONObject("error") ?: return body

        if (error.optInt("code") == 800) return null
        throw IOException("Deezer: " + error.optString("message"))
    }

    fun lookup(artist: String, title: String, durationMs: Long): List<String> {
        val base = OnlineMatch.baseTitle(title)

        if (artist.isBlank() || base.isBlank()) return emptyList()

        val query = Uri.encode("$artist $base")
        val found = get("https://api.deezer.com/search?limit=10&q=$query")?.optJSONArray("data") ?: return emptyList()
        val best = found.objects()
            .map {
                it to OnlineMatch.score(
                    title, artist, durationMs, it.optString("title"),
                    it.optJSONObject("artist")?.optString("name").orEmpty(), it.optLong("duration") * 1000
                )
            }
            .filter { it.second >= MIN_SCORE }
            .maxByOrNull { it.second }?.first ?: return emptyList()
        val albumId = best.optJSONObject("album")?.optLong("id") ?: return emptyList()

        albums[albumId]?.let { return it }

        val data = get("https://api.deezer.com/album/$albumId")?.optJSONObject("genres")?.optJSONArray("data")
        val genres = GenreTags.fromDeezer(data?.objects()?.map { it.optString("name") }.orEmpty())

        albums[albumId] = genres
        return genres
    }
}
