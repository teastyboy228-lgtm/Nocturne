package com.shadow.nocturne

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Голоса источников. [answered] — сколько источников ответило, [complete] — ответили все, кого стоило
 * спросить: иначе «ничего не найдено» ещё не окончательно.
 */
internal class GenreVotes(val ballots: List<GenreBallot>, val answered: Int, val complete: Boolean)

/** Опрашивает источники жанров одновременно. iTunes сюда не входит: у него жёсткий лимит запросов. */
internal object GenreLookup {
    private class Source(val name: String, val weight: Double, val ask: () -> List<String>)

    suspend fun collect(
        artist: String, title: String, durationMs: Long, withDiscogsAndMusicBrainz: Boolean = true
    ): GenreVotes = coroutineScope {
        val main = GenreAudit.mainArtist(artist).ifBlank { artist }
        val sources = mutableListOf<Source>()

        // Без исполнителя или ключа источник не делает запроса, и его «пусто» ответом не считается.
        if (main.isNotBlank()) {
            if (LastFm.key().isNotEmpty()) {
                sources += Source("Last.fm", GenreVote.LASTFM_TRACK) { LastFm.trackGenres(main, title) }
                sources += Source("Last.fm", GenreVote.LASTFM_ARTIST) { LastFm.artistGenres(main) }
            }
            sources += Source("Deezer", GenreVote.DEEZER_ALBUM) { DeezerGenres.lookup(main, title, durationMs) }
        }

        if (withDiscogsAndMusicBrainz) {
            if (main.isNotBlank()) {
                sources += Source("MusicBrainz", GenreVote.MUSICBRAINZ_ARTIST) {
                    val found = listOf(artist, main).distinct().firstNotNullOfOrNull { ArtistGenres.lookup(it) }
                    Genres.parse(found).map { it.second }
                }
            }
            if (Discogs.token().isNotEmpty()) {
                sources += Source("Discogs", GenreVote.DISCOGS) {
                    Genres.parse(Discogs.lookup(artist, title)?.genre).map { it.second }
                }
            }
        }

        val (paused, ready) = sources.partition { SourceHealth.isDown(it.name) }
        val replies = ready.map { source -> async(Dispatchers.IO) { source to Reply.of(source.ask) } }.awaitAll()
        val ballots = mutableListOf<GenreBallot>()
        var answered = 0
        // Отклонённый ключ не делает ответ неполным: такой источник просто не голосует.
        var complete = paused.all { it.name == "Last.fm" && LastFm.rejected }

        replies.forEach { (source, reply) ->
            val error = reply.error

            when {
                error == null || SourceHealth.isAnswer(error) -> {
                    SourceHealth.ok(source.name)
                    answered++
                    reply.value?.takeIf { it.isNotEmpty() }?.let { ballots += GenreBallot(it, source.weight) }
                }
                error is LastFmKeyRejected -> {
                    LastFm.rejected = true
                    SourceHealth.failed(source.name, HttpError(401))
                }
                else -> {
                    SourceHealth.failed(source.name, error)
                    complete = false
                }
            }
        }

        GenreVotes(ballots, answered, complete)
    }
}
