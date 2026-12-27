package com.shadow.nocturne

import android.os.Bundle
import androidx.media3.session.SessionCommand
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.util.concurrent.Executor

class NocturnePlayer(context: Context) {
    private var originalQueueItems: List<MediaItem>? = null

    private var activeShuffleOrder: List<Int>? = null
    private val appContext = context.applicationContext

    // Во время перетаскивания в режиме shuffle порядок меняется много раз в секунду.
    // Локальный порядок обновляется сразу, а в сервис полный порядок отправляется
    // не чаще раза в SHUFFLE_SYNC_INTERVAL_MS: раньше на каждый шаг уходил массив
    // из всех треков очереди и пересобирался порядок плеера.
    private val syncHandler = Handler(Looper.getMainLooper())
    private var shuffleSyncScheduled = false
    private val shuffleSyncRunnable = Runnable {
        shuffleSyncScheduled = false
        val order = activeShuffleOrder
        if (order != null) applyShuffleOrder(order, true)
    }

    private fun scheduleShuffleOrderSync() {
        if (shuffleSyncScheduled) return
        shuffleSyncScheduled = true
        syncHandler.postDelayed(shuffleSyncRunnable, SHUFFLE_SYNC_INTERVAL_MS)
    }

    private fun cancelShuffleOrderSync() {
        if (!shuffleSyncScheduled) return
        syncHandler.removeCallbacks(shuffleSyncRunnable)
        shuffleSyncScheduled = false
    }

    // Порядок воспроизведения в том виде, как его видит пользователь (индексы плеера),
    // или null, если перемешивание выключено.
    fun currentDisplayOrder(): List<Int>? {
        val count = controller?.mediaItemCount ?: return null
        return activeShuffleOrder?.takeIf { it.size == count }
    }

    private val mainExecutor = Executor { command ->
        Handler(Looper.getMainLooper()).post(command)
    }

    private var controller: MediaController? = null

    // Режим повторения хранится до подключения MediaController.
    // 0 = остановить после текущего, 1 = повтор одного трека,
    // 2 = играть очередь до конца, 3 = повтор всей очереди.
    private var requestedRepeatMode: Int = 2

    private fun toMedia3RepeatMode(mode: Int): Int = when (mode) {
        1 -> Player.REPEAT_MODE_ONE
        3 -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
    }

    // Повтор выполняет сам плеер в сервисе: раньше режимы 0 и 1 срабатывали только
    // в конце очереди, потому что внутри очереди ExoPlayer переходит к следующему треку сам.
    fun setRepeatMode(mode: Int) {
        requestedRepeatMode = mode.coerceIn(0, 3)
        applyRepeatMode()
    }

