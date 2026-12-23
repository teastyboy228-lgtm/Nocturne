package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioTest {
    @Test
    fun titleComesFromFileName() {
        assertEquals("Моя песня", titleFromFileName("Моя_песня.mp3"))
        assertEquals("track.v2", titleFromFileName("track.v2.flac"))
        assertEquals("Аудиофайл", titleFromFileName(null))
        assertEquals("Аудиофайл", titleFromFileName(".mp3"))
    }

    @Test
    fun lrcDecodingHandlesBomUtf8AndWindows1251() {
        val utf8 = "[00:01.00]Привет".toByteArray(Charsets.UTF_8)

        assertEquals("[00:01.00]Привет", LyricsFolder.decodeLrc(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + utf8))
        assertEquals("[00:01.00]Привет", LyricsFolder.decodeLrc(utf8))
        assertEquals("[00:01.00]Привет", LyricsFolder.decodeLrc("[00:01.00]Привет".toByteArray(charset("windows-1251"))))
    }

    @Test
    fun lyricsFolderNormalizesNames() {
        assertEquals("артист - песня", LyricsFolder.normalize("  Артист  -  Песня "))
        assertEquals("моя песня", LyricsFolder.normalize("Моя_песня"))
        assertTrue(LyricsFolder.normalize("A") == LyricsFolder.normalize("a"))
    }
}
