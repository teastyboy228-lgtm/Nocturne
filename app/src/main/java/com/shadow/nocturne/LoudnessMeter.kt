package com.shadow.nocturne

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/**
 * Интегральная громкость по ITU-R BS.1770 (K-взвешивание, окна 400 мс с шагом 100 мс, двойной порог).
 * Без Android: на вход подаются чередующиеся отсчёты −1..1. Моно считается как два одинаковых канала,
 * каналов больше двух — берутся первые два. Тесты — `LoudnessMeterTest`.
 */
internal class LoudnessMeter(private val sampleRate: Int, inputChannels: Int) {
    private class Biquad(
        val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double
    ) {
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2

            x2 = x1
            x1 = x
            y2 = y1
            y1 = y

            return y
        }
    }

    private val channels = inputChannels.coerceIn(1, 2)
    private val shelf = Array(channels) { highShelf(sampleRate) }
    private val highPass = Array(channels) { rlbHighPass(sampleRate) }
    private val weight = if (channels == 1) 2.0 else 1.0
    private val blockFrames = (sampleRate / 10).coerceAtLeast(1)
    private val sums = DoubleArray(channels)
    private var framesInBlock = 0
    private val blockEnergies = ArrayList<Double>()

    /** Наибольший по модулю отсчёт (приблизительный пик). */
    var samplePeak = 0f
        private set

    var totalFrames = 0L
        private set

    /** [samples] — чередующиеся отсчёты, [stride] — число каналов во входе, [frames] — число кадров. */
    fun addInterleaved(samples: FloatArray, frames: Int, stride: Int) {
        for (frame in 0 until frames) {
            for (ch in 0 until channels) {
                val x = samples[frame * stride + ch]
                val a = abs(x)

                if (a > samplePeak) samplePeak = a

                val k = highPass[ch].process(shelf[ch].process(x.toDouble()))

                sums[ch] += k * k
            }

            framesInBlock++
            totalFrames++

            if (framesInBlock == blockFrames) {
                var energy = 0.0

                for (ch in 0 until channels) {
                    energy += weight * sums[ch] / blockFrames
                    sums[ch] = 0.0
                }

                blockEnergies.add(energy)
                framesInBlock = 0
            }
        }
    }

    /** Интегральная громкость в LUFS или null, если звука (выше порога −70 LUFS) нет. */
    fun integratedLufs(): Double? {
        if (blockEnergies.isEmpty()) return null

        // Окно 400 мс = среднее четырёх блоков по 100 мс; для очень коротких записей — все блоки.
        val windows = if (blockEnergies.size >= 4) {
            val list = ArrayList<Double>(blockEnergies.size - 3)

            for (i in 0..blockEnergies.size - 4) {
                list.add((blockEnergies[i] + blockEnergies[i + 1] + blockEnergies[i + 2] + blockEnergies[i + 3]) / 4.0)
            }

            list
        } else {
            arrayListOf(blockEnergies.average())
        }

        fun lufsOf(energy: Double) = -0.691 + 10.0 * log10(energy)

        val aboveAbsolute = windows.filter { lufsOf(it) > ABSOLUTE_GATE_LUFS }

        if (aboveAbsolute.isEmpty()) return null

        val relativeGate = lufsOf(aboveAbsolute.average()) - 10.0
        val gated = aboveAbsolute.filter { lufsOf(it) > relativeGate }

        if (gated.isEmpty()) return null

        return lufsOf(gated.average())
    }

    private companion object {
        const val ABSOLUTE_GATE_LUFS = -70.0

        // Коэффициенты из libebur128 для произвольной частоты дискретизации.
        fun highShelf(fs: Int): Biquad {
            val f0 = 1681.974450955533
            val g = 3.999843853973347
            val q = 0.7071752369554196
            val k = tan(PI * f0 / fs)
            val vh = 10.0.pow(g / 20.0)
            val vb = vh.pow(0.4996667741545416)
            val a0 = 1.0 + k / q + k * k

            return Biquad(
                b0 = (vh + vb * k / q + k * k) / a0,
                b1 = 2.0 * (k * k - vh) / a0,
                b2 = (vh - vb * k / q + k * k) / a0,
                a1 = 2.0 * (k * k - 1.0) / a0,
                a2 = (1.0 - k / q + k * k) / a0
            )
        }

        fun rlbHighPass(fs: Int): Biquad {
            val f0 = 38.13547087602444
            val q = 0.5003270373238773
            val k = tan(PI * f0 / fs)
            val a0 = 1.0 + k / q + k * k

            return Biquad(
                b0 = 1.0,
                b1 = -2.0,
                b2 = 1.0,
                a1 = 2.0 * (k * k - 1.0) / a0,
                a2 = (1.0 - k / q + k * k) / a0
            )
        }
    }
}
