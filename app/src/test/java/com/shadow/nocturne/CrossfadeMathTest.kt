package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeMathTest {
    @Test
    fun smoothCurveKeepsLoudnessAndHasSoftEdges() {
        // Сумма громкостей не проваливается (нет «ямы» посередине) и не раздувается.
        for (i in 0..20) {
            val (out, inc) = CrossfadeMath.gains(i / 20f)

            assertTrue(out + inc in 0.99f..1.25f)
        }

        // На краях громкость почти не меняется (нет резкого начала и конца).
        val (outEarly, inEarly) = CrossfadeMath.gains(0.05f)
        val (outLate, inLate) = CrossfadeMath.gains(0.95f)

        assertTrue(outEarly > 0.99f && inEarly < 0.05f)
        assertTrue(outLate < 0.05f && inLate > 0.99f)

        val (outMid, inMid) = CrossfadeMath.gains(0.5f)

        assertEquals(outMid, inMid, 0.001f)
        assertTrue(outMid in 0.55f..0.7f)

        // Уходящий трек ещё слышен на 80% кривой (у чистого косинуса там меньше 0,1).
        assertTrue(CrossfadeMath.gains(0.8f).first > 0.15f)
    }

    @Test
    fun curveStartsAndEndsCorrectly() {
        val (startOut, startIn) = CrossfadeMath.gains(0f)
        val (endOut, endIn) = CrossfadeMath.gains(1f)

        assertEquals(1f, startOut, 0.001f)
        assertEquals(0f, startIn, 0.001f)
        assertEquals(0f, endOut, 0.001f)
        assertEquals(1f, endIn, 0.001f)
    }

    @Test
    fun progressIsClamped() {
        val (below, _) = CrossfadeMath.gains(-1f)
        val (_, above) = CrossfadeMath.gains(2f)

        assertEquals(1f, below, 0f)
        assertEquals(1f, above, 0f)
    }

    @Test
    fun fadeIsLimitedToAThirdOfTheTrack() {
        assertEquals(5_000L, CrossfadeMath.effectiveFadeMs(5_000L, 180_000L))
        assertEquals(3_000L, CrossfadeMath.effectiveFadeMs(5_000L, 9_000L))
    }

    @Test
    fun tooShortFadeIsDisabled() {
        assertEquals(0L, CrossfadeMath.effectiveFadeMs(5_000L, 1_000L))
        assertEquals(0L, CrossfadeMath.effectiveFadeMs(100L, 180_000L))
    }

    @Test
    fun triggerAccountsForSpeed() {
        assertEquals(5_000L, CrossfadeMath.triggerRemainingMs(5_000L, 1f))
        assertEquals(7_500L, CrossfadeMath.triggerRemainingMs(5_000L, 1.5f))
    }

    @Test
    fun pollDelayStaysInBounds() {
        assertEquals(2_000L, CrossfadeMath.pollDelayMs(200_000L, 5_000L, 1f))
        assertEquals(50L, CrossfadeMath.pollDelayMs(7_000L, 5_000L, 1f))
        assertTrue(CrossfadeMath.pollDelayMs(20_000L, 5_000L, 1f) in 50L..2_000L)
    }

    @Test
    fun settleLeadGrowsWhenMainPlayerLagsAndStaysInBounds() {
        // Основной отстал на 120 мс: целимся дальше вперёд.
        assertEquals(370L, CrossfadeMath.nextLead(250L, -120L))
        // Основной убежал вперёд на 80 мс: целимся ближе.
        assertEquals(170L, CrossfadeMath.nextLead(250L, 80L))
        // Границы.
        assertEquals(0L, CrossfadeMath.nextLead(100L, 500L))
        assertEquals(CrossfadeMath.SETTLE_MAX_LEAD_MS, CrossfadeMath.nextLead(1_400L, -900L))
    }

    @Test
    fun realFadeDurationDependsOnSpeed() {
        assertEquals(5_000L, CrossfadeMath.realFadeMs(5_000L, 1f))
        assertEquals(2_500L, CrossfadeMath.realFadeMs(5_000L, 2f))
    }

    @Test
    fun safetyMarginIsSmallerWhenTrackTailIsKnown() {
        assertEquals(CrossfadeMath.SAFETY_MS, CrossfadeMath.safetyMs(false))
        assertEquals(CrossfadeMath.SAFETY_KNOWN_MS, CrossfadeMath.safetyMs(true))
        assertTrue(CrossfadeMath.SAFETY_KNOWN_MS < CrossfadeMath.SAFETY_MS)
        assertTrue(CrossfadeMath.SAFETY_KNOWN_MS >= 500L)
    }
}
