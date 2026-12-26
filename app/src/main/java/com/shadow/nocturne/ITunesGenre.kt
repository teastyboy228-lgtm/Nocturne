package com.shadow.nocturne

import android.net.Uri
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Жанр из iTunes для проверки библиотеки: запасной вариант, когда остальные ничего не знают. */
internal object ITunesGenre {
    /** iTunes пускает около 20 запросов в минуту. */
    private const val PAUSE_MS = 3100L

    // Лимит общий: треки проверяются по несколько сразу, а к iTunes ходят по очереди.
    private val turn = Mutex()

    suspend fun lookup(track: AudioTrack): List<String> = turn.withLock { search(track) }

    private suspend fun search(track: AudioTrack): List<String> {
        val version = TrackVersion.of(track)
        var artist = version.artist
        var title = version.title

        if (artist.isBlank()) {
            MetadataGuesser.splitArtistTitle(
                MetadataGuesser.cleanTitle(MetadataGuesser.stripExtension(track.fileName))
            )?.let { artist = it.first; title = it.second }
        }

        val query = Uri.encode("$artist ${OnlineMatch.baseTitle(title)}".trim())
        val cyrillic = (artist + title).any { it in '\u0400'..'\u04FF' }

        for (country in if (cyrillic) listOf("RU", "US") else listOf("US", "RU")) {
            delay(PAUSE_MS)
            val url = "https://itunes.apple.com/search?entity=song&limit=15&country=$country&term=$query"
            val genre = JSONObject(httpGet(url)).getJSONArray("results").objects()
                .filter {
                    val score = OnlineMatch.score(
                        title, artist, track.duration, it.optString("trackName"), it.optString("artistName"),
                        it.optLong("trackTimeMillis")
                    ) + KnownData.bonus(
                        track, null, it.optString("collectionName"), it.optString("releaseDate").take(4), null
                    )
                    score >= OnlineMatch.CONFIDENT
                }
                .map { it.optString("primaryGenreName") }.filter { it.isNotBlank() }
                .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

            if (genre != null) return Genres.parse(genre).map { it.second }
        }

        return emptyList()
    }
}
