@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun ColumnScope.EntityPage(
    vm: NocturneViewModel,
    filtered: List<AudioTrack>,
    genreOf: (AudioTrack) -> String,
    listState: LazyListState
) {
    with<NocturneViewModel, Unit>(vm) {
        val type = libraryEntityType
        val name = libraryEntity ?: return
        val scope = rememberCoroutineScope()
        var entityAscending by remember(libraryEntity) { mutableStateOf(true) }
        val sort = libraryEntitySort
        val raw = remember(filtered, type, name, genreByTrackId) { tracksOfEntity(type, name, filtered, genreOf) {
            vm.genresByTrackId[it.id] ?: listOf(NO_GENRE_LABEL)
        } }
        val tracks = remember(raw, sort, entityAscending, type) {
            if (sort == "По порядку") {
                sortEntityTracks(type, raw)
            } else {
                sortLibraryTracks(raw, sort, entityAscending) { mostPlayedCounts[it.id] ?: 0 }
            }
        }
        val discs = remember(tracks, type, sort) {
            type == "Альбом" && sort == "По порядку" && tracks.map { it.discNumber }.filter { it > 0 }.distinct().size > 1
        }
        val rows = remember(tracks, discs) {
            val discHeader: ((AudioTrack) -> String)? = if (discs) {
                { t: AudioTrack -> if (t.discNumber > 0) "Диск ${t.discNumber}" else "Диск" }
            } else {
                null
            }

            buildRows(tracks, discHeader)
        }
        val albums = remember(tracks, type) {
            if (type == "Исполнитель") {
                buildLibraryGroups("Альбом", tracks, genreOf, { 0 }).let { sortLibraryGroups(it, "Альбом", "Имя", true) }
            } else {
                emptyList()
            }
        }
        val albumArtist = remember(tracks, type) {
            if (type == "Альбом") tracks.map { artistLabel(it.artist) }.distinct().singleOrNull() else null
        }
        val albumYear = remember(tracks, type) {
            if (type == "Альбом") tracks.map { it.year }.filter { it > 0 }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key else null
        }
        val currentRow = remember(rows, loadedTrackId) {
            rows.indexOfFirst { it is LibRow.Item && it.track.id == loadedTrackId }.takeIf { it >= 0 }
        }

        PublishSelectionPool(selection, tracks)

        fun back() {
            libraryEntity = null
            libraryEntityType = null
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "entity-head") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        val subtitle = listOfNotNull(
                            type,
                            albumYear?.toString(),
                            formatRussianTrackCount(tracks.size),
                            formatTotalDuration(tracks.sumOf { it.duration })
                        ).joinToString(" · ")

                        ScreenHeader(
                            title = name,
                            subtitle = subtitle,
                            onBack = { back() },
                            actions = {
                                IconButton(onClick = {
                                    groupMenu = GroupMenuState(name, subtitle, tracks, onOpen = null)
                                }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = SecondaryText)
                                }
                                AlbumCover(
                                    track = tracks.firstOrNull(),
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(if (type == "Исполнитель") CircleShape else cardShape(14))
                                )
                            }
                        )

                        if (albumArtist != null && albumArtist != UNKNOWN_ARTIST_LABEL) {
                            Text(
                                text = "Исполнитель: $albumArtist",
                                color = Purple, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(cardShape(10))
                                    .clickable {
                                        libraryEntitySort = "По порядку"
                                        libraryEntityType = "Исполнитель"
                                        libraryEntity = albumArtist
                                    }
                                    .padding(vertical = 2.dp)
                            )
                        }

                        PlayShuffleRow(
                            onPlay = { if (tracks.isNotEmpty()) playPlaylistTrack(tracks, 0) },
                            onShuffle = { if (tracks.isNotEmpty()) playPlaylistTrack(smartShuffle(tracks), 0) },
                            enabled = tracks.isNotEmpty()
                        )

                        if (albums.size > 1) {
                            Text("Альбомы", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(albums, key = { "album-${it.name}" }) { album ->
                                    Column(
                                        modifier = Modifier
                                            .width(116.dp)
                                            .clip(cardShape(14))
                                            .combinedClickable(
                                                onClick = {
                                                    Haptics.tick()
                                                    libraryEntitySort = "По порядку"
                                                    libraryEntityType = "Альбом"
                                                    libraryEntity = album.name
                                                },
                                                onLongClick = {
                                                    Haptics.heavy()
                                                    groupMenu = GroupMenuState(album.name, album.subtitle, album.tracks, onOpen = {
                                                        libraryEntitySort = "По порядку"
                                                        libraryEntityType = "Альбом"
                                                        libraryEntity = album.name
                                                    })
                                                }
                                            )
                                            .padding(4.dp)
                                    ) {
                                        AlbumCover(
                                            track = album.tracks.firstOrNull(),
                                            modifier = Modifier.size(108.dp).clip(cardShape(14))
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(album.name, color = MainText, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(formatRussianTrackCount(album.tracks.size), color = SecondaryText, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                            Text("Все треки", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        if (tracks.size > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Spacer(Modifier.weight(1f))
                                TrackSortControl(
                                    selectedOption = sort,
                                    ascending = entityAscending,
                                    options = listOf("По порядку") + SONG_SORTS,
                                    onOptionChange = {
                                        libraryEntitySort = it
                                        entityAscending = it in listOf("Название", "Исполнитель", "Альбом")
                                    },
                                    onToggleOrder = { entityAscending = !entityAscending }
                                )
                            }
                        }
                    }
                }

                items(
                    count = rows.size,
                    key = { i -> val row = rows[i]; if (row is LibRow.Item) "e-${row.track.id}" else "eh-$i" },
                    contentType = { i -> if (rows[i] is LibRow.Item) 0 else 1 }
                ) { i ->
                    when (val row = rows[i]) {
                        is LibRow.Header -> SectionHeader(row.label)
                        is LibRow.Item -> LibraryTrackRow(
                            track = row.track,
                            onClick = { playPlaylistTrack(tracks, row.index) },
                            onFavorite = { toggleFavorite(row.track) },
                            isFavorite = row.track.id.toString() in favoriteTrackIds,
                            onMore = { openTrackMenu(row.track) },
                            isCurrent = row.track.id == loadedTrackId,
                            leadingNumber = if (type == "Альбом" && row.track.trackNumber > 0) row.track.trackNumber.toString() else null
                        )
                    }
                }

                if (tracks.isEmpty()) item(key = "entity-empty") { LibraryEmpty(vm) }
            }

            ListFabs(listState, currentRow?.let { it + 1 })
        }
    }
}

// ---------- Быстрая навигация и кнопки прокрутки ----------
