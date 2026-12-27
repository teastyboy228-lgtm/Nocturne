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
import com.shadow.nocturne.CrossfadeController.Companion.COPY_CHUNK
import com.shadow.nocturne.CrossfadeController.Companion.COPY_STEP_DELAY_MS
import com.shadow.nocturne.CrossfadeController.Phase

/** Второй плеер кроссфейда: подготовка, копия очереди и сверка с основным. */
internal fun CrossfadeController.ensureGhost(): ExoPlayer {
    ghost?.let { return it }

    val createdAt = SystemClock.elapsedRealtime()
    val player = playerFactory()

    player.volume = 0f
    attachLogger(player)
    ghost = player
    onBoostBlend()
    CrossfadeTrace.log("· второй плеер создан за ${SystemClock.elapsedRealtime() - createdAt} мс")

    return player
}

internal fun CrossfadeController.startShadow(
    current: MediaItem,
    next: MediaItem,
    nextIndex: Int,
    key: String?,
    speed: Float,
    remaining: Long,
    fadeMs: Long,
    trigger: Long,
    tailMs: Long
) {
    postSwapGeneration++

    val attempt = CrossfadeTrace.begin()

    attempt.outTitle = titleOf(current)
    attempt.outId = current.mediaId
    attempt.outDurationMs = main.duration
    attempt.outIndex = main.currentMediaItemIndex
    attempt.inTitle = titleOf(next)
    attempt.inId = next.mediaId
    attempt.queueSize = main.mediaItemCount
    attempt.shuffle = main.shuffleModeEnabled
    attempt.repeat = main.repeatMode
    attempt.speed = speed
    attempt.settings = CrossfadeTrace.settingsLine()
    attempt.tailMs = tailMs
    attempt.tailKnown = TrackTails.isKnown(current.mediaId)
    attempt.plannedFadeMs = fadeMs
    attempt.triggerMs = trigger
    attempt.remainingAtShadow = remaining
    attempt.note("основной: ${CrossfadeTrace.playerLine(main)}")

    queueDirty = false

    val player = ensureGhost()
    // Аудиосессии у плееров разные (см. SessionEffects в сервисе): общая сессия с эквалайзером ломала громкости.

    player.volume = 0f
    player.setPlaybackSpeed(speed)
    // Пропуск тишины выключен у второго плеера уже с подготовки, а не с начала наложения: иначе буфер,
    // обработанный заранее, терял начало трека (в журнале v47 позиция входящего прыгнула на 1,4 с за 29 мс,
    // громкости скачком, кривая закончилась на 1,3 с раньше окна). После смены ролей настройка возвращается.
    player.skipSilenceEnabled = false
    player.repeatMode = Player.REPEAT_MODE_OFF
    player.shuffleModeEnabled = false
    player.pauseAtEndOfMediaItems = false
    ghostStartMs = if (PlaybackOptions.crossfadeAuto || PlaybackOptions.skipSilence) {
        TrackEdgeStore.get(context, next.mediaId)?.leadMs ?: 0L
    } else {
        0L
    }
    player.setMediaItem(next, ghostStartMs)
    player.playWhenReady = false
    player.prepare()

    shadowKey = key
    shadowNextId = next.mediaId
    shadowStartedAt = SystemClock.elapsedRealtime()
    triggerCrossedAt = 0L
    phase = Phase.SHADOW
    Diagnostics.event("Кроссфейд: второй плеер загружает следующий трек, до конца ${main.duration - main.currentPosition} мс")
    startQueueCopy(player, next, nextIndex)
}

/**
 * Копирует очередь основного плеера в паузный второй плеер порциями: тысячи элементов одним вызовом блокируют
 * главный поток. Порядок окон тот же, поэтому индексы второго плеера совпадают с индексами основного.
 */
internal fun CrossfadeController.startQueueCopy(player: ExoPlayer, next: MediaItem, nextIndex: Int) {
    val generation = ++copyGeneration

    queueCopied = false

    val source = main
    val count = source.mediaItemCount

    if (nextIndex !in 0 until count) {
        CrossfadeTrace.note("копирование очереди невозможно: индекс $nextIndex вне очереди из $count")
        return
    }

    val items = ArrayList<MediaItem>(count)

    for (index in 0 until count) items.add(source.getMediaItemAt(index))

    if (items[nextIndex].mediaId != next.mediaId) {
        CrossfadeTrace.note("копирование очереди невозможно: на месте №$nextIndex другой трек")
        return
    }

    val startedAt = SystemClock.elapsedRealtime()
    var appended = nextIndex + 1
    var prependedFrom = nextIndex
    var expectedCount = 1

    val copyStep = object : Runnable {
        override fun run() {
            if (generation != copyGeneration || ghost !== player) return

            // Очередь второго плеера кто-то изменил: копировать дальше нельзя.
            if (player.mediaItemCount != expectedCount || player.currentMediaItem?.mediaId != next.mediaId) {
                Diagnostics.event("Кроссфейд: копирование очереди прервано")
                CrossfadeTrace.note("копирование очереди прервано: во втором плеере ${player.mediaItemCount} вместо $expectedCount")
                return
            }

            if (appended < count) {
                val to = minOf(appended + COPY_CHUNK, count)

                player.addMediaItems(items.subList(appended, to).toList())
                expectedCount += to - appended
                appended = to
            } else if (prependedFrom > 0) {
                val from = maxOf(prependedFrom - COPY_CHUNK, 0)

                player.addMediaItems(0, items.subList(from, prependedFrom).toList())
                expectedCount += prependedFrom - from
                prependedFrom = from
            }

            if (appended >= count && prependedFrom <= 0) {
                queueCopied = true

                CrossfadeTrace.current?.let {
                    it.tCopied = SystemClock.elapsedRealtime()
                    it.copyCount = count
                }

                Diagnostics.event("Кроссфейд: очередь скопирована во второй плеер: $count треков за ${SystemClock.elapsedRealtime() - startedAt} мс")
                return
            }

            handler.postDelayed(this, COPY_STEP_DELAY_MS)
        }
    }

    handler.post(copyStep)
}

