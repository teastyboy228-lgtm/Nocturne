package com.shadow.nocturne

import android.content.Context
import android.provider.MediaStore
import java.io.File

/** Исправления метаданных поверх MediaStore (`files/metadata_overrides.txt`). Теги самих файлов не меняются. */
internal class MetadataOverrideStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "metadata_overrides.txt")

    fun load(): Map<Long, MetaOverride> = try {
        if (file.exists()) MetadataGuesser.decodeOverrides(file.readText()) else emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    fun save(map: Map<Long, MetaOverride>) {
        try {
            val temp = File(file.parentFile, "metadata_overrides.tmp")

            temp.writeText(MetadataGuesser.encodeOverrides(map))

            if (!temp.renameTo(file)) {
                file.writeText(MetadataGuesser.encodeOverrides(map))
                temp.delete()
            }
        } catch (_: Exception) {
            // Не сохранилось: исправления пропадут после перезапуска, теги файлов не затронуты.
        }
    }
}

/** Имена файлов всех аудио (id → «track.mp3»): в AudioTrack их нет, а для разбора имени они нужны. */
internal fun loadAudioFileNames(context: Context): Map<Long, String> {
    val names = HashMap<Long, String>()

    try {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)

            while (cursor.moveToNext()) {
                names[cursor.getLong(idColumn)] = cursor.getString(nameColumn).orEmpty()
            }
        }
    } catch (_: Exception) {
        // Без имён файлов остаются подсказки по папкам и по самим тегам.
    }

    return names
}
