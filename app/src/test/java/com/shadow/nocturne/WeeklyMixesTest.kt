package com.shadow.nocturne

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyMixesTest {
    private val day = 86_400_000L

    // 1200 треков в 12 жанрах по 100.
    private val ids = (1..1200).map { it.toString() }
    private val genre: (String) -> String = { "Жанр ${(it.toInt() - 1) / 100 + 1}" }

    private fun build(
        list: List<String> = ids,
        genreOf: (String) -> String = genre,
        previous: Set<String> = emptySet(),
        mode: ShuffleMode? = ShuffleMode.FAVORITES,
        seed: Int = 1
    ) = WeeklyMixes.build(
        ids = list,
        genreOf = genreOf,
        playsOf = { if (it.toInt() % 3 == 0) 6 else 0 },
        isFavorite = { false },
        previous = previous,
        mode = mode,
        week = 0,
        random = Random(seed)
    )

    @Test
    fun buildsEightMixesCappedAtFiftyWithoutOverlap() {
        val mixes = build()

        assertEquals(8, mixes.size)
        assertTrue(mixes.all { it.trackIds.size == 50 })

        val all = mixes.flatMap { it.trackIds }

        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun genreMixesContainOnlyTheirGenre() {
        build().forEach { mix ->
            assertEquals(1, mix.trackIds.map(genre).toSet().size)
        }
    }

    @Test
    fun mixIdsAreUnique() {
        val mixes = build()

        assertEquals(mixes.size, mixes.map { it.id }.toSet().size)
    }

    @Test
    fun withoutUsableGenresFallsBackToGenericMixes() {
        val mixes = build(genreOf = { "Жанр не указан" })

        assertEquals(8, mixes.size)
        assertTrue(mixes.all { it.title.startsWith("Микс ") })

        val all = mixes.flatMap { it.trackIds }

        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun previousWeekTracksAreUsedLast() {
        val first = build(seed = 2)
        val previous = first.flatMap { it.trackIds }.toSet()
        val second = build(previous = previous, seed = 3)

        // Свободных треков хватает (1200 − 400): повторов с прошлой неделей быть не должно.
        assertTrue(second.flatMap { it.trackIds }.none { it in previous })
    }

    @Test
    fun smallLibraryShrinksMixesInsteadOfFailing() {
        val small = (1..20).map { it.toString() }
        val mixes = build(list = small, genreOf = { "Жанр не указан" })

        assertEquals(8, mixes.size)
        assertTrue(mixes.all { it.trackIds.size == 2 })
        assertEquals(16, mixes.flatMap { it.trackIds }.toSet().size)
    }

    @Test
    fun emptyLibraryGivesNoMixes() {
        assertTrue(build(list = emptyList()).isEmpty())
    }

    @Test
    fun weekIndexAndDaysLeftCountFromFirstLaunch() {
        val first = 1_000_000L

        assertEquals(0, WeeklyMixes.weekIndex(first + 2 * day, first))
        assertEquals(1, WeeklyMixes.weekIndex(first + 3 * day, first))
        assertEquals(3, WeeklyMixes.daysLeft(first, first))
        assertEquals(1, WeeklyMixes.daysLeft(first + 2 * day + day / 2, first))
    }

    @Test
    fun stateSurvivesEncodeDecode() {
        val state = WeeklyMixState(3, build())
        val decoded = WeeklyMixes.decode(WeeklyMixes.encode(state))

        assertNotNull(decoded)
        assertEquals(3, decoded!!.week)
        assertEquals(state.mixes.map { it.title }, decoded.mixes.map { it.title })
        assertEquals(state.mixes.map { it.trackIds }, decoded.mixes.map { it.trackIds })
    }

    @Test
    fun brokenFileIsRejected() {
        assertEquals(null, WeeklyMixes.decode("garbage"))
    }
}
