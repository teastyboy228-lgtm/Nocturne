package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun trackCountUsesRussianPluralForms() {
        assertEquals("0 треков", formatRussianTrackCount(0))
        assertEquals("1 трек", formatRussianTrackCount(1))
        assertEquals("2 трека", formatRussianTrackCount(2))
        assertEquals("4 трека", formatRussianTrackCount(4))
        assertEquals("5 треков", formatRussianTrackCount(5))
        assertEquals("11 треков", formatRussianTrackCount(11))
        assertEquals("12 треков", formatRussianTrackCount(12))
        assertEquals("14 треков", formatRussianTrackCount(14))
        assertEquals("21 трек", formatRussianTrackCount(21))
        assertEquals("22 трека", formatRussianTrackCount(22))
        assertEquals("101 трек", formatRussianTrackCount(101))
        assertEquals("111 треков", formatRussianTrackCount(111))
    }

    @Test
    fun durationIsFormattedAsMinutesAndSeconds() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:05", formatDuration(5_000L))
        assertEquals("1:05", formatDuration(65_000L))
        assertEquals("10:00", formatDuration(600_000L))
        assertEquals("61:01", formatDuration(3_661_000L))
    }

    @Test
    fun totalDurationSwitchesToHours() {
        assertEquals("1 мин", formatTotalDuration(0L))
        assertEquals("1 мин", formatTotalDuration(59_000L))
        assertEquals("45 мин", formatTotalDuration(45 * 60_000L))
        assertEquals("1 ч 0 мин", formatTotalDuration(60 * 60_000L))
        assertEquals("2 ч 14 мин", formatTotalDuration(134 * 60_000L))
    }
}
