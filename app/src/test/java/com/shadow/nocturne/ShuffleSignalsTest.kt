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
}
