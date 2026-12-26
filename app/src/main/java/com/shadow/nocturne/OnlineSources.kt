package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Разбор ремиксов: «Nightcore - X», «X (sped up)» → оригинальное название. */
internal class TrackVersion(val artist: String, val title: String, val tag: String?) {
    val speedChanged get() = tag == "nightcore" || tag == "sped up" || tag == "slowed"

    companion object {
        private val marker = Regex("(nightcore|sped[ -]?up|speed[ -]?up|slowed|reverb|remix|cover|кавер)", RegexOption.IGNORE_CASE)
        private val bracketed = Regex("[\\(\\[][^\\)\\]]*(nightcore|sped|speed up|slowed|reverb|remix|cover|кавер)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE)
        private val loose = Regex("\\b(nightcore|sped[ -]?up|speed[ -]?up|slowed( *(\\+|&|and) *reverb(ed)?)?)\\b", RegexOption.IGNORE_CASE)

        /** «… - XYZ Remix», «… | Rock Cover»: хвост после разделителя с пометкой версии. */
        private val tail = Regex("\\s+[-–|~]\\s+[^-–|~]*\\b(remix|cover|кавер|version)\\b[^-–|~]*$", RegexOption.IGNORE_CASE)

        fun of(track: AudioTrack): TrackVersion {
            val all = "${track.artist} ${track.title} ${track.fileName}".lowercase()
            val found = marker.findAll(all).map { it.value }.firstOrNull { it != "cover" && it != "кавер" }
                ?: (bracketed.find(all) ?: tail.find(track.title))?.value
            val tag = when {
                found == null -> null
                "nightcore" in all -> "nightcore"
                "sped" in all || "speed up" in all || "speed-up" in all -> "sped up"
                "slowed" in all -> "slowed"
                "cover" in all || "кавер" in all -> "cover"
                else -> "remix"
            }
            var artist = if (MetadataGuesser.isMissing(track.artist) || track.artist.contains("nightcore", true)) "" else track.artist
            var title = loose.replace(bracketed.replace(MetadataGuesser.cleanTitle(track.title).ifBlank { track.title }, " "), " ")
                .trim().trim('-', '–', '|', '~', ' ')
            if (artist.isBlank()) MetadataGuesser.splitArtistTitle(title)?.let { artist = it.first; title = it.second }
            title = tail.replace(title, "").trim()
            return TrackVersion(artist, title.ifBlank { track.title }, tag)
        }
    }
}

/**
 * Настоящие жанры исполнителя из тегов MusicBrainz. Ответы хранятся на диске (файл artist_genres.tsv): найденные
 * 90 суток, «исполнитель не найден» 7 суток. Следующая проверка библиотеки не повторяет запросы к MusicBrainz
 * (один запрос в секунду на сервер), а перезапуск приложения кэш не сбрасывает.
 */
internal object ArtistGenres {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private const val FILE_NAME = "artist_genres.tsv"
    private const val FOUND_TTL_MS = 90L * 24 * 3600 * 1000
    private const val MISSING_TTL_MS = 7L * 24 * 3600 * 1000

    @Volatile
    private var file: File? = null

    @Volatile
    private var loaded = false

