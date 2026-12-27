package com.shadow.nocturne

import kotlin.random.Random

/**
 * Подборки поверх [SmartShuffle]: плейлист дня, порядок перемешанной очереди, случайный микс.
 * Без зависимостей от Android, покрыто тестами. Режим null — умное перемешивание выключено.
 */
internal object MixBuilder {
    const val DAILY_SIZE = 50
    const val RANDOM_MIX_SIZE = 100

    /**
     * Состав плейлиста дня. Треки, уже бывшие в подборках последних дней ([recentlyUsed]),
     * берутся в последнюю очередь внутри своей группы.
     */
    fun daily(
        ids: List<String>,
        playsOf: (String) -> Int,
        isFavorite: (String) -> Boolean,
        recentlyUsed: Set<String>,
        mode: ShuffleMode?,
        size: Int = DAILY_SIZE,
        random: Random = Random.Default,
        weightOf: ((String) -> Double)? = null,
        artistOf: ((String) -> String)? = null
    ): List<String> {
        val (fresh, stale) = ids.partition { it !in recentlyUsed }

        if (mode == null) return (fresh.shuffled(random) + stale.shuffled(random)).take(size)

        // Сначала целиком свободные треки в нужной пропорции; недостающее добирается из недавних.
        val chosen = SmartShuffle.compose(SmartShuffle.split(fresh, playsOf, isFavorite, random, weightOf), mode, size, random)

        fun spaced(list: List<String>) = if (artistOf == null) list else SmartShuffle.spaceArtists(list, artistOf)

        if (chosen.size >= size) return spaced(chosen)

        return spaced(chosen + SmartShuffle.compose(
            SmartShuffle.split(stale, playsOf, isFavorite, random, weightOf),
            mode,
            size - chosen.size,
            random
        ))
    }

    /** Порядок для перемешанной очереди: все элементы по одному разу. */
    fun <T> smartOrder(
        items: List<T>,
        playsOf: (T) -> Int,
        isFavorite: (T) -> Boolean,
        mode: ShuffleMode?,
        random: Random = Random.Default,
        weightOf: ((T) -> Double)? = null,
        artistOf: ((T) -> String)? = null,
        albumOf: ((T) -> String)? = null,
        jumpOf: ((T, T) -> Int)? = null
    ): List<T> {
        if (mode == null) return items.shuffled(random)

        val ordered = SmartShuffle.order(items, playsOf, isFavorite, mode, random, weightOf)

        return if (artistOf == null) ordered else SmartShuffle.spaceArtists(ordered, artistOf, albumOf = albumOf, jumpOf = jumpOf)
    }

    /** Чисто случайный набор без повторов. */
    fun <T> randomMix(items: List<T>, size: Int = RANDOM_MIX_SIZE, random: Random = Random.Default): List<T> {
        return items.shuffled(random).take(size)
    }
}
