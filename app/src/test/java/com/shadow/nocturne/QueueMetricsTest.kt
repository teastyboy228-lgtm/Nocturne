package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.NocturneThemeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueMetricsTest {
    private val densities = listOf(
        NocturneThemeState.QUEUE_COMPACT,
        NocturneThemeState.QUEUE_NORMAL,
        NocturneThemeState.QUEUE_ROOMY
    )

    @Test
    fun handleAndCoverFitInsideRow() {
        for (density in densities) {
            for (subtitle in listOf(true, false)) {
                val m = queueMetrics(density, subtitle)

                assertTrue("$density/$subtitle: ручка выше строки", m.handleHeight.value <= m.rowHeight.value)
                assertTrue("$density/$subtitle: обложка выше строки", m.cover.value <= m.rowHeight.value)
            }
        }
    }

    @Test
    fun denserModesAreNeverTallerThanRoomierOnes() {
        for (subtitle in listOf(true, false)) {
            val compact = queueMetrics(NocturneThemeState.QUEUE_COMPACT, subtitle).rowHeight.value
            val normal = queueMetrics(NocturneThemeState.QUEUE_NORMAL, subtitle).rowHeight.value
            val roomy = queueMetrics(NocturneThemeState.QUEUE_ROOMY, subtitle).rowHeight.value

            assertTrue(compact < normal)
            assertTrue(normal < roomy)
        }
    }

    @Test
    fun roomyWithSubtitleKeepsTheOriginalRowHeight() {
        assertEquals(78f, queueMetrics(NocturneThemeState.QUEUE_ROOMY, true).rowHeight.value, 0f)
    }

    @Test
    fun unknownDensityFallsBackToCompact() {
        assertEquals(
            queueMetrics(NocturneThemeState.QUEUE_COMPACT, true).rowHeight.value,
            queueMetrics("что-то другое", true).rowHeight.value,
            0f
        )
    }
}
