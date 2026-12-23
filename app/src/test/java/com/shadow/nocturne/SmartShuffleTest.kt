package com.shadow.nocturne

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShuffleTest {
    private val ids = (1..300).map { it.toString() }

    // 1–100: часто слушаемые, 101–200: 1–4 раза, 201–300: ни разу.
    private val plays: (String) -> Int = { id ->
        val n = id.toInt()
        when {
            n <= 100 -> 7
            n <= 200 -> 3
            else -> 0
        }
    }

    private fun category(id: String, favorite: Set<String> = emptySet()) =
        SmartShuffle.categoryOf(plays(id), id in favorite)

    private fun countsIn(block: List<String>) = ShuffleCategory.values().associateWith { c -> block.count { category(it) == c } }

    @Test
    fun categoriesFollowPlayCountsAndFavorites() {
        assertEquals(ShuffleCategory.FRESH, SmartShuffle.categoryOf(0, false))
        assertEquals(ShuffleCategory.NEUTRAL, SmartShuffle.categoryOf(1, false))
        assertEquals(ShuffleCategory.NEUTRAL, SmartShuffle.categoryOf(4, false))
        assertEquals(ShuffleCategory.FREQUENT, SmartShuffle.categoryOf(5, false))
        // Избранное — всегда в «любимых», даже без прослушиваний.
        assertEquals(ShuffleCategory.FREQUENT, SmartShuffle.categoryOf(0, true))
    }

    @Test
    fun everyBlockOfTenMatchesFavoritesRatio() {
        val result = SmartShuffle.order(ids, plays, { false }, ShuffleMode.FAVORITES, Random(10))

        result.chunked(10).take(20).forEach { block ->
            val counts = countsIn(block)

            assertEquals(4, counts[ShuffleCategory.FREQUENT])
            assertEquals(3, counts[ShuffleCategory.NEUTRAL])
            assertEquals(3, counts[ShuffleCategory.FRESH])
        }
    }

    @Test
    fun discoveryModeFavorsNeverPlayed() {
        val result = SmartShuffle.order(ids, plays, { false }, ShuffleMode.DISCOVERY, Random(11))

        result.chunked(10).take(20).forEach { block ->
            val counts = countsIn(block)

            assertEquals(3, counts[ShuffleCategory.FREQUENT])
            assertEquals(3, counts[ShuffleCategory.NEUTRAL])
            assertEquals(4, counts[ShuffleCategory.FRESH])
        }
    }

    @Test
    fun balancedModeSplitsEvenly() {
        val result = SmartShuffle.order(ids, plays, { false }, ShuffleMode.BALANCED, Random(12))

        result.chunked(3).take(50).forEach { block ->
            val counts = countsIn(block)

            assertTrue(counts.values.all { it == 1 })
        }
    }

    @Test
    fun orderKeepsEveryItemExactlyOnce() {
        ShuffleMode.values().forEach { mode ->
            val result = SmartShuffle.order(ids, plays, { false }, mode, Random(13))

            assertEquals(ids.size, result.size)
            assertEquals(ids.toSet(), result.toSet())
        }
    }

    @Test
    fun exhaustedGroupIsReplacedByOthers() {
        // Новых нет совсем: пропорция сворачивается к двум оставшимся группам, элементы не теряются.
        val items = ids.take(200)
        val result = SmartShuffle.order(items, plays, { false }, ShuffleMode.DISCOVERY, Random(14))

        assertEquals(items.toSet(), result.toSet())
    }

    @Test
    fun composeRespectsSizeLimit() {
        val pools = SmartShuffle.split(ids, plays, { false }, Random(15))
        val result = SmartShuffle.compose(pools, ShuffleMode.FAVORITES, 50, Random(15))

        assertEquals(50, result.size)
        assertEquals(50, result.toSet().size)
    }

    @Test
    fun favoritesLandInFrequentGroup() {
        val favorites = setOf("250", "251")
        val pools = SmartShuffle.split(ids, plays, { it in favorites }, Random(16))

        assertTrue("250" in pools.frequent && "251" in pools.frequent)
    }
}
