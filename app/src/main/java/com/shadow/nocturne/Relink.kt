package com.shadow.nocturne

import java.util.Locale
import kotlin.math.abs

/*
 * Перепривязка данных после переиндексации MediaStore. Здесь только расчёт (без Android), чтобы его проверяли тесты.
 * Запоминается отпечаток каждого виденного трека. Если под id с данными трека больше нет (или под ним уже другой),
 * он ищется по отпечатку среди новых и изменившихся записей библиотеки.
 */

private fun norm(text: String) = text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

// Тот же трек под тем же id: длительность совпала и не изменилось хотя бы название или размер (правка тегов).
private fun sameTrack(a: TrackSig, b: TrackSig) =
    abs(a.durationMs - b.durationMs) <= 2_000L && (a.sizeBytes == b.sizeBytes || norm(a.title) == norm(b.title))

/** Переезды «старый id → новый». Только для [dataIds]; неоднозначные совпадения пропускаются. */
internal fun planRelink(known: Map<Long, TrackSig>, library: List<TrackSig>, dataIds: Set<Long>): Map<Long, Long> {
    val current = library.associateBy { it.id }
    // Записи, которые не менялись, в цели не годятся: иначе при отключённой карте памяти данные уехали бы на копию.
    val fresh = library.filter { track -> known[track.id]?.let { !sameTrack(it, track) } ?: true }
    if (fresh.isEmpty()) return emptyMap()
    val matcher = TrackMatcher(fresh)
    val moves = HashMap<Long, Long>()

    for (id in dataIds) {
        val old = known[id] ?: continue
        if (current[id]?.let { sameTrack(old, it) } == true) continue
        val target = matcher.match(old) ?: continue
        if (target != id) moves[id] = target
    }

    // Два старых трека претендуют на один новый: не переносим ни один.
    val contested = moves.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return moves.filterValues { it !in contested }
}

/** Новые отпечатки. Пропавшие треки и неопознанные подмены с данными сохраняют прежний отпечаток. */
internal fun updateKnown(
    known: Map<Long, TrackSig>,
    library: List<TrackSig>,
    dataIds: Set<Long>,
    moves: Map<Long, Long>
): Map<Long, TrackSig> {
    val result = HashMap(known)
    moves.keys.forEach { result.remove(it) }
    for (track in library) {
        val old = result[track.id]
        if (old != null && track.id in dataIds && !sameTrack(old, track)) continue
        result[track.id] = track
    }
    return result
}

/** Переносит ключи. Если на новом id уже что-то есть, значения объединяет [merge] (по умолчанию остаётся имеющееся). */
internal fun <V> remapKeys(map: Map<Long, V>, moves: Map<Long, Long>, merge: (V, V) -> V = { kept, _ -> kept }): Map<Long, V> {
    val result = LinkedHashMap<Long, V>()
    map.forEach { (id, value) -> if (id !in moves) result[id] = value }
    map.forEach { (id, value) ->
        val target = moves[id] ?: return@forEach
        result[target] = result[target]?.let { merge(it, value) } ?: value
    }
    return result
}

internal fun remapIds(ids: List<Long>, moves: Map<Long, Long>): List<Long> = ids.map { moves[it] ?: it }

internal fun encodeKnown(known: Map<Long, TrackSig>): String = known.values.joinToString("\n") { s ->
    listOf(s.id, s.durationMs, s.sizeBytes, s.title.oneLine(), s.artist.oneLine(), s.album.oneLine()).joinToString("\t")
}

internal fun decodeKnown(text: String): Map<Long, TrackSig> = text.split('\n').mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 6) return@mapNotNull null
    val id = p[0].toLongOrNull() ?: return@mapNotNull null
    id to TrackSig(id, p[3], p[4], p[5], p[1].toLongOrNull() ?: 0L, p[2].toLongOrNull() ?: 0L)
}.toMap()

private fun String.oneLine() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
