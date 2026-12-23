package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.CoverPalette
import com.shadow.nocturne.ui.theme.DayPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverPaletteTest {
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun grayCoverHasNoColor() {
        val pixels = IntArray(400) { argb(120, 120, 120) }

        assertNull(CoverPalette.pick(pixels))
    }

    @Test
    fun blackAndWhiteCoverHasNoColor() {
        val pixels = IntArray(400) { if (it % 2 == 0) argb(0, 0, 0) else argb(255, 255, 255) }

        assertNull(CoverPalette.pick(pixels))
    }

    @Test
    fun emptyInputHasNoColor() {
        assertNull(CoverPalette.pick(IntArray(0)))
    }

    @Test
    fun pureRedGivesHueNearZero() {
        val swatch = CoverPalette.pick(IntArray(400) { argb(220, 20, 20) })

        assertNotNull(swatch)
        val hue = swatch!!.hue
        assertTrue("hue=$hue", hue < 8f || hue > 352f)
    }

    @Test
    fun blueMajorityWinsOverRedMinority() {
        val pixels = IntArray(400) { if (it < 100) argb(220, 20, 20) else argb(30, 60, 230) }
        val swatch = CoverPalette.pick(pixels)

        assertNotNull(swatch)
        assertEquals(230f, swatch!!.hue, 15f)
    }

    @Test
    fun transparentPixelsAreIgnored() {
        val pixels = IntArray(400) { if (it < 380) argb(0, 255, 0, a = 0) else argb(200, 30, 30) }
        val swatch = CoverPalette.pick(pixels)

        // Зелёные пиксели прозрачны, остаётся красный, но его слишком мало (5%) — всё равно выше порога.
        assertNotNull(swatch)
        assertTrue(swatch!!.hue < 10f || swatch.hue > 350f)
    }

    @Test
    fun tinyColorfulSpeckIsNotEnough() {
        val pixels = IntArray(4000) { if (it < 10) argb(220, 20, 20) else argb(128, 128, 128) }

        assertNull(CoverPalette.pick(pixels))
    }

    @Test
    fun pastelAndDarkCoversHaveColor() {
        assertNotNull(CoverPalette.pick(IntArray(400) { argb(230, 200, 200) }))
        assertNotNull(CoverPalette.pick(IntArray(400) { argb(50, 15, 20) }))
    }

    @Test
    fun nightWrapsAroundMidnight() {
        val day = 7 * 60
        val night = 21 * 60

        assertTrue(DayPhase.isNight(23 * 60, day, night))
        assertTrue(DayPhase.isNight(2 * 60, day, night))
        assertTrue(DayPhase.isNight(21 * 60, day, night))
        assertFalse(DayPhase.isNight(7 * 60, day, night))
        assertFalse(DayPhase.isNight(12 * 60, day, night))
        assertFalse(DayPhase.isNight(20 * 60 + 59, day, night))
    }

    @Test
    fun nightCanStartAfterMidnight() {
        // Ночь с 01:00 до 06:00 (день начинается в 06:00, ночь — в 01:00).
        val day = 6 * 60
        val night = 1 * 60

        assertTrue(DayPhase.isNight(3 * 60, day, night))
        assertTrue(DayPhase.isNight(1 * 60, day, night))
        assertFalse(DayPhase.isNight(6 * 60, day, night))
        assertFalse(DayPhase.isNight(0, day, night))
        assertFalse(DayPhase.isNight(23 * 60, day, night))
    }

    @Test
    fun equalBoundsMeanAlwaysDay() {
        assertFalse(DayPhase.isNight(0, 7 * 60, 7 * 60))
        assertFalse(DayPhase.isNight(15 * 60, 7 * 60, 7 * 60))
    }

    @Test
    fun labelFormatsAndNormalizes() {
        assertEquals("7:00", DayPhase.label(7 * 60))
        assertEquals("21:30", DayPhase.label(21 * 60 + 30))
        assertEquals("23:30", DayPhase.label(-30))
        assertEquals("0:00", DayPhase.label(24 * 60))
    }
}
