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
import com.shadow.nocturne.CrossfadeController.Companion.PROBE_DELAYS_MS
import com.shadow.nocturne.CrossfadeController.Companion.PROBE_END_MS
import com.shadow.nocturne.CrossfadeController.Phase

/** Журнал событий плееров и проверки инвариантов кроссфейда. Есть только в сборках debug и diag. */
// Журнал событий обоих плееров. Роль («основной» или «второй») определяется в момент события, потому что
// плееры меняются ролями. Основная статистика воспроизведения по-прежнему ведётся в PlaybackStats.
internal fun CrossfadeController.attachLogger(player: ExoPlayer) {
    fun role() = if (player === main) "основной" else "второй"

    player.addAnalyticsListener(object : AnalyticsListener {
        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            if (player !== main) {
                Diagnostics.event("Кроссфейд: второй плеер, декодер $decoderName, запуск $initializationDurationMs мс")

                CrossfadeTrace.current?.let {
                    it.ghostDecoder = decoderName
                    it.ghostDecoderInitMs = initializationDurationMs
                }
            }

            CrossfadeTrace.playerEvent(role(), "декодер $decoderName создан за $initializationDurationMs мс")
        }

        override fun onAudioDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) {
            CrossfadeTrace.playerEvent(role(), "декодер $decoderName освобождён")
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long
        ) {
            if (player !== main) {
                Diagnostics.event("Кроссфейд: второй плеер, нехватка аудиоданных ($elapsedSinceLastFeedMs мс)")
            }

            CrossfadeTrace.playerEvent(
                role(),
                "НЕХВАТКА АУДИОДАННЫХ (underrun): буфер $bufferSize Б / $bufferSizeMs мс, с прошлой подачи $elapsedSinceLastFeedMs мс",
                CrossfadeTrace.EVENT_UNDERRUN
            )
        }

        override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
            CrossfadeTrace.playerEvent(
                role(),
                "ОШИБКА АУДИОВЫВОДА: ${audioSinkError::class.java.simpleName}: ${audioSinkError.message}",
                CrossfadeTrace.EVENT_SINK_ERROR
            )
        }

        override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
            CrossfadeTrace.playerEvent(
                role(),
                "ОШИБКА ДЕКОДЕРА: ${audioCodecError::class.java.simpleName}: ${audioCodecError.message}",
                CrossfadeTrace.EVENT_CODEC_ERROR
            )
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            CrossfadeTrace.playerEvent(
                role(),
                "AudioTrack создан: ${audioTrackConfig.sampleRate} Гц, буфер ${audioTrackConfig.bufferSize} Б",
                CrossfadeTrace.EVENT_TRACK_INIT
            )
        }

        override fun onAudioTrackReleased(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            CrossfadeTrace.playerEvent(role(), "AudioTrack освобождён", CrossfadeTrace.EVENT_TRACK_RELEASED)
        }

        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
            CrossfadeTrace.playerEvent(role(), "звук пошёл${CrossfadeTrace.soundStartedNote()}")
        }

        override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
            CrossfadeTrace.playerEvent(role(), "аудиосессия $audioSessionId")
        }

        override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
            if (state == Player.STATE_READY && player !== main) {
                CrossfadeTrace.current?.let { if (it.tReady == 0L) it.tReady = SystemClock.elapsedRealtime() }
            }

            CrossfadeTrace.playerEvent(role(), "состояние ${CrossfadeTrace.stateName(state)}")
        }

        override fun onPlayWhenReadyChanged(eventTime: AnalyticsListener.EventTime, playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) CrossfadeTrace.markTransition("запуск воспроизведения")

            CrossfadeTrace.playerEvent(role(), "playWhenReady=$playWhenReady (причина $reason)")
        }

        override fun onPositionDiscontinuity(
            eventTime: AnalyticsListener.EventTime,
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                CrossfadeTrace.markTransition("перемотка")
            }

            CrossfadeTrace.playerEvent(
                role(),
                "разрыв позиции (${discontinuityName(reason)}): трек №${oldPosition.mediaItemIndex} ${oldPosition.positionMs} мс → " +
                    "№${newPosition.mediaItemIndex} ${newPosition.positionMs} мс"
            )
        }

        override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
            CrossfadeTrace.markTransition("смена трека")
            CrossfadeTrace.playerEvent(role(), "смена трека (${transitionName(reason)}): id ${mediaItem?.mediaId}")
        }

        override fun onTimelineChanged(eventTime: AnalyticsListener.EventTime, reason: Int) {
            // Достройка очереди порциями даёт десятки событий: в журнал идёт только размер.
            if (CrossfadeTrace.current != null && player === main) {
                CrossfadeTrace.playerEvent(role(), "очередь изменена (причина $reason), треков ${player.mediaItemCount}")
            }
        }

        override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
            if (player !== main) {
                Diagnostics.event("Кроссфейд: ошибка второго плеера: ${error.errorCodeName}")
            }

            CrossfadeTrace.playerEvent(
                role(),
                "ОШИБКА ПЛЕЕРА: ${error.errorCodeName}: ${error.message}",
                CrossfadeTrace.EVENT_PLAYER_ERROR
            )
        }
    })
}

