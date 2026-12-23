package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayCountTrackerTest {
    private val counted = mutableListOf<String>()
    private val tracker = PlayCountTracker { counted.add(it) }

    /** Имитирует воспроизведение: тик раз в секунду с шагом позиции в секунду. */
    private fun play(id: String, durationMs: Long, fromMs: Long, toMs: Long, startNow: Long): Long {
        var now = startNow
        var position = fromMs

        while (position < toMs) {
            position += 1_000L
            now += 1_000L
            tracker.tick(id, true, position.coerceAtMost(toMs), durationMs, now)
        }

        return now
    }

    @Test
    fun fullListenIsCountedOnce() {
        tracker.startItem("1", 0L, 0L)
        play("1", 100_000L, 0L, 100_000L, 0L)

        tracker.finishedNaturally()
        tracker.finishedNaturally()

        assertEquals(listOf("1"), counted)
    }

    @Test
    fun skippedTrackIsNotCounted() {
        tracker.startItem("1", 0L, 0L)
        play("1", 100_000L, 0L, 20_000L, 0L)

        // Пропуск не вызывает finishedNaturally.
        tracker.startItem("2", 0L, 21_000L)

        assertEquals(emptyList<String>(), counted)
    }

    @Test
    fun seekingToTheEndIsNotCounted() {
        tracker.startItem("1", 0L, 0L)
        play("1", 100_000L, 0L, 5_000L, 0L)

        // Перемотка почти в конец: скачок позиции, а не воспроизведение.
        tracker.tick("1", true, 96_000L, 100_000L, 6_000L)
        play("1", 100_000L, 96_000L, 100_000L, 6_000L)
        tracker.finishedNaturally()

        assertEquals(emptyList<String>(), counted)
    }

    @Test
    fun shortTracksAreIgnored() {
        tracker.startItem("1", 0L, 0L)
        play("1", 6_000L, 0L, 6_000L, 0L)
        tracker.finishedNaturally()

        assertEquals(emptyList<String>(), counted)
    }

    @Test
    fun pausedTimeDoesNotCount() {
        tracker.startItem("1", 0L, 0L)

        // Трек стоит на паузе: позиция не меняется, но время идёт.
        for (second in 1..60) {
            tracker.tick("1", false, 0L, 100_000L, second * 1_000L)
        }

        tracker.finishedNaturally()

        assertEquals(emptyList<String>(), counted)
    }

    @Test
    fun repeatedLoopsAreCountedSeparately() {
        tracker.startItem("1", 0L, 0L)
        var now = play("1", 30_000L, 0L, 30_000L, 0L)
        tracker.finishedNaturally()

        // Повтор: тот же трек начинается заново.
        tracker.startItem("1", 0L, now)
        now = play("1", 30_000L, 0L, 30_000L, now)
        tracker.finishedNaturally()

        assertEquals(listOf("1", "1"), counted)
    }
}
