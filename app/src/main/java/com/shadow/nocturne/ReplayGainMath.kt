package com.shadow.nocturne

import kotlin.math.log10
import kotlin.math.pow

/** Теги ReplayGain одного файла (или рассчитанные значения). Усиление в дБ, пик — линейный (1.0 = 0 dBFS). */
internal data class ReplayGainTags(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null
) {
    val isEmpty: Boolean
        get() = trackGainDb == null && albumGainDb == null
}

/** Итог для плеера: громкость (не больше 1) и добавочное усиление через LoudnessEnhancer в милли-децибелах. */
internal data class ReplayGainResult(
    val appliedDb: Float,
    val volume: Float,
    val boostMb: Int,
    // false, если данных о треке нет и применено значение «по умолчанию».
    val known: Boolean
) {
    companion object {
        val NEUTRAL = ReplayGainResult(0f, 1f, 0, true)
    }
}

/**
 * Чистая математика ReplayGain (без Android, тесты `ReplayGainMathTest`).
 * Режимы: 0 — выключено, 1 — по трекам, 2 — по альбомам.
 */
internal object ReplayGainMath {
    const val MODE_OFF = 0
    const val MODE_TRACK = 1
    const val MODE_ALBUM = 2

    // Опорный уровень ReplayGain 2.0.
    const val REFERENCE_LUFS = -18.0

    const val MIN_DB = -24f
    const val MAX_DB = 12f

    private val numberRegex = Regex("[-+]?\\d+(?:[.,]\\d+)?")

    /** «-6.54 dB», «+3,2», «0.0dB» -> дБ. */
    fun parseGain(text: String?): Float? {
        val match = numberRegex.find(text ?: return null) ?: return null

        return match.value.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
    }

    /** Пик: «0.987654». */
    fun parsePeak(text: String?): Float? {
        val match = numberRegex.find(text ?: return null) ?: return null

        return match.value.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
    }

    /**
     * Opus R128_*_GAIN: целое в формате Q7.8 относительно −23 LUFS. Переводится в ReplayGain
     * (опорный уровень −18 LUFS): +5 дБ.
     */
    fun parseR128Gain(text: String?): Float? {
        val value = text?.trim()?.toIntOrNull() ?: return null

        return value / 256f + 5f
    }

    /** Усиление для достижения опорного уровня по измеренной громкости. */
    fun gainFromLoudness(lufs: Double, targetLufs: Double = REFERENCE_LUFS): Float =
        (targetLufs - lufs).toFloat().coerceIn(MIN_DB, MAX_DB)

    /** Средняя громкость группы треков с учётом длительности (по энергии). */
    fun combineLoudness(lufs: List<Double>, durationsMs: List<Long>): Double? {
        if (lufs.isEmpty() || lufs.size != durationsMs.size) return null

        var energy = 0.0
        var total = 0.0

        for (i in lufs.indices) {
            val weight = durationsMs[i].coerceAtLeast(1L).toDouble()

            energy += weight * 10.0.pow(lufs[i] / 10.0)
            total += weight
        }

        return 10.0 * log10(energy / total)
    }

    fun resolve(
        tags: ReplayGainTags?,
        mode: Int,
        preampDb: Float,
        fallbackDb: Float,
        preventClip: Boolean
    ): ReplayGainResult {
        if (mode == MODE_OFF) return ReplayGainResult.NEUTRAL

        val track = tags?.trackGainDb?.let { it to tags.trackPeak }
        val album = tags?.albumGainDb?.let { it to tags.albumPeak }
        val source = if (mode == MODE_ALBUM) album ?: track else track ?: album

        var db: Float
        val known = source != null

        if (source == null) {
            db = fallbackDb
        } else {
            db = source.first + preampDb

            val peak = source.second

            // Не усиливать выше уровня, при котором пик дойдёт до 0 dBFS.
            if (preventClip && peak != null && peak > 0f) {
                db = minOf(db, (-20.0 * log10(peak.toDouble())).toFloat())
            }
        }

        db = db.coerceIn(MIN_DB, MAX_DB)

        return ReplayGainResult(
            appliedDb = db,
            volume = if (db < 0f) 10.0.pow(db / 20.0).toFloat() else 1f,
            boostMb = if (db > 0f) (db * 100f).toInt() else 0,
            known = known
        )
    }

    /** Подпись для интерфейса: «−6,5 дБ». */
    fun formatDb(db: Float): String = String.format(java.util.Locale.getDefault(), "%+.1f дБ", db)
}
