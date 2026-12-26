package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LyricsCleanupTest {
    private val song = "Первая строка\nSource of my life\n\nТретья строка\nЧетвёртая"

    @Test
    fun trailingCreditsAreRemoved() {
        listOf(
            "\n\nИсточник: https://example.com/song/1",
            "\nRead more: www.example.ru",
            "\n\nПодробнее на genius.com",
            "\n© Some Publisher",
            "\nТекст песни взят: example.net\n\n",
            "\nYou might also like\n12Embed"
        ).forEach { assertEquals(it, song, LyricsCleanup.clean(song + it)) }
    }

    @Test
    fun songLinesStay() {
        assertEquals(song, LyricsCleanup.clean(song))
        assertEquals("Читать по губам\nSource of my life", LyricsCleanup.clean("Читать по губам\nSource of my life"))
    }

    @Test
    fun singleWordIsNotLyrics() {
        assertFalse(LyricsCleanup.looksLikeLyrics("слово"))
    }
}
