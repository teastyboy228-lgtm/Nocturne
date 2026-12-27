@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.CommandButton
import androidx.media3.common.C
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject
import com.shadow.nocturne.PlaybackService.Companion.ACTION_EXTEND_SLEEP
import com.shadow.nocturne.PlaybackService.Companion.SLEEP_FADE_MS

@OptIn(UnstableApi::class)

/** Эффекты, громкость (ReplayGain), параметры воспроизведения и таймер сна сервиса. */
internal fun PlaybackService.updatePauseAtEnd() {
    player?.pauseAtEndOfMediaItems = pauseAtEndBase || PlaybackOptions.sleepAfterTrack || ABRepeat.active
}

internal fun PlaybackService.releaseEffects() {
    effectSets.values.forEach { it.releaseAll() }
    effectSets.clear()
}

// Эффекты настраиваются на сессиях основного и второго плеера; сессии прежних плееров освобождаются.
internal fun PlaybackService.applyEffects() {
    val activePlayer = player ?: return
    val mainSession = activePlayer.audioSessionId
    val secondSession = crossfade?.secondSessionId ?: C.AUDIO_SESSION_ID_UNSET
    val wanted = HashSet<Int>()

    if (mainSession != C.AUDIO_SESSION_ID_UNSET) wanted.add(mainSession)
    if (secondSession != C.AUDIO_SESSION_ID_UNSET && PlaybackOptions.crossfadeEnabled) wanted.add(secondSession)

    val stale = effectSets.keys.filter { it !in wanted }

    stale.forEach { effectSets.remove(it)?.releaseAll() }

    if (mainSession != C.AUDIO_SESSION_ID_UNSET) {
        effectSets.getOrPut(mainSession) { SessionEffects(mainSession) }.update(rgBoostMb)
    }

    if (secondSession in wanted) {
        effectSets.getOrPut(secondSession) { SessionEffects(secondSession) }
            .update(crossfade?.secondBoostMb ?: 0)
    }
}

// ---- Громкость: выравнивание (ReplayGain) и наложение треков (кроссфейд) ----

internal fun PlaybackService.applyMainVolume() {
    // Затухание таймера сна управляет громкостью само.
    if (sleepFadeActive) return

    player?.volume = (rgVolume * (crossfade?.mainFactor ?: 1f)).coerceIn(0f, 1f)
}

internal fun PlaybackService.resolveReplayGain(item: MediaItem?): ReplayGainResult {
    val id = item?.mediaId?.toLongOrNull() ?: return ReplayGainResult.NEUTRAL

    return ReplayGainMath.resolve(
        ReplayGainEngine.tagsFor(id),
        PlaybackOptions.rgMode,
        PlaybackOptions.rgPreampDb,
        PlaybackOptions.rgFallbackDb,
        PlaybackOptions.rgPreventClip
    )
}

internal fun PlaybackService.applyReplayGain(item: MediaItem?, smooth: Boolean) {
    val result = resolveReplayGain(item)

    rgTarget = result.volume
    rgBoostMb = result.boostMb
    handler.removeCallbacks(rgRamp)

    if (smooth) {
        handler.post(rgRamp)
    } else {
        rgVolume = rgTarget
        applyMainVolume()
    }

    applyEffects()

    if (PlaybackOptions.rgMode != PlaybackOptions.RG_OFF) {
        // Анализ громкости загружает процессор: в разгар кроссфейда (два декодера) откладываем.
        if (crossfade?.isBusy == true) {
            handler.postDelayed({ requestLoudness(player?.currentMediaItem) }, 4_000L)
        } else {
            requestLoudness(item)
        }
    }
}

// Громкость играющего трека и двух следующих определяется заранее, чтобы к переходу она была известна.
internal fun PlaybackService.requestLoudness(current: MediaItem?) {
    val activePlayer = player ?: return

    fun request(item: MediaItem?) {
        if (item == null) return

        val id = item.mediaId.toLongOrNull() ?: return
        val uri = item.localConfiguration?.uri ?: return

        ReplayGainEngine.request(LoudnessJob(id, uri), analyze = true)
    }

    request(current)

    var index = activePlayer.nextMediaItemIndex

    repeat(2) {
        if (index == C.INDEX_UNSET) return

        request(activePlayer.getMediaItemAt(index))
        index = activePlayer.currentTimeline.getNextWindowIndex(
            index, activePlayer.repeatMode, activePlayer.shuffleModeEnabled
        )
    }
}

internal fun PlaybackService.applyPlaybackOptions(activePlayer: ExoPlayer) {
    activePlayer.setPlaybackSpeed(PlaybackOptions.speed)
    activePlayer.skipSilenceEnabled = PlaybackOptions.skipSilence && crossfade?.silenceSkipSuppressed != true
    applyEffects()
    applyReplayGain(activePlayer.currentMediaItem, smooth = true)
    crossfade?.refresh()
    EdgeSkip.apply(this)
}

internal fun PlaybackService.cancelSleepTimer() {
    ShakeExtend.stop()
    mediaSession?.setMediaButtonPreferences(mediaButtonPreferences)
    handler.removeCallbacks(sleepRunnable)
    handler.removeCallbacks(fadeRunnable)
    sleepFadeActive = false
    applyMainVolume()
    PlaybackOptions.clearSleep()
    updatePauseAtEnd()
}

internal fun PlaybackService.startSleepTimer(minutes: Int) {
    startSleepTimerMs(minutes.coerceAtLeast(1) * 60_000L)
}

/** Добавляет [minutes] к оставшемуся времени (встряхивание и кнопка в уведомлении). */
internal fun PlaybackService.extendSleepTimer(minutes: Int) {
    val leftMs = PlaybackOptions.sleepEndsAt - SystemClock.elapsedRealtime()

    if (leftMs > 0L) startSleepTimerMs(leftMs + minutes * 60_000L)
}

private fun PlaybackService.startSleepTimerMs(durationMs: Long) {
    cancelSleepTimer()

    PlaybackOptions.sleepEndsAt = SystemClock.elapsedRealtime() + durationMs
    // Плавное затухание заканчивается ровно к концу таймера.
    handler.postDelayed(sleepRunnable, (durationMs - SLEEP_FADE_MS).coerceAtLeast(0L))
    // Встряхивание продлевает таймер на 10 минут и возвращает громкость.
    ShakeExtend.start(applicationContext) { extendSleepTimer(10) }
    mediaSession?.setMediaButtonPreferences(
        mediaButtonPreferences + CommandButton.Builder(CommandButton.ICON_PLUS)
            .setDisplayName("Таймер +10 мин")
            .setSessionCommand(SessionCommand(ACTION_EXTEND_SLEEP, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    )
}

internal fun PlaybackService.startSleepAfterTrack() {
    cancelSleepTimer()
    PlaybackOptions.sleepAfterTrack = true
    updatePauseAtEnd()
}
