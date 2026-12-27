package com.shadow.nocturne

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.launch

internal fun NocturneViewModel.recordTrackHistory(trackId: Long) {
    val updated = pushHistory(historyTrackIds, trackId)
    historyTrackIds = updated
    historyPreferences.edit().putString("track_ids", updated.joinToString(",")).apply()
}

/** Перемешивание для кнопок «Перемешать»: умное (по выбранному режиму) или обычное — по настройке. */
internal fun NocturneViewModel.smartShuffle(tracks: List<AudioTrack>): List<AudioTrack> {
    val favorites = favoriteTrackIds

    val weights = if (activeShuffleMode == null) emptyMap() else shuffleWeights()

    return MixBuilder.smartOrder(
        tracks,
        { track -> mostPlayedCounts[track.id] ?: 0 },
        { track -> track.id.toString() in favorites },
        activeShuffleMode,
        weightOf = { track -> weights[track.id] ?: 1.0 },
        artistOf = { track -> track.artist.lowercase() },
        albumOf = { track -> if (isUnknownTag(track.album)) "" else track.album },
        jumpOf = if (!PlaybackOptions.smoothGenres) null else genreByTrackId.let { genres ->
            { a: AudioTrack, b: AudioTrack -> GenreGrouping.jump(genres[a.id], genres[b.id]) }
        }
    )
}

/** Собирает новый «Случайный микс»: до 100 случайных треков библиотеки. */
internal fun NocturneViewModel.rebuildRandomMix() {
    randomMixIds = MixBuilder.randomMix(audioTracks.map { it.id.toString() })
}

// Запускаем выбранный трек и добавляем в очередь остальные песни из его папки.
internal fun NocturneViewModel.playTrack(index: Int, useFolderQueue: Boolean = false) {
    val track = audioTracks.getOrNull(index) ?: return

    val tracksToPlay = if (useFolderQueue && selectedFolderPath != null) {
        audioTracks.filter { it.folderPath == selectedFolderPath }
    } else {
        audioTracks
    }

    val startIndex = tracksToPlay.indexOfFirst {
        it.id == track.id
    }

    if (startIndex < 0) return

    selectedTrack = index
    loadedTrackId = track.id

    playbackTracks = tracksToPlay
    Diagnostics.measure("Запуск очереди") { nocturnePlayer.play(tracksToPlay, startIndex) }
    displayedQueueIndices = null
    queueTrackIds = nocturnePlayer.getQueueTrackIds()
    isPlaying = true
}

internal fun NocturneViewModel.playPlaylistTrack(playlistTracks: List<AudioTrack>, index: Int) {
    val track = playlistTracks.getOrNull(index) ?: return
    if (playlistTracks.isEmpty()) return

    selectedTrack = libraryIndexById[track.id] ?: 0
    loadedTrackId = track.id

    playbackTracks = playlistTracks
    Diagnostics.measure("Запуск очереди") { nocturnePlayer.play(playlistTracks, index) }
    displayedQueueIndices = null
    queueTrackIds = nocturnePlayer.getQueueTrackIds()
    isPlaying = true
}

/** Переключает избранное атомарно: направление определяет хранилище, а не состояние экрана. */
internal fun NocturneViewModel.toggleFavorite(track: AudioTrack) {
    Haptics.click()

    coroutineScope.launch {
        favoritesRepository.toggleFavorite(track.id.toString())
    }
}

// Переключение между Play и Pause.
internal fun NocturneViewModel.togglePlayback() {
    val track = currentTrack ?: return

    Haptics.click()

    if (loadedTrackId == track.id) {
        nocturnePlayer.togglePlayback()
        isPlaying = !isPlaying
    } else {
        val tracks = playbackTracks.ifEmpty { audioTracks }
        val index = tracks.indexOfFirst { it.id == track.id }

        if (index >= 0) {
            nocturnePlayer.play(tracks, index)
            displayedQueueIndices = null
            queueTrackIds = nocturnePlayer.getQueueTrackIds()
            selectedTrack = libraryIndexById[track.id] ?: 0
            loadedTrackId = track.id
            isPlaying = true
        }
    }
}

// Переход к следующему треку с зацикливанием списка.
internal fun NocturneViewModel.playNextTrack() {
    Haptics.click()
    nocturnePlayer.next()
}

internal fun NocturneViewModel.playPreviousTrack() {
    if (audioTracks.isEmpty()) return

    Haptics.click()

    // сначала возвращаем текущий трек в начало.
    if (currentPosition > 3000L) {
        nocturnePlayer.seekTo(0L)
        currentPosition = 0L
        return
    }

    // Иначе переключаемся на предыдущий трек.
    nocturnePlayer.previous()
}
