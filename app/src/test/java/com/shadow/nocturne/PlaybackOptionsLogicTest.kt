package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackOptionsLogicTest {
    private fun eqPresetLevels(presetIndex: Int, bandCount: Int, minLevel: Int, maxLevel: Int) =
        eqLevels(eqEffectiveCurve(presetIndex, emptyList()), bandCount, minLevel, maxLevel)

    @Test
    fun flatPresetKeepsAllBandsAtZero() {
        val levels = eqPresetLevels(0, 5, -1500, 1500)

        assertEquals(5, levels.size)
        assertTrue(levels.all { it == 0 })
    }

    @Test
    fun bassPresetRaisesLowBandsMoreThanHigh() {
        val levels = eqPresetLevels(1, 5, -1500, 1500)

        assertTrue(levels.first() > 0)
        assertTrue(levels.first() > levels.last())
    }

    @Test
    fun levelsStayInsideDeviceRange() {
        EQ_PRESETS.indices.forEach { preset ->
            eqPresetLevels(preset, 7, -1200, 1200).forEach { level ->
                assertTrue(level in -1200..1200)
            }
        }
    }

    @Test
    fun unknownPresetFallsBackToFlat() {
        assertTrue(eqPresetLevels(99, 5, -1500, 1500).all { it == 0 })
    }

    @Test
    fun noBandsGiveEmptyResult() {
        assertEquals(0, eqPresetLevels(1, 0, -1500, 1500).size)
    }

    @Test
    fun interpolationHitsControlPointsAndMidpoints() {
        val curve = floatArrayOf(0f, 1f, 0f)

        assertEquals(0f, interpolateCurve(curve, 0f), 0.001f)
        assertEquals(1f, interpolateCurve(curve, 0.5f), 0.001f)
        assertEquals(0.5f, interpolateCurve(curve, 0.25f), 0.001f)
        assertEquals(0f, interpolateCurve(curve, 1f), 0.001f)
    }

    @Test
    fun customCurveIsUsedAsIsWithoutHeadroom() {
        val curve = eqEffectiveCurve(EQ_CUSTOM, listOf(1f, 0f, -1f, 0f, 0.5f))
        val levels = eqLevels(curve, 5, -1500, 1500)

        assertEquals(1500, levels[0])
        assertEquals(-1500, levels[2])
        assertEquals(750, levels[4])
    }

    @Test
    fun presetKeepsSeventyPercentHeadroom() {
        val levels = eqLevels(eqEffectiveCurve(4, emptyList()), 5, -1500, 1500)

        assertEquals(eqPresetLevels(4, 5, -1500, 1500).toList(), levels.toList())
    }

    @Test
    fun presetsAreNotDuplicatedAndKeepOldIndices() {
        assertEquals("Плоский", EQ_PRESETS[0].title)
        assertEquals("Поп", EQ_PRESETS[5].title)
        assertEquals(EQ_PRESETS.size, EQ_PRESETS.map { it.title }.toSet().size)
        assertTrue(EQ_PRESETS.size >= 15)
    }

    @Test
    fun curveEncodingRoundTrips() {
        val original = listOf(0.5f, -0.25f, 0f, 1f, -1f)

        assertEquals(original, decodeCurve(encodeCurve(original)))
        assertEquals(List(5) { 0f }, decodeCurve(null))
        assertEquals(List(5) { 0f }, decodeCurve("мусор"))
    }

    @Test
    fun gainAndFrequencyLabelsAreCompact() {
        assertEquals("0 дБ", formatGainDb(0f, 1500))
        assertEquals("+15 дБ", formatGainDb(1f, 1500))
        assertEquals("−7.5 дБ", formatGainDb(-0.5f, 1500))
        assertEquals("60 Гц", formatFrequency(60))
        assertEquals("3.6 кГц", formatFrequency(3600))
        assertEquals("14 кГц", formatFrequency(14000))
    }

    @Test
    fun everyPresetBelongsToKnownGroupAndCurveHasFivePoints() {
        EQ_PRESETS.forEach { preset ->
            assertTrue(preset.group in EQ_GROUPS)
            assertEquals(5, preset.curve.size)
            assertTrue(preset.curve.all { it in -1f..1f })
        }

        assertTrue(EQ_PRESETS.size >= 30)
    }

    @Test
    fun userPresetsRoundTripAndAreCapped() {
        val list = listOf(
            UserEqPreset("Мой бас", listOf(1f, 0.5f, 0f, -0.25f, 0f), 300, 100, 200),
            UserEqPreset("Вечер", listOf(0f, 0f, 0f, 0f, 0f), 0, 0, 0)
        )
        val decoded = decodeUserPresets(encodeUserPresets(list))

        assertEquals(listOf("Мой бас", "Вечер"), decoded.map { it.name })
        assertEquals(listOf(1f, 0.5f, 0f, -0.25f, 0f), decoded[0].curve)
        assertEquals(300, decoded[0].bass)
        assertEquals(200, decoded[0].loudness)
        assertTrue(decodeUserPresets(null).isEmpty())
        assertTrue(decodeUserPresets("битая строка").isEmpty())

        val many = List(20) { UserEqPreset("p$it", listOf(0f, 0f, 0f, 0f, 0f), 0, 0, 0) }

        assertEquals(MAX_USER_EQ_PRESETS, decodeUserPresets(encodeUserPresets(many)).size)
    }

    @Test
    fun intSetEncodingRoundTrips() {
        assertEquals(setOf(3, 1, 17), decodeIntSet(encodeIntSet(setOf(17, 1, 3))))
        assertTrue(decodeIntSet(null).isEmpty())
        assertTrue(decodeIntSet("a,b").isEmpty())
    }

    @Test
    fun speedLabelsAreCompact() {
        assertEquals("1×", formatSpeed(1f))
        assertEquals("1.25×", formatSpeed(1.25f))
        assertEquals("1.5×", formatSpeed(1.5f))
        assertEquals("0.75×", formatSpeed(0.75f))
    }

    @Test
    fun sleepLeftRoundsUpToMinutes() {
        assertEquals("меньше минуты", formatSleepLeft(0L))
        assertEquals("1 мин", formatSleepLeft(1L))
        assertEquals("1 мин", formatSleepLeft(60_000L))
        assertEquals("15 мин", formatSleepLeft(14 * 60_000L + 1L))
        assertEquals("1 ч 05 мин", formatSleepLeft(65 * 60_000L))
    }
}
