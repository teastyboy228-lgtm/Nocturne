package com.shadow.nocturne

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.PlayerMessage

/**
 * «Пропускать тишину» по краям треков: тишина в начале перематывается, а на тишине в конце
 * сразу включается следующий трек. Паузы внутри трека по-прежнему убирает сам плеер.
 */
internal object EdgeSkip {
    private const val MIN_SKIP_MS = 700L
    private var message: PlayerMessage? = null

    fun apply(service: PlaybackService) {
        message?.cancel()
        message = null

        val player = service.player ?: return

        // Во время наложения уходящий плеер не трогаем.
        if (!PlaybackOptions.skipSilence || service.crossfade?.silenceSkipSuppressed == true) return

        val item = player.currentMediaItem ?: return
        val edges = TrackEdgeStore.get(service, item.mediaId)

        if (edges == null) {
            TrackEdgeStore.request(service, item.mediaId, item.localConfiguration?.uri) { apply(service) }
            return
        }

        if (edges.leadMs >= MIN_SKIP_MS && player.currentPosition < edges.leadMs) player.seekTo(edges.leadMs)

        val duration = player.duration

        // Конец при кроссфейде обрабатывает сам переход.
        if (PlaybackOptions.crossfadeEnabled || duration == C.TIME_UNSET || edges.endSilenceMs < MIN_SKIP_MS) return

        val endMs = duration - edges.endSilenceMs

        if (player.currentPosition >= endMs) return

        val index = player.currentMediaItemIndex

        message = player.createMessage { _, _ ->
            if (service.player === player && player.currentMediaItemIndex == index &&
                player.repeatMode != Player.REPEAT_MODE_ONE && !player.pauseAtEndOfMediaItems &&
                player.hasNextMediaItem()
            ) {
                // Трек дослушан: в статистике это не пропуск.
                service.playCounts.finishedNaturally()
                player.seekToNextMediaItem()
            }
        }
            .setLooper(Looper.getMainLooper())
            .setPosition(index, endMs)
            .send()
    }
}
