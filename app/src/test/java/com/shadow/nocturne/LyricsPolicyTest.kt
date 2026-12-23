package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPolicyTest {
    private val synced = TrackLyrics(null, listOf(LrcLine(1000, "a")))
    private val plain = TrackLyrics("текст", null)
    private val none = TrackLyrics(null, null)

    @Test
    fun keyIgnoresTagEditsWhenSizeKnown() {
        val a = LyricsKey.of(5_000_000L, 215_300L, "Starset", "Monster")
        val b = LyricsKey.of(5_000_000L, 215_300L, "STARSET", "Monster (edited)")

        assertEquals(a, b)
    }

    @Test
    fun keyDiffersForDifferentFiles() {
        assertNotEquals(LyricsKey.of(5_000_000L, 215_300L, "a", "b"), LyricsKey.of(5_000_001L, 215_300L, "a", "b"))
        assertNotEquals(LyricsKey.of(5_000_000L, 215_300L, "a", "b"), LyricsKey.of(5_000_000L, 215_301L, "a", "b"))
    }

    @Test
    fun keyFallsBackToNamesWithoutSize() {
        val a = LyricsKey.of(0L, 215_300L, "Starset", "Monster!")
        val b = LyricsKey.of(0L, 215_900L, "starset", "monster")

        assertEquals(a, b)
        assertNotEquals(a, LyricsKey.of(0L, 215_300L, "Starset", "Other"))
    }

    @Test
    fun syncedBeatsPlainFromAnySource() {
        assertSame(synced, chooseLyrics(listOf(plain, synced, null)))
        assertSame(synced, chooseLyrics(listOf(null, plain, synced)))
    }

    @Test
    fun orderDecidesBetweenEqualKinds() {
        val second = TrackLyrics("другой", null)

        assertSame(plain, chooseLyrics(listOf(plain, second)))
    }

    @Test
    fun nothingFoundGivesNull() {
        assertNull(chooseLyrics(listOf(null, none)))
        assertNull(chooseLyrics(emptyList()))
    }

    @Test
    fun missExpiresAfterThirtyDays() {
        val now = 100L * MissPolicy.TTL_MS

        assertTrue(MissPolicy.fresh(now - MissPolicy.TTL_MS + 1, now))
        assertFalse(MissPolicy.fresh(now - MissPolicy.TTL_MS, now))
        assertFalse(MissPolicy.fresh(0L, now))
    }

    @Test
    fun missIsRememberedOnlyWhenMostSourcesAnswered() {
        assertTrue(MissPolicy.conclusive(failures = 0, asked = 4))
        assertTrue(MissPolicy.conclusive(failures = 1, asked = 4))
        assertFalse(MissPolicy.conclusive(failures = 2, asked = 4))
        assertFalse(MissPolicy.conclusive(failures = 0, asked = 0))
    }
}