    private fun applyRepeatMode() {
        val activeController = controller ?: return

        activeController.repeatMode = toMedia3RepeatMode(requestedRepeatMode)

        val args = Bundle().apply {
            putBoolean(PlaybackService.KEY_PAUSE_AT_END, requestedRepeatMode == 0)
        }

        activeController.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_SET_PAUSE_AT_END, Bundle.EMPTY),
            args
        )
    }

    // Скорость, пропуск тишины и эквалайзер: значения лежат в PlaybackOptions, сервис применяет их к плееру.
    fun applyPlaybackOptions() {
        controller?.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_APPLY_OPTIONS, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }

    // minutes: 0 — отменить, PlaybackService.SLEEP_AFTER_TRACK — после текущей песни, иначе минуты.
    fun setSleepTimer(minutes: Int) {
        val args = Bundle().apply { putInt(PlaybackService.KEY_SLEEP_MINUTES, minutes) }

        controller?.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_SET_SLEEP_TIMER, Bundle.EMPTY),
            args
        )
    }

    // Сбрасывает режим перемешивания, когда очередь заменена или очищена целиком.
    private fun disableShuffle(count: Int) {
        val wasShuffled = originalQueueItems != null || activeShuffleOrder != null

        originalQueueItems = null
        activeShuffleOrder = null

        if (wasShuffled || controller?.shuffleModeEnabled == true) {
            applyShuffleOrder((0 until count).toList(), false)
            onShuffleChanged?.invoke(false)
        }
    }

    private var released = false

    private var pendingTracks: List<AudioTrack>? = null
    private var pendingIndex: Int = 0

    var onTrackEnded: (() -> Unit)? = null
    var onShuffleChanged: ((Boolean) -> Unit)? = null
    var onTrackChanged: ((String?) -> Unit)? = null
        set(value) {
            field = value

            val mediaId = controller?.currentMediaItem?.mediaId

            if (mediaId != null) {
                value?.invoke(mediaId)
            }
        }

    // Очередь изменилась без участия интерфейса (например, достроилась порция большой очереди).
    var onQueueChanged: (() -> Unit)? = null

    private val queueLoader = ProgressiveQueueLoader(
        android.os.Handler(android.os.Looper.getMainLooper())
    )

    // Идёт ли поэтапная загрузка большой очереди: перенос и удаление в это время отключены.
    fun isQueueLoading(): Boolean = queueLoader.loading

    private val controllerFuture =
        MediaController.Builder(
            appContext,
            SessionToken(
                appContext,
                ComponentName(
                    appContext,
                    PlaybackService::class.java
                )
            )
        ).buildAsync()

    init {
        controllerFuture.addListener(
            {
                if (released) return@addListener

                val connectedController = controllerFuture.get()
                controller = connectedController
                Diagnostics.mark("Плеер: MediaController подключён")
                applyRepeatMode()
                adoptServiceShuffleState(connectedController)

                connectedController.addListener(
                    object : Player.Listener {
                        override fun onShuffleModeEnabledChanged(
                            shuffleModeEnabled: Boolean
                        ) {
                            onShuffleChanged?.invoke(originalQueueItems != null)
                        }
                        override fun onTimelineChanged(
                            timeline: androidx.media3.common.Timeline,
                            reason: Int
                        ) {
                            android.util.Log.d(
                                "NocturneQueue",
                                "Изменение очереди: ${connectedController.mediaItemCount} треков"
                            )
                        }

                        override fun onPlaybackStateChanged(
                            playbackState: Int
                        ) {
                            if (playbackState == Player.STATE_ENDED) {
                                onTrackEnded?.invoke()
                            }
                        }

                        override fun onMediaItemTransition(
                            mediaItem: MediaItem?,
                            reason: Int
                        ) {
                            onTrackChanged?.invoke(
                                mediaItem?.mediaId
                            )
                        }
                    }
                )
                onTrackChanged?.invoke(
                    connectedController.currentMediaItem?.mediaId
                )
                val tracks = pendingTracks
                if (!tracks.isNullOrEmpty()) {
                    val index = pendingIndex
                    pendingTracks = null
                    play(tracks, index)
                }
            },
            mainExecutor
        )
    }

    // Сервис воспроизведения живёт дольше интерфейса: после выхода из приложения кнопкой «Назад»
    // музыка играет дальше вместе с перемешиванием, а новый NocturnePlayer о нём ничего не знает.
    // Раньше список очереди показывался в исходном порядке, а играл в перемешанном, то есть «не те треки».
    // Здесь порядок воспроизведения читается из очереди контроллера и принимается как свой.
    private fun adoptServiceShuffleState(activeController: MediaController) {
        val count = activeController.mediaItemCount

        if (!activeController.shuffleModeEnabled || count < 2) return

        val timeline = activeController.currentTimeline
        val order = ArrayList<Int>(count)
        var index = timeline.getFirstWindowIndex(true)

        while (index != C.INDEX_UNSET && order.size <= count) {
            order.add(index)
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }

        val valid = order.size == count &&
            order.toSet().size == count &&
            order.all { it in 0 until count }
        val identity = valid && order.indices.all { order[it] == it }

        if (!valid || identity) {
            // Порядок прочитать не удалось или перемешивание фактически ничего не меняет:
            // выключаем его в сервисе, чтобы кнопка и список совпадали с тем, что играет.
            applyShuffleOrder((0 until count).toList(), false)
            return
        }

        activeShuffleOrder = order
        // Физический порядок элементов при перемешивании не менялся, он и есть исходный.
        originalQueueItems = getQueueMediaItems()
        onShuffleChanged?.invoke(true)
    }

    fun play(
        tracks: List<AudioTrack>,
        index: Int
    ) {
        if (tracks.isEmpty()) return

        val safeIndex = index.coerceIn(0, tracks.lastIndex)
        val activeController = controller

        if (activeController == null) {
            pendingTracks = tracks.toList()
            pendingIndex = safeIndex
            return
        }

        val mediaItems = tracks.map(::createMediaItem)

        // Большая очередь загружается поэтапно: сначала окно вокруг выбранного трека (звук стартует
        // сразу), остальное порциями. Так интерфейс не замирает на сотни миллисекунд.
        val windowSize = queueLoader.load(activeController, mediaItems, safeIndex, C.TIME_UNSET) {
            onQueueChanged?.invoke()
        }

        // Новая очередь начинается без перемешивания, иначе кнопка shuffle и список расходятся.
        disableShuffle(windowSize)

        activeController.prepare()

        activeController.play()
    }

    private fun createMediaItem(track: AudioTrack): MediaItem = track.toPlayableMediaItem()

    fun addToQueue(track: AudioTrack) {
        addAllToQueue(listOf(track))
    }

    // Добавляет любое число треков в конец очереди одной командой.
    fun addAllToQueue(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return

        queueLoader.whenIdle { addAllToQueueNow(tracks) }
    }

    private fun addAllToQueueNow(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return

        val activeController = controller ?: return
        val oldCount = activeController.mediaItemCount
        val newItems = tracks.map(::createMediaItem)

        activeController.addMediaItems(newItems)

        val oldOrder = activeShuffleOrder
            ?.takeIf { it.size == oldCount }

        if (oldOrder != null) {
            val newOrder = oldOrder + (oldCount until oldCount + newItems.size)

            activeShuffleOrder = newOrder
            applyShuffleOrder(newOrder, true)
        }

        originalQueueItems = originalQueueItems?.plus(newItems)
    }

    // Вставляет треки сразу после текущего (в порядке воспроизведения) одной командой.
    fun playNextAll(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return

        queueLoader.whenIdle { playNextAllNow(tracks) }
    }

    private fun playNextAllNow(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return

        val activeController = controller ?: return
        val oldCount = activeController.mediaItemCount
        val currentIndex = activeController.currentMediaItemIndex
        val insertIndex = if (currentIndex in 0 until oldCount) currentIndex + 1 else oldCount
        val newItems = tracks.map(::createMediaItem)

        activeController.addMediaItems(insertIndex, newItems)

        val oldOrder = activeShuffleOrder
            ?.takeIf { it.size == oldCount }

        if (oldOrder != null) {
            val shifted = oldOrder.map { if (it >= insertIndex) it + newItems.size else it }
            val currentPositionInOrder = shifted.indexOf(currentIndex).let { if (it < 0) -1 else it }
            val newIndices = (insertIndex until insertIndex + newItems.size).toList()
            val newOrder = shifted.toMutableList().apply {
                addAll(currentPositionInOrder + 1, newIndices)
            }

            activeShuffleOrder = newOrder
            applyShuffleOrder(newOrder, true)
        }

        // Для восстановления исходного порядка новые элементы кладём в конец.
        originalQueueItems = originalQueueItems?.plus(newItems)
    }

    fun next() {
        val activeController = controller ?: return

        if (activeController.mediaItemCount == 0) return

        if (activeController.hasNextMediaItem()) {
            activeController.seekToNextMediaItem()
        } else {
            // В конце очереди «вперёд» возвращает к первому треку, как и кнопка в уведомлении.
            val first = activeController.currentTimeline
                .getFirstWindowIndex(activeController.shuffleModeEnabled)

            activeController.seekToDefaultPosition(if (first != C.INDEX_UNSET) first else 0)
        }

        activeController.play()
    }

    fun previous() {
        val activeController = controller ?: return

        if (activeController.mediaItemCount > 0) {
            activeController.seekToPreviousMediaItem()
            activeController.play()
        }
    }

    fun clearQueue() {
        queueLoader.cancel()

        val activeController = controller

        if (activeController == null) {
            android.util.Log.e("NocturneQueue", "Controller отсутствует")
            return
        }

        android.util.Log.d(
            "NocturneQueue",
            "До очистки: ${activeController.mediaItemCount}"
        )

        activeController.clearMediaItems()
        disableShuffle(0)

        android.util.Log.d(
            "NocturneQueue",
            "Команда очистки отправлена"
        )
    }

    fun getQueueSize(): Int = controller?.mediaItemCount ?: 0

    // Индекс текущего элемента в порядке плеера (а не в порядке отображения).
    fun getCurrentQueueIndex(): Int = controller?.currentMediaItemIndex ?: -1

    // Подключён ли плеер к сервису воспроизведения (нужно для диагностики).
    fun isConnected(): Boolean = controller != null

    // Выбранный режим повтора: 0 — остановить после текущей, 1 — трек, 2 — до конца, 3 — вся очередь.
    fun getRepeatMode(): Int = requestedRepeatMode

    // Возвращает ID треков в текущей очереди.
    fun getQueueTrackIds(): List<String> {
        val activeController = controller ?: return emptyList()

        return (0 until activeController.mediaItemCount).map { index ->
            activeController.getMediaItemAt(index).mediaId
        }
    }
    fun getPlayerIndexForDisplayIndex(displayIndex: Int): Int {
        val activeController = controller ?: return -1
        val count = activeController.mediaItemCount

        val order = activeShuffleOrder
            ?.takeIf { it.size == count }
            ?: (0 until count).toList()

        return order.getOrNull(displayIndex)
            ?.takeIf { it in 0 until count }
            ?: -1
    }

    // Меняет порядок отображения и воспроизведения
