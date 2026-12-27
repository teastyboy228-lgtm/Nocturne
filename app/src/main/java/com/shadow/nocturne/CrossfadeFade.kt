@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.math.abs
import com.shadow.nocturne.CrossfadeController.Companion.ABORT_RAMP_MS
import com.shadow.nocturne.CrossfadeController.Companion.EARLY_RAMP_MS
import com.shadow.nocturne.CrossfadeController.Companion.RECONCILE_EVERY_MS
import com.shadow.nocturne.CrossfadeController.Phase

/** Наложение и резервные режимы кроссфейда: кривая, плавная отмена, затухание/нарастание. */
/** Наложение: второй плеер начинает следующий трек, основной доигрывает уходящий. */
internal fun CrossfadeController.startFade(
    player: ExoPlayer,
    current: MediaItem,
    next: MediaItem,
    remaining: Long,
    windowMs: Long,
    tailMs: Long,
    speed: Float
) {
    outgoingId = current.mediaId
    outgoingTailMs = tailMs
    lastRawRemaining = remaining + tailMs
    ghostRgVolume = rgVolumeOf(next)
    incomingBoostMb = rgBoostOf(next)
    expectedNextId = next.mediaId
    fadeWindowMs = windowMs.coerceAtLeast(1L)
    earlyEnd = false
    lastStepAt = SystemClock.elapsedRealtime()

    player.volume = 0f
    player.skipSilenceEnabled = false
    main.skipSilenceEnabled = false
    earlyRampStartedAt = 0L
    earlyRampFromGain = 0f
    lastFadeProgress = 0f
    player.playWhenReady = main.playWhenReady
    phase = Phase.FADING
    queueDirty = false
    onBoostBlend()
    Diagnostics.event("Кроссфейд: старт, до конца трека $remaining мс (≈ ${CrossfadeMath.realFadeMs(remaining, speed)} мс)")

    CrossfadeTrace.current?.let {
        it.remainingAtFade = remaining
        it.windowMs = windowMs
        it.inDurationMs = player.duration
        CrossfadeTrace.fadeStarted(it)
        it.note("наложение началось: остаток $remaining мс, окно $windowMs мс; основной ${CrossfadeTrace.playerLine(main)}; второй ${CrossfadeTrace.playerLine(player)}")
    }
}

internal fun CrossfadeController.fadeStep(): Long {
    val player = ghost

    if (player == null) {
        Diagnostics.event("Кроссфейд: второй плеер вышел из строя во время наложения")
        CrossfadeTrace.note("второй плеер пропал во время наложения")
        cancel()
        return 0L
    }

    if (player.playerError != null) {
        Diagnostics.event("Кроссфейд: второй плеер вышел из строя во время наложения")
        abortFade("второй плеер вышел из строя: ${player.playerError?.errorCodeName}")
        return 20L
    }

    // Не полагаемся только на событие изменения очереди: следующий трек сверяется на каждом шаге.
    if (!nextStillExpected()) {
        abortFade("следующим в очереди стал другой трек")
        return 20L
    }

    val duration = main.duration

    if (duration != C.TIME_UNSET && duration > 0L && !earlyEnd) {
        lastRawRemaining = (duration - main.currentPosition).coerceAtLeast(0L)
    }

    // Очередь менялась во время наложения: копия во втором плеере сверяется с очередью основного
    // (не чаще раза в 300 мс), чтобы к смене ролей она совпала.
    if (queueDirty && SystemClock.elapsedRealtime() - lastReconcileAt >= RECONCILE_EVERY_MS) {
        lastReconcileAt = SystemClock.elapsedRealtime()

        val target = if (earlyEnd) main.currentMediaItemIndex else main.nextMediaItemIndex
        val failure = reconcileQueue(player, main, target)

        if (failure == null) {
            queueDirty = false
            CrossfadeTrace.current?.reconcileNote = "очередь второго плеера сверена с основной во время наложения"
        } else {
            abortFade("очередь изменена, сверка копии невозможна: $failure")
            return 20L
        }
    }

    // Прогресс не откатывается назад: позиция плеера после перебуферизации может сдвинуться на десятки мс.
    val progress = maxOf(lastFadeProgress, (player.currentPosition - ghostStartMs).coerceAtLeast(0L).toFloat() / fadeWindowMs.toFloat())

    // Уходящий трек закончился раньше конца кривой: входящий не добирает громкость скачком (раньше он
    // прыгал, например, с 0.67 до 1.0 за один шаг), а за EARLY_RAMP_MS плавно доходит до полной.
    if (earlyEnd && progress < 1f) {
        val now = SystemClock.elapsedRealtime()

        if (earlyRampStartedAt == 0L) {
            earlyRampStartedAt = now
            earlyRampFromGain = CrossfadeMath.gains(progress).second

            CrossfadeTrace.note(
                "уходящий трек закончился на ${(progress * 100).toInt()}% кривой: " +
                    "входящий плавно доводится с ${CrossfadeTrace.f2(earlyRampFromGain)} до 1.00 за $EARLY_RAMP_MS мс"
            )
        }

        val t = ((now - earlyRampStartedAt).toFloat() / EARLY_RAMP_MS).coerceIn(0f, 1f)

        if (t < 1f) {
            val gain = earlyRampFromGain + (1f - earlyRampFromGain) * t

            player.volume = (ghostRgVolume * gain).coerceIn(0f, 1f)
            mainFactor = 0f
            onMainFactor()
            updateBoostBlend(maxOf(progress, t))

            return 25L
        }
    }

    if (earlyEnd || progress >= 1f) {
        // Наложение закончилось: основной плеер тих, второй звучит. Роли меняются.
        CrossfadeTrace.current?.let {
            it.tFadeEnd = SystemClock.elapsedRealtime()
            it.earlyEnd = earlyEnd
            it.note(
                "конец кривой (прогресс ${(progress * 100).toInt()}%): основной ${CrossfadeTrace.playerLine(main)}; " +
                    "второй ${CrossfadeTrace.playerLine(player)}"
            )
        }

        player.volume = ghostRgVolume.coerceIn(0f, 1f)
        mainFactor = 0f
        onMainFactor()
        updateBoostBlend(1f)

        if (!promote()) {
            abortFade("смена ролей невозможна")
            return 20L
        }

        return 200L
    }

    lastFadeProgress = progress

    val (outGain, inGain) = CrossfadeMath.gains(progress)

    player.volume = (ghostRgVolume * inGain).coerceIn(0f, 1f)
    mainFactor = outGain
    onMainFactor()
    updateBoostBlend(progress)

    CrossfadeTrace.current?.let { CrossfadeTrace.fadeSample(it, progress, outGain, inGain, main, player) }

    return 25L
}

