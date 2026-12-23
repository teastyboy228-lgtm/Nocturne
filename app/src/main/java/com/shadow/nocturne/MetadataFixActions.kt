package com.shadow.nocturne

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Сканирует библиотеку и собирает предложения по метаданным (всё локально, без сети). */
internal suspend fun NocturneViewModel.scanMetadata() {
    val tracks = audioTracks
    val names = withContext(Dispatchers.IO) { loadAudioFileNames(context) }

    metadataSuggestions = withContext(Dispatchers.Default) {
        MetadataGuesser.suggestAll(
            tracks.map { track ->
                MetaInput(
                    id = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    folder = track.folderPath,
                    fileName = names[track.id].orEmpty()
                )
            }
        )
    }
}

/** Применяет выбранные предложения: сохраняет исправления и пересобирает библиотеку. */
internal suspend fun NocturneViewModel.applyMetadataSuggestions(accepted: List<MetaSuggestion>) {
    if (accepted.isEmpty()) return

    val merged = MetadataGuesser.mergeOverrides(metadataOverrides, accepted)

    metadataOverrides = merged
    withContext(Dispatchers.IO) { metadataOverrideStore.save(merged) }

    // Принятые предложения убираем из списка; библиотека пересобирается с новыми значениями.
    val acceptedIds = accepted.mapTo(HashSet()) { it.id }

    metadataSuggestions = metadataSuggestions?.filter { it.id !in acceptedIds }
    lastRawTracks = null
    loadAudioTracks()
}

/** Отменяет все сохранённые исправления; теги файлов не менялись, поэтому всё возвращается как было. */
internal suspend fun NocturneViewModel.resetMetadataOverrides() {
    metadataOverrides = emptyMap()
    withContext(Dispatchers.IO) { metadataOverrideStore.save(emptyMap()) }
    lastRawTracks = null
    loadAudioTracks()
    scanMetadata()
}
