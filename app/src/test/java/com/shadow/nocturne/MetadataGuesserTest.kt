package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataGuesserTest {
    private fun input(
        title: String = "",
        artist: String = "",
        album: String = "",
        folder: String = "",
        file: String = "",
        id: Long = 1L
    ) = MetaInput(id, title, artist, album, folder, file)

    private fun MetaSuggestion.change(field: MetaField) = changes.firstOrNull { it.field == field }?.new

    @Test
    fun artistAndTitleComeFromFileName() {
        val result = MetadataGuesser.suggest(
            input(title = "Starset - My Demons", artist = "<unknown>", album = "Download", folder = "Download/", file = "Starset - My Demons.mp3")
        )!!

        assertEquals("My Demons", result.change(MetaField.TITLE))
        assertEquals("Starset", result.change(MetaField.ARTIST))
        assertEquals(Confidence.HIGH, result.confidence)
    }

    @Test
    fun junkInTitleIsCleaned() {
        val result = MetadataGuesser.suggest(
            input(title = "Song Name (Official Video) [HQ]", artist = "Band", album = "Alb", folder = "Music/Band/Alb/", file = "x.mp3")
        )!!

        assertEquals("Song Name", result.change(MetaField.TITLE))
        assertNull(result.change(MetaField.ARTIST))
        assertEquals(Confidence.HIGH, result.confidence)
    }

    @Test
    fun underscoresAndTrackNumberAreHandled() {
        val result = MetadataGuesser.suggest(
            input(title = "01_Artist_-_Song_Name", artist = "", album = "Music", folder = "Music/", file = "01_Artist_-_Song_Name.mp3")
        )!!

        assertEquals("Song Name", result.change(MetaField.TITLE))
        assertEquals("Artist", result.change(MetaField.ARTIST))
    }

    @Test
    fun foldersGiveArtistAndAlbumWithMediumConfidence() {
        val result = MetadataGuesser.suggest(
            input(title = "Intro", artist = "<unknown>", album = "<unknown>", folder = "Music/Muse/Absolution/", file = "01 Intro.mp3")
        )!!

        assertEquals("Muse", result.change(MetaField.ARTIST))
        assertEquals("Absolution", result.change(MetaField.ALBUM))
        assertEquals(Confidence.MEDIUM, result.confidence)
    }

    @Test
    fun artistFromTitleTagWhenArtistMissing() {
        val result = MetadataGuesser.suggest(
            input(title = "Muse - Uprising", artist = "", album = "Black Holes", folder = "Music/Black Holes/", file = "track07.mp3")
        )!!

        assertEquals("Muse", result.change(MetaField.ARTIST))
        assertEquals("Uprising", result.change(MetaField.TITLE))
    }

    @Test
    fun albumEqualToGenericFolderCountsAsMissing() {
        val result = MetadataGuesser.suggest(
            input(title = "Song", artist = "Band", album = "Download", folder = "Download/Hits 2020/", file = "Song.mp3")
        )!!

        assertEquals("Hits 2020", result.change(MetaField.ALBUM))
    }

    @Test
    fun wellTaggedTrackIsLeftAlone() {
        assertNull(
            MetadataGuesser.suggest(
                input(title = "Uprising", artist = "Muse", album = "The Resistance", folder = "Music/Muse/The Resistance/", file = "Uprising.mp3")
            )
        )
    }

    @Test
    fun titlesStartingWithNumbersAreNotMangled() {
        assertNull(
            MetadataGuesser.suggest(
                input(title = "99 Luftballons", artist = "Nena", album = "Nena", folder = "Music/Nena/", file = "99 Luftballons.mp3")
            )
        )
        assertEquals("Song", MetadataGuesser.cleanTitle("1. Song"))
    }

    @Test
    fun existingArtistIsNeverOverwritten() {
        val result = MetadataGuesser.suggest(
            input(title = "Other - Song", artist = "Real Artist", album = "A", folder = "Music/A/", file = "Other - Song.mp3")
        )

        // Название совпадает с именем файла, но исполнитель в тегах задан — его не трогаем.
        assertTrue(result == null || result.change(MetaField.ARTIST) == null)
    }

    @Test
    fun placeholdersAreRecognized() {
        assertTrue(MetadataGuesser.isMissing("<unknown>"))
        assertTrue(MetadataGuesser.isMissing("  Неизвестный исполнитель "))
        assertTrue(MetadataGuesser.isMissing(""))
        assertTrue(!MetadataGuesser.isMissing("Muse"))
    }

    @Test
    fun genericFoldersAreSkipped() {
        assertEquals(listOf("Muse", "Absolution"), MetadataGuesser.meaningfulFolders("Music/Muse/Absolution/"))
        assertEquals(emptyList<String>(), MetadataGuesser.meaningfulFolders("Download/"))
    }

    @Test
    fun overridesSurviveEncodeDecodeAndMerge() {
        val suggestion = MetadataGuesser.suggest(
            input(id = 5, title = "Starset - My Demons", artist = "<unknown>", folder = "Download/", file = "Starset - My Demons.mp3")
        )!!
        val merged = MetadataGuesser.mergeOverrides(
            mapOf(5L to MetaOverride(album = "Vessels"), 9L to MetaOverride(title = "X")),
            listOf(suggestion)
        )

        assertEquals("My Demons", merged[5L]!!.title)
        assertEquals("Starset", merged[5L]!!.artist)
        assertEquals("Vessels", merged[5L]!!.album)

        val decoded = MetadataGuesser.decodeOverrides(MetadataGuesser.encodeOverrides(merged))

        assertNotNull(decoded[9L])
        assertEquals(merged[5L], decoded[5L])
        assertNull(decoded[9L]!!.artist)
    }

    @Test
    fun dotsThatBelongToTitleStay() {
        assertEquals("E.T.", MetadataGuesser.cleanTitle("E.T."))
        assertEquals("X.U.", MetadataGuesser.cleanTitle("X.U."))
        assertEquals("I'm sure I...", MetadataGuesser.cleanTitle("I'm sure I..."))
    }
}
