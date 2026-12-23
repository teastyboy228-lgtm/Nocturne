package com.shadow.nocturne

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DailyPlaylistScreen(vm: NocturneViewModel) {

    with<NocturneViewModel, Unit>(vm) {
            if (showingDailyPlaylist && selectedTab == "Библиотека" && comingSoonScreen == null) {
                val dailyTracks = remember(
                    audioTracks, dailyPlaylistIds, trackSortOption, trackSortAscending
                ) {
                    sortTracksForDisplay(dailyPlaylistIds.mapNotNull { id -> tracksById[id] })
                }
                val dailyListState = rememberLazyListState()
                PublishSelectionPool(selection, dailyTracks)
                var dailyAlphabetLanguage by remember { mutableStateOf("RU") }
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    ScreenHeader(
                        title = "Плейлист дня",
                        subtitle = formatRussianTrackCount(dailyTracks.size),
                        onBack = { showingDailyPlaylist = false; selectedTab = "Главная" },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        actions = {
                            TrackSortControl(
                                selectedOption = trackSortOption,
                                ascending = trackSortAscending,
                                onOptionChange = { trackSortOption = it },
                                onToggleOrder = { trackSortAscending = !trackSortAscending }
                            )
                        }
                    )
                    PlayShuffleRow(
                        onPlay = { if (dailyTracks.isNotEmpty()) playPlaylistTrack(dailyTracks, 0) },
                        onShuffle = { if (dailyTracks.isNotEmpty()) playPlaylistTrack(smartShuffle(dailyTracks), 0) },
                        enabled = dailyTracks.isNotEmpty(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    if (dailyTracks.isEmpty()) {
                        EmptyState(
                            icon = Icons.Outlined.MusicNote,
                            title = if (!hasMusicPermission) "Нужен доступ к музыке" else "В библиотеке пока нет музыки",
                            message = if (!hasMusicPermission) "Разреши приложению доступ к аудиофайлам устройства." else "Добавь аудиофайлы на устройство."
                        )
                    } else {
                        Row(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(state = dailyListState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                itemsIndexed(dailyTracks, key = { _, track -> "daily-${track.id}" }) { index, track ->
                                    LibraryTrackRow(track = track, onClick = { playPlaylistTrack(dailyTracks, index) }, onFavorite = { toggleFavorite(track) }, isFavorite = track.id.toString() in favoriteTrackIds, onMore = { openTrackMenu(track) })
                                }
                            }
                            AlphabetQuickNav(tracks = dailyTracks, language = dailyAlphabetLanguage, onLanguageChange = { dailyAlphabetLanguage = it }, onLetter = { letter ->
                                val target = dailyTracks.indexOfFirst { it.title.trim().firstOrNull()?.uppercaseChar() == letter }
                                if (target >= 0) coroutineScope.launch { dailyListState.scrollToItem(target) }
                            })
                        }
                    }
                }
            }
    }
}