    private val writer by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "nocturne-artist-genres").apply { isDaemon = true } }
    }

    /** Сообщает, где лежит файл кэша. Чтение файла отложено до первого запроса (он идёт не из главного потока). */
    fun attach(context: Context) {
        if (file == null) file = File(context.applicationContext.filesDir, FILE_NAME)
    }

    private fun ensureLoaded() {
        if (loaded) return

        synchronized(this) {
            val target = file ?: return
            if (loaded) return

            val now = System.currentTimeMillis()
            var lines = 0

            runCatching {
                if (target.exists()) {
                    target.forEachLine { line ->
                        lines++
                        val parts = line.split('\t')
                        val stamp = parts.getOrNull(1)?.toLongOrNull()

                        if (parts.size == 3 && stamp != null && !expired(parts[2], stamp, now)) {
                            // Строки идут по времени: поздняя запись заменяет раннюю.
                            if ((stamps[parts[0]] ?: 0L) <= stamp) {
                                cache[parts[0]] = parts[2]
                                stamps[parts[0]] = stamp
                            }
                        }
                    }
                }
            }

            loaded = true

            // В файле накопились замены и устаревшие записи: переписываем его одной записью на исполнителя.
            if (lines > cache.size * 2 + 50) compact(target)
        }
    }

    private fun expired(genres: String, stamp: Long, now: Long) =
        now - stamp > if (genres.isEmpty()) MISSING_TTL_MS else FOUND_TTL_MS

    private fun compact(target: File) {
        writer.execute {
            runCatching {
                val text = StringBuilder()
                cache.forEach { (key, genres) -> text.append(line(key, stamps[key] ?: 0L, genres)) }
                target.writeText(text.toString())
            }
        }
    }

    private fun line(key: String, stamp: Long, genres: String) =
        key.replace('\t', ' ').replace('\n', ' ') + "\t" + stamp + "\t" + genres.replace('\t', ' ').replace('\n', ' ') + "\n"

    private fun cached(key: String): String? {
        val value = cache[key] ?: return null

        if (expired(value, stamps[key] ?: System.currentTimeMillis(), System.currentTimeMillis())) {
            cache.remove(key)
            stamps.remove(key)
            return null
        }

        return value
    }

    private fun remember(key: String, genres: String) {
        val now = System.currentTimeMillis()

        cache[key] = genres
        stamps[key] = now

        val target = file ?: return
        val text = line(key, now, genres)

        writer.execute { runCatching { target.appendText(text) } }
    }

    /** Забывает все сохранённые ответы (кнопка «проверить заново»). */
    fun clear() {
        cache.clear()
        stamps.clear()
        file?.let { target -> writer.execute { runCatching { target.delete() } } }
    }
    private val genreWord = Regex("rock|metal|synth|dubstep|drum|blues|country|classical|soundtrack|emo|djent|trap|drill|pop|punk|rap|hip.?hop|core|electro|folk|indie|house|techno|wave|grunge|ska|reggae|jazz|trance|ambient|phonk|shanson|шансон|рок|рэп|поп")
    private val regional = setOf("Rock", "Pop", "Hip-Hop")

    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun lookup(artist: String): String? {
        val key = Genres.squash(artist)
        if (key.isEmpty()) return null
        ensureLoaded()
        cached(key)?.let { return it.ifEmpty { null } }

        return synchronized(locks.computeIfAbsent(key) { Any() }) {
            val ready = cached(key)
            if (ready != null) ready.ifEmpty { null } else request(artist, key)
        }
    }

    private fun request(artist: String, key: String): String? {
        val query = "artist:\"" + artist.replace("\"", " ").replace("\\", " ") + "\""
        val list = JSONObject(httpGet("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + Uri.encode(query)))
            .getJSONArray("artists")
        fun JSONObject.named(): Boolean {
            val aliases = optJSONArray("aliases") ?: JSONArray()
            return Genres.squash(optString("name")) == key ||
                (0 until aliases.length()).any { Genres.squash(aliases.getJSONObject(it).optString("name")) == key }
        }
        val match = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.named() }
        val tags = match?.optJSONArray("tags") ?: JSONArray()
        val russian = match?.optString("country") == "RU"
        val genres = (0 until tags.length()).map { tags.getJSONObject(it) }
            .filter { it.optInt("count") > 0 && genreWord.containsMatchIn(it.optString("name").lowercase()) }
            .sortedByDescending { it.optInt("count") }
            .flatMap { Genres.parse(it.optString("name")) }
            .map { it.second }
            .map { if (russian && it in regional) "Russian $it" else it }
            .distinct().take(3).joinToString("; ")
        remember(key, genres)
        return genres.ifEmpty { null }
    }
}

internal class FoundLyrics(val synced: String?, val plain: String?)

/** Итог поиска: найденный текст и сколько источников спрошено и сколько из них не ответило. */
internal class LyricsOutcome(val text: String?, val failures: Int, val asked: Int)

/** Источники текстов: LRCLIB, Unison, lrc.red (только с настоящим контактом), KuGou, NetEase, lyrics.ovh. Включаются и выключаются в настройках. */
internal object LyricsProviders {
    private val stamp = Regex("\\[(\\d+):(\\d\\d)(?:[.:](\\d+))?]")
    private val credits = Regex("作词|作曲|编曲|制作人|纯音乐")

    private class Source(val name: String, val run: (AudioTrack, TrackVersion, String?) -> FoundLyrics?)

