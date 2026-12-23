package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscogsTest {
    private fun hit(title: String, year: String, genres: List<String>, styles: List<String>) =
        DiscogsHit(title, year, genres, styles)

    @Test
    fun picksMostFrequentStylesOfTheArtist() {
        val info = Discogs.summarize(
            listOf(
                hit("Starset - Vessels", "2017", listOf("Rock"), listOf("Alternative Rock", "Post-Grunge")),
                hit("Starset - Transmissions", "2019", listOf("Rock"), listOf("Alternative Rock", "Hard Rock")),
                hit("Starset - Vessels (Deluxe)", "2018", listOf("Rock"), listOf("Alternative Rock", "Post-Grunge"))
            ),
            "Starset"
        )!!

        assertEquals("Rock; Alternative Rock; Post-Grunge", info.genre)
        assertEquals("2017", info.year)
        assertEquals("Vessels", info.album)
    }

    @Test
    fun ignoresCompilationsAndOtherArtists() {
        val info = Discogs.summarize(
            listOf(
                hit("Various - Rock Hits", "2001", listOf("Pop"), listOf("Euro-Disco")),
                hit("Someone Else - Monster", "2005", listOf("Jazz"), listOf("Bop")),
                hit("Starset (3) - Monster", "2014", listOf("Rock"), emptyList())
            ),
            "Starset"
        )!!

        assertEquals("Rock", info.genre)
        assertEquals("2014", info.year)
    }

    @Test
    fun noMatchingArtistGivesNull() {
        assertNull(Discogs.summarize(listOf(hit("Other - Song", "2000", listOf("Pop"), emptyList())), "Starset"))
        assertNull(Discogs.summarize(emptyList(), "Starset"))
    }

    @Test
    fun tidiesAwkwardDiscogsGenres() {
        val info = Discogs.summarize(
            listOf(hit("Artist - Album", "", listOf("Folk, World, & Country", "Non-Music"), emptyList())), "Artist"
        )!!

        assertEquals("Folk", info.genre)
        assertEquals("", info.year)
    }

    @Test
    fun stripsNumberSuffixFromArtist() {
        assertEquals("Starset", Discogs.cleanArtist("Starset (3)"))
        assertEquals("Starset", Discogs.cleanArtist("Starset"))
    }

    @Test
    fun masksToken() {
        assertEquals("abcd…wxyz", Discogs.mask("abcdefghijklmnopqrstuvwxyz"))
        assertEquals("…", Discogs.mask("short"))
    }
}
