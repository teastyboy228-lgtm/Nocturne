package com.shadow.nocturne

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import com.shadow.nocturne.ui.theme.softAccentBrush
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun ColumnScope.FoldersFavoritesScreen(vm: NocturneViewModel) {

    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
            // Группировка треков по папкам.
            val folders = remember(audioTracks) {
                audioTracks
                    .groupBy { it.folderPath }
                    .entries
                    .sortedBy { it.key }
                    .map { entry ->
                        entry.key to entry.value.size
                    }
            }
            val displayedTracks = remember(
                audioTracks,
                searchKeys,
                showingFavorites,
                favoriteTrackIds,
                selectedFolderPath,
                searchQuery
            ) {
                // Запрос обрезается один раз, а не для каждого трека.
                val search = SearchQuery(searchQuery)

                audioTracks.mapIndexedNotNull { index, track ->
                    val matchesFavorites =
                        !showingFavorites ||
                                track.id.toString() in favoriteTrackIds

                    val matchesFolder =
                        selectedFolderPath == null ||
                                track.folderPath == selectedFolderPath

                    val matchesSearch =
                        search.matches(searchKeys[track.id].orEmpty())

                    if (matchesFavorites && matchesFolder && matchesSearch) {
                        index to track
                    } else {
                        null
                    }
                }
            }
            val displayedTracksSorted = remember(
                displayedTracks, trackSortOption, trackSortAscending
            ) {
                sortTracksForDisplay(displayedTracks.map { it.second })
            }
            // Индекс по ID убирает вложенный поиск O(n²) при построении отсортированного списка.
            val displayedTrackEntries = remember(displayedTracks, displayedTracksSorted) {
                val entriesByTrackId = displayedTracks.associateBy { it.second.id }
                displayedTracksSorted.mapNotNull { track -> entriesByTrackId[track.id] }
            }
            val generalTrackListState = rememberLazyListState()
            var generalAlphabetLanguage by remember { mutableStateOf("RU") }
            if (selectedTab != "Главная" && comingSoonScreen == null &&
                !(selectedTab == "Библиотека" && !showingFavorites && !showingFolders && selectedFolderPath == null)
            ) {
                PublishSelectionPool(selection, remember(displayedTrackEntries) { displayedTrackEntries.map { it.second } })

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = generalTrackListState,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            bottom = 20.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Переключение между треками и папками.
                        // Список папок.
                        if (showingFolders && selectedFolderPath == null) {
                            item {
                                ScreenHeader(
                                    title = "Папки",
                                    subtitle = russianPlural(folders.size, "папка", "папки", "папок"),
                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                                )
                            }

                            if (folders.isEmpty()) {
                                item {
                                    EmptyState(
                                        icon = Icons.Outlined.Folder,
                                        title = "Папки не найдены",
                                        message = "Добавь музыку на устройство — папки появятся здесь."
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = folders,
                                    key = { _, folder -> folder.first }
                                ) { _, folder ->
                                    val folderPath = folder.first
                                    val trackCount = folder.second
                                    var showFolderMenu by remember(folderPath) { mutableStateOf(false) }
                                    val folderTracks = remember(audioTracks, folderPath) {
                                        audioTracks.filter { it.folderPath == folderPath }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(cardShape(18))
                                            .background(NocturneColors.PanelRaised)
                                            .clickable {
                                                selectedFolderPath = folderPath
                                                showingFolders = true
                                            }
                                            .padding(
                                                start = 12.dp,
                                                end = 4.dp,
                                                top = 10.dp,
                                                bottom = 10.dp
                                            ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(cardShape(14))
                                                .background(softAccentBrush()),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Folder,
                                                contentDescription = "Папка",
                                                tint = Purple,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        Spacer(Modifier.width(12.dp))

                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = folderPath
                                                    .trimEnd('/')
                                                    .substringAfterLast('/')
                                                    .ifBlank { "Музыка" },
                                                color = MainText,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(Modifier.height(5.dp))

                                            Text(
                                                text = folderPath,
                                                color = SecondaryText,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(Modifier.width(10.dp))

                                        Text(
                                            text = formatRussianTrackCount(trackCount),
                                            color = SecondaryText,
                                            fontSize = 12.sp
                                        )

                                        Spacer(Modifier.width(8.dp))

                                        Box {
                                            IconButton(onClick = { showFolderMenu = true }) {
                                                Icon(
                                                    imageVector = Icons.Default.MoreVert,
                                                    contentDescription = "Действия с папкой",
                                                    tint = SecondaryText,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            AppDropdownMenu(
                                                expanded = showFolderMenu,
                                                onDismissRequest = { showFolderMenu = false }
                                            ) {
                                                DropdownMenuItem(text = { Text("Воспроизвести", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    if (folderTracks.isNotEmpty()) {
                                                        selectedFolderPath = folderPath
                                                        val start = libraryIndexById[folderTracks.first().id] ?: -1
                                                        if (start >= 0) playTrack(start, useFolderQueue = true)
                                                        showingFolders = true
                                                    }
                                                })
                                                DropdownMenuItem(text = { Text("Перемешать всё", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    if (folderTracks.isNotEmpty()) {
                                                        val shuffled = smartShuffle(folderTracks)
                                                        playbackTracks = shuffled
                                                        selectedFolderPath = folderPath
                                                        selectedTrack = libraryIndexById[shuffled.first().id] ?: 0
                                                        loadedTrackId = shuffled.first().id
                                                        nocturnePlayer.play(shuffled, 0)
                                                        displayedQueueIndices = null
                                                        queueTrackIds = nocturnePlayer.getQueueTrackIds()
                                                        isPlaying = true
                                                        showingFolders = true
                                                        showingNowPlaying = true
                                                    }
                                                })
                                                DropdownMenuItem(text = { Text("Воспроизвести следующим", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    enqueueTracksAsNext(folderTracks)
                                                    Toast.makeText(context, "Папка добавлена следующей в очереди", Toast.LENGTH_SHORT).show()
                                                })
                                                DropdownMenuItem(text = { Text("Добавить в очередь", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    nocturnePlayer.addAllToQueue(folderTracks)
                                                    syncQueueState()
                                                    Toast.makeText(context, "Добавлено треков: ${folderTracks.size}", Toast.LENGTH_SHORT).show()
                                                })
                                                DropdownMenuItem(text = { Text("Добавить в плейлист", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    folderTracksToAddToPlaylist = folderTracks
                                                }, enabled = folderTracks.isNotEmpty())
                                                DropdownMenuItem(text = { Text("Добавить в избранное", color = MainText) }, onClick = {
                                                    showFolderMenu = false
                                                    coroutineScope.launch {
                                                        favoritesRepository.setFavorites(folderTracks.map { it.id.toString() }, true)
                                                    }
                                                    Toast.makeText(context, "Папка добавлена в избранное", Toast.LENGTH_SHORT).show()
                                                }, enabled = folderTracks.isNotEmpty())
                                                DropdownMenuItem(text = { Text("Удалить", color = NocturneColors.Danger) }, onClick = {
                                                    showFolderMenu = false
                                                    folderPathToDelete = folderPath
                                                }, enabled = folderTracks.isNotEmpty())
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!showingFolders || selectedFolderPath != null) {
                            // Заголовок списка треков.
                            if (!(showingFolders && selectedFolderPath != null)) {
                                item {
                                    val goBackFromFavorites: () -> Unit = {
                                        showingFavorites = false
                                        searchQuery = ""
                                        selectedTab = "Главная"
                                    }
                                    val shownTracks = displayedTrackEntries.map { it.second }

                                    Column(
                                        modifier = Modifier.padding(top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        ScreenHeader(
                                            title = when {
                                                showingFavorites -> "Избранное"
                                                selectedFolderPath != null ->
                                                    selectedFolderPath!!
                                                        .trimEnd('/')
                                                        .substringAfterLast('/')

                                                showingFolders -> "Папки с музыкой"
                                                else -> "Все треки"
                                            },
                                            subtitle = when {
                                                searchQuery.isNotBlank() -> "${displayedTracks.size} найдено"
                                                showingFavorites || selectedFolderPath != null -> formatRussianTrackCount(displayedTracks.size)
                                                else -> formatRussianTrackCount(audioTracks.size)
                                            },
                                            onBack = if (showingFavorites) goBackFromFavorites else null,
                                            actions = {
                                                if (showingFavorites || selectedFolderPath != null) {
                                                    TrackSortControl(
                                                        selectedOption = trackSortOption,
                                                        ascending = trackSortAscending,
                                                        onOptionChange = { trackSortOption = it },
                                                        onToggleOrder = { trackSortAscending = !trackSortAscending }
                                                    )
                                                }
                                            }
                                        )

                                        if (showingFavorites) {
                                            if (displayedTracks.isNotEmpty() || searchQuery.isNotBlank()) {
                                                SearchPill(
                                                    value = searchQuery,
                                                    onValueChange = { searchQuery = it },
                                                    placeholder = "Поиск в избранном"
                                                )
                                            }

                                            PlayShuffleRow(
                                                onPlay = { if (shownTracks.isNotEmpty()) playPlaylistTrack(shownTracks, 0) },
                                                onShuffle = { if (shownTracks.isNotEmpty()) playPlaylistTrack(smartShuffle(shownTracks), 0) },
                                                enabled = shownTracks.isNotEmpty()
                                            )
                                        }
                                    }
                                }

                                // Сообщение, если список пуст.
                                if (displayedTracks.isEmpty()) {
                                    item {
                                        EmptyState(
                                            icon = if (showingFavorites) Icons.Default.Favorite else Icons.Outlined.MusicNote,
                                            title = when {
                                                !hasMusicPermission -> "Нужен доступ к музыке"
                                                searchQuery.isNotBlank() -> "Ничего не найдено"
                                                showingFavorites -> "В избранном пока пусто"
                                                else -> "Музыка пока не найдена"
                                            },
                                            message = when {
                                                !hasMusicPermission -> "Разреши приложению доступ к аудиофайлам устройства."
                                                searchQuery.isNotBlank() -> "Попробуй изменить поисковый запрос."
                                                showingFavorites -> "Добавляй песни в избранное с помощью сердечка."
                                                else -> "Добавь аудиофайлы на устройство и проверь разрешение на доступ к музыке."
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        // Список треков.

                        // Список треков.
                        if (!showingFolders || selectedFolderPath != null) {
                            // Заголовок открытой папки.
                            if (showingFolders && selectedFolderPath != null) {
                                item {
                                    val folderName = selectedFolderPath
                                        ?.trimEnd('/')
                                        ?.substringAfterLast('/')
                                        ?.ifBlank { "Музыка" }
                                        ?: "Музыка"
                                    val folderShown = displayedTrackEntries.map { it.second }

                                    Column(
                                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        ScreenHeader(
                                            title = folderName,
                                            subtitle = if (searchQuery.isNotBlank()) {
                                                "${displayedTracks.size} найдено"
                                            } else {
                                                "Папка · ${formatRussianTrackCount(displayedTracks.size)}"
                                            },
                                            onBack = {
                                                selectedFolderPath = null
                                                searchQuery = ""
                                            },
                                            actions = {
                                                TrackSortControl(
                                                    selectedOption = trackSortOption,
                                                    ascending = trackSortAscending,
                                                    onOptionChange = { trackSortOption = it },
                                                    onToggleOrder = { trackSortAscending = !trackSortAscending }
                                                )
                                            }
                                        )

                                        Text(
                                            text = selectedFolderPath ?: "",
                                            color = SecondaryText,
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        if (displayedTracks.isNotEmpty() || searchQuery.isNotBlank()) {
                                            SearchPill(
                                                value = searchQuery,
                                                onValueChange = { searchQuery = it },
                                                placeholder = "Поиск в папке"
                                            )
                                        }

                                        PlayShuffleRow(
                                            onPlay = { if (folderShown.isNotEmpty()) playPlaylistTrack(folderShown, 0) },
                                            onShuffle = { if (folderShown.isNotEmpty()) playPlaylistTrack(smartShuffle(folderShown), 0) },
                                            enabled = folderShown.isNotEmpty()
                                        )
                                    }
                                }
                            }

                            itemsIndexed(
                                items = displayedTrackEntries,
                                key = { _, item -> "${item.second.id}_${item.first}" }
                            ) { _, item ->

                                val originalIndex = item.first
                                val track = item.second

                                TrackRow(
                                    track = track,
                                    isSelected = loadedTrackId == track.id,
                                    onClick = {
                                        playTrack(
                                            originalIndex,
                                            useFolderQueue = showingFolders && selectedFolderPath != null
                                        )
                                    },
                                    isFavorite = track.id.toString() in favoriteTrackIds,
                                    onFavoriteClick = {
                                        toggleFavorite(track)
                                    },
                                    onMore = { openTrackMenu(track) }
                                )
                            }
                        }
                    }
                    if (!showingFolders || selectedFolderPath != null) {
                        AlphabetQuickNav(
                            tracks = displayedTrackEntries.map { it.second },
                            language = generalAlphabetLanguage,
                            onLanguageChange = { generalAlphabetLanguage = it },
                            onLetter = { letter ->
                                val target = displayedTrackEntries.indexOfFirst { it.second.title.trim().firstOrNull()?.uppercaseChar() == letter }
                                if (target >= 0) coroutineScope.launch { generalTrackListState.scrollToItem(target) }
                            }
                        )
                    }
                }
            }
    }
}
