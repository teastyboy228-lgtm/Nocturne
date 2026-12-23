package com.shadow.nocturne

import android.content.Context
import android.util.LruCache

/** Текст песни трека: обычный и/или синхронный (со временем строк). */
internal class TrackLyrics(val plain: String?, val synced: List<LrcLine>?) {
    val isEmpty: Boolean get() = plain.isNullOrBlank() && synced.isNullOrEmpty()
}

private val lyricsResultCache = LruCache<Long, TrackLyrics>(24)

internal fun forgetLyrics(trackId: Long) {
    synchronized(lyricsResultCache) { lyricsResultCache.remove(trackId) }
}

internal fun clearLyricsCache() {
    synchronized(lyricsResultCache) { lyricsResultCache.evictAll() }
    LyricsIndex.rescan()
}

/** Разбор текста: LRC превращается в синхронный, всё остальное остаётся обычным текстом. */
internal fun lyricsFromText(text: String?): TrackLyrics? {
    if (text.isNullOrBlank()) return null

    val synced = LrcParser.parse(text)

    return if (synced != null) TrackLyrics(plain = null, synced = synced) else TrackLyrics(plain = text, synced = null)
}

/**
 * Находит текст песни. Источники: файл `.lrc` из выбранной папки, загруженный из интернета, теги файла (USLT с
 * метками LRC, SYLT). Побеждает синхронный текст, при равенстве тот, что раньше в этом списке. Вызывать из
 * фонового потока.
 */
internal fun loadTrackLyrics(context: Context, track: AudioTrack): TrackLyrics {
    synchronized(lyricsResultCache) { lyricsResultCache.get(track.id) }?.let { return it }

    val fromFile = LyricsFolder.findLyrics(context, track)?.let(::lyricsFromText)
    val online = OnlineLyrics.saved(context, track)?.let(::lyricsFromText)
    // Теги файла читаются, только если выше нет синхронного текста: чтение файла дороже.
    val needEmbedded = listOf(fromFile, online).none { !it?.synced.isNullOrEmpty() }
    val embedded = if (needEmbedded) lyricsFromText(readEmbeddedLyrics(context, track.uri, preferSynced = true)) else null
    // Синхронный текст важнее обычного, откуда бы он ни был; при равенстве порядок: папка .lrc, загруженный, теги.
    val result = chooseLyrics(listOf(fromFile, online, embedded)) ?: TrackLyrics(null, null)

    synchronized(lyricsResultCache) { lyricsResultCache.put(track.id, result) }

    return result
}
