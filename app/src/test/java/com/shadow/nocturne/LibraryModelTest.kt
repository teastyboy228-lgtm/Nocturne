package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryModelTest {
    private fun facts(
        favorite: Boolean = false,
        plays: Int = 0,
        addedSec: Long = 1_000_000L,
        format: String = "MP3",
        durationMs: Long = 200_000L,
        tagsComplete: Boolean = true
    ) = TrackFacts(favorite, plays, addedSec, format, durationMs, tagsComplete)

    @Test
    fun unknownTagsAreRecognised() {
        assertTrue(isUnknownTag(null))
        assertTrue(isUnknownTag(""))
        assertTrue(isUnknownTag("  <unknown> "))
        assertTrue(isUnknownTag("Unknown Artist"))
        assertFalse(isUnknownTag("Queen"))
        assertEquals(UNKNOWN_ARTIST_LABEL, artistLabel("<unknown>"))
        assertEquals("Queen", artistLabel("  Queen "))
        assertEquals(NO_ALBUM_LABEL, albumLabel(""))
    }

    @Test
    fun yearsAndDecades() {
        assertEquals("1994", yearLabel(1994))
        assertEquals(NO_YEAR_LABEL, yearLabel(0))
        assertEquals("1990-е", decadeLabel(1994))
        assertEquals(NO_YEAR_LABEL, decadeLabel(0))
    }

    @Test
    fun lettersForQuickNavigation() {
        assertEquals('А', letterOf("  альбом"))
        assertEquals('Е', letterOf("Ёлка"))
        assertEquals('Q', letterOf("queen"))
        assertEquals('#', letterOf("7 rings"))
        assertEquals('#', letterOf("«Кино»"))
        assertEquals('#', letterOf(""))
    }

    @Test
    fun trackNumberSplitsDisc() {
        assertEquals(0 to 0, splitTrackNumber(0))
        assertEquals(0 to 7, splitTrackNumber(7))
        assertEquals(2 to 5, splitTrackNumber(2005))
        assertEquals(1 to 12, splitTrackNumber(1012))
    }

    @Test
    fun formatLabels() {
        assertEquals("MP3", formatLabelFromMime("audio/mpeg"))
        assertEquals("FLAC", formatLabelFromMime("audio/flac"))
        assertEquals("M4A", formatLabelFromMime("audio/mp4"))
        assertEquals("OGG", formatLabelFromMime("audio/ogg"))
        assertEquals("Opus", formatLabelFromMime("audio/opus"))
        assertEquals("WAV", formatLabelFromMime("audio/x-wav"))
        assertEquals("Другое", formatLabelFromMime(""))
    }

    @Test
    fun emptyFilterAcceptsEverything() {
        val filter = LibraryFilter()

        assertFalse(filter.isActive)
        assertEquals(0, filter.activeCount)
        assertTrue(filter.matches(facts(), 2_000_000L))
    }

    @Test
    fun filterByFavoritesAndPlays() {
        assertTrue(LibraryFilter(favoritesOnly = true).matches(facts(favorite = true), 0L))
        assertFalse(LibraryFilter(favoritesOnly = true).matches(facts(favorite = false), 0L))

        assertTrue(LibraryFilter(plays = PlaysFilter.NEVER).matches(facts(plays = 0), 0L))
        assertFalse(LibraryFilter(plays = PlaysFilter.NEVER).matches(facts(plays = 1), 0L))
        assertTrue(LibraryFilter(plays = PlaysFilter.OFTEN).matches(facts(plays = 5), 0L))
        assertFalse(LibraryFilter(plays = PlaysFilter.OFTEN).matches(facts(plays = 4), 0L))
    }

    @Test
    fun filterByAddedPeriod() {
        val now = 10_000_000L
        val week = LibraryFilter(addedDays = 7)

        assertTrue(week.matches(facts(addedSec = now - 86_400L), now))
        assertFalse(week.matches(facts(addedSec = now - 8 * 86_400L), now))
        // Дата добавления неизвестна: под «недавние» не попадает.
        assertFalse(week.matches(facts(addedSec = 0L), now))
    }

    @Test
    fun filterByFormatDurationAndTags() {
        assertTrue(LibraryFilter(formats = setOf("FLAC")).matches(facts(format = "FLAC"), 0L))
        assertFalse(LibraryFilter(formats = setOf("FLAC")).matches(facts(format = "MP3"), 0L))

        val medium = LibraryFilter(duration = DurationFilter.MEDIUM)

        assertTrue(medium.matches(facts(durationMs = 120_000L), 0L))
        assertTrue(medium.matches(facts(durationMs = 299_999L), 0L))
        assertFalse(medium.matches(facts(durationMs = 300_000L), 0L))
        assertFalse(medium.matches(facts(durationMs = 60_000L), 0L))

        val incomplete = LibraryFilter(incompleteTagsOnly = true)

        assertTrue(incomplete.matches(facts(tagsComplete = false), 0L))
        assertFalse(incomplete.matches(facts(tagsComplete = true), 0L))
    }

    @Test
    fun activeCountCountsEachCondition() {
        val filter = LibraryFilter(favoritesOnly = true, addedDays = 7, formats = setOf("MP3"))

        assertTrue(filter.isActive)
        assertEquals(3, filter.activeCount)
    }

    private data class Item(val title: String, val artist: String, val durationMs: Long)

    private fun duplicates(items: List<Item>) =
        findDuplicateGroups(items, { it.title }, { it.artist }, { it.durationMs })

    @Test
    fun duplicatesIgnoreCaseAndPunctuation() {
        val groups = duplicates(
            listOf(
                Item("Bohemian Rhapsody", "Queen", 354_000L),
                Item("bohemian  rhapsody!", "QUEEN", 354_500L),
                Item("Another One Bites the Dust", "Queen", 215_000L)
            )
        )

        assertEquals(1, groups.size)
        assertEquals(2, groups[0].size)
    }

    @Test
    fun differentLengthsAreNotDuplicates() {
        val groups = duplicates(
            listOf(
                Item("Song", "Artist", 200_000L),
                Item("Song", "Artist", 260_000L)
            )
        )

        assertTrue(groups.isEmpty())
    }

    @Test
    fun duplicatesSplitByDurationClusters() {
        val groups = duplicates(
            listOf(
                Item("Song", "A", 100_000L),
                Item("Song", "A", 101_000L),
                Item("Song", "A", 300_000L),
                Item("Song", "A", 301_000L)
            )
        )

        assertEquals(2, groups.size)
        assertTrue(groups.all { it.size == 2 })
    }

    @Test
    fun unknownArtistsMatchEachOther() {
        val groups = duplicates(
            listOf(
                Item("Track", "<unknown>", 180_000L),
                Item("Track", "", 180_000L)
            )
        )

        assertEquals(1, groups.size)
    }

    @Test
    fun emptyTitlesAreSkipped() {
        assertTrue(duplicates(listOf(Item("", "A", 1000L), Item("", "A", 1000L))).isEmpty())
    }

    @Test
    fun bytesAreFormatted() {
        assertEquals("—", formatBytes(0L))
        assertTrue(formatBytes(512L * 1024L).endsWith("КБ"))
        assertTrue(formatBytes(5L * 1024L * 1024L).endsWith("МБ"))
        assertTrue(formatBytes(3L * 1024L * 1024L * 1024L).endsWith("ГБ"))
    }
}
