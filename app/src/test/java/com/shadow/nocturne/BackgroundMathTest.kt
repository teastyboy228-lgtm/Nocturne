package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundMathTest {
    @Test
    fun filledSizeCoversContainer() {
        // Широкая картинка в узком контейнере: по высоте вплотную, по ширине выступает.
        val (w, h) = BackgroundMath.filledSize(2000, 1000, 500f, 1000f)

        assertEquals(2000f, w, 0.01f)
        assertEquals(1000f, h, 0.01f)

        // Высокая картинка в широком контейнере.
        val (w2, h2) = BackgroundMath.filledSize(1000, 2000, 1000f, 500f)

        assertEquals(1000f, w2, 0.01f)
        assertEquals(2000f, h2, 0.01f)
    }

    @Test
    fun noPanWhenImageJustFits() {
        val (x, y) = BackgroundMath.maxPanPx(1000, 2000, 500f, 1000f, 1f)

        assertEquals(0f, x, 0.01f)
        assertEquals(0f, y, 0.01f)
    }

    @Test
    fun panGrowsWithZoom() {
        val (x1, _) = BackgroundMath.maxPanPx(1000, 2000, 500f, 1000f, 1f)
        val (x2, y2) = BackgroundMath.maxPanPx(1000, 2000, 500f, 1000f, 2f)

        assertTrue(x2 > x1)
        // Масштаб 2: изображение 1000 на 2000, контейнер 500 на 1000, запас по полпути каждой стороны.
        assertEquals(250f, x2, 0.01f)
        assertEquals(500f, y2, 0.01f)
    }

    @Test
    fun wideImageHasHorizontalPanAtZoomOne() {
        val (x, y) = BackgroundMath.maxPanPx(2000, 1000, 500f, 1000f, 1f)

        assertEquals(750f, x, 0.01f)
        assertEquals(0f, y, 0.01f)
    }

    @Test
    fun zoomIsClamped() {
        val (low, _) = BackgroundMath.maxPanPx(1000, 2000, 500f, 1000f, 0.1f)
        val (high, _) = BackgroundMath.maxPanPx(1000, 2000, 500f, 1000f, 99f)

        assertEquals(0f, low, 0.01f)
        assertEquals(500f, high, 0.01f)
    }

    @Test
    fun dragMovesAndClamps() {
        assertEquals(0.5f, BackgroundMath.dragged(0f, 50f, 100f), 0.0001f)
        assertEquals(1f, BackgroundMath.dragged(0.9f, 500f, 100f), 0.0001f)
        assertEquals(-1f, BackgroundMath.dragged(-0.9f, -500f, 100f), 0.0001f)
        // Двигать нечего.
        assertEquals(0f, BackgroundMath.dragged(0.7f, 30f, 0.5f), 0f)
    }

    @Test
    fun translationUsesNormalizedValue() {
        assertEquals(50f, BackgroundMath.translationPx(0.5f, 100f), 0.0001f)
        assertEquals(-100f, BackgroundMath.translationPx(-3f, 100f), 0.0001f)
    }

    @Test
    fun rescalingKeepsPixelOffsetWhenPossible() {
        // Сдвиг 50 px из максимума 100; предел вырос до 200 — нормированное значение 0,25.
        assertEquals(0.25f, BackgroundMath.rescaled(0.5f, 100f, 200f), 0.0001f)
        // Предел уменьшился — значение упирается в край.
        assertEquals(1f, BackgroundMath.rescaled(0.9f, 200f, 100f), 0.0001f)
        assertEquals(0f, BackgroundMath.rescaled(0.9f, 200f, 0.1f), 0f)
    }
}
