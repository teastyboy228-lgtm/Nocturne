@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.shadow.nocturne

import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import java.util.Locale
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun PlaylistManagementOverlay(vm: NocturneViewModel) {
    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
            if (showingPlaylists) {
                PlaylistManagementScreen(
                    playlists = userPlaylists,
                    playlistId = { it.id },
                    playlistName = { it.name },
                    playlistTrackCount = { playlist -> playlist.trackIds.count { id -> id in libraryTrackById } },
                    playlistArtwork = { playlistCoverUris[it.id] },
                    playlistTracks = { playlist -> playlist.trackIds.mapNotNull { id -> libraryTrackById[id] } },
                    onBack = { showingPlaylists = false },
                    onCreatePlaylist = { name ->
                        val trimmedName = name.trim()
                        if (trimmedName.isNotEmpty()) {
                            playlistRepository.createPlaylist(trimmedName)
                            userPlaylists = playlistRepository.getPlaylists()
                        }
                    },
                    onDeletePlaylist = { playlistId ->
                        playlistRepository.deletePlaylist(playlistId)
                        userPlaylists = playlistRepository.getPlaylists()
                    },
                    onChangeArtwork = { playlist ->
                        playlistCoverTargetId = playlist.id
                        uiActions.pickPlaylistCover()
                    },
                    onPlayPlaylist = { playlist ->
                        val items = playlist.trackIds.mapNotNull { id -> libraryTrackById[id] }
                        if (items.isNotEmpty()) { rememberLastPlaylist(playlist.id); playPlaylistTrack(items, 0); showingPlaylists = false; showingNowPlaying = true }
                    },
                    onEnqueuePlaylist = { playlist ->
                        val items = playlist.trackIds.mapNotNull { id -> libraryTrackById[id] }
                        enqueueTracksAsNext(items)
                        Toast.makeText(context, if (items.isEmpty()) "В плейлисте нет доступных треков" else "Добавлено в очередь: ${items.size}", Toast.LENGTH_SHORT).show()
                    },
                    onShufflePlaylist = { playlist ->
                        val items = smartShuffle(playlist.trackIds.mapNotNull { id -> libraryTrackById[id] })
                        if (items.isNotEmpty()) { rememberLastPlaylist(playlist.id); playPlaylistTrack(items, 0); showingPlaylists = false; showingNowPlaying = true }
                    },
                    onOpenPlaylist = { playlist ->
                        selectedPlaylistId = playlist.id
                        showingPlaylists = false
                        returnToPlaylistList = true
                    },
                    onImportM3u = { uiActions.importM3u() },
                    onExportPlaylist = { playlist ->
                        m3uExportTargetId = playlist.id
                        uiActions.exportM3u(M3u.fileNameFor(playlist.name))
                    }
                )
            }
    }
}

