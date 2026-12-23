package com.shadow.nocturne

import kotlin.random.Random

/** Один недельный микс: тематическая подборка не больше [WeeklyMixes.CAP] треков. */
internal class WeeklyMix(val id: String, val title: String, val trackIds: List<String>)

/** Сохранённое состояние: номер недели и миксы. */
internal class WeeklyMixState(val week: Int, val mixes: List<WeeklyMix>)

/**
 * Недельные миксы (без зависимостей от Android, тесты — WeeklyMixesTest).
 *
 * Каждые 3 дня (отсчёт от первого запуска) приложение собирает [COUNT] миксов не больше [CAP] треков.
 * Треки в разных миксах не повторяются. Темы — жанры библиотеки (выбираются случайно, крупные жанры
 * чаще); если подходящих жанров меньше восьми, остальные миксы собираются из оставшихся треков.
 * Внутри микса пропорция любимых / нейтральных / новых задаётся режимом умного перемешивания,
 * а треки, бывшие в миксах прошлой недели, берутся в последнюю очередь.
 */
internal object WeeklyMixes {
    const val COUNT = 8
    const val CAP = 50
    /** Период обновления миксов: 3 дня. */
    const val WEEK_MS = 3L * 86_400_000L
    private const val DAY_MS = 86_400_000L

    fun weekIndex(now: Long, firstLaunch: Long): Int =
        ((now - firstLaunch).coerceAtLeast(0L) / WEEK_MS).toInt()

    /** Сколько полных суток осталось до обновления (1–3). */
    fun daysLeft(now: Long, firstLaunch: Long): Int {
        val untilNext = WEEK_MS - ((now - firstLaunch).coerceAtLeast(0L) % WEEK_MS)

        return ((untilNext + DAY_MS - 1) / DAY_MS).toInt().coerceIn(1, 3)
    }

    fun build(
        ids: List<String>,
        genreOf: (String) -> String,
        playsOf: (String) -> Int,
        isFavorite: (String) -> Boolean,
        previous: Set<String>,
        mode: ShuffleMode?,
        week: Int,
        unknownGenre: String = "Жанр не указан",
        random: Random = Random.Default,
        weightOf: ((String) -> Double)? = null,
        artistOf: ((String) -> String)? = null
    ): List<WeeklyMix> {
        val unique = ids.distinct()

        if (unique.isEmpty()) return emptyList()

        val count = minOf(COUNT, unique.size)
        val size = (unique.size / count).coerceIn(1, CAP)
        val used = HashSet<String>()
        val result = ArrayList<WeeklyMix>(count)

        // Жанровые темы: жанр подходит, если в нём хватает треков на целый микс.
        val groups = unique.groupBy { genreOf(it).trim() }
            .filterKeys { it.isNotEmpty() && it != unknownGenre }
            .filterValues { it.size >= size }
        val themes = SmartShuffle.weightedShuffle(groups.keys.toList(), random) { groups.getValue(it).size.toDouble() }
            .take(count)

        fun pick(candidates: List<String>): List<String> {
            val available = candidates.filter { it !in used }
            val (fresh, stale) = available.partition { it !in previous }
            val chosen = if (mode == null) {
                (fresh.shuffled(random) + stale.shuffled(random)).take(size)
            } else {
                // Сначала треки, которых не было на прошлой неделе; недостающее добирается из старых.
                val first = SmartShuffle.compose(SmartShuffle.split(fresh, playsOf, isFavorite, random, weightOf), mode, size, random)

                if (first.size >= size) {
                    first
                } else {
                    first + SmartShuffle.compose(
                        SmartShuffle.split(stale, playsOf, isFavorite, random, weightOf),
                        mode,
                        size - first.size,
                        random
                    )
                }
            }

            used.addAll(chosen)

            return if (artistOf == null) chosen else SmartShuffle.spaceArtists(chosen, artistOf)
        }

        for (genre in themes) {
            val chosen = pick(groups.getValue(genre))

            if (chosen.isNotEmpty()) {
                result.add(WeeklyMix("w${week}_${result.size + 1}", "Микс $genre", chosen))
            }
        }

        // Недостающие миксы — из оставшихся треков без темы.
        var generic = 1

        while (result.size < count) {
            val chosen = pick(unique)

            if (chosen.isEmpty()) break

            result.add(WeeklyMix("w${week}_${result.size + 1}", "Микс ${generic++}", chosen))
        }

        return result
    }

    // ---- Хранение: простой текст «W<неделя>», затем строки «название<TAB>id,id,id» ----

    fun encode(state: WeeklyMixState): String = buildString {
        append("W").append(state.week).append('\n')

        for (mix in state.mixes) {
            append(mix.id).append('\t')
                .append(mix.title.replace('\t', ' ').replace('\n', ' ')).append('\t')
                .append(mix.trackIds.joinToString(",")).append('\n')
        }
    }

    fun decode(text: String): WeeklyMixState? {
        val lines = text.lines().filter { it.isNotBlank() }
        val week = lines.firstOrNull()?.takeIf { it.startsWith("W") }?.drop(1)?.toIntOrNull() ?: return null
        val mixes = lines.drop(1).mapNotNull { line ->
            val parts = line.split('\t')

            if (parts.size < 3) {
                null
            } else {
                WeeklyMix(parts[0], parts[1], parts[2].split(',').filter { it.isNotBlank() })
            }
        }

        return WeeklyMixState(week, mixes)
    }
}
