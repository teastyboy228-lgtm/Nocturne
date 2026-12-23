package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticStatsTest {

    @Test
    fun sampleRingKeepsOnlyLatestValues() {
        val ring = SampleRing(capacity = 3)

        (1L..5L).forEach { ring.add(it) }

        assertEquals(listOf(3L, 4L, 5L), ring.snapshot().sorted())

        ring.clear()
        assertEquals(0, ring.snapshot().size)
    }

    @Test
    fun stackAggregatorCountsIdenticalSignatures() {
        val aggregator = StackAggregator()

        aggregator.add("a")
        aggregator.add("b")
        aggregator.add("a")

        assertEquals(3, aggregator.samples())
        assertEquals("a" to 2, aggregator.top(1).single())
    }

    @Test
    fun appFrameIsFoundInsideStack() {
        val frames = listOf(
            "java.lang.Thread.sleep(Thread.java:450)",
            "com.shadow.nocturne.QueuePage.load(QueuePage.kt:120)",
            "android.os.Handler.dispatchMessage(Handler.java:106)"
        )

        assertEquals("com.shadow.nocturne.QueuePage.load(QueuePage.kt:120)", firstAppFrame(frames))
        assertNull(firstAppFrame(listOf("java.lang.Thread.sleep(Thread.java:450)")))
        assertEquals(2, stackSignature(frames, maxFrames = 2).lines().size)
    }

    @Test
    fun threadStatIsParsedEvenWithSpacesAndBracketsInName() {
        val line = "4242 (pool-3 (thread) 2) S 1 1 0 0 -1 4194368 100 0 0 0 150 50 0 0 20 0 30 0 100 0 0"
        val parsed = parseThreadStat(4242, line)

        assertNotNull(parsed)
        assertEquals("pool-3 (thread) 2", parsed!!.name)
        assertEquals(200L, parsed.ticks)
        assertNull(parseThreadStat(1, "мусор"))
    }

    @Test
    fun threadDeltasAreSortedAndSkipIdleThreads() {
        val after = listOf(ThreadCpu(1, "main", 500), ThreadCpu(2, "worker", 130), ThreadCpu(3, "idle", 40))
        val deltas = topThreadDeltas(mapOf(1 to 100L, 2 to 100L, 3 to 40L), after, limit = 5)

        assertEquals(listOf("main", "worker"), deltas.map { it.name })
        assertEquals(400L, deltas[0].ticks)
    }

    @Test
    fun meminfoIsParsedToKilobytes() {
        val parsed = parseMeminfo("MemTotal:       3856816 kB\nMemAvailable:   1000000 kB\nмусор\nSwapFree:             0 kB")

        assertEquals(3856816L, parsed["MemTotal"])
        assertEquals(1000000L, parsed["MemAvailable"])
        assertEquals(0L, parsed["SwapFree"])
    }

    @Test
    fun threadNamesAreGroupedWithoutNumbers() {
        assertEquals("pool-N-thread-N", threadGroupName("pool-3-thread-12"))
        assertEquals("?", threadGroupName(""))
    }

    @Test
    fun trimLevelsHaveReadableNames() {
        assertTrue(trimLevelName(80).startsWith("COMPLETE"))
        assertTrue(trimLevelName(20).startsWith("UI_HIDDEN"))
        assertTrue(trimLevelName(15).startsWith("RUNNING_CRITICAL"))
        assertEquals("уровень 1", trimLevelName(1))
    }

    @Test
    fun gcLogLineIsParsed() {
        val line = "11-26 23:20:10.129  1234  1240 I zygote64: Background concurrent copying GC freed 12345(1234KB) AllocSpace objects, 5(100KB) LOS objects, 49% free, 5MB/10MB, paused 140us,12us total 25.5ms"
        val event = parseGcLogLine(line)

        assertNotNull(event)
        assertEquals("Background concurrent copying", event!!.kind)
        assertEquals(0.14, event.worstPauseMs, 0.001)
        assertEquals(25.5, event.totalMs, 0.001)
        assertNull(parseGcLogLine("обычная строка журнала"))
    }

    @Test
    fun mimeTypesMapToDecoderTypes() {
        assertEquals("audio/mpeg", decoderMimeFor("audio/mpeg"))
        assertEquals("audio/mp4a-latm", decoderMimeFor("audio/mp4"))
        assertEquals("audio/raw", decoderMimeFor("audio/x-wav"))
        assertEquals("audio/flac", decoderMimeFor("AUDIO/X-FLAC"))
    }

    @Test
    fun formatStatsGroupFilesAndBitrates() {
        val stats = FormatStats()

        stats.add("audio/mpeg", 5_000_000L, 320_000L)
        stats.add("audio/mpeg", 4_000_000L, 128_000L)
        stats.add("audio/flac", 200L * 1_048_576L, 1_000_000L)
        stats.add(null, 1_000L, 0L)

        assertEquals(4, stats.count)
        assertEquals(2, stats.byMime["audio/mpeg"]!!.count)
        assertEquals(1, stats.largeFiles)
        assertEquals(1, stats.noBitrate)
        assertEquals(1L, stats.bitrateBuckets[0])
        assertEquals(1L, stats.bitrateBuckets[3])
        assertEquals(1L, stats.bitrateBuckets[5])
        assertEquals(FormatStats.BITRATE_LABELS.size, stats.bitrateBuckets.size)
    }

    @Test
    fun eventLogDropsOldestEntries() {
        val log = EventLog(capacity = 2)

        log.add(1L, "a")
        log.add(2L, "b")
        log.add(3L, "c")

        assertEquals(listOf("b", "c"), log.snapshot().map { it.text })
    }

    @Test
    fun playbackCountersSummarizeEvents() {
        val counters = PlaybackCounters()

        counters.onTransition("сам закончился")
        counters.onRebuffer()
        counters.onUnderrun(80L)
        counters.onError("ERROR_CODE_IO_UNSPECIFIED")
        counters.bufferingMs.add(120L)
        counters.onDecoder("c2.android.mp3.decoder", 15L)

        val text = counters.lines().joinToString("\n")

        assertEquals(1, counters.errorCount)
        assertEquals(1, counters.underrunCount)
        assertTrue(text.contains("худшая пауза подачи 80 мс"))
        assertTrue(text.contains("ERROR_CODE_IO_UNSPECIFIED"))
        assertTrue(text.contains("c2.android.mp3.decoder"))
    }
}
