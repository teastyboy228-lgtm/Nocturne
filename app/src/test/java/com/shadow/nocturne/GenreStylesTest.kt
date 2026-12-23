package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenreStylesTest {
    @Test
    fun versionsAreDetected() {
        assertEquals(listOf("Nightcore"), GenreStyles.detect("Nightcore - Monster", "", "Music/"))
        assertEquals(listOf("Slowed"), GenreStyles.detect("Song (slowed + reverb)", "", "Music/"))
        assertEquals(listOf("Remix"), GenreStyles.detect("Song (XYZ Remix)", "", "Music/"))
        assertEquals(listOf("Phonk"), GenreStyles.detect("Drift", "", "Music/Phonk/"))
        assertEquals(emptyList<String>(), GenreStyles.detect("Remixer of Dreams", "Reverb", "Music/"))
    }

    @Test
    fun mismatchKinds() {
        assertEquals(GenreIssue.FILL, GenreAudit.classify(emptyList(), listOf("Rock")))
        assertEquals(GenreIssue.REFINE, GenreAudit.classify(listOf("Rock"), listOf("Alternative Rock")))
        assertEquals(GenreIssue.CONFLICT, GenreAudit.classify(listOf("Pop"), listOf("Metal")))
        assertNull(GenreAudit.classify(listOf("Alternative Rock"), listOf("Rock")))
        assertNull(GenreAudit.classify(listOf("Rock", "Metal"), listOf("Metal")))
        assertNull(GenreAudit.classify(listOf("Remix", "Pop"), listOf("Pop")))
    }

    @Test
    fun familiesAndArtists() {
        assertEquals("Hip-Hop", GenreAudit.family("Trap"))
        assertEquals("Punk", GenreAudit.family("Pop Punk"))
        assertEquals("Electronic", GenreAudit.family("Trip-Hop"))
        assertEquals("Metal", GenreAudit.family("Metalcore"))
        assertEquals("A", GenreAudit.mainArtist("A feat. B"))
    }

    @Test
    fun remixIsAddedAsSecondGenre() {
        val tracks = listOf(TrackMeta(1, "Song (Remix)", "A", "", "Music/"))
        val result = resolveGenres(tracks, mapOf(1L to "Pop"))

        assertEquals("Pop", result.primaryById[1L])
        assertEquals(listOf("Pop", "Remix"), result.allById[1L])
    }
}
