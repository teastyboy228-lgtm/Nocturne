package com.shadow.nocturne

import java.util.Locale
import kotlin.math.abs

/** Отпечаток трека для переноса данных между устройствами: идентификаторы MediaStore там другие. */
internal class TrackSig(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long
)

internal fun AudioTrack.toSig() = TrackSig(id, title, artist, album, duration, sizeBytes)

/**
 * Сопоставляет треки из резервной копии с библиотекой. Порядок проверок: тот же идентификатор с тем же
 * названием и длительностью; тот же размер файла и длительность; то же название, исполнитель и длительность.
 * Неоднозначное совпадение не принимается: лучше потерять трек, чем подставить чужой.
 */
internal class TrackMatcher(library: List<TrackSig>) {
    private val byId = library.associateBy { it.id }
    private val bySize = library.filter { it.sizeBytes > 0L }.groupBy { it.sizeBytes }
    private val byName = library.groupBy { nameKey(it.title, it.artist) }

    fun match(sig: TrackSig): Long? {
        byId[sig.id]?.let { candidate ->
            if (normalize(candidate.title) == normalize(sig.title) && closeDuration(candidate, sig)) return candidate.id
        }

        if (sig.sizeBytes > 0L) {
            bySize[sig.sizeBytes]
                ?.filter { closeDuration(it, sig) }
                ?.singleOrNull()
                ?.let { return it.id }
        }

        return byName[nameKey(sig.title, sig.artist)]
            ?.filter { closeDuration(it, sig) }
            ?.singleOrNull()
            ?.id
    }

    private fun closeDuration(a: TrackSig, b: TrackSig): Boolean = abs(a.durationMs - b.durationMs) <= DURATION_TOLERANCE_MS

    private companion object {
        const val DURATION_TOLERANCE_MS = 2_000L

        fun normalize(text: String): String = text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

        fun nameKey(title: String, artist: String): String = normalize(title) + "|" + normalize(artist)
    }
}
