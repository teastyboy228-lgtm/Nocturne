package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFilterTest {
    private val now = 1_000_000_000_000L
    private val hour = 3600L
    private val day = 86_400L

    // id → дата добавления в секундах
    private val dates = mapOf(
        1L to now / 1000 - 2 * hour,
        2L to now / 1000 - 30 * hour,
        3L to now / 1000 - 5 * day,
        4L to now / 1000 - 40 * day,
        5L to 0L
    )

    private fun filter(window: RecentWindow) = filterRecent(listOf(4L, 2L, 5L, 1L, 3L), now, window) { dates.getValue(it) }

    @Test
    fun last24HoursKeepsOnlyFreshTracks() {
        assertEquals(listOf(1L), filter(RecentWindow(24, RecentUnit.HOURS)))
    }

    @Test
    fun last7DaysIsSortedNewestFirst() {
        assertEquals(listOf(1L, 2L, 3L), filter(RecentWindow(7, RecentUnit.DAYS)))
    }

    @Test
    fun customPeriodInWeeksAndMonths() {
        assertEquals(listOf(1L, 2L, 3L), filter(RecentWindow(1, RecentUnit.WEEKS)))
        assertEquals(listOf(1L, 2L, 3L, 4L), filter(RecentWindow(2, RecentUnit.MONTHS)))
    }

    @Test
    fun allTimeKeepsEverythingUnknownDateLast() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), filter(RecentWindow.ALL))
    }

    @Test
    fun unknownDateNeverMatchesPeriod() {
        assertTrue(5L !in filter(RecentWindow(999, RecentUnit.MONTHS)))
    }

    @Test
    fun labelsUseRussianPlurals() {
        assertEquals("24 часа", RecentWindow(24, RecentUnit.HOURS).label())
        assertEquals("1 день", RecentWindow(1, RecentUnit.DAYS).label())
        assertEquals("11 дней", RecentWindow(11, RecentUnit.DAYS).label())
        assertEquals("22 дня", RecentWindow(22, RecentUnit.DAYS).label())
        assertEquals("2 недели", RecentWindow(2, RecentUnit.WEEKS).label())
        assertEquals("за последние 1 неделю", RecentWindow(1, RecentUnit.WEEKS).subtitle())
        assertEquals("за всё время", RecentWindow.ALL.subtitle())
    }

    @Test
    fun inputIsValidatedAndClamped() {
        assertNull(RecentWindow.of("", RecentUnit.DAYS))
        assertNull(RecentWindow.of("0", RecentUnit.DAYS))
        assertNull(RecentWindow.of("abc", RecentUnit.DAYS))
        assertEquals(RecentWindow(10, RecentUnit.DAYS), RecentWindow.of(" 10 ", RecentUnit.DAYS))
        assertEquals(RecentWindow.MAX_VALUE, RecentWindow.of("5000", RecentUnit.HOURS)?.value)
    }

    @Test
    fun serializationRoundTrips() {
        val custom = RecentWindow(36, RecentUnit.HOURS)

        assertEquals(custom, RecentWindow.parse(custom.serialize()))
        assertEquals(RecentWindow.ALL, RecentWindow.parse(RecentWindow.ALL.serialize()))
        assertEquals(RecentWindow.DEFAULT, RecentWindow.parse(null))
        assertEquals(RecentWindow.DEFAULT, RecentWindow.parse("мусор"))
    }

    @Test
    fun historyIsLimitedToLimitAndDeduplicated() {
        var history = emptyList<Long>()

        for (id in 1L..150L) history = pushHistory(history, id)

        assertEquals(HISTORY_LIMIT, history.size)
        assertEquals(150L, history.first())
        assertEquals(51L, history.last())

        history = pushHistory(history, 100L)

        assertEquals(HISTORY_LIMIT, history.size)
        assertEquals(100L, history.first())
        assertEquals(1, history.count { it == 100L })
    }
}
