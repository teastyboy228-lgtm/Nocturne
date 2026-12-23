package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class RelinkTest {
    private fun sig(id: Long, title: String, size: Long, duration: Long = 200_000L) =
        TrackSig(id, title, "Artist", "Album", duration, size)

    private val known = mapOf(1L to sig(1, "One", 100), 2L to sig(2, "Two", 200))

    @Test
    fun newIdsAreFollowed() {
        val library = listOf(sig(11, "One", 100), sig(12, "Two", 200))
        assertEquals(mapOf(1L to 11L, 2L to 12L), planRelink(known, library, setOf(1L, 2L)))
    }

    @Test
    fun reusedIdsAreDetected() {
        val library = listOf(sig(1, "Two", 200), sig(2, "One", 100))
        assertEquals(mapOf(1L to 2L, 2L to 1L), planRelink(known, library, setOf(1L, 2L)))
    }

    @Test
    fun missingTrackDoesNotJumpToExistingCopy() {
        val withCopy = known + (3L to sig(3, "One", 100))
        val library = listOf(sig(2, "Two", 200), sig(3, "One", 100))
        assertEquals(emptyMap<Long, Long>(), planRelink(withCopy, library, setOf(1L)))
    }

    @Test
    fun countsAreMerged() {
        assertEquals(mapOf(5L to 7), remapKeys(mapOf(1L to 3, 5L to 4), mapOf(1L to 5L)) { a, b -> a + b })
    }

    @Test
    fun signaturesSurviveEncoding() {
        val restored = decodeKnown(encodeKnown(known))
        assertEquals("Two", restored.getValue(2L).title)
        assertEquals(100L, restored.getValue(1L).sizeBytes)
    }
}
