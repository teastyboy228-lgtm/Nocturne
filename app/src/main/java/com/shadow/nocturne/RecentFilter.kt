package com.shadow.nocturne

// Фильтр «Недавно добавленные» и лимит истории. Без зависимостей от Android, покрыто тестами.

/** Максимум записей в истории прослушиваний. */
internal const val HISTORY_LIMIT = 100

/** Новый трек — в начало; повтор переносится наверх; список обрезается до [limit]. */
internal fun pushHistory(current: List<Long>, trackId: Long, limit: Int = HISTORY_LIMIT): List<Long> {
    val result = ArrayList<Long>(limit.coerceAtLeast(1))

    result.add(trackId)

    for (id in current) {
        if (result.size >= limit) break
        if (id != trackId) result.add(id)
    }

    return result
}

enum class RecentUnit(val millis: Long) {
    HOURS(3_600_000L),
    DAYS(86_400_000L),
    WEEKS(7 * 86_400_000L),
    MONTHS(30 * 86_400_000L)
}

/** Период для фильтра: «за последние [value] [unit]». Нулевое значение — без ограничения. */
data class RecentWindow(val value: Int, val unit: RecentUnit) {
    val isAll: Boolean get() = value <= 0

    val durationMs: Long get() = value.toLong() * unit.millis

    /** Полная подпись: «24 часа», «7 дней», «Всё время». */
    fun label(): String {
        if (isAll) return "Всё время"

        return when (unit) {
            RecentUnit.HOURS -> russianPlural(value, "час", "часа", "часов")
            RecentUnit.DAYS -> russianPlural(value, "день", "дня", "дней")
            RecentUnit.WEEKS -> russianPlural(value, "неделя", "недели", "недель")
            RecentUnit.MONTHS -> russianPlural(value, "месяц", "месяца", "месяцев")
        }
    }

    /** Для строки подзаголовка: «за последние 7 дней». */
    fun subtitle(): String {
        if (isAll) return "за всё время"

        val genitive = when (unit) {
            RecentUnit.HOURS -> russianPlural(value, "час", "часа", "часов")
            RecentUnit.DAYS -> russianPlural(value, "день", "дня", "дней")
            RecentUnit.WEEKS -> russianPlural(value, "неделю", "недели", "недель")
            RecentUnit.MONTHS -> russianPlural(value, "месяц", "месяца", "месяцев")
        }

        return "за последние $genitive"
    }

    fun serialize(): String = "$value:${unit.name}"

    companion object {
        const val MAX_VALUE = 999

        val ALL = RecentWindow(0, RecentUnit.DAYS)
        val DEFAULT = RecentWindow(7, RecentUnit.DAYS)

        val PRESETS = listOf(
            RecentWindow(24, RecentUnit.HOURS),
            RecentWindow(3, RecentUnit.DAYS),
            RecentWindow(7, RecentUnit.DAYS),
            RecentWindow(30, RecentUnit.DAYS),
            ALL
        )

        /** Значение из поля ввода: 1..999; пусто или мусор — null. */
        fun of(valueText: String, unit: RecentUnit): RecentWindow? {
            val number = valueText.trim().toIntOrNull() ?: return null

            if (number < 1) return null

            return RecentWindow(number.coerceAtMost(MAX_VALUE), unit)
        }

        fun parse(text: String?): RecentWindow {
            val parts = text?.split(':') ?: return DEFAULT

            if (parts.size != 2) return DEFAULT

            val value = parts[0].toIntOrNull() ?: return DEFAULT
            val unit = RecentUnit.values().firstOrNull { it.name == parts[1] } ?: return DEFAULT

            return if (value <= 0) ALL else RecentWindow(value.coerceAtMost(MAX_VALUE), unit)
        }
    }
}

/**
 * Треки, добавленные в пределах периода, сначала самые новые. [dateAddedSeconds] — дата в секундах,
 * как в MediaStore; нулевая дата (неизвестна) в периодные выборки не попадает, но при «Всё время» остаётся в конце.
 */
internal fun <T> filterRecent(
    items: List<T>,
    nowMs: Long,
    window: RecentWindow,
    dateAddedSeconds: (T) -> Long
): List<T> {
    val sorted = sortByKey(items) { -dateAddedSeconds(it) }

    if (window.isAll) return sorted

    val threshold = nowMs - window.durationMs

    return sorted.filter { item ->
        val added = dateAddedSeconds(item)

        added > 0L && added * 1000L >= threshold
    }
}
