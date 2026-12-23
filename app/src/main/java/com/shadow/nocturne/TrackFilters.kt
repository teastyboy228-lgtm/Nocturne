package com.shadow.nocturne

/**
 * Чистые (без Android-зависимостей) правила отбора музыкальных файлов.
 * Вынесены отдельно, чтобы их можно было проверить обычными unit-тестами.
 */
object TrackFilters {
    const val MIN_DURATION_MS = 30_000L

    // Сравниваем имена папок целиком, а не подстроки пути:
    // так «Live Recordings» не считается папкой записей.
    private val excludedFolderNames = setOf(
        "recordings",
        "recorders",
        "voice recordings",
        "call recordings",
        "callrecordings",
        "voicenotes",
        "voice notes",
        "voice_messages",
        "voicemessages",
        "whatsapp voice notes"
    )

    private val allowedMimeTypes = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/vnd.wave",
        "audio/flac",
        "audio/x-flac",
        "audio/mp4",
        "audio/x-m4a",
        "audio/mp4a-latm",
        "audio/aac",
        "audio/ogg",
        "application/ogg",
        "audio/vorbis",
        "audio/opus",
        "audio/x-ms-wma",
        "audio/aiff",
        "audio/x-aiff"
    )

    fun isTooShort(durationMs: Long): Boolean = durationMs < MIN_DURATION_MS

    fun isExcludedFolder(relativePath: String?): Boolean {
        if (relativePath.isNullOrBlank()) return false

        return relativePath
            .lowercase()
            .split('/', '\\')
            .any { segment -> segment.trim() in excludedFolderNames }
    }

    fun isAllowedMimeType(mimeType: String?): Boolean {
        return mimeType != null && mimeType.lowercase() in allowedMimeTypes
    }
}
