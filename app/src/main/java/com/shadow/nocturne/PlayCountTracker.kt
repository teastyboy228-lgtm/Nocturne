package com.shadow.nocturne

/**
 * Подсчёт полных прослушиваний трека. Работает в сервисе воспроизведения, поэтому не зависит
 * от того, открыт ли экран приложения. Логика не использует Android: время и результат
 * передаются снаружи, что позволяет проверять её обычными unit-тестами.
 *
 * Прослушивание засчитывается, только когда трек дошёл до конца сам (переход к следующему,
 * повтор, пауза в конце или конец очереди) и при этом реально прозвучала большая его часть.
 * Перемотка к концу трека прослушиванием не считается.
 */
class PlayCountTracker(private val onCounted: (mediaId: String) -> Unit) {
    var currentMediaId: String? = null
        private set

    private var durationMs = 0L
    private var listenedMs = 0L
    private var lastPositionMs = 0L
    private var lastTickMs = 0L
    private var counted = false

    /** Проход трека окончен: сколько прозвучало и засчитано ли прослушивание. */
    var onFinished: (String, Long, Boolean) -> Unit = { _, _, _ -> }

    private fun flush() {
        val id = currentMediaId ?: return
        if (listenedMs > 0L) onFinished(id, listenedMs, counted)
        listenedMs = 0L
    }

    /** Начинается новый трек (или новый проход того же трека). */
    fun startItem(mediaId: String?, positionMs: Long, nowMs: Long) {
        flush()
        currentMediaId = mediaId
        durationMs = 0L
        listenedMs = 0L
        lastPositionMs = positionMs
        lastTickMs = nowMs
        counted = false
    }

    /** Периодический замер (раз в секунду), пока сервис жив. */
    fun tick(
        mediaId: String?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        nowMs: Long
    ) {
        if (mediaId == null) return

        if (mediaId != currentMediaId) {
            startItem(mediaId, positionMs, nowMs)
        }

        if (durationMs > 0L) {
            this.durationMs = durationMs
        }

        val wallMs = (nowMs - lastTickMs).coerceAtLeast(0L)
        val delta = positionMs - lastPositionMs

        when {
            // Перемотка назад или начало нового круга: считаем заново.
            delta < -MAX_JITTER_MS ||
                    (positionMs < RESTART_POSITION_MS && lastPositionMs > RESTART_FROM_MS) -> {
                flush()
                listenedMs = 0L
                counted = false
            }

            // Обычное воспроизведение: позиция сдвинулась не быстрее реального времени.
            // Большой скачок вперёд (перемотка) в прослушанное время не входит.
            isPlaying && delta in 0L..(wallMs + MAX_JITTER_MS) -> listenedMs += delta
        }

        lastPositionMs = positionMs
        lastTickMs = nowMs
    }

    /** Трек доиграл до конца сам. */
    fun finishedNaturally() {
        val id = currentMediaId ?: return

        if (counted) return

        if (durationMs >= MIN_DURATION_MS &&
            listenedMs >= (durationMs * MIN_LISTENED_FRACTION).toLong()
        ) {
            counted = true
            onCounted(id)
        }
    }

    companion object {
        const val MIN_DURATION_MS = 10_000L
        const val MIN_LISTENED_FRACTION = 0.6
        const val MAX_JITTER_MS = 1_500L
        const val RESTART_POSITION_MS = 1_000L
        const val RESTART_FROM_MS = 2_000L
    }
}
