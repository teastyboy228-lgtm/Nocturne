package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTextTest {
    @Test
    fun stanzasAreSplitByBlankLinesAndTrimmed() {
        val text = "  первая \nвторая\n\n\n  третья  \n\r\nчетвёртая\nпятая\n"

        assertEquals(
            listOf(listOf("первая", "вторая"), listOf("третья"), listOf("четвёртая", "пятая")),
            splitStanzas(text)
        )
        assertEquals(emptyList<List<String>>(), splitStanzas(" \n\n "))
    }

    @Test
    fun fitSizeFillsWidthWithinLimits() {
        // Строка при 20sp занимает 500 px, ширина 1000 px -> около 39sp, но не больше предела.
        assertEquals(28.8f, fitLyricsSize(500, 20f, 1000f, 15f, 28.8f), 0.001f)
        // Ширина почти равна: размер чуть меньше пробного (запас 2%).
        assertEquals(19.6f, fitLyricsSize(1000, 20f, 1000f, 15f, 30f), 0.001f)
        // Длинная строка: размер не опускается ниже минимума.
        assertEquals(15f, fitLyricsSize(4000, 20f, 1000f, 15f, 30f), 0.001f)
        // Нет данных об ширине: безопасное значение внутри границ.
        assertEquals(20f, fitLyricsSize(0, 20f, 1000f, 15f, 30f), 0.001f)
    }
}
