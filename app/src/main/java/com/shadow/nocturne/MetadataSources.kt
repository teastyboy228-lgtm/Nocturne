package com.shadow.nocturne

import android.net.Uri
import org.json.JSONObject

/** Сколько ждать медленные источники при поиске данных трека. Один HTTP-запрос с повтором занимает до ~40 с. */
internal const val SOURCES_LIMIT_MS = 15_000L

/** Учёт уже известных данных трека и дополнительные источники. */
internal object KnownData {
    private val stamps = Regex("\\[[^\\]]*]|<[^>]*>")
    private fun words(text: String) =
        OnlineMatch.tokens(stamps.replace(text, " ")).filterTo(HashSet()) { it.length > 1 }

    /** 0..1: какая доля слов более короткого текста есть в другом. */
    fun lyricsOverlap(a: String?, b: String?): Double {
        if (a == null || b == null) return 0.0
        val x = words(a)
        val y = words(b)
        val size = minOf(x.size, y.size)
        return if (size < 10) 0.0 else x.count { it in y }.toDouble() / size
    }

    fun sameAlbum(mine: String, other: String): Boolean {
        if (MetadataGuesser.isMissing(mine) || other.isBlank()) return false
        val a = words(OnlineMatch.baseTitle(mine))
        return a.isNotEmpty() && a == words(OnlineMatch.baseTitle(other))
    }

    /** Прибавка к оценке за совпавшие альбом, год и текст. */
    fun bonus(track: AudioTrack, lyrics: String?, album: String, year: String, otherLyrics: String?): Double {
        var bonus = 0.0
        if (sameAlbum(track.album, album)) bonus += 0.08
        val other = year.toIntOrNull()
        if (track.year > 0 && other != null && kotlin.math.abs(track.year - other) <= 1) bonus += 0.05
        if (lyricsOverlap(lyrics, otherLyrics) >= 0.6) bonus += 0.15
        return bonus
    }
}

/** Deezer, MusicBrainz и LRCLIB одновременно. Ошибка или медлительность одного источника не мешает остальным. */
internal suspend fun extraCandidates(track: AudioTrack, lyrics: String?, artist: String, title: String): List<OnlineCandidate> {
    val base = OnlineMatch.baseTitle(title)
    val query = Uri.encode("$artist $base".trim())

    fun candidate(t: String, a: String, album: String, year: String, ms: Long, text: String? = null): OnlineCandidate {
        val score = OnlineMatch.score(title, artist, track.duration, t, a, ms) +
            KnownData.bonus(track, lyrics, album, year, text)
        return OnlineCandidate(t, a, album, year, "", ms, score.coerceAtMost(1.0))
    }

    fun deezer(): List<OnlineCandidate> {
        val data = JSONObject(httpGet("https://api.deezer.com/search?limit=15&q=$query")).getJSONArray("data")
        return data.objects().map {
            candidate(
                it.optString("title"), it.optJSONObject("artist")?.optString("name").orEmpty(),
                it.optJSONObject("album")?.optString("title").orEmpty(), "", it.optLong("duration") * 1000
            )
        }
    }

    fun musicBrainz(): List<OnlineCandidate> {
        var search = "recording:\"" + base.replace("\"", " ") + "\""
        if (artist.isNotBlank()) search += " AND artist:\"" + artist.replace("\"", " ") + "\""
        val list = JSONObject(httpGet("https://musicbrainz.org/ws/2/recording?fmt=json&limit=10&query=" + Uri.encode(search)))
            .getJSONArray("recordings")
        return list.objects().map {
            candidate(
                it.optString("title"),
                it.optJSONArray("artist-credit")?.optJSONObject(0)?.optString("name").orEmpty(),
                it.optJSONArray("releases")?.optJSONObject(0)?.optString("title").orEmpty(),
                it.optString("first-release-date").take(4), it.optLong("length")
            )
        }
    }

    fun lrclib(): List<OnlineCandidate> {
        return lrclibSearch("$artist $base".trim()).map {
            candidate(
                it.optString("trackName"), it.optString("artistName"),
                if (it.isNull("albumName")) "" else it.optString("albumName"), "",
                (it.optDouble("duration", 0.0) * 1000).toLong(),
                if (it.isNull("plainLyrics")) null else it.optString("plainLyrics")
            )
        }
    }

    return askAll(SOURCES_LIMIT_MS, listOf(::deezer, ::musicBrainz, ::lrclib)).flatMap { it?.value.orEmpty() }
}

/** Одна запись на «исполнитель + название»: пустые поля лучшей берутся из остальных источников. */
internal fun mergeCandidates(all: List<OnlineCandidate>): List<OnlineCandidate> =
    all.filter { it.score >= 0.35 }
        .sortedByDescending { it.score }
        .groupBy { Genres.squash(it.artist) + "|" + Genres.squash(it.title) }
        .values.map { same ->
            val best = same.first()
            fun pick(field: (OnlineCandidate) -> String) = same.map(field).firstOrNull { it.isNotBlank() }.orEmpty()
            OnlineCandidate(best.title, best.artist, pick { it.album }, pick { it.year }, pick { it.genre }, best.durationMs, best.score)
        }
