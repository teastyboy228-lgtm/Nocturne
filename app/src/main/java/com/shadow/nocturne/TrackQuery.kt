package com.shadow.nocturne

import java.util.Locale

/**
 * Поиск по нескольким полям: без учёта регистра, пробелы по краям запроса игнорируются.
 * Пустой запрос подходит любому треку.
 */
internal fun matchesQuery(query: String, vararg fields: String?): Boolean {
    val text = query.trim()

    if (text.isEmpty()) return true

    return fields.any { field -> field != null && field.contains(text, ignoreCase = true) }
}

/** Строка для быстрого поиска: поля в нижнем регистре через разделитель, чтобы запрос не склеивал соседние поля. */
internal fun buildSearchKey(vararg fields: String?): String {
    return fields.joinToString("\u0001") { (it ?: "").lowercase(Locale.ROOT) }
}

/**
 * Подготовленный поисковый запрос: обрезается и приводится к нижнему регистру один раз,
 * после чего каждая проверка — обычный поиск подстроки по готовой строке-ключу.
 */
internal class SearchQuery(raw: String) {
    val text: String = raw.trim().lowercase(Locale.ROOT)
    val isEmpty: Boolean get() = text.isEmpty()

    fun matches(key: String): Boolean = text.isEmpty() || key.contains(text)
}

/** Поисковые строки для всей библиотеки (id трека → ключ). Тяжёлая операция: вызывать вне главного потока. */
internal fun buildTrackSearchKeys(tracks: List<AudioTrack>): Map<Long, String> {
    val keys = HashMap<Long, String>(tracks.size * 2)

    tracks.forEach { keys[it.id] = buildSearchKey(it.title, it.artist, it.album) }

    return keys
}
