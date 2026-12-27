package com.shadow.nocturne

/** Что известно о краях трека: тишина в начале и конце, длина собственного затухания, резкий старт (всё в мс). */
internal data class TrackEdges(
    val leadMs: Long,
    val endSilenceMs: Long,
    val fadeOutMs: Long,
    val hardStart: Boolean
)

/** Разбор уровней громкости начала и конца трека (без Android, тесты `TrackEdgesMathTest`). */
internal object TrackEdgesMath {
    const val WINDOW_MS = 50L

    private const val SILENCE_RATIO = 0.03f // около -30 дБ от обычной громкости трека
    private const val SILENCE_FLOOR = 0.001f
    private const val LOUD_RATIO = 0.35f // около -9 дБ
    private const val HARD_START_MS = 400L
    private const val MAX_LEAD_MS = 8_000L
    private const val MAX_END_SILENCE_MS = 15_000L

    private const val MIN_FADE_MS = 2_000L
    private const val HARD_FADE_MS = 1_500L
    private const val HARD_AFTER_FADE_MS = 3_000L
    private const val LONG_FADE_OUT_MS = 2_000L

    /**
     * [head] — RMS окон по [WINDOW_MS] от начала трека, [tail] — RMS окон последней части,
     * первое окно [tail] начинается в [tailStartMs]. Возвращает null, если судить не по чему.
     */
    fun analyze(head: FloatArray, tail: FloatArray, tailStartMs: Long, durationMs: Long): TrackEdges? {
        if (head.isEmpty() || tail.isEmpty() || durationMs <= 0L) return null

        val sorted = (head + tail).also { it.sort() }
        val body = sorted[(sorted.size * 9 / 10).coerceAtMost(sorted.lastIndex)]
        val silence = maxOf(body * SILENCE_RATIO, SILENCE_FLOOR)
        val loud = body * LOUD_RATIO

        val firstAudible = head.indexOfFirst { it > silence }
        val lastAudible = tail.indexOfLast { it > silence }

        // Вся проверенная часть тихая: это не край, а тихий трек или пауза, ничего не режем.
        if (firstAudible < 0 || lastAudible < 0) return null

        val firstLoud = head.indexOfFirst { it > loud }
        val lastLoud = tail.indexOfLast { it > loud }
        val audibleEndMs = tailStartMs + (lastAudible + 1) * WINDOW_MS
        val loudEndMs = if (lastLoud < 0) tailStartMs else tailStartMs + (lastLoud + 1) * WINDOW_MS

        return TrackEdges(
            leadMs = (firstAudible * WINDOW_MS).coerceAtMost(MAX_LEAD_MS),
            endSilenceMs = (durationMs - audibleEndMs).coerceIn(0L, MAX_END_SILENCE_MS),
            fadeOutMs = (audibleEndMs - loudEndMs).coerceAtLeast(0L),
            hardStart = firstLoud >= 0 && (firstLoud - firstAudible) * WINDOW_MS <= HARD_START_MS
        )
    }

    /**
     * Длина перехода по краям треков, не больше заданной [configuredMs]:
     * затухающий конец перекрывается на длину затухания, а резкий старт следующего трека укорачивает наложение.
     */
    fun smartFadeMs(configuredMs: Long, outgoing: TrackEdges?, incoming: TrackEdges?): Long {
        val fadeOut = outgoing?.fadeOutMs ?: 0L
        val hard = incoming?.hardStart == true

        val wanted = when {
            fadeOut >= LONG_FADE_OUT_MS -> if (hard) minOf(fadeOut, HARD_AFTER_FADE_MS) else fadeOut
            hard -> HARD_FADE_MS
            outgoing != null -> maxOf(fadeOut, MIN_FADE_MS * 2)
            else -> configuredMs
        }

        return wanted.coerceAtMost(configuredMs)
    }
}
