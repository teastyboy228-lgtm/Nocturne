package com.shadow.nocturne

import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow

/**
 * Единственное место, где состав и порядок очереди в интерфейсе берутся у плеера. Порядок показа
 * (`displayedQueueIndices`) нужен, пока включено перемешивание или порядок задан вручную: раньше после
 * «Воспроизвести следующим» он сбрасывался в null, список показывался в исходном порядке, а играл
 * по перемешанному, и нажатие на трек запускало не тот, что на экране.
 */
internal fun NocturneViewModel.syncQueueState() {
    queueTrackIds = nocturnePlayer.getQueueTrackIds()
    displayedQueueIndices = nocturnePlayer.currentDisplayOrder()
}

// Добавляет трек в очередь сразу после текущего, не используя нестабильный
// playNext(track), который падал при повторяющихся ID треков.
internal fun NocturneViewModel.enqueueTracksAsNext(tracks: List<AudioTrack>) {
    if (tracks.isEmpty()) return

    try {
        Diagnostics.measure("Вставка в очередь") { nocturnePlayer.playNextAll(tracks) }
        syncQueueState()
    } catch (error: Exception) {
        Log.e("Nocturne", "Не удалось добавить треки следующими", error)
        Toast.makeText(context, "Не удалось добавить трек в очередь", Toast.LENGTH_SHORT).show()
    }
}

internal fun NocturneViewModel.enqueueTrackAsNext(track: AudioTrack) = enqueueTracksAsNext(listOf(track))

internal fun NocturneViewModel.toast(message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

// Добавляет трек в конец очереди. Для больших очередей, которые ещё достраиваются,
// плеер откладывает вставку до конца загрузки.
internal fun NocturneViewModel.enqueueTrackAtEnd(track: AudioTrack) {
    try {
        nocturnePlayer.addToQueue(track)
        syncQueueState()
        toast("Добавлено в очередь")
    } catch (error: Exception) {
        Log.e("Nocturne", "Не удалось добавить трек в очередь", error)
        toast("Не удалось добавить трек в очередь")
    }
}

internal fun NocturneViewModel.toggleQueueShuffleAndDisplay() {
    Haptics.click()

    val changed = nocturnePlayer.toggleQueueShuffle()

    if (changed) {
        syncQueueState()
    } else {
        Toast.makeText(
            context,
            if (nocturnePlayer.isQueueLoading()) "Очередь ещё загружается, попробуйте через секунду" else "Для перемешивания нужно минимум два трека",
            Toast.LENGTH_SHORT
        ).show()
    }
}
