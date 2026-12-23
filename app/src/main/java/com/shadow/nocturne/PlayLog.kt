package com.shadow.nocturne

/**
 * Журнал полных прослушиваний с временем: нужен для раздела «Послушать снова».
 * Счётчики в [PlayCounts] хранят только итог без времени, по ним «последние дни» не вычислить.
 * Формат строки: «id@время_мс,id@время_мс». Пишет сервис воспроизведения, читает интерфейс.
 */
object PlayLog {
    const val PREFS = "nocturne_play_log"
    const val KEY = "events"

    const val MAX_ENTRIES = 1000
    const val MAX_AGE_MS = 7 * 86_400_000L

    private const val DAY_MS = 86_400_000L
    private const val WINDOW_MS = 3 * DAY_MS
    const val MIN_REPEATS = 2

    data class Entry(val id: Long, val timeMs: Long)

    class Repeat(val id: Long, val plays: Int)

    fun parse(raw: String): List<Entry> {
        return raw.split(',').mapNotNull { part ->
            val pieces = part.split('@')

            if (pieces.size != 2) return@mapNotNull null

            val id = pieces[0].toLongOrNull() ?: return@mapNotNull null
            val time = pieces[1].toLongOrNull() ?: return@mapNotNull null

            Entry(id, time)
        }
    }

    fun serialize(entries: List<Entry>): String {
        return entries.joinToString(",") { "${it.id}@${it.timeMs}" }
    }

    /** Добавляет запись, выбрасывая устаревшие и обрезая журнал до [MAX_ENTRIES]. */
    fun append(raw: String, id: Long, nowMs: Long): String {
        val kept = parse(raw).filter { nowMs - it.timeMs <= MAX_AGE_MS } + Entry(id, nowMs)

        return serialize(kept.takeLast(MAX_ENTRIES))
    }

    /**
     * Треки, которые за последние 72 часа дослушаны до конца минимум [MIN_REPEATS] раза.
     * Прослушивания последних 24 часов весят вдвое; при равенстве выше тот, что играл позже.
     */
    fun listenAgain(entries: List<Entry>, nowMs: Long, limit: Int = 100): List<Repeat> {
        val plays = HashMap<Long, Int>()
        val recentPlays = HashMap<Long, Int>()
        val lastTime = HashMap<Long, Long>()

        for (entry in entries) {
            val age = nowMs - entry.timeMs

            if (age < 0L || age > WINDOW_MS) continue

            plays[entry.id] = (plays[entry.id] ?: 0) + 1

            if (age <= DAY_MS) recentPlays[entry.id] = (recentPlays[entry.id] ?: 0) + 1

            if (entry.timeMs > (lastTime[entry.id] ?: Long.MIN_VALUE)) lastTime[entry.id] = entry.timeMs
        }

        return plays.entries
            .filter { it.value >= MIN_REPEATS }
            .sortedWith(
                compareByDescending<Map.Entry<Long, Int>> { it.value + (recentPlays[it.key] ?: 0) }
                    .thenByDescending { lastTime[it.key] ?: 0L }
            )
            .take(limit)
            .map { Repeat(it.key, it.value) }
    }
}
