package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainMathTest {
    @Test
    fun parsesGainStrings() {
        assertEquals(-6.54f, ReplayGainMath.parseGain("-6.54 dB")!!, 0.001f)
        assertEquals(3.2f, ReplayGainMath.parseGain("+3,2")!!, 0.001f)
        assertEquals(0f, ReplayGainMath.parseGain("0.0dB")!!, 0.001f)
        assertNull(ReplayGainMath.parseGain("abc"))
        assertNull(ReplayGainMath.parseGain(null))
    }

    @Test
    fun parsesPeak() {
        assertEquals(0.987654f, ReplayGainMath.parsePeak("0.987654")!!, 0.00001f)
        assertNull(ReplayGainMath.parsePeak("0"))
        assertNull(ReplayGainMath.parsePeak(null))
    }

    @Test
    fun r128GainIsConvertedToReplayGain() {
        // -512 в Q7.8 = -2 дБ относительно -23 LUFS = +3 дБ относительно -18 LUFS.
        assertEquals(3f, ReplayGainMath.parseR128Gain("-512")!!, 0.001f)
        assertEquals(5f, ReplayGainMath.parseR128Gain("0")!!, 0.001f)
        assertNull(ReplayGainMath.parseR128Gain("x"))
    }

    @Test
    fun gainFromLoudnessTargetsReferenceLevel() {
        assertEquals(-8f, ReplayGainMath.gainFromLoudness(-10.0), 0.001f)
        assertEquals(4f, ReplayGainMath.gainFromLoudness(-22.0), 0.001f)
        assertEquals(ReplayGainMath.MAX_DB, ReplayGainMath.gainFromLoudness(-60.0), 0f)
    }

    @Test
    fun offModeChangesNothing() {
        val result = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = -9f), ReplayGainMath.MODE_OFF, 0f, -6f, true)

        assertEquals(ReplayGainResult.NEUTRAL, result)
    }

    @Test
    fun negativeGainLowersVolume() {
        val result = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = -6f), ReplayGainMath.MODE_TRACK, 0f, -6f, true)

        assertEquals(0.501f, result.volume, 0.002f)
        assertEquals(0, result.boostMb)
        assertTrue(result.known)
    }

    @Test
    fun positiveGainBoostsAndNeverRaisesVolumeAboveOne() {
        val result = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = 4f), ReplayGainMath.MODE_TRACK, 0f, -6f, false)

        assertEquals(1f, result.volume, 0f)
        assertEquals(400, result.boostMb)
    }

    @Test
    fun clipPreventionLimitsBoostByPeak() {
        val tags = ReplayGainTags(trackGainDb = 4f, trackPeak = 0.9f)
        val limited = ReplayGainMath.resolve(tags, ReplayGainMath.MODE_TRACK, 0f, -6f, true)
        val free = ReplayGainMath.resolve(tags, ReplayGainMath.MODE_TRACK, 0f, -6f, false)

        // 20·log10(1/0.9) ≈ 0,915 дБ
        assertEquals(0.915f, limited.appliedDb, 0.01f)
        assertEquals(4f, free.appliedDb, 0.001f)
    }

    @Test
    fun preampIsAddedToTagGain() {
        val result = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = -6f), ReplayGainMath.MODE_TRACK, 3f, -6f, true)

        assertEquals(-3f, result.appliedDb, 0.001f)
    }

    @Test
    fun missingDataUsesFallbackWithoutPreamp() {
        val result = ReplayGainMath.resolve(null, ReplayGainMath.MODE_TRACK, 3f, -4f, true)

        assertEquals(-4f, result.appliedDb, 0.001f)
        assertEquals(false, result.known)
    }

    @Test
    fun albumModePrefersAlbumGainAndFallsBackToTrack() {
        val both = ReplayGainTags(trackGainDb = -3f, albumGainDb = -7f)
        val trackOnly = ReplayGainTags(trackGainDb = -3f)

        assertEquals(-7f, ReplayGainMath.resolve(both, ReplayGainMath.MODE_ALBUM, 0f, 0f, true).appliedDb, 0.001f)
        assertEquals(-3f, ReplayGainMath.resolve(trackOnly, ReplayGainMath.MODE_ALBUM, 0f, 0f, true).appliedDb, 0.001f)
        assertEquals(-3f, ReplayGainMath.resolve(both, ReplayGainMath.MODE_TRACK, 0f, 0f, true).appliedDb, 0.001f)
    }

    @Test
    fun resultIsClampedToRange() {
        val low = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = -40f), ReplayGainMath.MODE_TRACK, 0f, 0f, true)
        val high = ReplayGainMath.resolve(ReplayGainTags(trackGainDb = 40f), ReplayGainMath.MODE_TRACK, 0f, 0f, false)

        assertEquals(ReplayGainMath.MIN_DB, low.appliedDb, 0f)
        assertEquals(ReplayGainMath.MAX_DB, high.appliedDb, 0f)
    }

    @Test
    fun combinedLoudnessIsEnergyWeighted() {
        assertEquals(-14.0, ReplayGainMath.combineLoudness(listOf(-14.0, -14.0), listOf(1000L, 3000L))!!, 0.001)
        // (10^-1 + 10^-2) / 2 = 0,055 -> -12,6 LUFS
        assertEquals(-12.596, ReplayGainMath.combineLoudness(listOf(-10.0, -20.0), listOf(1000L, 1000L))!!, 0.01)
        assertNull(ReplayGainMath.combineLoudness(emptyList(), emptyList()))
    }
}