    /** Единственный список источников, в порядке приоритета: по нему строятся и настройки. */
    private val all = listOfNotNull(
        Source("LRCLIB") { t, v, known -> lrclib(t, v, known) },
        Source("Unison") { t, v, _ -> unison(t, v) },
        // lrc.red просит называть в User-Agent приложение и контакт: с адресом-заглушкой источник не подключается.
        Source("lrc.red") { t, v, _ -> lrcred(t, v) }.takeIf { NetworkIdentity.hasContact },
        Source("KuGou") { t, v, _ -> kugou(t, v) },
        Source("NetEase") { t, v, _ -> netease(t, v) },
        Source("lyrics.ovh") { t, v, _ -> ovh(t, v) }
    )

    val names: List<String> = all.map { it.name }

    suspend fun search(context: Context, track: AudioTrack, syncedOnly: Boolean, known: String? = null): LyricsOutcome {
        val version = TrackVersion.of(track)
        val sources = all.filter { LyricsSourceSettings.enabled(context, it.name) }

        if (sources.isEmpty()) throw NoLyricsSources()

        // Все источники опрашиваются одновременно, а ответы разбираются в прежнем порядке приоритета:
        // первый найденный синхронный текст выигрывает, остальные запросы просто не ждём.
        val started = sources.map { source -> startSource { source.run(track, version, known) } }
        val deadline = SystemClock.elapsedRealtime() + SOURCES_LIMIT_MS
        var plain: String? = null
        var failures = 0
        var lastError: Throwable? = null

        try {
            for ((index, job) in started.withIndex()) {
                val name = sources[index].name
                val wait = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                val reply = withTimeoutOrNull(wait) { job.await() }
                val result = when {
                    reply == null -> {
                        failures++
                        lastError = java.io.IOException("источник не ответил вовремя")
                        LyricsSourceSettings.record(context, name, "failed")
                        null
                    }
                    // 404 — это ответ «такого текста нет», а не сбой источника.
                    reply.error != null && !reply.notFound -> {
                        failures++
                        lastError = reply.error
                        LyricsSourceSettings.record(context, name, "failed")
                        null
                    }
                    else -> reply.value
                }

                if (result == null || (result.synced == null && result.plain == null)) {
                    if (reply != null && (reply.error == null || reply.notFound)) LyricsSourceSettings.record(context, name, "empty")
                    continue
                }

                LyricsSourceSettings.record(context, name, "found")
                result.synced?.let { return LyricsOutcome(it, failures, sources.size) }
                if (plain == null) plain = result.plain
            }
        } finally {
            started.forEach { it.cancel() }
        }

        // Для ремиксов, каверов и Nightcore своей записи часто нет: берём слова оригинала без таймингов.
        if (plain == null && !syncedOnly && version.tag != null && sources.any { it.name == "LRCLIB" }) {
            val reply = withTimeoutOrNull(SOURCES_LIMIT_MS) { startSource { originalWords(version) }.await() }
            reply?.value?.let { return LyricsOutcome(it, failures, sources.size) }
        }

        if (plain == null && failures == sources.size) throw lastError!!
        return LyricsOutcome(if (syncedOnly) null else plain, failures, sources.size)
    }

    /** Поиск только по названию: исполнитель и длительность у версии другие. Название должно совпасть полностью. */
    private fun originalWords(version: TrackVersion): String? {
        val title = OnlineMatch.baseTitle(version.title)
        val wanted = OnlineMatch.tokens(title)

        if (wanted.isEmpty()) return null

        val same = lrclibSearch(title).filter {
            OnlineMatch.tokens(OnlineMatch.baseTitle(it.optString("trackName"))) == wanted && it.textOf("plainLyrics") != null
        }
        val artist = OnlineMatch.tokens(version.artist)
        val byArtist = same.firstOrNull { OnlineMatch.tokens(it.optString("artistName")).any { word -> word in artist } }
        // Без совпадения по исполнителю короткое название («Alive») слишком неоднозначно.
        val best = byArtist ?: same.firstOrNull().takeIf { wanted.size >= 2 } ?: return null

        return "Слова оригинала: " + best.optString("artistName") + " — " + best.optString("trackName") +
            "\n\n" + best.textOf("plainLyrics")
    }

