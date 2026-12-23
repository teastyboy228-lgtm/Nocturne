package com.shadow.nocturne

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MixBuilderTest {
    private val ids = (1..200).map { it.toString() }

    // Первые 40 — любимые, следующие 60 — слушались 1–4 раза, остальные 100 — новые.
    private val plays: (String) -> Int = { id ->
        val n = id.toInt()
        when {
            n <= 40 -> 8
            n <= 100 -> 2
            else -> 0
        }
    }

    private val favorite: (String) -> Boolean = { false }

    @Test
    fun dailyKeepsSizeAndHasNoDuplicates() {
        val result = MixBuilder.daily(ids, plays, favorite, emptySet(), ShuffleMode.BALANCED, 50, Random(1))

        assertEquals(50, result.size)
        assertEquals(50, result.toSet().size)
    }

    @Test
    fun dailyPrefersTracksNotUsedRecently() {
        val recent = ids.take(150).toSet()
        val result = MixBuilder.daily(ids, plays, favorite, recent, ShuffleMode.BALANCED, 50, Random(2))

        // Свободных (не использованных недавно) треков ровно 50 — других быть не должно.
        assertTrue(result.all { it !in recent })
    }

    @Test
    fun dailyWithoutModeIsPlainRandom() {
        val result = MixBuilder.daily(ids, plays, favorite, emptySet(), null, 30, Random(3))

        assertEquals(30, result.size)
    }

    @Test
    fun smartOrderKeepsEveryItemOnce() {
        val result = MixBuilder.smartOrder(ids, plays, favorite, ShuffleMode.DISCOVERY, Random(4))

        assertEquals(ids.toSet(), result.toSet())
        assertEquals(ids.size, result.size)
    }

    @Test
    fun smartOrderWithoutModeKeepsEveryItemOnce() {
        val result = MixBuilder.smartOrder(ids, plays, favorite, null, Random(5))

        assertEquals(ids.toSet(), result.toSet())
    }

    @Test
    fun randomMixIsCappedWithoutRepeats() {
        val result = MixBuilder.randomMix(ids, 100, Random(6))

        assertEquals(100, result.size)
        assertEquals(100, result.toSet().size)
    }
}
