package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlannerTest {

    /** Применяет план к списку так же, как это делает загрузчик, и возвращает итоговую очередь. */
    private fun simulate(size: Int, start: Int): List<Int> {
        val items = (0 until size).toList()
        val plan = QueuePlanner.plan(size, start)
        val queue = items.subList(plan.windowStart, plan.windowEnd).toMutableList()

        for (step in plan.steps) {
            val chunk = items.subList(step.from, step.to)

            when (step) {
                is QueuePlanner.Step.Append -> queue.addAll(chunk)
                is QueuePlanner.Step.Prepend -> queue.addAll(0, chunk)
            }
        }

        return queue
    }

    @Test
    fun smallQueueIsLoadedAtOnce() {
        val plan = QueuePlanner.plan(QueuePlanner.SMALL_QUEUE, 10)

        assertEquals(0, plan.windowStart)
        assertEquals(QueuePlanner.SMALL_QUEUE, plan.windowEnd)
        assertTrue(plan.steps.isEmpty())
        assertEquals(1, QueuePlanner.plan(1, 0).windowEnd)
    }

    @Test
    fun windowSurroundsTheStartTrack() {
        val plan = QueuePlanner.plan(1000, 500)

        assertEquals(450, plan.windowStart)
        assertEquals(650, plan.windowEnd)
    }

    @Test
    fun windowIsClampedAtTheEdges() {
        val first = QueuePlanner.plan(1000, 0)
        val last = QueuePlanner.plan(1000, 999)

        assertEquals(0, first.windowStart)
        assertEquals(150, first.windowEnd)
        assertEquals(949, last.windowStart)
        assertEquals(1000, last.windowEnd)
    }

    @Test
    fun stepsRebuildTheWholeQueueInOrder() {
        for (size in listOf(301, 600, 1000, 1496, 5000)) {
            for (start in listOf(0, 1, 49, 50, 150, size / 2, size - 51, size - 1)) {
                val queue = simulate(size, start)

                assertEquals("размер $size, старт $start", (0 until size).toList(), queue)
            }
        }
    }

    @Test
    fun chunksAreBounded() {
        val plan = QueuePlanner.plan(5000, 2500)

        assertTrue(plan.steps.isNotEmpty())
        assertTrue(plan.steps.all { it.to - it.from in 1..QueuePlanner.CHUNK })
    }

    @Test
    fun outOfRangeStartIsClamped() {
        assertEquals((0 until 1000).toList(), simulate(1000, -5))
        assertEquals((0 until 1000).toList(), simulate(1000, 5000))
    }
}