// без физического перемещения элементов очереди.
    fun moveQueueItemInDisplayOrder(
        fromDisplayIndex: Int,
        toDisplayIndex: Int
    ): Boolean {
        val activeController = controller ?: return false
        val count = activeController.mediaItemCount

        if (
            fromDisplayIndex !in 0 until count ||
            toDisplayIndex !in 0 until count ||
            fromDisplayIndex == toDisplayIndex
        ) {
            return false
        }

        val currentOrder = activeShuffleOrder
            ?.takeIf { it.size == count }
            ?: (0 until count).toList()

        val newOrder = currentOrder.toMutableList()
        val item = newOrder.removeAt(fromDisplayIndex)
        newOrder.add(toDisplayIndex, item)

        activeShuffleOrder = newOrder
        scheduleShuffleOrderSync()

        return true
    }

    // Возвращает MediaItem текущей очереди.
    fun getQueueMediaItems(): List<MediaItem> {
        val activeController = controller ?: return emptyList()
        val count = activeController.mediaItemCount

        return List(count) { index ->
            activeController.getMediaItemAt(index)
        }
    }

    // Запускает трек по его позиции в очереди.
    fun playQueueItem(index: Int) {
        val activeController = controller ?: return

        if (index !in 0 until activeController.mediaItemCount) {
            return
        }

        activeController.seekToDefaultPosition(index)
        activeController.play()
    }

    // Удаляет трек из очереди и обновляет порядок Shuffle.
    fun removeQueueItem(index: Int) {
        val activeController = controller ?: return

        if (queueLoader.loading) return
        val count = activeController.mediaItemCount

        if (index !in 0 until count) {
            return
        }

        val oldShuffleOrder = activeShuffleOrder
            ?.takeIf { it.size == count }

        val oldOriginalItems = originalQueueItems

        activeController.removeMediaItem(index)

        // Удаляем тот же экземпляр из сохранённого
        // исходного порядка.
        if (oldOriginalItems != null && index in oldOriginalItems.indices) {
            originalQueueItems = oldOriginalItems.toMutableList().apply {
                removeAt(index)
            }
        }

        // Пересчитываем индексы оставшихся элементов.
        if (oldShuffleOrder != null) {
            val newOrder = oldShuffleOrder
                .filterNot { it == index }
                .map { oldIndex ->
                    if (oldIndex > index) oldIndex - 1 else oldIndex
                }

            activeShuffleOrder = newOrder

            if (newOrder.isNotEmpty()) {
                applyShuffleOrder(newOrder, true)
            }
        }

        if (count == 1) {
            disableShuffle(0)
        }
    }

    // Меняет порядок треков в очереди.
    fun moveQueueItem(fromIndex: Int, toIndex: Int): Boolean {
        val activeController = controller ?: return false

        if (queueLoader.loading) return false
        val count = activeController.mediaItemCount

        if (
            fromIndex !in 0 until count ||
            toIndex !in 0 until count ||
            fromIndex == toIndex
        ) {
            return false
        }

        val oldOrder = activeShuffleOrder
            ?.takeIf { it.size == count }

        activeController.moveMediaItem(fromIndex, toIndex)

        if (oldOrder != null) {
            fun remapIndex(index: Int): Int {
                return when {
                    index == fromIndex -> toIndex

                    fromIndex < toIndex &&
                            index > fromIndex &&
                            index <= toIndex -> index - 1

                    fromIndex > toIndex &&
                            index >= toIndex &&
                            index < fromIndex -> index + 1

                    else -> index
                }
            }

            val newOrder = oldOrder.map(::remapIndex)

            activeShuffleOrder = newOrder
            applyShuffleOrder(newOrder, true)
        }

        return true
    }

    private fun applyShuffleOrder(
        order: List<Int>,
        enabled: Boolean
    ) {
        val activeController = controller ?: return

        cancelShuffleOrderSync()

        val args = Bundle().apply {
            putIntArray(
                PlaybackService.KEY_SHUFFLE_ORDER,
                order.toIntArray()
            )
            putBoolean(
                PlaybackService.KEY_SHUFFLE_ENABLED,
                enabled
            )
        }

        val command = SessionCommand(
            PlaybackService.ACTION_SET_SHUFFLE_ORDER,
            Bundle.EMPTY
        )

        activeController.sendCustomCommand(
            command,
            args
        )
    }

    // Данные для умного перемешивания (счётчики, избранное, режим); null — обычное случайное перемешивание.
    internal var shuffleSource: (() -> ShuffleSource?)? = null

    internal var skippedIds: () -> Set<Long> = { emptySet() }

    fun toggleQueueShuffle(): Boolean {
        val activeController = controller ?: return false

        if (queueLoader.loading) return false
        val count = activeController.mediaItemCount

        if (count < 2) return false

        val currentIndex = activeController.currentMediaItemIndex
        if (currentIndex !in 0 until count) return false

        val enablingShuffle = originalQueueItems == null && !activeController.shuffleModeEnabled

        val order = if (enablingShuffle) {
            val items = getQueueMediaItems()
            originalQueueItems = items

            val remaining = (0 until count).filter { it != currentIndex }
            val source = shuffleSource?.invoke()

            // Любимые, нейтральные и новые треки идут в пропорции выбранного режима (см. SmartShuffle).
            val remainingIndices = if (source == null) {
                remaining.shuffled()
            } else {
                MixBuilder.smartOrder(
                    remaining,
                    { index -> source.counts[items[index].mediaId.toLongOrNull()] ?: 0 },
                    { index -> items[index].mediaId in source.favorites },
                    source.mode,
                    weightOf = { index -> source.weights[items[index].mediaId.toLongOrNull()] ?: 1.0 },
                    artistOf = { index -> items[index].mediaMetadata.artist?.toString()?.lowercase().orEmpty() },
                    albumOf = { index -> items[index].mediaMetadata.albumTitle?.toString().orEmpty() },
                    jumpOf = source.genres.takeIf { it.isNotEmpty() }?.let { genres ->
                        { a: Int, b: Int ->
                            GenreGrouping.jump(genres[items[a].mediaId.toLongOrNull()], genres[items[b].mediaId.toLongOrNull()])
                        }
                    }
                )
            }

            // Часто пропускаемые уходят в конец очереди.
            val skipped = skippedIds()
            listOf(currentIndex) +
                remainingIndices.sortedBy { items[it].mediaId.toLongOrNull() in skipped }
        } else {
            // Физический порядок очереди при перемешивании не меняется: достаточно его выключить.
            // Сопоставление со старым списком ломалось после смены очереди.
            (0 until count).toList()
        }

        if (order.size != count) return false

        applyShuffleOrder(order, enablingShuffle)

        activeShuffleOrder = if (enablingShuffle) {
            order
        } else {
            null
        }

        if (!enablingShuffle) {
            originalQueueItems = null
        }

        onShuffleChanged?.invoke(enablingShuffle)
        return true
    }

    fun isShuffleEnabled(): Boolean {
        return originalQueueItems != null
    }

    fun togglePlayback() {
        val activeController = controller ?: return

        if (activeController.isPlaying) {
            activeController.pause()
            return
        }

        when (activeController.playbackState) {
            Player.STATE_IDLE -> activeController.prepare()

            // После конца очереди Play запускает её сначала.
            Player.STATE_ENDED -> {
                val first = activeController.currentTimeline
                    .getFirstWindowIndex(activeController.shuffleModeEnabled)

                activeController.seekToDefaultPosition(if (first != C.INDEX_UNSET) first else 0)
            }
        }

        activeController.play()
    }

    fun isPlaying(): Boolean {
        return controller?.isPlaying == true
    }

    fun currentPosition(): Long {
        return controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
    }

    fun duration(): Long {
        val duration = controller?.duration ?: 0L
        return if (duration >= 0L) duration else 0L
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun release() {
        if (released) return

        released = true
        cancelShuffleOrderSync()
        onTrackEnded = null
        onTrackChanged = null
        pendingTracks = null

        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    private companion object {
        // Минимальный интервал между отправками полного порядка shuffle в сервис при переносе.
        const val SHUFFLE_SYNC_INTERVAL_MS = 250L
    }
}
