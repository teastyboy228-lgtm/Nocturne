package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEdgesMathTest {
    private fun levels(vararg parts: Pair<Int, Float>) =
        parts.flatMap { (count, value) -> List(count) { value } }.toFloatArray()

    @Test
    fun findsSilenceAndHardStart() {
        val edges = TrackEdgesMath.analyze(
            levels(20 to 0f, 100 to 0.3f),
            levels(100 to 0.3f, 60 to 0f),
            tailStartMs = 100_000L,
            durationMs = 108_000L
        )!!

        assertEquals(1_000L, edges.leadMs)
        assertEquals(3_000L, edges.endSilenceMs)
        assertEquals(0L, edges.fadeOutMs)
        assertTrue(edges.hardStart)
    }

    @Test
    fun silentPartIsNotAnEdge() {
        assertNull(TrackEdgesMath.analyze(levels(100 to 0f), levels(100 to 0.3f), 0L, 10_000L))
    }

    @Test
    fun hardStartShortensFade() {
        val hard = TrackEdges(0L, 0L, 0L, true)

        assertEquals(1_500L, TrackEdgesMath.smartFadeMs(8_000L, null, hard))
        assertEquals(5_000L, TrackEdgesMath.smartFadeMs(8_000L, TrackEdges(0L, 0L, 5_000L, false), null))
        assertEquals(8_000L, TrackEdgesMath.smartFadeMs(8_000L, null, null))
    }
}
