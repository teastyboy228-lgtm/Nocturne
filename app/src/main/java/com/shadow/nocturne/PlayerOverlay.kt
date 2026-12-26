package com.shadow.nocturne

import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.PredictiveBackHandler
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PlayerOverlay(vm: NocturneViewModel) {

    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
            // Единый экран плеера: «Песня», «Текст» и «Очередь» листаются свайпом.
            val backProgress = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(showingNowPlaying) { if (showingNowPlaying) backProgress.snapTo(0f) }

            // Пока поверх плеера открыт другой экран или идёт выбор треков, «назад» сначала закрывает их.
            PredictiveBackHandler(
                enabled = showingNowPlaying && !selection.mode && !showEqualizer && !showMetadataFix &&
                    !showLibraryManager && !showPersonalization
            ) { events ->
                try {
                    events.collect { backProgress.snapTo(it.progress) }
                    showingNowPlaying = false
                    nowPlayingSection = "Песня"
                } catch (cancel: CancellationException) {
                    scope.launch { backProgress.animateTo(0f) }
                    throw cancel
                }
            }

            // Плеер выезжает снизу, со стороны мини-плеера, и уезжает туда же.
            AnimatedVisibility(
                visible = showingNowPlaying,
                enter = slideInVertically(tween(280)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(220))
            ) {
                // Порядок и треки очереди пересчитываем только при изменении очереди.
                val visibleQueueIndices = remember(displayedQueueIndices, queueTrackIds) {
                    val displayed = displayedQueueIndices
                        ?.filter { it in queueTrackIds.indices }

                    if (displayed == null) {
                        queueTrackIds.indices.toList()
                    } else {
                        val seen = BooleanArray(queueTrackIds.size)
                        displayed.forEach { seen[it] = true }
                        displayed + queueTrackIds.indices.filterNot { seen[it] }
                    }
                }

                // Строки списка: только элементы очереди, которые есть в библиотеке. Номер строки должен
                // совпадать с номером в этом списке: раньше отсутствующий трек (например, удалённый файл)
                // выпадал из списка треков, но не из списка индексов, все последующие строки сдвигались,
                // и нажатие запускало соседний трек.
                val queueRows = remember(visibleQueueIndices, queueTrackIds, tracksById) {
                    visibleQueueIndices.filter { index ->
                        queueTrackIds.getOrNull(index)?.let { id -> id in tracksById } == true
                    }
                }

                val queueTracks = remember(queueRows, queueTrackIds, tracksById) {
                    queueRows.map { index -> tracksById.getValue(queueTrackIds[index]) }
                }
                // Играющий элемент ищем по позиции в плеере: одна песня может стоять в очереди несколько раз.
                val currentQueueIndex = remember(queueRows, queueTrackIds, loadedTrackId) {
                    queueRows.indexOf(nocturnePlayer.getCurrentQueueIndex())
                }

                // При открытии очереди перечитываем её состав и порядок показа.
                LaunchedEffect(nowPlayingSection) {
                    if (nowPlayingSection == "Очередь") {
                        syncQueueState()
                    }
                }

                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val progress = backProgress.value
                        scaleX = 1f - 0.08f * progress
                        scaleY = 1f - 0.08f * progress
                        translationY = size.height * 0.12f * progress
                    }
                ) {
                PlayerHost(
                    section = nowPlayingSection,
                    onSectionChange = { nowPlayingSection = it },
                    onCollapse = {
                        showingNowPlaying = false
                        nowPlayingSection = "Песня"
                    },
                    track = currentTrack,
                    nocturnePlayer = nocturnePlayer,
                    positionProvider = { currentPosition },
                    trackDuration = trackDuration,
                    isPlaying = isPlaying,
                    isFavorite = currentTrack?.let {
                        it.id.toString() in favoriteTrackIds
                    } == true,
                    onPrevious = { playPreviousTrack() },
                    onPlayPause = { togglePlayback() },
                    onNext = { playNextTrack() },
                    onFavorite = {
                        currentTrack?.let {
                            toggleFavorite(it)
                        }
                    },
                    onSeekChange = { position ->
                        isSeeking = true
                        currentPosition = position
                    },
                    onSeekFinished = { position ->
                        if (trackDuration > 0L) {
                            nocturnePlayer.seekTo(position)
                        }

                        currentPosition = position
                        isSeeking = false
                    },
                    onShuffleQueue = { toggleQueueShuffleAndDisplay() },
                    repeatMode = playbackRepeatMode,
                    onRepeatModeChange = { mode -> Haptics.click(); playbackRepeatMode = mode },
                    onAddToPlaylist = {
                        currentTrack?.let { trackToAddToPlaylist = it }
                    },
                    onNavigateToCategory = { category, track ->
                        showingNowPlaying = false
                        // Закрываем всё, что было открыто поверх вкладок (Часто прослушиваемые, История,
                        // плейлист дня, плейлисты), иначе оно остаётся над страницей исполнителя.
                        comingSoonScreen = null
                        showingDailyPlaylist = false
                        showingPlaylists = false
                        selectedPlaylistId = null
                        returnToPlaylistList = false
                        selectedTab = "Библиотека"
                        showingFavorites = false
                        searchQuery = ""
                        when (category) {
                            "Исполнитель" -> {
                                selectedFolderPath = null
                                showingFolders = false
                                showingFavorites = false
                                librarySection = "Исполнитель"
                                libraryEntityType = "Исполнитель"
                                libraryEntity = artistLabel(track.artist)
                                librarySearchVisible = false
                                searchQuery = ""
                            }
                            "Альбом" -> {
                                selectedFolderPath = null
                                showingFolders = false
                                showingFavorites = false
                                librarySection = "Альбом"
                                libraryEntityType = "Альбом"
                                libraryEntity = albumLabel(track.album)
                                librarySearchVisible = false
                                searchQuery = ""
                            }
                            "Папка" -> {
                                selectedFolderPath = track.folderPath
                                showingFolders = true
                            }
                        }
                    },
                    queueTracks = queueTracks,
                    currentQueueIndex = currentQueueIndex,
                    onQueueTrackClick = { queueIndex ->
                        val playerIndex = queueRows
                            .getOrNull(queueIndex)

                        if (
                            playerIndex != null &&
                            playerIndex in queueTrackIds.indices
                        ) {
                            val trackId = queueTrackIds[playerIndex]
                            val track = tracksById[trackId]

                            if (track != null) {
                                nocturnePlayer.playQueueItem(playerIndex)

                                selectedTrack = libraryIndexById[track.id] ?: 0

                                loadedTrackId = track.id
                                isPlaying = true
                            }
                        }
                    },
                    onQueueRemove = { index ->
                        val playerIndex = queueRows.getOrNull(index)

                        if (
                            playerIndex != null &&
                            playerIndex in queueTrackIds.indices
                        ) {
                            nocturnePlayer.removeQueueItem(playerIndex)

                            // Порядок показа пересчитывает плеер: он знает, удалился ли элемент на самом деле.
                            syncQueueState()
                        }
                    },
                    onQueueMore = { queueIndex ->
                        queueTracks.getOrNull(queueIndex)?.let { openTrackMenu(it) }
                    },
                    onQueueMove = { fromRow, toRow ->
                        // Номера строк переводим в индексы плеера (строки могут пропускать недоступные треки).
                        val fromIndex = queueRows.getOrNull(fromRow)
                        val toIndex = queueRows.getOrNull(toRow)

                        if (
                            fromIndex != null &&
                            toIndex != null &&
                            fromIndex != toIndex
                        ) {
                            if (displayedQueueIndices != null) {
                                val changed = nocturnePlayer.moveQueueItemInDisplayOrder(
                                    visibleQueueIndices.indexOf(fromIndex),
                                    visibleQueueIndices.indexOf(toIndex)
                                )

                                if (changed) {
                                    // Порядок уже посчитан плеером: берём его как есть, без N обращений к контроллеру.
                                    displayedQueueIndices = nocturnePlayer.currentDisplayOrder()
                                        ?: (0 until queueTrackIds.size).map { index ->
                                            nocturnePlayer.getPlayerIndexForDisplayIndex(index)
                                        }.filter { it >= 0 }
                                }
                            } else {
                                if (nocturnePlayer.moveQueueItem(fromIndex, toIndex)) {
                                    // Повторяем перенос на локальном списке вместо повторного чтения всей очереди.
                                    queueTrackIds = queueTrackIds.toMutableList().apply {
                                        add(toIndex, removeAt(fromIndex))
                                    }
                                }
                            }
                        }
                    },
                    onQueueClear = {
                        nocturnePlayer.clearQueue()
                        syncQueueState()
                    },
                    onSetShuffle = { enabled ->
                        if (nocturnePlayer.isShuffleEnabled() != enabled) {
                            toggleQueueShuffleAndDisplay()
                        }
                    },
                    onPlaybackOptions = { showPlaybackOptions = true },
                    onSaveQueueAsPlaylist = { name ->
                        val cleanName = name.trim()
                        val queueSnapshot = queueTrackIds.mapNotNull { it.toLongOrNull() }
                        if (cleanName.isNotEmpty() && queueSnapshot.isNotEmpty() && !queuePlaylistSaveInProgress) {
                            queuePlaylistSaveInProgress = true
                            Toast.makeText(context, "Сохраняю ${queueSnapshot.size} треков…", Toast.LENGTH_SHORT).show()
                            coroutineScope.launch {
                                try {
                                    val refreshed = withContext(Dispatchers.IO) {
                                        val previousIds = playlistRepository.getPlaylists().map { it.id }.toSet()
                                        playlistRepository.createPlaylist(cleanName)
                                        val afterCreate = playlistRepository.getPlaylists()
                                        val created = afterCreate.firstOrNull {
                                            it.id !in previousIds && it.name == cleanName
                                        } ?: afterCreate.lastOrNull { it.name == cleanName }
                                        if (created != null) {
                                            // Все операции хранилища выполняются не на UI-потоке.
                                            // Снимок очереди не меняется, даже если пользователь продолжит слушать музыку.
                                            playlistRepository.addTracks(created.id, queueSnapshot)
                                        }
                                        playlistRepository.getPlaylists()
                                    }
                                    userPlaylists = refreshed
                                    val saved = refreshed.any { it.name == cleanName }
                                    Toast.makeText(
                                        context,
                                        if (saved) "Очередь сохранена как «$cleanName»" else "Не удалось создать плейлист",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } catch (error: Exception) {
                                    Log.e("Nocturne", "Ошибка сохранения очереди в плейлист", error)
                                    Toast.makeText(context, "Не удалось сохранить очередь. Попробуй ещё раз", Toast.LENGTH_LONG).show()
                                } finally {
                                    queuePlaylistSaveInProgress = false
                                }
                            }
                        }
                    }
                )
                }
            }
    }
}
