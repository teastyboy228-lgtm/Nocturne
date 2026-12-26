package com.shadow.nocturne

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.kyant.taglib.TagLib
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Запись тегов в сам файл (TagLib). Разрешение на файл получают заранее через `MediaStore.createWriteRequest`.
 * Перед записью делается копия; если после записи файл не читается или поля не те, копия возвращается на место.
 */
internal object TagWriter {
    /** true — записано и проверено. Вызывать вне главного потока. */
    fun write(context: Context, track: AudioTrack, fields: TagFields): Boolean {
        val resolver = context.contentResolver
        val backup = File(context.cacheDir, "tag_backup_${track.id}")

        fun <T> withFd(mode: String, block: (() -> Int) -> T): T =
            resolver.openFileDescriptor(track.uri, mode)!!.use { file -> block { file.dup().detachFd() } }

        return try {
            resolver.openInputStream(track.uri)!!.use { input -> backup.outputStream().use { input.copyTo(it) } }

            val ok = runCatching {
                withFd("rw") { fd ->
                    val before = TagLib.getMetadata(fd(), false) ?: return@withFd false
                    val length = TagLib.getAudioProperties(fd())?.length ?: return@withFd false

                    if (!TagLib.savePropertyMap(fd(), fields.mergeInto(before.propertyMap))) return@withFd false

                    val after = TagLib.getMetadata(fd(), false) ?: return@withFd false
                    val newLength = TagLib.getAudioProperties(fd())?.length ?: return@withFd false

                    fields.matches(after.propertyMap) && abs(newLength - length) <= 1000
                }
            }.getOrDefault(false)

            if (!ok) restore(context, track, backup)
            backup.delete()
            ok
        } catch (_: Exception) {
            // Копию, которую не удалось вернуть, не удаляем: это единственный целый файл.
            false
        }
    }

    private fun restore(context: Context, track: AudioTrack, backup: File) {
        context.contentResolver.openOutputStream(track.uri, "wt")!!.use { output ->
            backup.inputStream().use { it.copyTo(output) }
        }
    }

    /** Ждёт, пока MediaStore перечитает изменённые файлы. */
    suspend fun rescan(context: Context, tracks: List<AudioTrack>) = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory().path
        val paths = tracks.filter { it.fileName.isNotBlank() }.map { "$root/${it.relativeDir}${it.fileName}" }

        if (paths.isNotEmpty()) {
            withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine { continuation ->
                    var left = paths.size

                    MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                        if (--left == 0) continuation.resume(Unit)
                    }
                }
            }
        }
    }
}

/** Одинаковые поля во все выбранные файлы. */
internal suspend fun NocturneViewModel.writeTags(tracks: List<AudioTrack>, fields: TagFields) {
    writeTags(tracks.map { it to fields })
}

/** Записывает поля в файлы; у записанных треков убирает правки приложения, чтобы показывались значения из файла. */
internal suspend fun NocturneViewModel.writeTags(edits: List<Pair<AudioTrack, TagFields>>) {
    // Играющий файл не переписываем: звук может сбиться.
    val playing = if (isPlaying) currentTrack?.id else null
    val written = withContext(Dispatchers.IO) {
        edits.filter { (track, fields) -> track.id != playing && TagWriter.write(context, track, fields) }
    }

    if (written.isNotEmpty()) {
        val merged = LinkedHashMap(metadataOverrides)

        written.forEach { (track, fields) ->
            val old = merged[track.id] ?: return@forEach
            val next = MetaOverride(
                title = old.title.takeIf { fields.title.isNullOrBlank() },
                artist = old.artist.takeIf { fields.artist.isNullOrBlank() },
                album = old.album.takeIf { fields.album.isNullOrBlank() },
                year = old.year.takeIf { fields.year.isNullOrBlank() },
                trackNumber = old.trackNumber.takeIf { fields.track.isNullOrBlank() },
                discNumber = old.discNumber.takeIf { fields.disc.isNullOrBlank() }
            )

            if (next == MetaOverride()) merged.remove(track.id) else merged[track.id] = next
        }

        OnlineGenres.forget(context, written.filter { !it.second.genre.isNullOrBlank() }.map { it.first.id })
        TagWriter.rescan(context, written.map { it.first })
        saveOverrides(merged)
    }

    val skipped = edits.size - written.size
    toast(
        if (skipped == 0) "Записано в файлы: ${written.size}"
        else "Записано: ${written.size}, не записано: $skipped" +
            if (edits.any { it.first.id == playing }) " (играющий трек поставьте на паузу)" else ""
    )
}

/** Сохраняет правки приложения и перечитывает библиотеку. */
internal suspend fun NocturneViewModel.saveOverrides(overrides: Map<Long, MetaOverride>) {
    metadataOverrides = overrides
    withContext(Dispatchers.IO) { metadataOverrideStore.save(overrides) }
    lastRawTracks = null
    loadAudioTracks()
    metadataSuggestions = null
}
