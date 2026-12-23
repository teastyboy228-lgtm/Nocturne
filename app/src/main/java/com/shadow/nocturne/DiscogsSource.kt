package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject

/** Один выпуск из поиска Discogs: «Исполнитель - Название», год, жанры и стили. */
internal class DiscogsHit(val title: String, val year: String, val genres: List<String>, val styles: List<String>)

/** Итог по треку: жанры (общий и узкие стили), альбом и самый ранний год. */
internal class DiscogsInfo(val genre: String, val album: String, val year: String)

/**
 * Discogs: узкие стили («Synth-pop», «Darkwave») для трека. Работает только с личным токеном из настроек;
 * без токена ничего не запрашивается. Токен хранится на устройстве и уходит только на api.discogs.com.
 */
internal object Discogs {
    private var appContext: Context? = null
    private val suffix = Regex("\\s*\\(\\d+\\)$")

    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun prefs() = appContext?.getSharedPreferences("nocturne_discogs", Context.MODE_PRIVATE)

    fun token(): String = prefs()?.getString("token", "").orEmpty()

    fun setToken(value: String) {
        prefs()?.edit()?.putString("token", value.trim())?.apply()
    }

    fun mask(token: String) = if (token.length > 8) token.take(4) + "…" + token.takeLast(4) else "…"

    private fun auth(token: String) = mapOf("Authorization" to "Discogs token=$token")

    /** У однофамильцев Discogs добавляет номер: «Starset (3)». */
    fun cleanArtist(name: String) = name.replace(suffix, "").trim()

    private fun tidyGenre(name: String): String? = when (name.trim()) {
        "", "Non-Music" -> null
        "Folk, World, & Country" -> "Folk"
        else -> name.trim()
    }

    private fun top(lists: List<List<String>>, limit: Int): List<String> {
        val counts = LinkedHashMap<String, Int>()

        lists.forEach { list -> list.mapNotNull(::tidyGenre).distinct().forEach { counts[it] = (counts[it] ?: 0) + 1 } }

        // Сортировка устойчивая: при равенстве остаётся порядок первого появления.
        return counts.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    /**
     * Сводит выпуски в один ответ: стили выбираются по частоте среди выпусков этого исполнителя (сборники
     * «Various» отбрасываются), берётся один общий жанр и до двух стилей.
     */
    fun summarize(hits: List<DiscogsHit>, artist: String): DiscogsInfo? {
        val wanted = Genres.squash(cleanArtist(artist))
        val usable = hits.filter { hit ->
            val name = Genres.squash(cleanArtist(hit.title.substringBefore(" - ", "")))

            name.isNotEmpty() && name != "various" &&
                (wanted.isEmpty() || name == wanted || name.contains(wanted) || wanted.contains(name))
        }

        if (usable.isEmpty()) return null

        val styles = top(usable.map { it.styles }, 2)
        val genres = top(usable.map { it.genres }, if (styles.isEmpty()) 2 else 1)
        val genre = (genres + styles).distinct().joinToString("; ")

        if (genre.isEmpty()) return null

        val year = usable.mapNotNull { it.year.toIntOrNull() }.filter { it > 0 }.minOrNull()?.toString().orEmpty()
        val album = usable.first().title.substringAfter(" - ", "").trim()

        return DiscogsInfo(genre, album, year)
    }

    private fun strings(array: JSONArray?): List<String> =
        if (array == null) emptyList() else (0 until array.length()).map { array.optString(it) }

    /** null — токена нет или ничего подходящего. Сетевые ошибки пробрасываются. Вызывать вне главного потока. */
    fun lookup(artist: String, title: String): DiscogsInfo? {
        val token = token()
        val base = OnlineMatch.baseTitle(title)

        if (token.isEmpty() || base.isBlank()) return null

        var url = "https://api.discogs.com/database/search?type=release&per_page=12&track=" + Uri.encode(base)

        if (artist.isNotBlank()) url += "&artist=" + Uri.encode(cleanArtist(artist))

        val results = JSONObject(httpGet(url, auth(token))).optJSONArray("results") ?: return null
        val hits = results.objects().map {
            DiscogsHit(it.optString("title"), it.optString("year"), strings(it.optJSONArray("genre")), strings(it.optJSONArray("style")))
        }

        return summarize(hits, artist)
    }

    /** Имя аккаунта, к которому относится токен. 401 — токен отклонён. */
    fun verify(token: String): String =
        JSONObject(httpGet("https://api.discogs.com/oauth/identity", auth(token))).optString("username").ifEmpty { "?" }
}

@Composable
internal fun DiscogsSettings() {
    Discogs.attach(LocalContext.current)

    ApiKeyCard(
        service = "Discogs",
        word = "Токен",
        fieldLabel = "Personal access token",
        about = "Discogs подсказывает узкие стили трека (Synth-pop, Darkwave) при поиске данных и проверке жанров. " +
            "Название и исполнитель отправляются на api.discogs.com. Токен хранится только на этом устройстве.",
        read = Discogs::token,
        write = Discogs::setToken,
        check = { "Токен работает, аккаунт: ${Discogs.verify(it)}" }
    )
}