/**
 * Приводит очередь [incoming] к очереди [outgoing], не трогая играющий элемент [incoming] (звук не прерывается):
 * всё остальное удаляется и добавляется заново. Возвращает null при успехе или описание причины неудачи.
 */
internal fun CrossfadeController.reconcileQueue(incoming: ExoPlayer, outgoing: ExoPlayer, targetIndex: Int): String? {
    val startedAt = SystemClock.elapsedRealtime()
    val count = outgoing.mediaItemCount

    if (targetIndex !in 0 until count) return "индекс $targetIndex вне очереди из $count треков"

    val playing = incoming.currentMediaItem?.mediaId

    if (playing == null || playing != outgoing.getMediaItemAt(targetIndex).mediaId) {
        return "на месте №$targetIndex в очереди другой трек, чем звучащий во втором плеере"
    }

    val currentIndex = incoming.currentMediaItemIndex

    if (currentIndex + 1 < incoming.mediaItemCount) incoming.removeMediaItems(currentIndex + 1, incoming.mediaItemCount)
    if (currentIndex > 0) incoming.removeMediaItems(0, currentIndex)

    val before = ArrayList<MediaItem>(targetIndex)
    val after = ArrayList<MediaItem>(count - targetIndex - 1)

    for (index in 0 until targetIndex) before.add(outgoing.getMediaItemAt(index))
    for (index in targetIndex + 1 until count) after.add(outgoing.getMediaItemAt(index))

    if (before.isNotEmpty()) incoming.addMediaItems(0, before)
    if (after.isNotEmpty()) incoming.addMediaItems(after)

    val elapsed = SystemClock.elapsedRealtime() - startedAt

    CrossfadeTrace.note("очередь второго плеера пересобрана за $elapsed мс (треков $count, звучащий №$targetIndex)")
    CrossfadeTrace.current?.queueDirty = true

    return if (incoming.mediaItemCount == count && incoming.currentMediaItemIndex == targetIndex) {
        null
    } else {
        "после пересборки треков ${incoming.mediaItemCount} вместо $count, индекс ${incoming.currentMediaItemIndex} вместо $targetIndex"
    }
}

// Порядок воспроизведения в режиме shuffle (индексы окон) или null, если его не удалось получить целиком.
internal fun CrossfadeController.shuffleOrderOf(player: ExoPlayer): IntArray? {
    val timeline = player.currentTimeline
    val count = timeline.windowCount

    if (count == 0) return null

    val order = IntArray(count)
    var index = timeline.getFirstWindowIndex(true)
    var filled = 0

    while (index != C.INDEX_UNSET && filled < count) {
        order[filled++] = index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }

    return if (filled == count) order else null
}

internal fun CrossfadeController.resetGhost(reason: String = "") {
    if (reason.isNotEmpty() && phase == Phase.SHADOW) traceNoFade(reason)

    copyGeneration++
    queueCopied = false
    earlyEnd = false
    triggerCrossedAt = 0L

    ghost?.let {
        it.volume = 0f
        it.stop()
        it.clearMediaItems()
    }
    phase = Phase.IDLE
    shadowKey = null
    shadowNextId = null
}

/**
 * Узнаёт реальный конец mp3 заранее: без этого основной плеер заканчивает трек посреди кривой наложения,
 * и уходящая песня обрывается (хвост запоминался только после первого такого обрыва).
 */
internal fun CrossfadeController.requestTailScan(item: MediaItem, durationMs: Long) {
    val id = item.mediaId

    if (id == tailScanId || TrackTails.isKnown(id)) return

    val uri = item.localConfiguration?.uri ?: return

    tailScanId = id
    scanExecutor.execute {
        val tail = Mp3TailScanner.scan(context, uri, durationMs)

        handler.post {
            if (tail >= 0L) {
                TrackTails.record(id, tail)

                if (tail > 0L) Diagnostics.event("Кроссфейд: хвост трека измерен по файлу: $tail мс")
            }
        }
    }
}
