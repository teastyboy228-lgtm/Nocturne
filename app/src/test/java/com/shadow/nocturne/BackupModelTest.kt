package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupModelTest {
    private fun sig(id: Long, title: String, artist: String = "Исполнитель", durationMs: Long = 200_000L, size: Long = 5_000_000L) =
        TrackSig(id, title, artist, "Альбом", durationMs, size)

    @Test
    fun sameIdWithSameTitleMatches() {
        val matcher = TrackMatcher(listOf(sig(1, "Песня"), sig(2, "Другая", size = 1L)))

        assertEquals(1L, matcher.match(sig(1, "песня ")))
    }

    @Test
    fun reusedIdForDifferentTrackDoesNotMatchById() {
        // На новом устройстве id 1 принадлежит другому треку; настоящий находится по размеру.
        val matcher = TrackMatcher(listOf(sig(1, "Чужая", size = 111L, durationMs = 90_000L), sig(7, "Песня", size = 5_000_000L)))

        assertEquals(7L, matcher.match(sig(1, "Песня", size = 5_000_000L)))
    }

    @Test
    fun matchesByTitleArtistAndDurationWhenSizeDiffers() {
        val matcher = TrackMatcher(listOf(sig(9, "Песня", size = 4_000_000L, durationMs = 200_900L)))

        assertEquals(9L, matcher.match(sig(1, "Песня", size = 5_000_000L, durationMs = 200_000L)))
    }

    @Test
    fun ambiguousMatchIsRejected() {
        val matcher = TrackMatcher(listOf(sig(3, "Песня", size = 4_000_000L), sig(4, "Песня", size = 4_100_000L)))

        assertNull(matcher.match(sig(1, "Песня", size = 5_000_000L)))
    }

    @Test
    fun differentDurationIsNotTheSameTrack() {
        val matcher = TrackMatcher(listOf(sig(5, "Песня", size = 4_000_000L, durationMs = 260_000L)))

        assertNull(matcher.match(sig(1, "Песня", size = 5_000_000L, durationMs = 200_000L)))
    }
}
