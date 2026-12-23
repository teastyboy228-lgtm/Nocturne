package com.shadow.nocturne

import java.security.MessageDigest

/**
 * Ключ кэша загруженного текста. Не зависит от id в MediaStore (он меняется при переиндексации) и от правок
 * названия и исполнителя в приложении: файл узнаётся по размеру и точной длительности. Если размер неизвестен,
 * ключ строится из исполнителя, названия и длительности в секундах.
 */
internal object LyricsKey {
    private val noise = Regex("[^\\p{L}\\p{N}]+")

    private fun norm(text: String) = text.lowercase().replace('ё', 'е').replace(noise, " ").trim()

    fun of(sizeBytes: Long, durationMs: Long, artist: String, title: String): String {
        val source = if (sizeBytes > 0L) {
            "f|$sizeBytes|$durationMs"
        } else {
            "t|${norm(artist)}|${norm(title)}|${durationMs / 1000}"
        }
        val digest = MessageDigest.getInstance("SHA-1").digest(source.toByteArray(Charsets.UTF_8))

        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    fun of(track: AudioTrack) = of(track.sizeBytes, track.duration, track.artist, track.title)
}

/**
 * Из найденных текстов выбирает лучший: синхронный важнее обычного, где бы он ни лежал. При равенстве
 * побеждает тот, что стоит раньше в списке (папка .lrc, затем загруженный, затем теги файла).
 */
internal fun chooseLyrics(candidates: List<TrackLyrics?>): TrackLyrics? =
    candidates.firstOrNull { it != null && !it.synced.isNullOrEmpty() }
        ?: candidates.firstOrNull { it != null && !it.isEmpty }

/** Сколько помнить, что текст не нашёлся: повторять запросы к тем же источникам раньше нет смысла. */
internal object MissPolicy {
    const val TTL_MS = 30L * 24 * 3600 * 1000

    /** [markedAt] — время записи о неудаче (0 — записи нет). */
    fun fresh(markedAt: Long, now: Long) = markedAt > 0L && now - markedAt in 0 until TTL_MS

    /**
     * Неудача считается окончательной, если большинство источников ответило. Если больше половины источников
     * не отвечали (нет сети, сервер недоступен), «не найдено» не запоминается.
     */
    fun conclusive(failures: Int, asked: Int) = asked > 0 && failures * 2 < asked
}