    /** Подходит ли длительность; возвращает множитель для таймингов или null. */
    private fun ratio(track: AudioTrack, version: TrackVersion, seconds: Double): Double? {
        val mine = track.duration / 1000.0
        if (seconds <= 0) return null
        if (abs(seconds - mine) <= 3.0) return 1.0
        return if (version.speedChanged) (mine / seconds).takeIf { it in 0.65..1.35 } else null
    }

    private fun scale(lrc: String, factor: Double) = if (factor == 1.0) lrc else stamp.replace(lrc) {
        val (m, s, f) = it.destructured
        val ms = ((m.toInt() * 60 + s.toInt() + "0.${f.ifEmpty { "0" }}".toDouble()) * factor * 1000).toLong()
        LrcParser.formatTag(ms)
    }

    private fun sameSong(version: TrackVersion, title: String, artist: String): Boolean {
        fun words(t: String) = OnlineMatch.tokens(OnlineMatch.baseTitle(t))
        val a = words(version.title)
        val b = words(title)
        val titleOk = a.isNotEmpty() && a.intersect(b).size * 3 >= a.union(b).size * 2
        return titleOk && (version.artist.isBlank() || words(version.artist).intersect(words(artist)).isNotEmpty())
    }

    private fun JSONObject.textOf(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun lrclib(track: AudioTrack, version: TrackVersion, known: String?): FoundLyrics? {
        val query = "${version.artist} ${OnlineMatch.baseTitle(version.title)}".trim()
        val matches = lrclibSearch(query)
            .filter { sameSong(version, it.optString("trackName"), it.optString("artistName")) }
            .mapNotNull { item -> ratio(track, version, item.optDouble("duration", 0.0))?.let { item to it } }
            // Сначала совпавший текст, затем альбом, затем самая близкая длительность.
            .sortedWith(
                compareBy<Pair<JSONObject, Double>> { abs(it.second - 1.0) }
                    .thenByDescending { KnownData.lyricsOverlap(known, it.first.textOf("plainLyrics")) >= 0.6 }
                    .thenByDescending { KnownData.sameAlbum(track.album, it.first.optString("albumName")) }
                    .thenBy { abs(it.first.optDouble("duration", 0.0) * it.second - track.duration / 1000.0) }
            )
        val synced = matches.firstNotNullOfOrNull { (item, k) -> item.textOf("syncedLyrics")?.let { scale(it, k) } }
        return FoundLyrics(synced, matches.firstNotNullOfOrNull { it.first.textOf("plainLyrics") })
    }

    /** Без ключа и контакта. Unison требует подпись с автором текста: она идёт последней строкой. */
    private fun unison(track: AudioTrack, version: TrackVersion): FoundLyrics? {
        if (version.artist.isBlank()) return null

        val url = "https://unison.betterlyrics.org/lyrics?song=" + Uri.encode(OnlineMatch.baseTitle(version.title)) +
            "&artist=" + Uri.encode(version.artist) + "&duration=" + (track.duration + 500) / 1000
        val body = JSONObject(httpGet(url))
        val data = body.optJSONObject("data")?.takeIf { body.optBoolean("success") } ?: return null

        if (!sameSong(version, data.optString("song"), data.optString("artist"))) return null

        val text = data.textOf("lyrics") ?: return null
        val author = data.optJSONObject("submitter")?.textOf("displayName")
        val videoId = data.textOf("videoId")
        val credit = "Lyrics from Unison (unison.betterlyrics.org" + (videoId?.let { "/song/$it" } ?: "") + ")" +
            (author?.let { " · $it" } ?: "")

        return when (data.optString("format")) {
            "ttml" -> TtmlLyrics.parse(text)?.let { ttml ->
                FoundLyrics(
                    ttml.synced?.let { it + "\n" + LrcParser.formatTag(ttml.lastMs + 2000) + credit },
                    ttml.plain?.let { "$it\n\n$credit" }
                )
            }
            "lrc" -> {
                val last = LrcParser.parse(text)?.maxOfOrNull { it.timeMs }

                if (last == null) FoundLyrics(null, "$text\n\n$credit")
                else FoundLyrics(text.trimEnd() + "\n" + LrcParser.formatTag(last + 4000) + credit, null)
            }
            else -> FoundLyrics(null, "$text\n\n$credit")
        }
    }

    /** Поиск отдаёт ISRC, по нему берётся TTML. Условие lrc.red — ссылка на источник рядом с текстом. */
    private fun lrcred(track: AudioTrack, version: TrackVersion): FoundLyrics? {
        if (version.artist.isBlank()) return null

        val query = "${version.artist} ${OnlineMatch.baseTitle(version.title)}".trim()
        val hits = JSONObject(httpGet("https://lrc.red/search.json?q=" + Uri.encode(query)))
            .optJSONArray("hits") ?: return null
        val (hit, k) = hits.objects()
            .filter { sameSong(version, it.optString("title"), it.optString("artist")) }
            .mapNotNull { item -> ratio(track, version, item.optDouble("duration", 0.0))?.let { item to it } }
            // Сначала тексты, набранные людьми, затем самая близкая длительность.
            .sortedWith(
                compareBy<Pair<JSONObject, Double>> { it.first.optBoolean("byModel") }
                    .thenBy { abs(it.first.optDouble("duration") * it.second - track.duration / 1000.0) }
            )
            .firstOrNull() ?: return null
        val isrc = hit.optString("isrc").takeIf { id -> id.length == 12 && id.all { it.isLetterOrDigit() } }
            ?: return null
        val ttml = TtmlLyrics.parse(httpGet("https://lrc.red/s/$isrc.ttml")) ?: return null
        val credit = "Lyrics from lrc.red (lrc.red/s/$isrc)"

        return FoundLyrics(
            ttml.synced?.let { scale(it, k) + "\n" + LrcParser.formatTag((ttml.lastMs * k).toLong() + 2000) + credit },
            ttml.plain?.let { "$it\n\n$credit" }
        )
    }

    private fun kugou(track: AudioTrack, version: TrackVersion): FoundLyrics? {
        val query = "${version.artist} ${OnlineMatch.baseTitle(version.title)}".trim()
        val list = JSONObject(httpGet("https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=" +
            Uri.encode(query) + "&duration=" + track.duration)).optJSONArray("candidates") ?: return null
        val (item, k) = (0 until list.length()).map { list.getJSONObject(it) }
            .filter { sameSong(version, it.optString("song"), it.optString("singer")) }
            .mapNotNull { item -> ratio(track, version, item.optLong("duration") / 1000.0)?.let { item to it } }
            .minByOrNull { abs(it.first.optLong("duration") - track.duration) } ?: return null
        val content = JSONObject(httpGet("https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&id=" +
            item.optString("id") + "&accesskey=" + item.optString("accesskey"))).optString("content")
        val text = String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.UTF_8)
            .removePrefix("\uFEFF").lines().filterNot { credits.containsMatchIn(it) }.joinToString("\n").trim()
        return if (stamp.containsMatchIn(text)) FoundLyrics(scale(text, k), null) else null
    }

