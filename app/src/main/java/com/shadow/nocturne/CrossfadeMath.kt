package com.shadow.nocturne

import kotlin.math.PI
import kotlin.math.cos

/**
 * Чистая логика кроссфейда (без Android, тесты `CrossfadeMathTest`): кривые громкости и моменты,
 * когда готовить второй плеер и когда начинать наложение.
 */
internal object CrossfadeMath {
    const val MIN_SECONDS = 1f
    const val MAX_SECONDS = 12f

    // За сколько до начала наложения запускается «тень»: второй плеер подхватывает трек и сверяет позицию.
    // Слабым устройствам нужно время, чтобы поднять второй плеер и сойтись по позиции.
    const val PREPARE_AHEAD_MS = 6_000L

    // Сведение позиций после наложения: основной плеер, заглушенный, перематывается к позиции второго
    // и ждёт, пока позиции сойдутся; всё это время звучит второй плеер, поэтому спешить некуда.
    const val SETTLE_TOLERANCE_MS = 80L
    const val SETTLE_TIMEOUT_MS = 7_000L
    const val SETTLE_MEASURE_DELAY_MS = 450L
    const val SETTLE_INITIAL_LEAD_MS = 250L
    const val SETTLE_MAX_LEAD_MS = 1_500L
    // Каждая перемотка перебуферизует основной плеер: больше нескольких попыток не нужны.
    const val SETTLE_MAX_SEEKS = 2

    // Следующий трек должен быть длиннее наложения хотя бы на столько, чтобы успеть свести позиции.
    const val MIN_NEXT_TAIL_MS = 9_000L

    // Запасной режим без второго плеера: уходящий трек затихает сам, следующий нарастает.
    const val DIP_OUT_MAX_MS = 3_000L
    const val DIP_IN_MS = 1_500L

    // Сколько после расчётного старта ещё ждём, пока второй плеер сойдётся, прежде чем затихать в одиночку.
    const val ALIGN_GRACE_MS = 700L

    // Наложение начинается с таким запасом до расчётного конца трека, а в конце кривой основной плеер сам
    // переводится к следующему треку. Так уходящая песня не обрывается, даже если звука в файле меньше, чем
    // заявлено в длительности (тишина в конце, обрезанный файл, неверный заголовок mp3): громкость к этому
    // времени уже нулевая, и реальный конец трека не слышен.
    const val SAFETY_MS = 2_000L

    // Если конец файла уже проверен (хвост трека известен, см. TrackTails), длительность точна и большой запас
    // не нужен: он только съедал последние секунды уходящего трека (кривая заканчивалась за 2-3 с до конца).
    const val SAFETY_KNOWN_MS = 700L

    fun safetyMs(tailKnown: Boolean): Long = if (tailKnown) SAFETY_KNOWN_MS else SAFETY_MS

    // Короче этого наложение бессмысленно.
    const val MIN_FADE_MS = 400L

    // Кривая одна — плавная (поднятый косинус в степени 0,7): мягкое начало и конец, середина громче чистого косинуса.
    private const val SMOOTH_EXPONENT = 0.7

    /** Громкость уходящего и входящего трека при прогрессе 0..1. */
    fun gains(progress: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)

        // Громкость на слух падает быстрее, чем амплитуда: у чистого косинуса уходящий трек после 75% кривой
        // почти не слышен и затухание воспринимается как резкое.
        val outGain = Math.pow(((1f + cos(p * PI.toFloat())) / 2f).toDouble(), SMOOTH_EXPONENT).toFloat()
        val inGain = Math.pow(((1f - cos(p * PI.toFloat())) / 2f).toDouble(), SMOOTH_EXPONENT).toFloat()

        return outGain to inGain
    }

    /**
     * Длина наложения: заданная, но не больше трети трека (иначе наложение съест почти всю песню).
     * Если получилось короче [MIN_FADE_MS], наложения нет (0).
     */
    fun effectiveFadeMs(configuredMs: Long, outgoingDurationMs: Long): Long {
        val capped = minOf(configuredMs, outgoingDurationMs / 3L)

        return if (capped < MIN_FADE_MS) 0L else capped
    }

    /**
     * Опережение при перемотке основного плеера. Перемотка занимает время (сброс декодера, буфер), и плеер
     * после неё отстаёт от цели; [drift] — позиция основного минус позиция второго, замеренная после
     * установившегося воспроизведения. Отстал (drift < 0) — в следующий раз целимся дальше вперёд.
     */
    fun nextLead(lead: Long, drift: Long): Long = (lead - drift).coerceIn(0L, SETTLE_MAX_LEAD_MS)

    /** Сколько миллисекунд позиции остаётся до конца в момент старта наложения (с учётом скорости). */
    fun triggerRemainingMs(fadeMs: Long, speed: Float): Long = (fadeMs * speed).toLong()

    /** Через сколько миллисекунд проверять состояние в следующий раз. */
    fun pollDelayMs(remainingMs: Long, fadeMs: Long, speed: Float): Long {
        val untilPrepare = remainingMs - (triggerRemainingMs(fadeMs, speed) + PREPARE_AHEAD_MS)

        return (untilPrepare / 2L).coerceIn(50L, 2_000L)
    }

    /** Сколько реального времени длится наложение, если до конца трека осталось [positionMsLeft]. */
    fun realFadeMs(positionMsLeft: Long, speed: Float): Long =
        (positionMsLeft / speed.coerceAtLeast(0.1f)).toLong()

    /** Допустимое расхождение позиций основного и второго плеера для бесшовной подмены, мс. */
    const val ALIGN_TOLERANCE_MS = 45L
}
