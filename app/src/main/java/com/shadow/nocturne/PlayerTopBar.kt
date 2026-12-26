package com.shadow.nocturne

import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.softAccentBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.shadow.nocturne.ui.theme.cardShape

/** Общая шапка всех страниц плеера: сворачивание, вкладки и меню действий. */
@Composable
internal fun PlayerTopBar(
    pagerState: PagerState,
    onSelectPage: (Int) -> Unit,
    onCollapse: () -> Unit,
    track: AudioTrack?,
    queueIsEmpty: Boolean,
    onAddToPlaylist: () -> Unit,
    onNavigateToCategory: (String, AudioTrack) -> Unit,
    onClearQueue: () -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit,
    onPlaybackOptions: () -> Unit
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showTrackInfo by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var newQueuePlaylistName by remember { mutableStateOf("Моя очередь") }

    val onQueuePage = pagerState.currentPage == PlayerPages.indexOf(PAGE_QUEUE)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Кнопка сворачивания одинаково расположена на всех страницах.
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NocturneColors.panelRaised(OpacityElement.Player))
                .clickable(onClick = onCollapse),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Свернуть плеер",
                tint = MainText,
                modifier = Modifier.size(26.dp)
            )
        }

        PlayerTabs(
            pagerState = pagerState,
            labels = PlayerPages,
            onSelect = onSelectPage,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        )

        Box {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { showMoreMenu = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Дополнительные действия",
                    tint = MainText,
                    modifier = Modifier.size(22.dp)
                )
            }

            AppDropdownMenu(
                expanded = showMoreMenu,
                onDismissRequest = { showMoreMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Параметры воспроизведения", color = MainText) },
                    onClick = {
                        showMoreMenu = false
                        onPlaybackOptions()
                    }
                )
                if (onQueuePage) {
                    DropdownMenuItem(
                        text = { Text("Сохранить очередь как плейлист", color = MainText) },
                        enabled = !queueIsEmpty,
                        onClick = {
                            showMoreMenu = false
                            newQueuePlaylistName = "Моя очередь"
                            showSaveQueueDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Очистить очередь", color = NocturneColors.Danger) },
                        enabled = !queueIsEmpty,
                        onClick = {
                            showMoreMenu = false
                            onClearQueue()
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Перейти к…", color = MainText) },
                        enabled = track != null,
                        onClick = {
                            showMoreMenu = false
                            showCategoryMenu = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Добавить в плейлист", color = MainText) },
                        enabled = track != null,
                        onClick = {
                            showMoreMenu = false
                            onAddToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Информация", color = MainText) },
                        enabled = track != null,
                        onClick = {
                            showMoreMenu = false
                            showTrackInfo = true
                        }
                    )
                }
            }

            AppDropdownMenu(
                expanded = showCategoryMenu,
                onDismissRequest = { showCategoryMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Исполнитель", color = MainText) },
                    enabled = !track?.artist.isNullOrBlank(),
                    onClick = {
                        showCategoryMenu = false
                        track?.let { onNavigateToCategory("Исполнитель", it) }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Альбом", color = MainText) },
                    enabled = !track?.album.isNullOrBlank(),
                    onClick = {
                        showCategoryMenu = false
                        track?.let { onNavigateToCategory("Альбом", it) }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Папка", color = MainText) },
                    enabled = !track?.folderPath.isNullOrBlank(),
                    onClick = {
                        showCategoryMenu = false
                        track?.let { onNavigateToCategory("Папка", it) }
                    }
                )
            }
        }
    }

        if (showTrackInfo && track != null) {
            val context = LocalContext.current
            val fileInfo by produceState(initialValue = TrackFileInfo(), key1 = track.uri) {
                value = withContext(Dispatchers.IO) { readTrackFileInfo(context, track.uri) }
            }
            Dialog(onDismissRequest = { showTrackInfo = false }) {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.96f).heightIn(max = 720.dp),
                    shape = cardShape(18),
                    color = NocturneColors.PanelRaised,
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 720.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(42.dp).clip(cardShape(14)).background(Purple.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Purple, modifier = Modifier.size(23.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ИНФОРМАЦИЯ О ТРЕКЕ", color = Purple, fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                                Text(track.title.ifBlank { "Без названия" }, color = MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        HorizontalDivider(color = NocturneColors.overlay(0.08f))
                        TrackInfoLine("Исполнитель", track.artist.ifBlank { "Неизвестно" })
                        TrackInfoLine("Альбом", track.album.ifBlank { "Неизвестно" })
                        TrackInfoLine("Длительность", formatDuration(track.duration))
                        TrackInfoLine("Директория", track.folderPath.ifBlank { "Неизвестно" })
                        TrackInfoLine("Размер файла", formatFileSize(fileInfo.sizeBytes))
                        TrackInfoLine("Тип файла", fileInfo.mimeType ?: "Неизвестно")
                        TrackInfoLine("Дата добавления", formatMediaDate(fileInfo.dateAddedSeconds))
                        TrackInfoLine("Дата изменения", formatMediaDate(fileInfo.dateModifiedSeconds))
                        TextButton(onClick = { showTrackInfo = false }, modifier = Modifier.align(Alignment.End)) {
                            Text("Закрыть", color = Purple, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

    if (showSaveQueueDialog) {
        AlertDialog(
            onDismissRequest = { showSaveQueueDialog = false },
            containerColor = NocturneColors.PanelRaisedSolid,
            title = { Text("Сохранить очередь", color = MainText, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text("Очередь будет сохранена как новый плейлист.", color = SecondaryText, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newQueuePlaylistName,
                        onValueChange = { newQueuePlaylistName = it },
                        singleLine = true,
                        label = { Text("Название плейлиста") },
                        colors = appTextFieldColors()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveQueueAsPlaylist(newQueuePlaylistName)
                    showSaveQueueDialog = false
                }, enabled = newQueuePlaylistName.isNotBlank() && !queueIsEmpty) {
                    Text("Сохранить", color = Purple)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveQueueDialog = false }) { Text("Отмена", color = SecondaryText) }
            }
        )
    }
}

/** Вкладки со скользящим индикатором, который следует за свайпом страниц. */
@Composable
internal fun PlayerTabs(
    pagerState: PagerState,
    labels: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .height(40.dp)
            .clip(cardShape(14))
            .background(NocturneColors.panelRaised(OpacityElement.Player))
            .border(1.dp, NocturneColors.Outline, cardShape(14))
    ) {
        val tabWidth = maxWidth / labels.size
        val tabWidthPx = with(LocalDensity.current) { tabWidth.toPx() }
        val selectedIndex = pagerState.currentPage

        Box(
            modifier = Modifier
                .offset {
                    // Смещение читается в фазе раскладки: при свайпе вкладки не перекомпонуются на каждом кадре.
                    val position = pagerState.currentPage + pagerState.currentPageOffsetFraction

                    IntOffset((position * tabWidthPx).roundToInt(), 0)
                }
                .width(tabWidth)
                .fillMaxHeight()
                .padding(3.dp)
                .clip(cardShape(18))
                .background(softAccentBrush())
        )

        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) Purple else SecondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