    private fun netease(track: AudioTrack, version: TrackVersion): FoundLyrics? {
        val query = "${version.artist} ${OnlineMatch.baseTitle(version.title)}".trim()
        val songs = JSONObject(httpGet("https://music.163.com/api/search/get?type=1&limit=10&s=" + Uri.encode(query)))
            .optJSONObject("result")?.optJSONArray("songs") ?: return null
        for (i in 0 until songs.length()) {
            val song = songs.getJSONObject(i)
            val artists = song.optJSONArray("artists") ?: JSONArray()
            val names = (0 until artists.length()).joinToString(" ") { artists.getJSONObject(it).optString("name") }
            if (!sameSong(version, song.optString("name"), names)) continue
            val k = ratio(track, version, song.optLong("duration") / 1000.0) ?: continue
            val text = JSONObject(httpGet("https://music.163.com/api/song/lyric?lv=1&id=" + song.optLong("id")))
                .optJSONObject("lrc")?.optString("lyric").orEmpty()
                .lines().filterNot { credits.containsMatchIn(it) }.joinToString("\n").trim()
            if (text.isBlank()) continue
            return if (stamp.containsMatchIn(text)) FoundLyrics(scale(text, k), null) else FoundLyrics(null, text)
        }
        return null
    }

    private fun ovh(track: AudioTrack, version: TrackVersion): FoundLyrics? {
        if (version.artist.isBlank()) return null
        val url = "https://api.lyrics.ovh/v1/" + Uri.encode(version.artist) + "/" + Uri.encode(version.title)
        return FoundLyrics(null, JSONObject(httpGet(url)).textOf("lyrics"))
    }
}
