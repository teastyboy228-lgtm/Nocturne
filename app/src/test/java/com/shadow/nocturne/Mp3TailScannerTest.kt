package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3TailScannerTest {
    // Кадр MPEG-1 Layer III, 320 кбит/с, 44,1 кГц, без отступа: длина 1044 байта.
    private fun frame(): ByteArray = ByteArray(1044).also {
        it[0] = 0xFF.toByte()
        it[1] = 0xFB.toByte()
        it[2] = 0xE0.toByte()
        it[3] = 0x00
        for (i in 4 until it.size) it[i] = 0x11
    }

    private fun audio(frames: Int): ByteArray = ByteArray(0).let {
        var result = it
        repeat(frames) { result += frame() }
        result
    }

    private fun junk(size: Int): ByteArray = ByteArray(size) { 0x41 }

    @Test
    fun frameLengthOfStandard320kFrame() {
        val data = frame()

        assertEquals(1044, Mp3TailScanner.frameLength(data, 0, data.size))
        assertEquals(0, Mp3TailScanner.frameLength(data, 1, data.size))
    }

    @Test
    fun lastAudioEndStopsBeforeTrailingJunk() {
        val data = audio(50) + junk(200_000)

        assertEquals(50L * 1044L, Mp3TailScanner.lastAudioEnd(data, data.size, 0L))
    }

    @Test
    fun lastAudioEndHonoursBaseOffset() {
        val data = junk(10) + audio(20) + junk(500)

        assertEquals(1_000L + 10L + 20L * 1044L, Mp3TailScanner.lastAudioEnd(data, data.size, 1_000L))
    }

    @Test
    fun shortFalseChainIsNotAudio() {
        val data = junk(100) + frame() + frame() + junk(5_000)

        assertEquals(-1L, Mp3TailScanner.lastAudioEnd(data, data.size, 0L))
    }

    @Test
    fun parseFirstFramesDetectsConstantBitrate() {
        val data = junk(30) + audio(10)
        val layout = Mp3TailScanner.parseFirstFrames(data, data.size, 0L)

        assertNotNull(layout)
        assertEquals(30L, layout!!.firstFrame)
        assertEquals(320_000, layout.bitrateBps)
        assertTrue(layout.isConstantBitrate)
        assertFalse(layout.hasVbrHeader)
    }

    @Test
    fun parseFirstFramesDetectsXingHeader() {
        val first = frame()

        // «Info» после заголовка и побочной информации стерео-кадра MPEG-1 (4 + 32 байта).
        "Info".forEachIndexed { index, char -> first[36 + index] = char.code.toByte() }

        val data = first + audio(10)
        val layout = Mp3TailScanner.parseFirstFrames(data, data.size, 0L)

        assertNotNull(layout)
        assertTrue(layout!!.hasVbrHeader)
    }

    @Test
    fun nonMp3DataHasNoLayout() {
        assertNull(Mp3TailScanner.parseFirstFrames(junk(10_000), 10_000, 0L))
    }

    @Test
    fun tailMsIsPlayerDurationMinusAudioDuration() {
        val data = audio(100)
        val layout = Mp3TailScanner.parseFirstFrames(data, data.size, 0L)!!
        // 100 кадров по 1044 байта при 320 кбит/с = 2610 мс звука.
        val audioEnd = 100L * 1044L

        assertEquals(3_000L, Mp3TailScanner.tailMs(5_610L, layout, audioEnd))
        // Совпадение с точностью до кадра — длительность считается точной.
        assertEquals(0L, Mp3TailScanner.tailMs(2_650L, layout, audioEnd))
        // Нереально большая разница — не хвост, а ошибка данных.
        assertEquals(0L, Mp3TailScanner.tailMs(40_000L, layout, audioEnd))
    }

    @Test
    fun id3v2SizeUsesSyncsafeIntegerAndFooter() {
        val header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0, 0, 0, 0x02, 0x01)

        assertEquals(10L + 257L, Mp3TailScanner.id3v2Size(header))

        header[5] = 0x10

        assertEquals(10L + 257L + 10L, Mp3TailScanner.id3v2Size(header))
    }
}
