package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayCountsTest {

    @Test
    fun parsesValidEntries() {
        assertEquals(mapOf(1L to 2, 3L to 4), PlayCounts.parse("1:2,3:4"))
    }

    @Test
    fun ignoresEmptyAndBrokenEntries() {
        assertEquals(emptyMap<Long, Int>(), PlayCounts.parse(""))
        assertEquals(mapOf(2L to 7), PlayCounts.parse("x:1,2:7,3:y,4,5:"))
    }

    @Test
    fun incrementCreatesAndUpdatesEntries() {
        assertEquals("5:1", PlayCounts.increment("", 5L))
        assertEquals("5:1,7:4", PlayCounts.increment("5:1,7:3", 7L))
        assertEquals("5:1,7:3,9:1", PlayCounts.increment("5:1,7:3", 9L))
    }

    @Test
    fun serializeAndParseAreSymmetric() {
        val counts = linkedMapOf(10L to 3, 2L to 1, 99L to 12)

        assertEquals(counts, PlayCounts.parse(PlayCounts.serialize(counts)))
    }
}
