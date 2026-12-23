package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Импорт и экспорт плейлистов в M3U/M3U8 (разбор и сопоставление — в M3u.kt).

private const val MAX_M3U_BYTES = 8 * 1024 * 1024

private class M3uImport(val name: String, val total: Int, val resolution: M3uResolution)

private fun AudioTrack.toM3uCandidate() = M3uCandidate(id, fileName, relativeDir, title, artist, duration)

/** Читает M3U/M3U8, находит треки в библиотеке и создаёт из них новый плейлист. */
internal fun NocturneViewModel.importM3uFrom(context: Context, uri: Uri) {
    val library = audioTracks.map { it.toM3uCandidate() }

    coroutineScope.launch {
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Файл недоступен")

                check(bytes.size <= MAX_M3U_BYTES) { "Файл слишком большой" }

                val playlist = M3u.parse(LyricsFolder.decodeLrc(bytes))
                val fileTitle = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?.substringBeforeLast('.')

                val name = playlist.name ?: fileTitle?.takeIf { it.isNotBlank() } ?: "Импорт M3U"

                M3uImport(name, playlist.entries.size, M3u.resolve(playlist.entries, library))
            }
        }

        val import = outcome.getOrNull()

        when {
            import == null -> {
                Diagnostics.event("M3U: ошибка чтения (${outcome.exceptionOrNull()?.javaClass?.simpleName})")
                Toast.makeText(context, "Не удалось прочитать плейлист", Toast.LENGTH_LONG).show()
            }

            import.total == 0 -> Toast.makeText(context, "В файле нет треков", Toast.LENGTH_LONG).show()

            import.resolution.ids.isEmpty() ->
                Toast.makeText(context, "Ни один из ${import.total} треков не найден в библиотеке", Toast.LENGTH_LONG).show()

            else -> {
                val created = playlistRepository.createPlaylist(import.name)

                playlistRepository.addTracks(created.id, import.resolution.ids)
                userPlaylists = playlistRepository.getPlaylists()

                val missing = import.resolution.unmatched.size
                val message = "Плейлист «${created.name}»: ${import.resolution.ids.distinct().size} из ${import.total}" +
                    if (missing > 0) ", не найдено: $missing" else ""

                Diagnostics.event("M3U: импорт, найдено ${import.resolution.ids.size} из ${import.total}")
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Записывает плейлист [NocturneViewModel.m3uExportTargetId] в выбранный файл (пути — от корня внутренней памяти). */
@Suppress("DEPRECATION")
internal fun NocturneViewModel.exportM3uTo(context: Context, uri: Uri) {
    val playlist = userPlaylists.firstOrNull { it.id == m3uExportTargetId }

    m3uExportTargetId = null

    if (playlist == null) return

    val items = playlist.trackIds.mapNotNull { libraryTrackById[it] }.map {
        M3uExportItem(it.relativeDir, it.fileName, it.title, it.artist, it.duration)
    }
    val root = Environment.getExternalStorageDirectory().absolutePath + "/"

    coroutineScope.launch {
        val written = withContext(Dispatchers.IO) {
            runCatching {
                val text = M3u.build(playlist.name, items, root)

                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("Файл недоступен для записи")
            }
        }

        if (written.isFailure) Diagnostics.event("M3U: ошибка записи (${written.exceptionOrNull()?.javaClass?.simpleName})")

        val message = if (written.isSuccess) "Плейлист сохранён: ${items.count { it.fileName.isNotEmpty() }} треков" else "Не удалось сохранить плейлист"

        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
