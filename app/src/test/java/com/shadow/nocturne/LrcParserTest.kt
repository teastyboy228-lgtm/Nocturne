package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesTimesAndText() {
        val lines = LrcParser.parse("[00:12.34]Первая\n[00:15.5]Вторая\n[01:02]Третья")!!

        assertEquals(3, lines.size)
        assertEquals(12_340L, lines[0].timeMs)
        assertEquals("Первая", lines[0].text)
        assertEquals(15_500L, lines[1].timeMs)
        assertEquals(62_000L, lines[2].timeMs)
    }

    @Test
    fun supportsThreeDigitFractionAndRepeatedTags() {
        val lines = LrcParser.parse("[00:10.123][01:00.000]Припев\n[00:20.00]Куплет")!!

        assertEquals(3, lines.size)
        assertEquals(10_123L, lines[0].timeMs)
        assertEquals("Куплет", lines[1].text)
        assertEquals(60_000L, lines[2].timeMs)
        assertEquals("Припев", lines[2].text)
    }

    @Test
    fun appliesOffsetIgnoresMetadataAndWordTags() {
        val text = "[ar:Исполнитель]\n[ti:Название]\n[offset:+500]\n[00:10.00]<00:10.00>Слово <00:10.50>ещё\n[00:20.00]Дальше"
        val lines = LrcParser.parse(text)!!

        assertEquals(2, lines.size)
        assertEquals(9_500L, lines[0].timeMs)
        assertEquals("Слово ещё", lines[0].text)
    }

    @Test
    fun keepsEmptyLinesAsPausesAndSortsByTime() {
        val lines = LrcParser.parse("[00:30.00]Поздно\n[00:05.00]\n[00:10.00]Рано")!!

        assertEquals(listOf(5_000L, 10_000L, 30_000L), lines.map { it.timeMs })
        assertEquals("", lines[0].text)
    }

    @Test
    fun plainTextIsNotSynced() {
        assertFalse(LrcParser.looksSynced("Просто строки\nбез меток времени"))
        assertNull(LrcParser.parse("Просто строки\nбез меток времени"))
        assertNull(LrcParser.parse("[00:10.00]Одна метка"))
        assertTrue(LrcParser.looksSynced("[00:01.00]a\n[00:02.00]b"))
    }

    @Test
    fun activeIndexFollowsPosition() {
        val lines = LrcParser.parse("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")!!

        assertEquals(-1, LrcParser.activeIndex(lines, 9_999L))
        assertEquals(0, LrcParser.activeIndex(lines, 10_000L))
        assertEquals(0, LrcParser.activeIndex(lines, 19_999L))
        assertEquals(1, LrcParser.activeIndex(lines, 20_000L))
        assertEquals(2, LrcParser.activeIndex(lines, 999_999L))
    }

    @Test
    fun formatTagRoundTrips() {
        val tag = LrcParser.formatTag(125_430L)

        assertEquals("[02:05.43]", tag)
        assertNotNull(LrcParser.parse("$tag a\n[03:00.00]b"))
    }

    @Test
    fun lyricsFromTextPicksSyncedOrPlain() {
        assertNotNull(lyricsFromText("[00:01.00]a\n[00:02.00]b")?.synced)
        assertEquals("обычный\nтекст", lyricsFromText("обычный\nтекст")?.plain)
        assertNull(lyricsFromText("   "))
    }
}
