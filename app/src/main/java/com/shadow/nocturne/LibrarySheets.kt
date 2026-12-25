@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

@Composable
private fun FilterChipOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Purple else MainText,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) NocturneColors.PurpleSoft else NocturneColors.Panel)
            .clickable { Haptics.tick(); onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun FilterGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = SecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

/** Фильтры библиотеки: применяются сразу ко всем разделам (песни, группы, страницы групп). */
@Composable
internal fun LibraryFilterSheet(vm: NocturneViewModel) {
    if (!vm.showLibraryFilters) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filter = vm.libraryFilter
    val formats = remember(vm.audioTracks) {
        vm.audioTracks.groupingBy { formatLabelFromMime(it.mimeType) }.eachCount().entries
            .sortedByDescending { it.value }.map { it.key }
    }
    val matching = remember(filter, vm.audioTracks, vm.favoriteTrackIds, vm.mostPlayedCounts, vm.genreByTrackId) {
        val now = System.currentTimeMillis() / 1000L

        vm.audioTracks.count { track ->
            filter.matches(
                trackFactsOf(track, vm.favoriteTrackIds, vm.mostPlayedCounts[track.id] ?: 0, vm.genreByTrackId.containsKey(track.id)),
                now
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = { vm.showLibraryFilters = false },
        sheetState = sheetState,
        containerColor = NocturneColors.PanelRaisedSolid,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SecondaryText.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .steadySheetScroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Фильтры", color = MainText, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.libraryFilter = LibraryFilter() }, enabled = filter.isActive) {
                    Text("Сбросить", color = if (filter.isActive) Purple else SecondaryText)
                }
            }

            Text("Подходит треков: $matching из ${vm.audioTracks.size}", color = SecondaryText, fontSize = 13.sp)

            FilterGroup("Подборка") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipOption("Избранное", filter.favoritesOnly) { vm.libraryFilter = filter.copy(favoritesOnly = !filter.favoritesOnly) }
                    FilterChipOption("Без тегов (исполнитель, альбом, жанр)", filter.incompleteTagsOnly) {
                        vm.libraryFilter = filter.copy(incompleteTagsOnly = !filter.incompleteTagsOnly)
                    }
                }
            }

            FilterGroup("Прослушивания") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlaysFilter.values().forEach { option ->
                        FilterChipOption(option.title, filter.plays == option) { vm.libraryFilter = filter.copy(plays = option) }
                    }
                }
            }

            FilterGroup("Добавлены") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Когда угодно", 1 to "За сутки", 7 to "За неделю", 30 to "За месяц", 365 to "За год").forEach { (days, label) ->
                        FilterChipOption(label, filter.addedDays == days) { vm.libraryFilter = filter.copy(addedDays = days) }
                    }
                }
            }

            FilterGroup("Длительность") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DurationFilter.values().forEach { option ->
                        FilterChipOption(option.title, filter.duration == option) { vm.libraryFilter = filter.copy(duration = option) }
                    }
                }
            }

            if (formats.size > 1) {
                FilterGroup("Формат файла") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        formats.forEach { format ->
                            FilterChipOption(format, format in filter.formats) {
                                vm.libraryFilter = filter.copy(
                                    formats = if (format in filter.formats) filter.formats - format else filter.formats + format
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Действия над группой ----------

@Composable
private fun GroupMenuItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) NocturneColors.Danger else Purple

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { Haptics.click(); onClick() }
            .padding(horizontal = 24.dp)
            .height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = if (danger) NocturneColors.Danger else MainText, fontSize = 15.sp)
    }
}

/** Меню действий над исполнителем, альбомом, жанром или годом: сразу над всеми их треками. */
@Composable
internal fun GroupActionsSheet(vm: NocturneViewModel) {
    val state = vm.groupMenu ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = { vm.groupMenu = null }
    val tracks = state.tracks
    val allFavorite = tracks.isNotEmpty() && tracks.all { it.id.toString() in vm.favoriteTrackIds }

    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = sheetState,
        containerColor = NocturneColors.PanelRaisedSolid,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SecondaryText.copy(alpha = 0.5f)) }
    ) {
        Column(modifier = Modifier.fillMaxWidth().steadySheetScroll().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumCover(track = tracks.firstOrNull(), modifier = Modifier.size(52.dp).clip(cardShape(12)))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.title, color = MainText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.subtitle, color = SecondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = NocturneColors.overlay(0.08f))

            GroupMenuItem(Icons.Default.PlayArrow, "Играть") { close(); vm.playPlaylistTrack(tracks, 0) }
            GroupMenuItem(Icons.Default.Shuffle, "Перемешать") { close(); vm.playPlaylistTrack(vm.smartShuffle(tracks), 0) }
            GroupMenuItem(Icons.Default.SkipNext, "Воспроизвести следующими") {
                close(); vm.enqueueTracksAsNext(tracks); vm.toast("Будут играть следующими: ${formatRussianTrackCount(tracks.size)}")
            }
            GroupMenuItem(Icons.Default.QueueMusic, "Добавить в очередь") {
                close()
                try {
                    vm.nocturnePlayer.addAllToQueue(tracks)
                    vm.syncQueueState()
                    vm.toast("Добавлено в очередь: ${formatRussianTrackCount(tracks.size)}")
                } catch (_: Exception) {
                    vm.toast("Не удалось добавить в очередь")
                }
            }
            GroupMenuItem(Icons.Default.PlaylistAdd, "Добавить в плейлист") { close(); vm.folderTracksToAddToPlaylist = tracks }
            GroupMenuItem(Icons.Default.Favorite, if (allFavorite) "Убрать из избранного" else "Всё в избранное") {
                close()
                vm.coroutineScope.launch { vm.favoritesRepository.setFavorites(tracks.map { it.id.toString() }, !allFavorite) }
            }
            GroupMenuItem(Icons.Default.Share, "Поделиться") { close(); vm.shareTracks(tracks) }

            if (state.onOpen != null) {
                GroupMenuItem(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Открыть") { close(); state.onOpen.invoke() }
            } else {
                GroupMenuItem(Icons.Default.SelectAll, "Выбрать треки") {
                    close()
                    vm.selection.selectAll(tracks)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = NocturneColors.overlay(0.08f))
            GroupMenuItem(Icons.Default.VisibilityOff, "Скрыть из библиотеки") {
                close(); vm.hideTracks(tracks.map { it.id }); vm.toast("Скрыто: ${formatRussianTrackCount(tracks.size)}")
            }
            GroupMenuItem(Icons.Default.DeleteForever, "Удалить с устройства", danger = true) { close(); vm.bulkDeleteTracks = tracks }
        }
    }
}
