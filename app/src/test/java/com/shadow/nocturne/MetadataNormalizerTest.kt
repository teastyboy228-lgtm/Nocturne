package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataNormalizerTest {
    @Test
    fun artistCaseVariantsShareKey() {
        assertEquals(ArtistNames.key("Starset"), ArtistNames.key("STARSET"))
        assertEquals(ArtistNames.key("Starset"), ArtistNames.key("  starset  "))
        assertEquals(ArtistNames.key("Guns N\u2019 Roses"), ArtistNames.key("guns n' roses"))
    }

    @Test
    fun differentArtistsStayDifferent() {
        assertTrue(ArtistNames.key("Starset") != ArtistNames.key("Starseed"))
    }

    @Test
    fun cyrillicCaseIsMerged() {
        assertEquals(ArtistNames.key("Король и Шут"), ArtistNames.key("КОРОЛЬ И ШУТ"))
    }

    @Test
    fun mostFrequentSpellingWins() {
        val map = ArtistNames.canonicalMap(listOf("MGMT", "MGMT", "MGMT", "Mgmt"))

        assertEquals("MGMT", map["MGMT"])
        assertEquals("MGMT", map["Mgmt"])
    }

    @Test
    fun tieGoesToMixedCase() {
        val map = ArtistNames.canonicalMap(listOf("STARSET", "Starset"))

        assertEquals("Starset", map["STARSET"])
        assertEquals("Starset", map["Starset"])
    }

    @Test
    fun genreWithSeveralValuesIsSplit() {
        assertEquals(listOf("Rock", "Metal"), Genres.parse("Rock; Metal").map { it.second })
        assertEquals(listOf("Rock", "Pop"), Genres.parse("Rock/Pop").map { it.second })
        assertEquals(listOf("Rock", "Pop"), Genres.parse("rock\u0000pop").map { it.second })
    }

    @Test
    fun hipHopSynonymsGiveOneGenre() {
        assertEquals(listOf("Hip-Hop"), Genres.parse("Hip-Hop/Rap").map { it.second })
        assertEquals(listOf("Hip-Hop"), Genres.parse("hip hop").map { it.second })
    }

    @Test
    fun numericId3GenresAreResolved() {
        assertEquals(listOf("Rock"), Genres.parse("(17)").map { it.second })
        assertEquals(listOf("Rock"), Genres.parse("17").map { it.second })
        assertEquals(listOf("Rock"), Genres.parse("(17)Rock").map { it.second })
    }

    @Test
    fun placeholdersAreNotGenres() {
        assertTrue(Genres.parse("Unknown").isEmpty())
        assertTrue(Genres.parse("<unknown>").isEmpty())
        assertTrue(Genres.parse("Other").isEmpty())
        assertTrue(Genres.parse("(255)").isEmpty())
        assertTrue(Genres.parse("  ").isEmpty())
        assertTrue(Genres.parse(null).isEmpty())
    }

    @Test
    fun capsGenreIsPrettified() {
        assertEquals("Post-Rock", Genres.parse("POST-ROCK").single().second)
        assertEquals("Rock", Genres.parse("ROCK").single().second)
    }

    private fun meta(id: Long, artist: String, album: String, folder: String = "Music/", title: String = "T$id") =
        TrackMeta(id, title, artist, album, folder)

    @Test
    fun severalGenresPickTheOneUsedByArtist() {
        val tracks = listOf(
            meta(1, "Starset", "Vessels"),
            meta(2, "Starset", "Vessels")
        )
        val result = resolveGenres(tracks, mapOf(1L to "Rock; Alternative", 2L to "Alternative"))

        assertEquals("Alternative", result.primaryById[1L])
        assertEquals(listOf("Rock", "Alternative"), result.allById[1L])
        assertEquals(1, result.stats.multiGenre)
    }

    @Test
    fun missingGenreIsTakenFromAlbum() {
        val tracks = listOf(
            meta(1, "Starset", "Vessels"),
            meta(2, "STARSET", "Vessels"),
            meta(3, "Starset", "Divisions")
        )
        val result = resolveGenres(tracks, mapOf(1L to "Alternative", 3L to "Rock"))

        assertEquals("Alternative", result.primaryById[2L])
        assertEquals(1, result.stats.fromAlbum)
    }

    @Test
    fun missingGenreFallsBackToArtist() {
        val tracks = listOf(
            meta(1, "Muse", "Absolution"),
            meta(2, "Muse", "Drones"),
            meta(3, "muse", "Singles")
        )
        val result = resolveGenres(tracks, mapOf(1L to "Rock", 2L to "Rock"))

        assertEquals("Rock", result.primaryById[3L])
        assertEquals(1, result.stats.fromArtist)
    }

    @Test
    fun missingGenreFallsBackToFolder() {
        val tracks = listOf(meta(1, "Nobody", "", folder = "Music/Metal/Nobody/"))
        val result = resolveGenres(tracks, emptyMap())

        assertEquals("Metal", result.primaryById[1L])
        assertEquals(1, result.stats.fromFolder)
    }

    @Test
    fun missingGenreFallsBackToKeywords() {
        val tracks = listOf(meta(1, "Someone", "Movie (Original Soundtrack)"))
        val result = resolveGenres(tracks, mapOf(1L to "Unknown"))

        assertEquals("Soundtrack", result.primaryById[1L])
        assertEquals(1, result.stats.fromKeywords)
    }

    @Test
    fun unknownStaysUnknown() {
        val result = resolveGenres(listOf(meta(1, "Nobody", "")), emptyMap())

        assertNull(result.primaryById[1L])
        assertEquals(1, result.stats.unresolved)
    }
}