/**
 * Плавная отмена наложения: входящий трек затухает, основной возвращается к полной громкости за
 * [ABORT_RAMP_MS] мс. Резкая остановка звучащего второго плеера слышна щелчком и скачком громкости.
 */
internal fun CrossfadeController.abortFade(reason: String) {
    val player = ghost

    if (player == null) {
        CrossfadeTrace.note("наложение отменено: $reason (второго плеера нет)")
        cancel()
        return
    }

    abortGhostVolume = player.volume
    abortMainFactor = mainFactor
    abortStartedAt = SystemClock.elapsedRealtime()
    phase = Phase.ABORT
    earlyEnd = false

    CrossfadeTrace.note(
        "наложение отменяется плавно: $reason; громкость второго ${CrossfadeTrace.f2(abortGhostVolume)}, " +
            "множитель основного ${CrossfadeTrace.f2(abortMainFactor)}; основной ${CrossfadeTrace.playerLine(main)}"
    )
    CrossfadeTrace.outcome("отменено плавно: $reason")
    Diagnostics.event("Кроссфейд: наложение отменено плавно ($reason)")

    handler.removeCallbacks(tick)
    tickLastAt = 0L
    handler.post(tick)
}

internal fun CrossfadeController.abortStep(): Long {
    val t = ((SystemClock.elapsedRealtime() - abortStartedAt).toFloat() / ABORT_RAMP_MS).coerceIn(0f, 1f)

    if (t >= 1f) {
        finish()
        skipKey = null
        scheduleProbes()
        return 40L
    }

    ghost?.volume = (abortGhostVolume * (1f - t)).coerceIn(0f, 1f)
    mainFactor = abortMainFactor + (1f - abortMainFactor) * t
    onMainFactor()

    return 20L
}

// ---- Запасной режим: затухание и нарастание на одном плеере ----

internal fun CrossfadeController.startDipOut(key: String?, triggerMs: Long, reason: String) {
    resetGhost()

    val speed = main.playbackParameters.speed.coerceAtLeast(0.1f)

    dipWindowMs = minOf(triggerMs, (CrossfadeMath.DIP_OUT_MAX_MS * speed).toLong()).coerceAtLeast(CrossfadeMath.MIN_FADE_MS)

    // Остаток на входе в затухание: перемотка назад относительно него отменяет затухание. Сравнивать с окном
    // нельзя: при позднем старте остаток больше окна, и затухание сразу отменялось бы (цикл с загрузкой второго плеера).
    val duration = main.duration

    dipEntryRemaining = if (duration != C.TIME_UNSET && duration > 0L) (duration - main.currentPosition).coerceAtLeast(0L) else Long.MAX_VALUE / 4
    skipKey = key
    phase = Phase.DIP_OUT
    CrossfadeTrace.outcome("запасной режим (трек затихает сам): $reason")
    Diagnostics.event("Кроссфейд: наложения нет ($reason), трек плавно затихает сам")
}

internal fun CrossfadeController.dipOutStep(): Long {
    val duration = main.duration

    if (duration == C.TIME_UNSET || duration <= 0L) return 100L

    val remaining = (duration - main.currentPosition).coerceAtLeast(0L)

    // Перемотали назад: затухание отменяется, трек оценивается заново.
    if (remaining > dipEntryRemaining + 1_500L) {
        finish()
        skipKey = null
        CrossfadeTrace.outcome("запасной режим отменён: перемотка назад")
        CrossfadeTrace.finishCurrent()
        return 40L
    }

    val progress = 1f - remaining.toFloat() / dipWindowMs.toFloat()
    val (outGain, _) = CrossfadeMath.gains(progress)

    mainFactor = outGain
    onMainFactor()

    return 30L
}

internal fun CrossfadeController.dipInStep(): Long {
    val now = SystemClock.elapsedRealtime()

    if (main.playWhenReady) fadeProgressMs += (now - lastStepAt).coerceAtLeast(0L)

    lastStepAt = now

    val progress = fadeProgressMs.toFloat() / CrossfadeMath.DIP_IN_MS.toFloat()

    if (progress >= 1f) {
        finish()
        CrossfadeTrace.finishCurrent()
        return 0L
    }

    val (_, inGain) = CrossfadeMath.gains(progress)

    mainFactor = inGain
    onMainFactor()

    return 30L
}
