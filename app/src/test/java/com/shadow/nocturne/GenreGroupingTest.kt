package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenreGroupingTest {
    private fun e(id: Long, detailed: String, file: String = "", artist: String = "A$id", notFound: Boolean = false) =
        GenreEvidence(id, artist, "t", list(detailed), list(file), notFound)

    private fun list(s: String) = s.split(";").map { it.trim() }.filter { it.isNotEmpty() }

    @Test
    fun namesAreGroupedBySound() {
        mapOf(
            "Melodic Death Metal" to "Metal", "Folk Metal" to "Metal", "Pop Punk" to "Punk & Hardcore",
            "Electropop" to "Pop", "Trip-Hop" to "Ambient & Chill", "Liquid Funk" to "Electronic",
            "Deep House" to "Electronic", "Alternative Rock" to "Rock", "Game" to "Soundtrack", "Classic Rock" to "Rock", "Post-Punk" to "Alternative",
            "Indie Folk" to "Alternative", "Cloud Rap" to "Hip-Hop", "Reggaeton" to "Latin", "Russian Rock" to "Rock"
        ).forEach { (name, group) -> assertEquals(name, group, GenreGrouping.groupOf(name)) }
        assertNull(GenreGrouping.groupOf("Qwerty"))
    }

    @Test
    fun preciseGenreBeatsGeneralFileTag() {
        val result = GenreGrouping.apply(List(3) { e(it.toLong(), "Alternative Metal", "Rock") }, GenreLevel.NORMAL)
        assertEquals(listOf("Metal"), result.allById[0L])
    }

    @Test
    fun bigLibraryMergesGroupsUnderTwentyTracks() {
        val tracks = List(1600) { e(it.toLong(), "Rock") } + List(8) { e(2000L + it, "Punk") } +
            List(25) { e(3000L + it, "Metal") }
        val result = GenreGrouping.apply(tracks, GenreLevel.NORMAL)

        assertEquals("Rock", result.primaryById[2000L])
        assertEquals("Metal", result.primaryById[3000L])
    }

    @Test
    fun descriptorsAreSkippedAndSmallGroupsFallBack() {
        val tracks = List(5) { e(it.toLong(), "Pop") } + e(8, "Ballad; Pop") + e(9, "Reggae")
        val result = GenreGrouping.apply(tracks, GenreLevel.NORMAL)
        assertEquals(listOf("Pop"), result.allById[8L])
        assertEquals("Pop", result.primaryById[9L])
    }

    @Test
    fun originComesFromFileTag() {
        val result = GenreGrouping.apply(List(3) { e(it.toLong(), "Rock", "Russian Rock") }, GenreLevel.NORMAL)
        assertEquals("Russian Rock", result.primaryById[0L])
    }

    @Test
    fun notFoundAndUnknownKeepFileGenres() {
        val result = GenreGrouping.apply(
            listOf(e(1, "Gothenburg Metal", "Gothenburg Metal", notFound = true), e(2, "Qwerty", "Qwerty")),
            GenreLevel.NORMAL
        )
        assertEquals("Gothenburg Metal", result.primaryById[1L])
        assertEquals("Qwerty", result.primaryById[2L])
    }

    @Test
    fun rareGroupJoinsItsFamily() {
        val tracks = List(5) { e(it.toLong(), "Rock") } + e(9, "Indie")
        assertEquals("Rock", GenreGrouping.apply(tracks, GenreLevel.NORMAL).primaryById[9L])
    }

    @Test
    fun rareFileGenresJoinTheirGroup() {
        val rock = (1L..8L).map { GenreEvidence(it, "Band$it", "Song", listOf("Rock"), listOf("Rock")) }
        val pop = (11L..18L).map { GenreEvidence(it, "Singer$it", "Song", listOf("Pop"), listOf("Pop")) }
        val rare = listOf(
            GenreEvidence(30L, "A", "S", emptyList(), listOf("Christian (Rock)"), notFound = true),
            GenreEvidence(31L, "B", "S", emptyList(), listOf("Современная музыка для взрослых"), notFound = true)
        )
        val result = GenreGrouping.apply(rock + pop + rare, GenreLevel.NORMAL)

        assertEquals("Rock", result.primaryById[30L])
        assertEquals("Pop", result.primaryById[31L])
    }
}
