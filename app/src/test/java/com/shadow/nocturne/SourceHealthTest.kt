package com.shadow.nocturne

import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SourceHealthTest {
    @Before
    fun reset() = SourceHealth.reset()

    @Test
    fun rateLimitPausesAndGrows() {
        SourceHealth.failed("iTunes", HttpError(403), now = 0)
        assertEquals(60_000, SourceHealth.waitMs(now = 0))
        SourceHealth.failed("iTunes", HttpError(403), now = 0)
        assertEquals(120_000, SourceHealth.waitMs(now = 0))
        SourceHealth.ok("iTunes")
        assertFalse(SourceHealth.isDown("iTunes", now = 0))
    }

    @Test
    fun singleTimeoutIsForgiven() {
        SourceHealth.failed("Deezer", SocketTimeoutException(), now = 0)
        assertFalse(SourceHealth.isDown("Deezer", now = 1))
        SourceHealth.failed("Deezer", SocketTimeoutException(), now = 0)
        assertTrue(SourceHealth.isDown("Deezer", now = 1))
    }

    @Test
    fun notFoundIsAnAnswer() {
        assertTrue(SourceHealth.isAnswer(HttpError(404)))
        assertFalse(SourceHealth.isAnswer(HttpError(503)))
    }
}
