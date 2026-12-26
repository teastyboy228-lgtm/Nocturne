package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagFieldsTest {
    private val file = mapOf("TITLE" to arrayOf("Old"), "COMMENT" to arrayOf("keep"), "TRACKNUMBER" to arrayOf("05/12"), "DATE" to arrayOf("2019-03-01"))

    @Test
    fun onlyFilledFieldsChange() {
        val result = TagFields(title = "New", artist = " ", track = "5", year = "2019").mergeInto(file)

        assertEquals("New", result["TITLE"]?.first())
        assertEquals("keep", result["COMMENT"]?.first())
        assertEquals("05/12", result["TRACKNUMBER"]?.first())
        assertEquals("2019-03-01", result["DATE"]?.first())
        assertFalse("ARTIST" in result)
    }

    @Test
    fun verificationSeesMissingWrite() {
        assertFalse(TagFields(title = "New").matches(file))
        assertTrue(TagFields(title = "Old").matches(file))
    }

    @Test
    fun fileNamesAreParsed() {
        assertEquals(FileNameGuess("Monster", "Skillet", 3), guessFromFileName("03. Skillet - Monster.mp3"))
        assertEquals(FileNameGuess("Intro", track = 1), guessFromFileName("01 - Intro.flac"))
        assertEquals(FileNameGuess("21 Guns", "Green Day"), guessFromFileName("Green_Day - 21 Guns.m4a"))
        assertEquals(FileNameGuess("21 Guns"), guessFromFileName("21 Guns.mp3"))
    }

    @Test
    fun brokenEncodingIsRepaired() {
        fun broken(text: String, charset: String) = String(text.toByteArray(Charsets.UTF_8), java.nio.charset.Charset.forName(charset))

        assertEquals("T!TERU’FYINAS", fixEncoding("T!TERUâ€™FYINAS"))
        assertEquals("Привет", fixEncoding(broken("Привет", "windows-1252")))
        assertEquals("Björk", fixEncoding(broken("Björk", "windows-1252")))
        assertEquals("Мама", fixEncoding(broken("Мама", "windows-1251")))
        assertEquals("Привет мир", fixEncoding("Ïðèâåò ìèð"))
    }

    @Test
    fun normalTextIsLeftAlone() {
        listOf("Hello", "Привет, мир", "Björk", "Mötley Crüe", "Don’t Stop", "Комбинация — Бухгалтер", "東京", "Ça été")
            .forEach { assertEquals(it, null, fixEncoding(it)) }
    }
}
