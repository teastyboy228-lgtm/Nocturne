package com.shadow.nocturne

import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineVersionTest {
    @Test
    fun anotherRemixerIsAnotherTrack() {
        assertTrue(OnlineMatch.sameVersion("Song (Alpha Remix)", "Song (Alpha Remix)"))
        assertTrue(!OnlineMatch.sameVersion("Song (Alpha Remix)", "Song (Beta Remix)"))
        assertTrue(!OnlineMatch.sameVersion("Song (Alpha Remix)", "Song"))
    }

    @Test
    fun russianMarksEqualEnglish() {
        assertTrue(OnlineMatch.sameVersion("Песня (кавер)", "Песня (cover)"))
        assertTrue(!OnlineMatch.sameVersion("Песня - Alpha ремикс", "Песня"))
        assertTrue(OnlineMatch.sameVersion("Song (feat. Bob)", "Song"))
    }

    @Test
    fun wrongVersionIsNotConfident() {
        val score = OnlineMatch.score("Song (Alpha Remix)", "Band", 200_000L, "Song (Beta Remix)", "Band", 200_000L)

        assertTrue(score < OnlineMatch.CONFIDENT)
    }
}