internal fun CrossfadeController.transitionName(reason: Int) = when (reason) {
    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "сам закончился"
    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "перемотка или выбор"
    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "повтор"
    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "смена очереди"
    else -> "причина $reason"
}

internal fun CrossfadeController.discontinuityName(reason: Int) = when (reason) {
    Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> "автопереход"
    Player.DISCONTINUITY_REASON_SEEK -> "перемотка"
    Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> "коррекция перемотки"
    Player.DISCONTINUITY_REASON_SKIP -> "пропуск"
    Player.DISCONTINUITY_REASON_REMOVE -> "удаление"
    Player.DISCONTINUITY_REASON_INTERNAL -> "внутренний"
    else -> "причина $reason"
}

internal fun CrossfadeController.titleOf(item: MediaItem?): String {
    val metadata = item?.mediaMetadata

    return "«${metadata?.artist ?: "?"} — ${metadata?.title ?: "?"}»"
}

// Наблюдение за звуком после смены ролей и отмены: состояние плееров и число активных потоков вывода.
internal fun CrossfadeController.scheduleProbes() {
    val generation = ++postSwapGeneration

    for (delayMs in PROBE_DELAYS_MS) {
        handler.postDelayed({
            if (generation == postSwapGeneration) CrossfadeTrace.probe(delayMs, main, ghost)
        }, delayMs)
    }

    handler.postDelayed({
        if (generation == postSwapGeneration) CrossfadeTrace.finishCurrent()
    }, PROBE_END_MS)
}

/**
 * Живые проверки звука (вызывать с главного потока): возвращает описания нарушенных инвариантов или пустой
 * список. Вызывается пульсом [LiveRecorder] раз в несколько секунд.
 */
internal fun CrossfadeController.invariantViolations(): List<String> {
    val out = ArrayList<String>()
    val second = ghost

    if (phase == Phase.IDLE && second != null && second.isPlaying) {
        out.add("второй плеер звучит вне наложения (возможно двойное звучание): ${CrossfadeTrace.playerLine(second)}")
    }

    if (phase == Phase.IDLE && mainFactor != 1f) {
        out.add("множитель громкости основного ${CrossfadeTrace.f2(mainFactor)} вне наложения")
    }

    if (phase == Phase.FADING && second != null) {
        if (second.audioSessionId == main.audioSessionId) out.add("плееры наложения в одной аудиосессии: эффекты применят одну громкость к обоим")

        if (main.isPlaying && second.playWhenReady && !second.isPlaying && second.playbackState == Player.STATE_READY) {
            out.add("входящий плеер готов, но не звучит во время наложения")
        }

        if (main.skipSilenceEnabled || second.skipSilenceEnabled) out.add("пропуск тишины включён во время наложения")
    }

    if (main.playWhenReady && main.playbackState == Player.STATE_READY && !main.isPlaying) {
        out.add("основной плеер готов и должен играть, но не играет (причина подавления ${main.playbackSuppressionReason})")
    }

    if (main.playerError != null) out.add("ошибка основного плеера: ${main.playerError?.errorCodeName}")

    return out
}

/** Короткая строка состояния для пульса записи. */
internal fun CrossfadeController.heartbeatLine(): String =
    "фаза $phase, основной ${CrossfadeTrace.playerLine(main)}" +
        (ghost?.takeIf { it.playbackState != Player.STATE_IDLE }?.let { "; второй ${CrossfadeTrace.playerLine(it)}" } ?: "")

/** Строка состояния для диагностики (вызывать с главного потока). */
internal fun CrossfadeController.stateLine(): String =
    "фаза $phase, основной: ${CrossfadeTrace.playerLine(main)}; второй: " +
        (ghost?.let { CrossfadeTrace.playerLine(it) } ?: "не создан") +
        "; очередь скопирована $queueCopied, пропуск трека: ${skipKey ?: "нет"}, множитель громкости основного ${CrossfadeTrace.f2(mainFactor)}"
