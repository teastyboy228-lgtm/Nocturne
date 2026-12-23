package com.shadow.nocturne

import kotlin.math.sqrt
import kotlin.math.ln
import kotlin.random.Random

/**
 * Режим умного перемешивания: в каком соотношении идут три группы треков —
 * любимые (избранное и часто слушаемые), нейтральные (1–4 прослушивания) и новые (ни разу не слушали).
 */
internal enum class ShuffleMode(
    val id: Int,
    val title: String,
    val frequent: Int,
    val neutral: Int,
    val fresh: Int
) {
    FAVORITES(0, "Любимые", 4, 3, 3),
    BALANCED(1, "Баланс", 1, 1, 1),
    DISCOVERY(2, "Открытия", 3, 3, 4);

    /** «4 : 3 : 3». */
    val ratioLabel: String get() = "$frequent : $neutral : $fresh"

    companion object {
        fun fromId(id: Int): ShuffleMode = values().firstOrNull { it.id == id } ?: FAVORITES
    }
}

internal enum class ShuffleCategory { FREQUENT, NEUTRAL, FRESH }

/**
 * Умное перемешивание без зависимостей от Android (тесты — SmartShuffleTest).
 *
 * Результат собирается блоками: в каждом блоке из N = сумма пропорции позиций группы представлены
 * ровно в заданном соотношении, а порядок внутри блока случаен. Так любое окно из N подряд идущих
 * треков (начиная с начала очереди) соответствует пропорции, но шаблон не угадывается.
 * Если группа кончилась, её места занимает ближайшая непустая группа.
 */
internal object SmartShuffle {
    /** С этого числа полных прослушиваний трек считается часто слушаемым. */
    const val FREQUENT_MIN_PLAYS = 5

    class Pools<T>(val frequent: List<T>, val neutral: List<T>, val fresh: List<T>) {
        val size: Int get() = frequent.size + neutral.size + fresh.size

        operator fun plus(other: Pools<T>) = Pools(
            frequent + other.frequent,
            neutral + other.neutral,
            fresh + other.fresh
        )
    }

    fun categoryOf(plays: Int, favorite: Boolean): ShuffleCategory = when {
        favorite || plays >= FREQUENT_MIN_PLAYS -> ShuffleCategory.FREQUENT
        plays >= 1 -> ShuffleCategory.NEUTRAL
        else -> ShuffleCategory.FRESH
    }

    /** Делит треки на группы; внутри группы порядок случайный (у любимых чаще слушаемые идут раньше). */
    fun <T> split(
        items: List<T>,
        playsOf: (T) -> Int,
        isFavorite: (T) -> Boolean,
        random: Random = Random.Default,
        weightOf: ((T) -> Double)? = null
    ): Pools<T> {
        val frequent = ArrayList<T>()
        val neutral = ArrayList<T>()
        val fresh = ArrayList<T>()

        for (item in items) {
            when (categoryOf(playsOf(item), isFavorite(item))) {
                ShuffleCategory.FREQUENT -> frequent.add(item)
                ShuffleCategory.NEUTRAL -> neutral.add(item)
                ShuffleCategory.FRESH -> fresh.add(item)
            }
        }

        return Pools(
            frequent = weightedShuffle(frequent, random) {
                val plays = playsOf(it).coerceAtLeast(0).toDouble()
                if (weightOf == null) 1.0 + plays else (1.0 + sqrt(plays)) * weightOf(it)
            },
            neutral = if (weightOf == null) neutral.shuffled(random) else weightedShuffle(neutral, random, weightOf),
            fresh = if (weightOf == null) fresh.shuffled(random) else weightedShuffle(fresh, random, weightOf)
        )
    }

    /** Собирает до [size] элементов в пропорции режима [mode]. */
    fun <T> compose(pools: Pools<T>, mode: ShuffleMode, size: Int, random: Random = Random.Default): List<T> {
        val queues = arrayOf(
            ArrayDeque(pools.frequent),
            ArrayDeque(pools.neutral),
            ArrayDeque(pools.fresh)
        )
        val weights = intArrayOf(mode.frequent, mode.neutral, mode.fresh)
        val total = minOf(size, pools.size).coerceAtLeast(0)
        val result = ArrayList<T>(total)

        while (result.size < total) {
            val tokens = ArrayList<Int>()

            for (group in 0..2) {
                if (queues[group].isNotEmpty()) repeat(weights[group]) { tokens.add(group) }
            }

            if (tokens.isEmpty()) break

            tokens.shuffle(random)

            for (group in tokens) {
                if (result.size >= total) break

                val queue = if (queues[group].isNotEmpty()) {
                    queues[group]
                } else {
                    // Группа закончилась посреди блока: берём самую «весомую» из оставшихся.
                    (0..2).filter { queues[it].isNotEmpty() }.maxByOrNull { weights[it] }?.let { queues[it] }
                        ?: break
                }

                result.add(queue.removeFirst())
            }
        }

        return result
    }

    /** Порядок для перемешанной очереди: все элементы по одному разу. */
    fun <T> order(
        items: List<T>,
        playsOf: (T) -> Int,
        isFavorite: (T) -> Boolean,
        mode: ShuffleMode,
        random: Random = Random.Default,
        weightOf: ((T) -> Double)? = null
    ): List<T> = compose(split(items, playsOf, isFavorite, random, weightOf), mode, items.size, random)

    /** Разводит треки одного исполнителя: не ближе [gap] позиций, если в пределах [lookahead] есть замена. */
    fun <T> spaceArtists(items: List<T>, artistOf: (T) -> String, gap: Int = 3, lookahead: Int = 12): List<T> {
        val rest = ArrayList(items)
        val result = ArrayList<T>(items.size)
        val recent = ArrayDeque<String>()
        var head = 0

        while (head < rest.size) {
            var pick = head
            for (i in head until minOf(head + lookahead, rest.size)) {
                val artist = artistOf(rest[i])
                if (artist.isBlank() || artist !in recent) { pick = i; break }
            }
            val item = rest[pick]
            for (i in pick downTo head + 1) rest[i] = rest[i - 1]
            head++
            result.add(item)
            recent.addLast(artistOf(item))
            if (recent.size >= gap) recent.removeFirst()
        }

        return result
    }

    // Взвешенное перемешивание без возвращения (Efraimidis–Spirakis): ключ = ln(u) / вес.
    fun <T> weightedShuffle(items: List<T>, random: Random, weight: (T) -> Double): List<T> {
        if (items.size < 2) return items

        return items
            .map { item ->
                val u = random.nextDouble().coerceAtLeast(1e-12)

                item to ln(u) / weight(item).coerceAtLeast(1e-6)
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}

/** Данные, которые плеер берёт у интерфейса при включении перемешивания. */
internal class ShuffleSource(
    val counts: Map<Long, Int>,
    val favorites: Set<String>,
    val mode: ShuffleMode,
    val weights: Map<Long, Double> = emptyMap()
)
