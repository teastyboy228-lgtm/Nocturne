package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreVoteTest {
    private fun ballot(weight: Double, vararg genres: String) = GenreBallot(genres.toList(), weight)

    @Test
    fun agreementBeatsSingleSource() {
        val result = GenreVote.decide(
            listOf(
                ballot(GenreVote.LASTFM_TRACK, "Electronic"),
                ballot(GenreVote.MUSICBRAINZ_ARTIST, "Metal"),
                ballot(GenreVote.DISCOGS, "Metal")
            )
        )

        assertEquals(listOf("Metal"), result)
    }

    @Test
    fun singleAnswerIsAccepted() {
        assertEquals(listOf("Rock"), GenreVote.decide(listOf(ballot(GenreVote.DEEZER_ALBUM, "Rock"))))
        assertTrue(GenreVote.decide(emptyList()).isEmpty())
    }

    @Test
    fun regionalNameWins() {
        val result = GenreVote.decide(
            listOf(ballot(GenreVote.LASTFM_TRACK, "Rock"), ballot(GenreVote.MUSICBRAINZ_ARTIST, "Russian Rock"))
        )

        assertEquals(listOf("Russian Rock"), result)
    }

    @Test
    fun lastFmNoiseIsDropped() {
        val tags = listOf("seen live" to 100, "female vocalists" to 80, "Starset" to 70, "metal" to 60, "rock" to 5)

        assertEquals(listOf("Metal"), GenreTags.pick(tags, "Starset"))
    }

    @Test
    fun deezerShelvesAreNotGenres() {
        assertEquals(listOf("Soundtrack"), GenreTags.fromDeezer(listOf("Asian Music", "Films/Games")))
    }
}
