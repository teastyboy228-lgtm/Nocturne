@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

/**
 * Телеметрия воспроизведения: переходы, повторная буферизация, нехватка аудиоданных, ошибки,
 * инициализация декодера и форматы. Подключается к плееру в сервисе; счётчики читает диагностика.
 * Работает всегда: события редкие, нагрузки практически нет.
 */
internal object PlaybackStats {
    val counters = PlaybackCounters()

    private var bufferingStartedAt = 0L
    private var wasReady = false

    private fun stateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "состояние $state"
    }

    private fun transitionName(reason: Int): String = when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "сам закончился"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "перемотка/выбор"
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "повтор"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "смена очереди"
        else -> "причина $reason"
    }

    fun lines(): List<String> = counters.lines()

    /** Подключает телеметрию к плееру; возвращённый слушатель нужно снять, когда плеер перестаёт быть основным. */
    fun attach(player: ExoPlayer): AnalyticsListener {
        val listener = object : AnalyticsListener {
            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                val now = SystemClock.elapsedRealtime()

                when (state) {
                    Player.STATE_BUFFERING -> {
                        bufferingStartedAt = now
                        if (wasReady && player.playWhenReady) counters.onRebuffer()
                    }

                    Player.STATE_READY -> {
                        if (bufferingStartedAt > 0L) counters.bufferingMs.add(now - bufferingStartedAt)
                        bufferingStartedAt = 0L
                        wasReady = true
                    }

                    else -> {
                        bufferingStartedAt = 0L
                        wasReady = false
                    }
                }

                Diagnostics.event("Плеер: ${stateName(state)}")
            }

            override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
                Diagnostics.event(if (isPlaying) "Плеер: воспроизведение" else "Плеер: пауза или остановка")
            }

            override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
                counters.onTransition(transitionName(reason))
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                counters.onError(error.errorCodeName)
                Diagnostics.event("Плеер: ОШИБКА ${error.errorCodeName}: ${error.message}")
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                counters.onUnderrun(elapsedSinceLastFeedMs)
                Diagnostics.event("Плеер: нехватка аудиоданных, подача опоздала на $elapsedSinceLastFeedMs мс (буфер $bufferSizeMs мс)")
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                counters.onDecoder(decoderName, initializationDurationMs)
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                val bitrate = if (format.averageBitrate > 0) ", ${format.averageBitrate / 1000} кбит/с" else ""

                counters.onFormat("${format.sampleMimeType}, ${format.sampleRate} Гц, ${format.channelCount} кан.$bitrate")
            }

            override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                counters.onError("AUDIO_CODEC")
                Diagnostics.event("Плеер: ошибка аудиокодека: ${audioCodecError.message}")
            }

            override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                counters.onError("AUDIO_SINK")
                Diagnostics.event("Плеер: ошибка вывода звука: ${audioSinkError.message}")
            }
        }

        player.addAnalyticsListener(listener)

        return listener
    }
}
