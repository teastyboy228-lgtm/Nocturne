package com.shadow.nocturne

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import android.util.Log

class MusicRepository(context: Context) {
    private val contentResolver: ContentResolver =
        context.applicationContext.contentResolver

    fun getAudioTracks(minDurationMs: Long = TrackFilters.MIN_DURATION_MS): List<AudioTrack> {
        val tracks = mutableListOf<AudioTrack>()

        val collection =
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME
        )

        val selection =
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"

        val sortOrder =
            "${MediaStore.Audio.Media.TITLE} ASC"

        contentResolver.query(
            collection,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->

            val idColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media._ID
                )

            val titleColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.TITLE
                )

            val artistColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.ARTIST
                )

            val albumColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.ALBUM
                )

            val durationColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.DURATION
                )

            val pathColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.RELATIVE_PATH
                )

            val mimeTypeColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.MIME_TYPE
                )

            val dateAddedColumn =
                cursor.getColumnIndexOrThrow(
                    MediaStore.Audio.Media.DATE_ADDED
                )

            val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val trackColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)

                val title =
                    cursor.getString(titleColumn)
                        ?: "Unknown title"

                val artist =
                    cursor.getString(artistColumn)
                        ?: "Unknown artist"

                val album =
                    cursor.getString(albumColumn)
                        ?: "Unknown album"

                val duration =
                    cursor.getLong(durationColumn)

                val relativeDir = cursor.getString(pathColumn) ?: ""
                val relativePath = relativeDir.lowercase()

                val mimeType =
                    cursor.getString(mimeTypeColumn)?.lowercase() ?: ""

// Не показываем слишком короткие звуковые файлы.
                if (duration < minDurationMs) continue

                // Исключаем типичные папки записей и голосовых сообщений.
                if (TrackFilters.isExcludedFolder(relativePath)) continue

                // Оставляем аудиофайлы с известными музыкальными MIME-типами.
                if (!TrackFilters.isAllowedMimeType(mimeType)) continue

                val uri = ContentUris.withAppendedId(
                    collection,
                    id
                )
                val (disc, trackNo) = splitTrackNumber(cursor.getInt(trackColumn))

                tracks.add(
                    AudioTrack(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        uri = uri,
                        duration = duration,
                        folderPath = relativePath,
                        dateAdded = cursor.getLong(dateAddedColumn),
                        year = cursor.getInt(yearColumn),
                        trackNumber = trackNo,
                        discNumber = disc,
                        sizeBytes = cursor.getLong(sizeColumn),
                        mimeType = mimeType,
                        fileName = cursor.getString(nameColumn) ?: "",
                        relativeDir = relativeDir
                    )
                )
            }
        }

        return tracks
    }

    // Жанры всех треков одним запросом (MediaStore.Audio.Media.GENRE доступен с API 30, у нас minSdk 31).
    fun getGenreMap(): Map<Long, String> {
        val result = mutableMapOf<Long, String>()

        try {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.GENRE
                ),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val genreColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.GENRE)

                while (cursor.moveToNext()) {
                    val genre = cursor.getString(genreColumn)?.trim().orEmpty()
                    if (genre.isNotBlank()) {
                        result[cursor.getLong(idColumn)] = genre
                    }
                }
            }
        } catch (error: Exception) {
            Log.w("Nocturne", "Не удалось прочитать жанры медиатеки", error)
        }

        return result
    }
}
