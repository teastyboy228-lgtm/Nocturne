package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LoudnessMeterTest {
    private fun sine(sampleRate: Int, seconds: Int, amplitude: Float, channels: Int): FloatArray {
        val frames = sampleRate * seconds
        val data = FloatArray(frames * channels)

        for (i in 0 until frames) {
            val v = (amplitude * sin(2.0 * PI * 997.0 * i / sampleRate)).toFloat()

            for (c in 0 until channels) data[i * channels + c] = v
        }

        return data
    }

    @Test
    fun stereoSineReadsItsLevel() {
        // Стерео-синус 997 Гц на −20 dBFS по BS.1770 даёт −20 LUFS.
        val meter = LoudnessMeter(48_000, 2)

        meter.addInterleaved(sine(48_000, 6, 0.1f, 2), 48_000 * 6, 2)

        assertEquals(-20.0, meter.integratedLufs()!!, 0.2)
        assertEquals(0.1f, meter.samplePeak, 0.001f)
    }

    @Test
    fun monoIsTreatedAsDualMono() {
        val meter = LoudnessMeter(44_100, 1)

        meter.addInterleaved(sine(44_100, 6, 0.1f, 1), 44_100 * 6, 1)

        assertEquals(-20.0, meter.integratedLufs()!!, 0.2)
    }

    @Test
    fun louderSignalReadsLouder() {
        val quiet = LoudnessMeter(48_000, 2)
        val loud = LoudnessMeter(48_000, 2)

        quiet.addInterleaved(sine(48_000, 5, 0.05f, 2), 48_000 * 5, 2)
        loud.addInterleaved(sine(48_000, 5, 0.2f, 2), 48_000 * 5, 2)

        // Разница 12 дБ (в 4 раза по амплитуде).
        assertEquals(12.0, loud.integratedLufs()!! - quiet.integratedLufs()!!, 0.2)
    }

    @Test
    fun extraChannelsAreIgnored() {
        val stereo = LoudnessMeter(48_000, 2)
        val surround = LoudnessMeter(48_000, 6)

        stereo.addInterleaved(sine(48_000, 5, 0.1f, 2), 48_000 * 5, 2)
        surround.addInterleaved(sine(48_000, 5, 0.1f, 6), 48_000 * 5, 6)

        assertEquals(stereo.integratedLufs()!!, surround.integratedLufs()!!, 0.001)
    }

    @Test
    fun silenceHasNoLoudness() {
        val meter = LoudnessMeter(48_000, 2)

        meter.addInterleaved(FloatArray(48_000 * 2 * 3), 48_000 * 3, 2)

        assertNull(meter.integratedLufs())
    }

    @Test
    fun veryShortSignalStillMeasured() {
        val meter = LoudnessMeter(48_000, 2)

        // 0,3 секунды: меньше одного окна 400 мс.
        meter.addInterleaved(sine(48_000, 1, 0.3f, 2).copyOf(48_000 * 2 * 3 / 10), 48_000 * 3 / 10, 2)

        assertNotNull(meter.integratedLufs())
    }

    @Test
    fun quietPassagesAreGatedOut() {
        // Громкая часть и очень тихая (ниже относительного порога): тихая не должна снижать результат.
        val loudOnly = LoudnessMeter(48_000, 2)
        val withQuiet = LoudnessMeter(48_000, 2)
        val loud = sine(48_000, 4, 0.2f, 2)
        val quiet = sine(48_000, 4, 0.002f, 2)

        loudOnly.addInterleaved(loud, 48_000 * 4, 2)
        withQuiet.addInterleaved(loud, 48_000 * 4, 2)
        withQuiet.addInterleaved(quiet, 48_000 * 4, 2)

        assertEquals(loudOnly.integratedLufs()!!, withQuiet.integratedLufs()!!, 0.3)
    }
}
