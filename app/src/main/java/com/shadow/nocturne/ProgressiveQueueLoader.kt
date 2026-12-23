package com.shadow.nocturne

import android.os.Handler
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/**
 * Загружает очередь в плеер поэтапно по плану [QueuePlanner]. Работает с любым [Player]
 * (и с ExoPlayer в сервисе, и с MediaController в приложении). Только для главного потока.
 */
internal class ProgressiveQueueLoader(private val handler: Handler) {
    private var generation = 0
    private var onChanged: (() -> Unit)? = null
    private val pendingActions = mutableListOf<() -> Unit>()

    /** Идёт ли достройка очереди. */
    var loading = false
        private set

    /** Прерывает достройку; отложенные действия отбрасываются. */
    fun cancel() {
        generation++
        loading = false
        pendingActions.clear()
    }

    /** Выполняет действие сразу или после окончания достройки очереди. */
    fun whenIdle(action: () -> Unit) {
        if (loading) pendingActions.add(action) else action()
    }

    /**
     * Загружает [items] и возвращает размер первого окна. [onChanged] вызывается после каждой
     * добавленной порции и после выполнения отложенных действий.
     */
    fun load(
        player: Player,
        items: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
        onChanged: () -> Unit
    ): Int {
        cancel()

        val current = generation
        val plan = QueuePlanner.plan(items.size, startIndex)
        val safeStart = startIndex.coerceIn(0, items.lastIndex)
        val windowSize = plan.windowEnd - plan.windowStart

        player.setMediaItems(
            items.subList(plan.windowStart, plan.windowEnd).toList(),
            safeStart - plan.windowStart,
            startPositionMs
        )

        if (plan.steps.isEmpty()) return windowSize

        this.onChanged = onChanged
        loading = true

        var expectedCount = windowSize

        // Идентификаторы первого и последнего элементов окна. Одного числа элементов мало: если очередь
        // целиком заменили другой того же размера (например, пользователь запустил трек, пока сервис
        // ещё достраивал восстановленную очередь), порции старого списка попали бы в новую очередь.
        var firstId = items[plan.windowStart].mediaId
        var lastId = items[plan.windowEnd - 1].mediaId
        var next = 0

        val step = object : Runnable {
            override fun run() {
                if (current != generation) return

                // Если очередь изменили снаружи, достраивать её нельзя: порядок нарушится.
                if (player.mediaItemCount != expectedCount ||
                    player.getMediaItemAt(0).mediaId != firstId ||
                    player.getMediaItemAt(expectedCount - 1).mediaId != lastId
                ) {
                    finish(current)
                    return
                }

                val part = plan.steps[next]
                val chunk = items.subList(part.from, part.to).toList()

                when (part) {
                    is QueuePlanner.Step.Append -> {
                        player.addMediaItems(chunk)
                        lastId = chunk.last().mediaId
                    }
                    is QueuePlanner.Step.Prepend -> {
                        player.addMediaItems(0, chunk)
                        firstId = chunk.first().mediaId
                    }
                }

                expectedCount += chunk.size
                next++
                onChanged()

                if (next < plan.steps.size) {
                    handler.postDelayed(this, STEP_DELAY_MS)
                } else {
                    finish(current)
                }
            }
        }

        handler.postDelayed(step, STEP_DELAY_MS)

        return windowSize
    }

    private fun finish(forGeneration: Int) {
        if (forGeneration != generation) return

        loading = false

        val actions = pendingActions.toList()

        pendingActions.clear()
        actions.forEach { it() }

        if (actions.isNotEmpty()) onChanged?.invoke()
    }

    companion object {
        // Пауза между порциями даёт интерфейсу отрисовать кадры.
        const val STEP_DELAY_MS = 16L
    }
}
