package com.shadow.nocturne

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class TrackFileInfo(
    val sizeBytes: Long? = null,
    val mimeType: String? = null,
    val dateAddedSeconds: Long? = null,
    val dateModifiedSeconds: Long? = null
)

internal fun readTrackFileInfo(
    context: android.content.Context,
    uri: Uri
): TrackFileInfo {
    val projection = arrayOf(
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.DATE_MODIFIED
    )
    return try {
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use TrackFileInfo()
            fun longValue(column: String): Long? {
                val index = cursor.getColumnIndex(column)
                return if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
            }
            fun stringValue(column: String): String? {
                val index = cursor.getColumnIndex(column)
                return if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
            }
            TrackFileInfo(
                sizeBytes = longValue(MediaStore.MediaColumns.SIZE),
                mimeType = stringValue(MediaStore.MediaColumns.MIME_TYPE),
                dateAddedSeconds = longValue(MediaStore.MediaColumns.DATE_ADDED),
                dateModifiedSeconds = longValue(MediaStore.MediaColumns.DATE_MODIFIED)
            )
        } ?: TrackFileInfo()
    } catch (_: Exception) {
        TrackFileInfo()
    }
}

internal fun formatFileSize(size: Long?): String {
    if (size == null || size < 0L) return "Неизвестно"
    val kb = size / 1024.0
    return when {
        size < 1024L -> "$size Б"
        kb < 1024.0 -> String.format(Locale.getDefault(), "%.1f КБ", kb)
        else -> String.format(Locale.getDefault(), "%.2f МБ", kb / 1024.0)
    }
}

internal fun formatMediaDate(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return "Неизвестно"
    return try {
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(seconds * 1000L))
    } catch (_: Exception) {
        "Неизвестно"
    }
}

@Composable
internal fun TrackInfoLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = SecondaryText, fontSize = 12.sp)
        Text(value.ifBlank { "Неизвестно" }, color = MainText, fontSize = 14.sp)
    }
}

// Кодировка для тегов с пометкой ISO-8859-1, которые не читаются как UTF-8: в русскоязычных
// библиотеках это почти всегда windows-1251.
internal fun legacyLyricsCharset(): java.nio.charset.Charset =
    when (Locale.getDefault().language) {
        "ru", "uk", "be", "bg", "kk", "sr", "mk" -> LyricsParser.WINDOWS_1251
        else -> Charsets.ISO_8859_1
    }

// Последние найденные тексты: при листании страниц и смене трека файл не перечитывается.
// Пустая строка — «текста в файле нет».
private val lyricsCache = android.util.LruCache<String, String>(24)
private val syncedLyricsCache = android.util.LruCache<String, String>(24)

internal fun readEmbeddedLyrics(context: android.content.Context, uri: Uri, preferSynced: Boolean = false): String? {
    val key = uri.toString()
    val cache = if (preferSynced) syncedLyricsCache else lyricsCache

    cache.get(key)?.let { return it.ifEmpty { null } }

    return try {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            if (preferSynced) {
                LyricsParser.parsePreferSynced(input, legacyLyricsCharset())
            } else {
                LyricsParser.parse(input, legacyLyricsCharset())
            }
        }

        cache.put(key, text.orEmpty())
        text
    } catch (error: Exception) {
        Log.d("Nocturne", "Не удалось прочитать встроенный текст песни", error)
        null
    }
}

internal fun readTrackYear(context: android.content.Context, uri: Uri): Int? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull()
    } catch (_: Exception) {
        null
    } finally {
        try { retriever.release() } catch (_: Exception) { }
    }
}

internal fun loadNocturneGenreMap(context: android.content.Context): Map<Long, String> {
    return MusicRepository(context).getGenreMap()
}
