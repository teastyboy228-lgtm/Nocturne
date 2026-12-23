@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.CommandButton
import androidx.media3.common.C
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject
import com.shadow.nocturne.PlaybackService.Companion.KEY_INDEX
import com.shadow.nocturne.PlaybackService.Companion.KEY_PLAY_WHEN_READY
import com.shadow.nocturne.PlaybackService.Companion.KEY_POSITION
import com.shadow.nocturne.PlaybackService.Companion.KEY_QUEUE
import com.shadow.nocturne.PlaybackService.Companion.QUEUE_FILE_NAME
import com.shadow.nocturne.PlaybackService.Companion.QUEUE_SAVE_DELAY_MS

@OptIn(UnstableApi::class)

/** Сохранение и восстановление очереди и состояния плеера сервиса. */
internal class SavedTrack(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String
)

// Откладываем запись: серия перестановок и добавлений даёт одну запись, а не десятки.
internal fun PlaybackService.scheduleQueueSave() {
    handler.removeCallbacks(saveQueueRunnable)
    handler.postDelayed(saveQueueRunnable, QUEUE_SAVE_DELAY_MS)
}

internal fun PlaybackService.saveQueue(player: Player, sync: Boolean) {
    // На главном потоке берём только лёгкий снимок строк.
    val snapshot = ArrayList<SavedTrack>(player.mediaItemCount)

    // В порядке воспроизведения: иначе после перезапуска процесса очередь возвращалась бы
    // к исходному порядку, а перемешивание или ручные перестановки пропадали.
    for (index in playOrder(player)) {
        val item = player.getMediaItemAt(index)
        val uri = item.localConfiguration?.uri ?: continue

        snapshot.add(
            SavedTrack(
                id = item.mediaId,
                uri = uri.toString(),
                title = item.mediaMetadata.title?.toString() ?: "",
                artist = item.mediaMetadata.artist?.toString() ?: "",
                album = item.mediaMetadata.albumTitle?.toString() ?: ""
            )
        )
    }

    // Более старые отложенные записи видят устаревший номер и пропускаются.
    val seq = queueWriteSeq.incrementAndGet()

    if (sync) {
        writeQueueFile(snapshot, seq)
    } else {
        ioExecutor.execute { writeQueueFile(snapshot, seq) }
    }
}

// Индексы элементов в порядке воспроизведения. При перемешивании он отличается от физического
// порядка элементов в очереди.
internal fun PlaybackService.playOrder(player: Player): IntArray {
    val count = player.mediaItemCount
    val identity = IntArray(count) { it }

    if (!player.shuffleModeEnabled || count < 2) return identity

    val timeline = player.currentTimeline
    val order = IntArray(count)
    var filled = 0
    var index = timeline.getFirstWindowIndex(true)

    while (index != C.INDEX_UNSET && filled < count) {
        order[filled++] = index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }

    return if (filled == count) order else identity
}

internal fun PlaybackService.writeQueueFile(snapshot: List<SavedTrack>, seq: Long) {
    if (seq != queueWriteSeq.get()) return

    try {
        val queue = JSONArray()

        snapshot.forEach { track ->
            queue.put(
                JSONObject()
                    .put("id", track.id)
                    .put("uri", track.uri)
                    .put("title", track.title)
                    .put("artist", track.artist)
                    .put("album", track.album)
            )
        }

        // Пишем во временный файл и переименовываем: при сбое не теряем прежнюю очередь.
        val tempFile = File(queueFile.parentFile, "$QUEUE_FILE_NAME.tmp")
        tempFile.writeText(queue.toString())

        if (seq == queueWriteSeq.get() && !tempFile.renameTo(queueFile)) {
            queueFile.delete()
            tempFile.renameTo(queueFile)
        }
    } catch (_: Exception) {
        // Не удалось сохранить очередь — при следующем изменении попробуем снова.
    }
}

internal fun PlaybackService.readSavedQueue(): JSONArray? {
    var raw: String? = null

    try {
        if (queueFile.exists()) {
            raw = queueFile.readText()
        } else {
            // Миграция: раньше очередь лежала в SharedPreferences.
            val legacy = preferences.getString(KEY_QUEUE, null)

            if (legacy != null) {
                queueFile.writeText(legacy)
                preferences.edit().remove(KEY_QUEUE).apply()
                raw = legacy
            }
        }
    } catch (_: Exception) {
        return null
    }

    if (raw == null) return null

    return try {
        JSONArray(raw)
    } catch (_: Exception) {
        null
    }
}

internal fun PlaybackService.savePlaybackState(player: Player) {
    if (player.mediaItemCount == 0) return

    // Пока очередь достраивается, индекс относится к неполному списку: сохранять его рано.
    if (queueLoader.loading) return

    val physicalIndex = player.currentMediaItemIndex.coerceAtLeast(0)

    // Очередь в файле хранится в порядке воспроизведения, поэтому и индекс считаем в нём.
    val index = if (player.shuffleModeEnabled) {
        playOrder(player).indexOf(physicalIndex).coerceAtLeast(0)
    } else {
        physicalIndex
    }
    val position = player.currentPosition.coerceAtLeast(0L)
    val playWhenReady = player.playWhenReady

    // Не трогаем диск, если ничего не изменилось (например, на паузе).
    if (
        index == lastSavedIndex &&
        position == lastSavedPosition &&
        playWhenReady == lastSavedPlayWhenReady
    ) {
        return
    }

    lastSavedIndex = index
    lastSavedPosition = position
    lastSavedPlayWhenReady = playWhenReady

    preferences.edit()
        .putInt(KEY_INDEX, index)
        .putLong(KEY_POSITION, position)
        .putBoolean(KEY_PLAY_WHEN_READY, playWhenReady)
        .apply()
}

internal fun PlaybackService.restorePlayerState(player: ExoPlayer) {
    val queue = readSavedQueue() ?: return

    val items = mutableListOf<MediaItem>()

    for (index in 0 until queue.length()) {
        val track = queue.optJSONObject(index) ?: continue
        val uriString = track.optString("uri", "")

        if (uriString.isBlank()) continue

        val item = MediaItem.Builder()
            .setMediaId(
                track.optString("id", uriString)
            )
            .setUri(Uri.parse(uriString))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.optString("title", ""))
                    .setArtist(track.optString("artist", ""))
                    .setAlbumTitle(track.optString("album", "").ifBlank { null })
                    // Обложка для уведомления берётся из тегов самого файла (CoverBitmapLoader).
                    .setArtworkUri(Uri.parse(uriString))
                    .build()
            )
            .build()

        items.add(item)
    }

    if (items.isEmpty()) return

    val savedIndex = preferences.getInt(KEY_INDEX, 0)
        .coerceIn(0, items.lastIndex)

    val savedPosition = preferences.getLong(
        KEY_POSITION,
        0L
    ).coerceAtLeast(0L)

    val shouldPlay = preferences.getBoolean(
        KEY_PLAY_WHEN_READY,
        false
    )

    // Большая сохранённая очередь восстанавливается поэтапно: плеер готов сразу,
    // остальное достраивается порциями и не блокирует запуск.
    queueLoader.load(player, items, savedIndex, savedPosition) {}

    player.prepare()
    player.playWhenReady = shouldPlay
}