@Composable
internal fun PlaylistDetailOverlay(vm: NocturneViewModel) {
    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
            if (selectedPlaylistId != null && !showingPlaylists) {
                val playlist = userPlaylists.firstOrNull {
                    it.id == selectedPlaylistId
                }

                if (playlist != null) {
                    val playlistTracksUnsorted = playlist.trackIds.mapNotNull { trackId -> libraryTrackById[trackId] }
                    var playlistSortOption by remember(playlist.id) { mutableStateOf("Заглавие") }
                    var playlistSortAscending by remember(playlist.id) { mutableStateOf(true) }
                    val playlistTracksSorted = remember(playlistTracksUnsorted, playlistSortOption, playlistSortAscending) {
                        val sorted = when (playlistSortOption) {
                            "Имя файла" -> sortByKey(playlistTracksUnsorted) { Uri.parse(it.uri.toString()).lastPathSegment.orEmpty().lowercase(Locale.ROOT) }
                            "Альбом" -> sortByKey(playlistTracksUnsorted) { it.album.lowercase(Locale.ROOT) }
                            "Исполнитель" -> sortByKey(playlistTracksUnsorted) { it.artist.lowercase(Locale.ROOT) }
                            "Продолжительность" -> sortByKey(playlistTracksUnsorted) { it.duration }
                            // Ключи считаем один раз на трек: sortedBy вызывал бы чтение файла на каждое сравнение.
                            "Год" -> {
                                val keys = playlistTracksUnsorted.associate { it.id to (readTrackYear(context, it.uri) ?: 0) }
                                sortByKey(playlistTracksUnsorted) { keys[it.id] ?: 0 }
                            }
                            "Дата добавления" -> {
                                val keys = playlistTracksUnsorted.associate { it.id to (readTrackFileInfo(context, it.uri).dateAddedSeconds ?: 0L) }
                                sortByKey(playlistTracksUnsorted) { keys[it.id] ?: 0L }
                            }
                            "Дата изменения" -> {
                                val keys = playlistTracksUnsorted.associate { it.id to (readTrackFileInfo(context, it.uri).dateModifiedSeconds ?: 0L) }
                                sortByKey(playlistTracksUnsorted) { keys[it.id] ?: 0L }
                            }
                            else -> sortByKey(playlistTracksUnsorted) { it.title.lowercase(Locale.ROOT) }
                        }
                        if (playlistSortAscending) sorted else sorted.reversed()
                    }
                    val playlistTracks = playlistTracksSorted

                    // Выбор нескольких треков плейлиста: к общим действиям добавляется «Убрать из плейлиста».
                    PublishSelectionPool(
                        selection,
                        playlistTracks,
                        listOf(
                            SelectionExtra("Убрать из плейлиста", Icons.Default.Delete, danger = true) { picked ->
                                picked.forEach { playlistRepository.removeTrack(playlist.id, it.id) }
                                userPlaylists = playlistRepository.getPlaylists()
                                toast("Убрано из плейлиста: ${formatRussianTrackCount(picked.size)}")
                            }
                        )
                    )

                    val playlistListState = rememberLazyListState()
                    var alphabetLanguage by remember(playlist.id) { mutableStateOf("RU") }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        // Шапка: назад, крупная обложка, название и сводка по плейлисту.
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(NocturneColors.PanelRaised)
                                .clickable {
                                    selectedPlaylistId = null
                                    showingPlaylists = returnToPlaylistList
                                    returnToPlaylistList = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад",
                                tint = MainText
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlaylistArtwork(
                                imageUri = playlistCoverUris[playlist.id],
                                modifier = Modifier
                                    .size(116.dp)
                                    .clip(cardShape(18)),
                                placeholderSeed = playlist.id.hashCode() and 0x7fffffff,
                                tracks = playlistTracksUnsorted
                            )

                            Spacer(Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    color = MainText,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (playlistTracks.isEmpty()) {
                                        "Пока пусто"
                                    } else {
                                        "${formatRussianTrackCount(playlistTracks.size)} · ${formatTotalDuration(playlistTracks.sumOf { it.duration })}"
                                    },
                                    color = SecondaryText,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        PlayShuffleRow(
                            onPlay = {
                                if (playlistTracks.isNotEmpty()) {
                                    rememberLastPlaylist(playlist.id)
                                    playPlaylistTrack(playlistTracks, 0)
                                    showingNowPlaying = true
                                }
                            },
                            onShuffle = {
                                if (playlistTracks.isNotEmpty()) {
                                    rememberLastPlaylist(playlist.id)
                                    playPlaylistTrack(smartShuffle(playlistTracks), 0)
                                    showingNowPlaying = true
                                }
                            },
                            enabled = playlistTracks.isNotEmpty()
                        )

                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            var sortMenuExpanded by remember(playlist.id) { mutableStateOf(false) }
                            Box(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Сортировка: $playlistSortOption",
                                    color = MainText,
                                    fontSize = 12.sp,
                                    modifier = Modifier.clip(cardShape(10)).background(Panel).clickable { sortMenuExpanded = true }.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                                AppDropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    listOf("Заглавие", "Имя файла", "Альбом", "Исполнитель", "Продолжительность", "Год", "Дата добавления", "Дата изменения").forEach { option ->
                                        DropdownMenuItem(text = { Text(option, color = MainText, fontSize = 14.sp) }, onClick = { playlistSortOption = option; sortMenuExpanded = false })
                                    }
                                }
                            }
                            TextButton(onClick = { playlistSortAscending = !playlistSortAscending }) {
                                Icon(if (playlistSortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, contentDescription = null, tint = Purple, modifier = Modifier.size(14.dp))
                                Text(if (playlistSortAscending) "Возрастание" else "Убывание", color = Purple, fontSize = 12.sp)
                            }
                        }

                        if (playlistTracks.isEmpty()) {
                            EmptyState(
                                icon = Icons.Default.QueueMusic,
                                title = "Плейлист пока пуст",
                                message = "Добавляй песни через меню трека → «Добавить в плейлист»."
                            )
                        } else {
                            Row(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(state = playlistListState, modifier = Modifier.weight(1f)) {
                                    itemsIndexed(
                                        items = playlistTracks,
                                        key = { index, track -> "${track.id}_$index" }
                                    ) { index, track ->
                                        val isCurrentTrack = currentTrack?.id == track.id
                                        val rowSelection = LocalSelection.current
                                        val rowSelecting = rowSelection?.mode == true
                                        val rowPicked = rowSelection != null && rowSelection.isSelected(track.id)

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                                .clip(cardShape(14))
                                                .background(
                                                    when {
                                                        rowPicked -> NocturneColors.PurpleSoft
                                                        isCurrentTrack -> NocturneColors.PurpleSurface
                                                        else -> androidx.compose.ui.graphics.Color.Transparent
                                                    }
                                                )
                                                .combinedClickable(
                                                    onClick = {
                                                        if (rowSelecting) {
                                                            rowSelection?.toggle(track.id)
                                                        } else {
                                                            rememberLastPlaylist(playlist.id)
                                                            playPlaylistTrack(playlistTracks, index)
                                                            showingNowPlaying = true
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (rowSelecting) rowSelection?.toggle(track.id) else rowSelection?.begin(track.id)
                                                    }
                                                )
                                                .padding(start = 10.dp, top = 9.dp, bottom = 9.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${index + 1}",
                                                color = if (isCurrentTrack) Purple else SecondaryText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.width(26.dp),
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                            AlbumCover(track = track, modifier = Modifier.size(48.dp).clip(cardShape(10)))
                                            Spacer(Modifier.width(11.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(track.title.ifBlank { "Без названия" }, color = if (isCurrentTrack) Purple else MainText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Spacer(Modifier.height(3.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                                    Text(track.artist.ifBlank { "Неизвестный исполнитель" }, color = SecondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                    Text("  ·  ", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                    Text(track.album.ifBlank { "Без альбома" }, color = SecondaryText.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                }
                                            }
                                            Text(
                                                text = formatDuration(track.duration),
                                                color = SecondaryText,
                                                fontSize = 12.sp
                                            )
                                            if (rowSelecting) SelectionMark(rowPicked, Modifier.padding(horizontal = 8.dp)) else IconButton(onClick = {
                                                openTrackMenu(
                                                    track,
                                                    listOf(
                                                        TrackMenuExtra("Убрать из плейлиста", Icons.Default.Delete) {
                                                            playlistRepository.removeTrack(playlist.id, track.id)
                                                            userPlaylists = playlistRepository.getPlaylists()
                                                        }
                                                    )
                                                )
                                            }, modifier = Modifier.size(36.dp)) {
                                                Icon(Icons.Default.MoreVert, contentDescription = "Действия с треком", tint = SecondaryText, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                                AlphabetQuickNav(
                                    tracks = playlistTracks,
                                    language = alphabetLanguage,
                                    onLanguageChange = { alphabetLanguage = it },
                                    onLetter = { letter ->
                                        val target = playlistTracks.indexOfFirst { it.title.trim().firstOrNull()?.uppercaseChar() == letter }
                                        if (target >= 0) coroutineScope.launch { playlistListState.scrollToItem(target) }
                                    }
                                )
                            }
                        }
                    }
                }
            }
    }
}
