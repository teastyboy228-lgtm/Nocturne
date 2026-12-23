package com.shadow.nocturne

import java.util.Locale

/**
 * Чистая логика вкладки «Библиотека» (без Android, покрыта тестами `LibraryModelTest`):
 * подписи «неизвестных» тегов, буквы для быстрой навигации, фильтры, формат файла, номера треков,
 * поиск дубликатов.
 */

internal const val UNKNOWN_ARTIST_LABEL = "Неизвестный исполнитель"
internal const val NO_ALBUM_LABEL = "Без альбома"
internal const val NO_GENRE_LABEL = "Жанр не указан"
internal const val NO_YEAR_LABEL = "Год не указан"

private val unknownTagValues = setOf(
    "", "<unknown>", "unknown", "unknown artist", "unknown album",
    "неизвестный исполнитель", "неизвестный альбом", "без альбома"
)

internal fun isUnknownTag(value: String?): Boolean =
    value == null || value.trim().lowercase(Locale.ROOT) in unknownTagValues

internal fun artistLabel(raw: String): String = if (isUnknownTag(raw)) UNKNOWN_ARTIST_LABEL else raw.trim()

internal fun albumLabel(raw: String): String = if (isUnknownTag(raw)) NO_ALBUM_LABEL else raw.trim()

internal fun yearLabel(year: Int): String = if (year in 1000..3000) year.toString() else NO_YEAR_LABEL

/** Десятилетие: 1994 -> «1990-е». */
internal fun decadeLabel(year: Int): String = if (year in 1000..3000) "${year / 10 * 10}-е" else NO_YEAR_LABEL

/** Буква для быстрой навигации: первая буква имени в верхнем регистре или «#» для цифр и знаков. */
internal fun letterOf(name: String): Char {
    val first = name.trim().firstOrNull() ?: return '#'
    val upper = first.uppercaseChar()

    return if (upper.isLetter()) (if (upper == 'Ё') 'Е' else upper) else '#'
}

/** Номер диска и трека из MediaStore.TRACK: 2005 — диск 2, трек 5. */
internal fun splitTrackNumber(raw: Int): Pair<Int, Int> {
    if (raw <= 0) return 0 to 0

    return if (raw >= 1000) (raw / 1000) to (raw % 1000) else 0 to raw
}

/** Короткое название формата по MIME-типу: «MP3», «FLAC»... */
internal fun formatLabelFromMime(mime: String): String {
    val m = mime.lowercase(Locale.ROOT)

    return when {
        m.contains("mpeg") || m.contains("mp3") -> "MP3"
        m.contains("flac") -> "FLAC"
        m.contains("opus") -> "Opus"
        m.contains("ogg") || m.contains("vorbis") -> "OGG"
        m.contains("mp4") || m.contains("m4a") || m.contains("mp4a") -> "M4A"
        m.contains("aac") -> "AAC"
        m.contains("wav") || m.contains("wave") -> "WAV"
        m.contains("wma") -> "WMA"
        m.contains("aiff") -> "AIFF"
        else -> "Другое"
    }
}

/** Всё, что нужно фильтру о треке; собирается в интерфейсе из AudioTrack. */
data class TrackFacts(
    val favorite: Boolean,
    val plays: Int,
    val addedSec: Long,
    val format: String,
    val durationMs: Long,
    val tagsComplete: Boolean
)

enum class PlaysFilter(val title: String) {
    ANY("Любые"),
    NEVER("Не слушал"),
    OFTEN("Часто (5+)")
}

enum class DurationFilter(val title: String, val fromMs: Long, val toMs: Long) {
    ANY("Любая", 0L, Long.MAX_VALUE),
    SHORT("до 2 мин", 0L, 120_000L),
    MEDIUM("2–5 мин", 120_000L, 300_000L),
    LONG("5–10 мин", 300_000L, 600_000L),
    VERY_LONG("10+ мин", 600_000L, Long.MAX_VALUE)
}

/** Фильтр списка библиотеки. Пустой фильтр пропускает всё. */
data class LibraryFilter(
    val favoritesOnly: Boolean = false,
    val plays: PlaysFilter = PlaysFilter.ANY,
    // Добавлены за последние N дней; 0 — без ограничения.
    val addedDays: Int = 0,
    val formats: Set<String> = emptySet(),
    val duration: DurationFilter = DurationFilter.ANY,
    val incompleteTagsOnly: Boolean = false
) {
    val isActive: Boolean
        get() = this != LibraryFilter()

    val activeCount: Int
        get() = listOf(
            favoritesOnly,
            plays != PlaysFilter.ANY,
            addedDays > 0,
            formats.isNotEmpty(),
            duration != DurationFilter.ANY,
            incompleteTagsOnly
        ).count { it }

    fun matches(facts: TrackFacts, nowSec: Long): Boolean {
        if (favoritesOnly && !facts.favorite) return false

        when (plays) {
            PlaysFilter.NEVER -> if (facts.plays > 0) return false
            PlaysFilter.OFTEN -> if (facts.plays < 5) return false
            PlaysFilter.ANY -> Unit
        }

        if (addedDays > 0 && (facts.addedSec <= 0L || facts.addedSec < nowSec - addedDays * 86_400L)) return false
        if (formats.isNotEmpty() && facts.format !in formats) return false
        if (facts.durationMs < duration.fromMs || facts.durationMs >= duration.toMs) return false
        if (incompleteTagsOnly && facts.tagsComplete) return false

        return true
    }
}

internal val SONG_SORTS = listOf("Название", "Исполнитель", "Альбом", "Длительность", "Дата добавления", "Прослушивания", "Год")
internal val GROUP_SORTS = listOf("Имя", "Треков", "Длительность", "Недавние", "Прослушивания")

/** Ключ для поиска дубликатов: буквы и цифры в нижнем регистре, без знаков и пробелов. */
internal fun duplicateKeyPart(text: String): String =
    text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

/**
 * Группы дубликатов: одинаковые название и исполнитель, длительность различается не более чем на
 * [toleranceMs]. Возвращает только группы из двух и более элементов.
 */
internal fun <T> findDuplicateGroups(
    items: List<T>,
    title: (T) -> String,
    artist: (T) -> String,
    durationMs: (T) -> Long,
    toleranceMs: Long = 2_500L
): List<List<T>> {
    val byKey = LinkedHashMap<String, MutableList<T>>()

    for (item in items) {
        val t = duplicateKeyPart(title(item))

        if (t.isEmpty()) continue

        val a = if (isUnknownTag(artist(item))) "" else duplicateKeyPart(artist(item))

        byKey.getOrPut("$t|$a") { ArrayList() }.add(item)
    }

    val result = ArrayList<List<T>>()

    for (group in byKey.values) {
        if (group.size < 2) continue

        val sorted = group.sortedBy { durationMs(it) }
        var current = ArrayList<T>()

        for (item in sorted) {
            if (current.isNotEmpty() && durationMs(item) - durationMs(current.last()) > toleranceMs) {
                if (current.size > 1) result.add(current)
                current = ArrayList()
            }

            current.add(item)
        }

        if (current.size > 1) result.add(current)
    }

    return result
}

/** Размер файла для подписи: «12,4 МБ», «1,20 ГБ». */
internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"

    val mb = bytes / 1_048_576.0

    return when {
        mb < 1.0 -> String.format(Locale.getDefault(), "%.0f КБ", bytes / 1024.0)
        mb < 1024.0 -> String.format(Locale.getDefault(), "%.1f МБ", mb)
        else -> String.format(Locale.getDefault(), "%.2f ГБ", mb / 1024.0)
    }
}
