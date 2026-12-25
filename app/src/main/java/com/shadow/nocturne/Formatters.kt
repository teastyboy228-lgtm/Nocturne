package com.shadow.nocturne

import java.util.Locale

// Форматирование чисел и времени для интерфейса. Без зависимостей от Android.

/** «1 трек», «2 трека», «5 треков», «11 треков», «21 трек». */
internal fun formatRussianTrackCount(count: Int): String = russianPlural(count, "трек", "трека", "треков")

/** Подпись над списком групп библиотеки: «773 исполнителя», «17 жанров». */
internal fun groupCountLabel(section: String, count: Int): String = when (section) {
    "Исполнитель" -> russianPlural(count, "исполнитель", "исполнителя", "исполнителей")
    "Альбом" -> russianPlural(count, "альбом", "альбома", "альбомов")
    "Жанры" -> russianPlural(count, "жанр", "жанра", "жанров")
    else -> russianPlural(count, "год", "года", "лет")
}

/** «1 час», «2 часа», «5 часов» — для любых слов с тремя формами. */
internal fun russianPlural(count: Int, one: String, few: String, many: String): String {
    val lastTwo = count % 100
    val word = when {
        lastTwo in 11..14 -> many
        count % 10 == 1 -> one
        count % 10 in 2..4 -> few
        else -> many
    }

    return "$count $word"
}

/** Длительность трека: «3:05». */
internal fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60

    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

/** Суммарная длительность: «45 мин» или «2 ч 14 мин». */
internal fun formatTotalDuration(totalMs: Long): String {
    val totalMinutes = (totalMs / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60

    return if (hours > 0) "$hours ч $minutes мин" else "${totalMinutes.coerceAtLeast(1)} мин"
}
