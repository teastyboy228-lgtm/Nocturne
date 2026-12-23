package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uTest {
    private fun candidate(id: Long, file: String, dir: String, title: String, artist: String, seconds: Long = 200L) =
        M3uCandidate(id, file, dir, title, artist, seconds * 1000L)

    @Test
    fun parsesExtinfPathsAndName() {
        val text = "\uFEFF#EXTM3U\r\n#PLAYLIST:Дорога\r\n#EXTINF:215,Starset - Monster\r\nD:\\Music\\Starset\\Monster.mp3\r\n\r\n#EXTINF:-1,Без исполнителя\r\n/storage/emulated/0/Music/b.flac\r\n"
        val playlist = M3u.parse(text)

        assertEquals("Дорога", playlist.name)
        assertEquals(2, playlist.entries.size)

        val first = playlist.entries[0]

        assertEquals("Monster.mp3", first.fileName)
        assertEquals("Starset", first.artist)
        assertEquals("Monster", first.title)
        assertEquals(215, first.durationSec)
        assertEquals(listOf("music", "starset"), first.directories)

        val second = playlist.entries[1]

        assertNull(second.artist)
        assertEquals("Без исполнителя", second.title)
        assertEquals(-1, second.durationSec)
    }

    @Test
    fun skipsStreamsAndDecodesFileUris() {
        val text = "#EXTM3U\nhttp://radio.example/stream\nfile:///storage/emulated/0/Music/%D0%9F%D0%B5%D1%81%D0%BD%D1%8F%20%231.mp3\n"
        val entries = M3u.parse(text).entries

        assertEquals(1, entries.size)
        assertEquals("Песня #1.mp3", entries[0].fileName)
    }

    @Test
    fun extinfAttributesBeforeCommaDoNotBreakDuration() {
        val entries = M3u.parse("#EXTINF:123 tvg-id=\"x\",A - B\nfile.mp3\n").entries

        assertEquals(123, entries[0].durationSec)
    }

    @Test
    fun resolvesByFileNameIgnoringCaseAndDrive() {
        val library = listOf(candidate(1, "Monster.MP3", "Music/Starset/", "Monster", "Starset"))
        val result = M3u.resolve(M3u.parse("d:\\music\\starset\\monster.mp3\n").entries, library)

        assertEquals(listOf(1L), result.ids)
        assertTrue(result.unmatched.isEmpty())
    }

    @Test
    fun sameFileNameInDifferentFoldersPicksMatchingFolder() {
        val library = listOf(
            candidate(1, "01.mp3", "Music/AlbumA/", "A", "X"),
            candidate(2, "01.mp3", "Music/AlbumB/", "B", "X")
        )
        val result = M3u.resolve(M3u.parse("/sdcard/Music/AlbumB/01.mp3\n").entries, library)

        assertEquals(listOf(2L), result.ids)
    }

    @Test
    fun fallsBackToArtistAndTitleFromExtinf() {
        val library = listOf(candidate(7, "track7.mp3", "Download/", "Monster", "STARSET"))
        val result = M3u.resolve(M3u.parse("#EXTINF:200,Starset - Monster\nrenamed.mp3\n").entries, library)

        assertEquals(listOf(7L), result.ids)
    }

    @Test
    fun fallsBackToArtistTitleFileName() {
        val library = listOf(candidate(9, "x.mp3", "Music/", "Ёлки", "Группа"))
        val result = M3u.resolve(M3u.parse("Группа - Елки.mp3\n").entries, library)

        assertEquals(listOf(9L), result.ids)
    }

    @Test
    fun reportsUnmatchedEntriesAndKeepsOrder() {
        val library = listOf(
            candidate(1, "a.mp3", "Music/", "A", "X"),
            candidate(2, "b.mp3", "Music/", "B", "X")
        )
        val result = M3u.resolve(M3u.parse("b.mp3\nmissing.mp3\na.mp3\n").entries, library)

        assertEquals(listOf(2L, 1L), result.ids)
        assertEquals(1, result.unmatched.size)
        assertEquals("missing.mp3", result.unmatched[0].fileName)
    }

    @Test
    fun ambiguousTagsWithFarDurationAreNotGuessed() {
        val library = listOf(
            candidate(1, "a1.mp3", "A/", "Song", "Band", seconds = 100),
            candidate(2, "a2.mp3", "B/", "Song", "Band", seconds = 400)
        )
        val result = M3u.resolve(M3u.parse("#EXTINF:250,Band - Song\nother.mp3\n").entries, library)

        assertTrue(result.ids.isEmpty())
        assertEquals(1, result.unmatched.size)
    }

    @Test
    fun buildWritesExtinfAndPaths() {
        val text = M3u.build(
            "Мой\nплейлист",
            listOf(
                M3uExportItem("Music/Rock/", "a.mp3", "Title", "Artist", 215_400L),
                M3uExportItem("", "", "Skipped", "X", 1_000L),
                M3uExportItem("Music/", "b.mp3", "Solo", "", 0L)
            ),
            "/storage/emulated/0/"
        )

        assertEquals(
            "#EXTM3U\n#PLAYLIST:Мой плейлист\n" +
                "#EXTINF:215,Artist - Title\n/storage/emulated/0/Music/Rock/a.mp3\n" +
                "#EXTINF:-1,Solo\n/storage/emulated/0/Music/b.mp3\n",
            text
        )
    }

    @Test
    fun exportedFileImportsBackToTheSameTracks() {
        val library = listOf(
            candidate(1, "a.mp3", "Music/Rock/", "Title", "Artist", seconds = 215),
            candidate(2, "b.mp3", "Music/", "Solo", "X")
        )
        val text = M3u.build(
            "P",
            listOf(
                M3uExportItem("Music/Rock/", "a.mp3", "Title", "Artist", 215_000L),
                M3uExportItem("Music/", "b.mp3", "Solo", "X", 200_000L)
            ),
            "/storage/emulated/0/"
        )

        assertEquals(listOf(1L, 2L), M3u.resolve(M3u.parse(text).entries, library).ids)
    }

    @Test
    fun fileNameForReplacesForbiddenCharacters() {
        assertEquals("a_b_c.m3u8", M3u.fileNameFor("a/b:c"))
        assertEquals("playlist.m3u8", M3u.fileNameFor("  "))
    }

    @Test
    fun percentDecodeKeepsPlusAndBrokenEscapes() {
        assertEquals("a+b", M3u.percentDecode("a+b"))
        assertEquals("100%", M3u.percentDecode("100%"))
        assertEquals("%zz", M3u.percentDecode("%zz"))
    }
}
