package com.shadow.nocturne

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** Расхождение длительностей, при котором файл считается тем же треком библиотеки. */
private const val SAME_DURATION_TOLERANCE_MS = 1_500L

/**
 * Находит в [library] трек, которому соответствует открытый файл, по размеру и длительности.
 * Возвращает трек, только если совпадение единственное: иначе файл играет как отдельный.
 */
internal fun matchLibraryTrack(library: List<AudioTrack>, sizeBytes: Long, durationMs: Long): AudioTrack? {
    if (sizeBytes <= 0L) return null

    return library
        .filter { it.sizeBytes == sizeBytes && (durationMs <= 0L || abs(it.duration - durationMs) <= SAME_DURATION_TOLERANCE_MS) }
        .singleOrNull()
}

/** Отрицательный идентификатор по адресу файла: не пересекается с идентификаторами MediaStore. */
internal fun externalTrackId(uri: Uri): Long = -((uri.toString().hashCode().toLong() and 0x7fffffffL) + 1L)

/** Название из имени файла: без расширения и с пробелами вместо подчёркиваний. */
internal fun titleFromFileName(name: String?): String {
    val base = name?.substringBeforeLast('.', name).orEmpty().replace('_', ' ').trim()

    return base.ifBlank { "Аудиофайл" }
}

private class ExternalFileInfo(val displayName: String?, val sizeBytes: Long)

private fun readFileInfo(context: Context, uri: Uri): ExternalFileInfo {
    when (uri.scheme) {
        "file" -> {
            val file = uri.path?.let(::File)

            return ExternalFileInfo(file?.name, file?.takeIf { it.exists() }?.length() ?: -1L)
        }

        "content" -> {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        val size = if (cursor.isNull(1)) -1L else cursor.getLong(1)

                        return ExternalFileInfo(name, size)
                    }
                }
            }
        }
    }

    return ExternalFileInfo(null, -1L)
}

/** Читает файл или адрес и собирает трек; null — файл не читается или не является аудио. */
private fun resolveExternalTrack(context: Context, uri: Uri, library: List<AudioTrack>): AudioTrack? {
    // Адрес MediaStore: это трек библиотеки.
    if (uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY) {
        val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
        val found = library.firstOrNull { it.id == id }

        if (found != null) return found
    }

    val info = readFileInfo(context, uri)
    val retriever = MediaMetadataRetriever()

    try {
        retriever.setDataSource(context, uri)

        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()

        // Файл без аудиодорожки (картинка, видео без звука) не воспроизводим.
        if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "no") return null

        matchLibraryTrack(library, info.sizeBytes, duration)?.let { return it }

        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()

        return AudioTrack(
            id = externalTrackId(uri),
            title = title.ifBlank { titleFromFileName(info.displayName) },
            artist = artist.ifBlank { "Неизвестный исполнитель" },
            album = album.ifBlank { "Неизвестный альбом" },
            uri = uri,
            duration = duration,
            folderPath = "",
            sizeBytes = info.sizeBytes.coerceAtLeast(0L),
            mimeType = mime
        )
    } catch (_: Exception) {
        return null
    } finally {
        runCatching { retriever.release() }
    }
}

/**
 * Открывает файл из другого приложения («Открыть с помощью»). Если файл есть в библиотеке, играет трек
 * библиотеки (избранное, счётчики и текст работают как обычно); иначе — как отдельный трек.
 */
internal fun NocturneViewModel.openExternalAudio(context: Context, uri: Uri) {
    val library = audioTracks

    coroutineScope.launch {
        val track = withContext(Dispatchers.IO) { resolveExternalTrack(context, uri, library) }

        if (track == null) {
            Toast.makeText(context, "Не удалось открыть этот файл", Toast.LENGTH_SHORT).show()
            Diagnostics.event("Открытие файла из другого приложения: не удалось прочитать $uri")
            return@launch
        }

        if (track.id < 0L && externalTracks.none { it.id == track.id }) {
            externalTracks = externalTracks + track
        }

        Diagnostics.event("Открытие файла из другого приложения: ${if (track.id < 0L) "отдельный трек" else "трек библиотеки"}")
        playPlaylistTrack(listOf(track), 0)
    }
}
