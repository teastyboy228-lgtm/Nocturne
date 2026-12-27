package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleSignalsTest {
    @Test
    fun recentAndSkippedTracksWeighLess() {
        val neutral = shuffleWeight(TrackSignals())

        assertTrue(shuffleWeight(TrackSignals(hoursSinceLast = 1)) < neutral)
        assertTrue(shuffleWeight(TrackSignals(skips = 5)) < neutral)
        assertTrue(shuffleWeight(TrackSignals(rating = 5)) > neutral)
    }

    @Test
    fun spacingKeepsAllItemsAndSeparatesArtists() {
        val result = SmartShuffle.spaceArtists(listOf("a1", "a2", "b1", "c1"), { it.take(1) })

        assertEquals(listOf("a1", "b1", "c1", "a2"), result)
    }

    @Test
    fun remixIsNotConfidentMatch() {
        assertTrue(OnlineMatch.score("Song", "Band", 200_000, "Song", "Band", 201_000) >= OnlineMatch.CONFIDENT)
        assertTrue(OnlineMatch.score("Song", "Band", 200_000, "Song (Remix)", "Band", 201_000) < OnlineMatch.CONFIDENT)
    }

    @Test
    fun featuredAlbumAndRecentSkips() {
        val featured = SmartShuffle.spaceArtists(listOf("band", "band feat. x", "other"), { it })
        assertTrue(featured[1] == "other")

        val albums = SmartShuffle.spaceArtists(listOf("a:one", "b:one", "c:two"), { it.take(1) }, albumOf = { it.drop(2) })
        assertTrue(albums[1] == "c:two")

        val old = shuffleWeight(TrackSignals(plays = 3, skips = 3))
        assertTrue(shuffleWeight(TrackSignals(plays = 3, skips = 3, recentSkips = 3)) < old)
    }

    @Test
    fun genreTransitionsAreSmoothed() {
        val queue = listOf("Metal:a", "Ambient:b", "Metal:c", "Ambient:d")
        val jump = { x: String, y: String -> GenreGrouping.jump(x.substringBefore(':'), y.substringBefore(':')) }
        val result = SmartShuffle.spaceArtists(queue, { it }, jumpOf = jump)

        assertTrue(result[1] == "Metal:c")
        assertTrue(result.sorted() == queue.sorted())
    }
}
