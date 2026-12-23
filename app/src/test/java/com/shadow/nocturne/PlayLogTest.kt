package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayLogTest {
    private val hour = 3_600_000L
    private val now = 1_000_000_000_000L

    @Test
    fun roundTripAndGarbage() {
        val entries = listOf(PlayLog.Entry(1, 10), PlayLog.Entry(2, 20))

        assertEquals(entries, PlayLog.parse(PlayLog.serialize(entries)))
        assertEquals(listOf(PlayLog.Entry(3, 30)), PlayLog.parse("x@1,3@30,4,5@,@6,7@y"))
        assertEquals(emptyList<PlayLog.Entry>(), PlayLog.parse(""))
    }

    @Test
    fun appendDropsOldEntriesAndCapsSize() {
        val old = PlayLog.serialize(listOf(PlayLog.Entry(1, now - PlayLog.MAX_AGE_MS - 1), PlayLog.Entry(2, now - hour)))

        assertEquals(listOf(PlayLog.Entry(2, now - hour), PlayLog.Entry(9, now)), PlayLog.parse(PlayLog.append(old, 9, now)))

        var raw = ""
        for (i in 1..(PlayLog.MAX_ENTRIES + 50)) raw = PlayLog.append(raw, i.toLong(), now)

        val parsed = PlayLog.parse(raw)

        assertEquals(PlayLog.MAX_ENTRIES, parsed.size)
        assertEquals((PlayLog.MAX_ENTRIES + 50).toLong(), parsed.last().id)
    }

    @Test
    fun listenAgainNeedsTwoPlaysWithin72HoursAndRanksRecentFirst() {
        val entries = listOf(
            PlayLog.Entry(1, now - 1 * hour), PlayLog.Entry(1, now - 5 * hour), PlayLog.Entry(1, now - 9 * hour),
            PlayLog.Entry(2, now - 60 * hour), PlayLog.Entry(2, now - 61 * hour),
            PlayLog.Entry(3, now - 2 * hour),
            PlayLog.Entry(4, now - 100 * hour), PlayLog.Entry(4, now - 101 * hour), PlayLog.Entry(4, now - 102 * hour)
        )

        val result = PlayLog.listenAgain(entries, now)

        assertEquals(listOf(1L, 2L), result.map { it.id })
        assertEquals(listOf(3, 2), result.map { it.plays })
    }
}
