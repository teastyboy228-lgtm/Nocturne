package com.shadow.nocturne

/**
 * План поэтапной загрузки большой очереди. Загрузка тысяч элементов одним вызовом блокирует
 * главный поток на сотни миллисекунд (по замерам диагностики ≈ 0,11 мс на трек), поэтому:
 * сначала загружается небольшое окно вокруг выбранного трека (воспроизведение стартует сразу),
 * затем остальное добавляется порциями: сперва хвост, потом начало. Без зависимостей от Android.
 */
internal object QueuePlanner {
    const val SMALL_QUEUE = 300
    const val BEFORE = 50
    const val AFTER = 150
    const val CHUNK = 100

    sealed class Step(val from: Int, val to: Int) {
        /** Добавить элементы [from, to) в конец очереди. */
        class Append(from: Int, to: Int) : Step(from, to)

        /** Вставить элементы [from, to) в начало очереди. */
        class Prepend(from: Int, to: Int) : Step(from, to)
    }

    class Plan(val windowStart: Int, val windowEnd: Int, val steps: List<Step>)

    fun plan(size: Int, startIndex: Int): Plan {
        if (size <= SMALL_QUEUE) return Plan(0, size, emptyList())

        val start = startIndex.coerceIn(0, size - 1)
        val windowStart = (start - BEFORE).coerceAtLeast(0)
        val windowEnd = (start + AFTER).coerceAtMost(size)
        val steps = mutableListOf<Step>()

        var from = windowEnd

        while (from < size) {
            val to = minOf(from + CHUNK, size)
            steps.add(Step.Append(from, to))
            from = to
        }

        // Начало вставляется порциями от ближайшей к окну к самой дальней: каждая встаёт в позицию 0.
        var to = windowStart

        while (to > 0) {
            val chunkFrom = maxOf(to - CHUNK, 0)
            steps.add(Step.Prepend(chunkFrom, to))
            to = chunkFrom
        }

        return Plan(windowStart, windowEnd, steps)
    }
}
