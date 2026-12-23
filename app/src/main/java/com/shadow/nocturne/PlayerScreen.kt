package com.shadow.nocturne

import androidx.compose.material.icons.filled.MusicNote
import kotlin.math.roundToInt
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.shadow.nocturne.ui.theme.ActionsPlacement
import com.shadow.nocturne.ui.theme.ButtonsLayout
import com.shadow.nocturne.ui.theme.PlayerLayout
import com.shadow.nocturne.ui.theme.ProgressStyle
import com.shadow.nocturne.ui.theme.TitleAlign
import com.shadow.nocturne.ui.theme.TitlePosition
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.accentBackground
import com.shadow.nocturne.ui.theme.softAccentBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.cardShape

internal const val PAGE_QUEUE = "Очередь"
internal const val PAGE_SONG = "Песня"
internal const val PAGE_LYRICS = "Текст"

// Порядок вкладок слева направо.
internal val PlayerPages = listOf(PAGE_QUEUE, PAGE_SONG, PAGE_LYRICS)

/**
 * Единый экран плеера: «Песня», «Текст» и «Очередь» работают на общем каркасе
 * (одинаковая шапка и кнопка сворачивания) и переключаются свайпом или вкладками.
 */
@Composable
internal fun PlayerHost(
    section: String,
    onSectionChange: (String) -> Unit,
    onCollapse: () -> Unit,
    track: AudioTrack?,
    nocturnePlayer: NocturnePlayer,
    positionProvider: () -> Long,
    trackDuration: Long,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onFavorite: () -> Unit,
    onSeekChange: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onShuffleQueue: () -> Unit,
    repeatMode: Int,
    onRepeatModeChange: (Int) -> Unit,
    onAddToPlaylist: () -> Unit,
    onNavigateToCategory: (String, AudioTrack) -> Unit,
    queueTracks: List<AudioTrack>,
    currentQueueIndex: Int,
    onQueueTrackClick: (Int) -> Unit,
    onQueueRemove: (Int) -> Unit,
    onQueueMore: (Int) -> Unit,
    onQueueMove: (Int, Int) -> Unit,
    onQueueClear: () -> Unit,
    onSetShuffle: (Boolean) -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit,
    onPlaybackOptions: () -> Unit
) {

    var shuffleEnabled by remember {
        mutableStateOf(nocturnePlayer.isShuffleEnabled())
    }

    DisposableEffect(nocturnePlayer) {
        nocturnePlayer.onShuffleChanged = { enabled ->
            shuffleEnabled = enabled
        }

        shuffleEnabled = nocturnePlayer.isShuffleEnabled()

        onDispose {
            nocturnePlayer.onShuffleChanged = null
        }
    }

    val pagerState = rememberPagerState(
        initialPage = PlayerPages.indexOf(section).coerceAtLeast(0),
        pageCount = { PlayerPages.size }
    )
    val latestSection by rememberUpdatedState(section)

    // Пока перетаскивается трек в очереди, свайп между страницами отключён.
    var queueDragging by remember { mutableStateOf(false) }

    // Соседние страницы подключаются сразу после открытия, а не при первом свайпе. Тогда свайпы и
    // быстрые переключения вкладок не создают страницы заново: именно создание страницы очереди
    // (тысячи узлов Compose) давало подвисания.
    var keepPagesComposed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(400L)
        keepPagesComposed = true
    }

    // Выбор вкладки (или внешний переход) прокручивает страницы.
    LaunchedEffect(section) {
        val target = PlayerPages.indexOf(section).coerceAtLeast(0)

        if (pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    // Свайп между страницами обновляет текущий раздел.
    LaunchedEffect(pagerState.settledPage) {
        val name = PlayerPages[pagerState.settledPage]

        if (name != latestSection) {
            onSectionChange(name)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
    // Фон из обложки (размытие или цвет) лежит под всем содержимым плеера.
    PlayerBackdrop()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 18.dp)
    ) {
        PlayerTopBar(
            pagerState = pagerState,
            onSelectPage = { index -> onSectionChange(PlayerPages[index]) },
            onCollapse = onCollapse,
            track = track,
            queueIsEmpty = queueTracks.isEmpty(),
            onAddToPlaylist = onAddToPlaylist,
            onNavigateToCategory = onNavigateToCategory,
            onClearQueue = onQueueClear,
            onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
            onPlaybackOptions = onPlaybackOptions
        )

        Spacer(Modifier.height(14.dp))

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = if (keepPagesComposed) PlayerPages.size - 1 else 0,
            userScrollEnabled = !queueDragging,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            when (PlayerPages[page]) {
                PAGE_SONG -> SongPage(
                    track = track,
                    isFavorite = isFavorite,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onShuffleQueue = onShuffleQueue,
                    onRepeatModeChange = onRepeatModeChange,
                    onFavorite = onFavorite
                )

                PAGE_LYRICS -> LyricsPage(track = track, positionProvider = positionProvider, onSeekTo = onSeekFinished)

                else -> QueuePage(
                    tracks = queueTracks,
                    currentIndex = currentQueueIndex,
                    onTrackClick = onQueueTrackClick,
                    onRemove = onQueueRemove,
                    onMore = onQueueMore,
                    onMove = onQueueMove,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onSetShuffle = onSetShuffle,
                    onRepeatModeChange = onRepeatModeChange,
                    onDraggingChange = { queueDragging = it }
                )
            }
        }

        // Одно и то же управление на всех страницах. Раньше на странице очереди блок заменялся
        // компактным: замена посреди жеста заставляла компоновать новый блок и давала подвисание.
        PlayerTransport(
            track = track,
            positionProvider = positionProvider,
            trackDuration = trackDuration,
            isPlaying = isPlaying,
            onSeekChange = onSeekChange,
            onSeekFinished = onSeekFinished,
            onPrevious = onPrevious,
            onPlayPause = onPlayPause,
            onNext = onNext,
            actions = {
                PlayerActionButtons(
                    track = track,
                    isFavorite = isFavorite,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onShuffleQueue = onShuffleQueue,
                    onRepeatModeChange = onRepeatModeChange,
                    onFavorite = onFavorite
                )
            }
        )
    }
    }
}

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
                    shape = cardShape(22),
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
                                modifier = Modifier.size(42.dp).clip(cardShape(13)).background(Purple.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Purple, modifier = Modifier.size(23.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ИНФОРМАЦИЯ О ТРЕКЕ", color = Purple, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                                Text(track.title.ifBlank { "Без названия" }, color = MainText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
                    Text("Очередь будет сохранена как новый плейлист.", color = SecondaryText, fontSize = 13.sp)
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
                .clip(cardShape(17))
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

/** Страница «Песня»: обложка, название и быстрые переключатели. */
@Composable
internal fun SongPage(
    track: AudioTrack?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onShuffleQueue: () -> Unit,
    onRepeatModeChange: (Int) -> Unit,
    onFavorite: () -> Unit
) {
    val centered = PlayerLayout.titleAlign == TitleAlign.Center
    val actionsInTitle = PlayerLayout.actionsPlacement == ActionsPlacement.InTitle && PlayerLayout.anyAction

    // Название, исполнитель и (если выбрано) кнопки действий рядом: блок один, его положение — над обложкой или под ней.
    val titleBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
            ) {
                AnimatedContent(
                    targetState = track?.title ?: "Трек не выбран",
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "TrackTitleTransition"
                ) { title ->
                    Text(
                        text = title,
                        color = MainText,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (centered) TextAlign.Center else TextAlign.Start
                    )
                }

                if (PlayerLayout.showArtist) {
                    Spacer(Modifier.height(7.dp))

                    AnimatedContent(
                        targetState = track?.artist ?: "Выбери музыку в библиотеке",
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "TrackArtistTransition"
                    ) { artist ->
                        Text(
                            text = artist,
                            color = SecondaryText,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (centered) TextAlign.Center else TextAlign.Start
                        )
                    }
                }
            }

            if (actionsInTitle) {
                PlayerActionButtons(
                    track = track,
                    isFavorite = isFavorite,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onShuffleQueue = onShuffleQueue,
                    onRepeatModeChange = onRepeatModeChange,
                    onFavorite = onFavorite
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(if (PlayerLayout.titlePosition == TitlePosition.Above) 8.dp else 28.dp))

        if (PlayerLayout.titlePosition == TitlePosition.Above) {
            titleBlock()
            Spacer(Modifier.height(16.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = track,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "AlbumCoverTransition",
                modifier = Modifier
                    .fillMaxWidth(PlayerLayout.coverSize.fraction)
                    .aspectRatio(1f)
            ) { displayedTrack ->
                AlbumCover(
                    track = displayedTrack,
                    modifier = Modifier.fillMaxSize(),
                    large = true
                )
            }
        }

        if (PlayerLayout.titlePosition == TitlePosition.Below) {
            Spacer(Modifier.height(28.dp))
            titleBlock()
        }
    }
}

/** Кнопки «перемешать очередь», «повтор» и «в избранное»; показываются те, что включены в настройках плеера. */
@Composable
internal fun PlayerActionButtons(
    track: AudioTrack?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onShuffleQueue: () -> Unit,
    onRepeatModeChange: (Int) -> Unit,
    onFavorite: () -> Unit
) {
    if (PlayerLayout.showShuffle) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null, onClick = onShuffleQueue),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = "Перемешать очередь",
                tint = if (shuffleEnabled) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (PlayerLayout.showRepeat) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null) {
                    onRepeatModeChange(
                        when (repeatMode) {
                            2 -> 3 // Выкл. -> повтор очереди
                            3 -> 1 // Повтор очереди -> повтор одного трека
                            1 -> 2 // Повтор одного трека -> выкл.
                            else -> 3
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (repeatMode == 1) Icons.Default.RepeatOne else Icons.Default.Repeat,
                contentDescription = when (repeatMode) {
                    0 -> "Повтор: остановка после текущего трека"
                    1 -> "Повтор: текущий трек"
                    2 -> "Повтор: очередь до конца"
                    else -> "Повтор: вся очередь"
                },
                tint = if (repeatMode == 1 || repeatMode == 3) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (PlayerLayout.showFavorite) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null, onClick = onFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (isFavorite) "Убрать из избранного" else "Добавить в избранное",
                tint = if (isFavorite) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/** Страница «Текст»: синхронный текст (файл .lrc или теги) с подсветкой строки или обычный текст песни. */
@Composable
internal fun LyricsPage(track: AudioTrack?, positionProvider: () -> Long, onSeekTo: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NocturneThemeState.lyricsMarginDp.dp)
    ) {
            val context = LocalContext.current
            var onlineVersion by remember { mutableStateOf(0) }
            val found by produceState<TrackLyrics?>(null, track?.id, LyricsFolder.treeUri, onlineVersion) {
                value = if (track == null) null else withContext(Dispatchers.IO) {
                    loadTrackLyrics(context, track)
                }
            }
            val lyrics = found?.plain
            val synced = found?.synced

            // Автозагрузка (если включена в настройках): трек без текста ищется сам, не чаще раза в 30 дней.
            LaunchedEffect(track?.id, onlineVersion) {
                val app = context.applicationContext

                if (track == null || !LyricsSourceSettings.autoFetch(app) || !LyricsSourceSettings.networkAllowed(app)) return@LaunchedEffect

                // Пауза, чтобы быстрое листание треков не запускало запросы.
                delay(1200)

                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        if (!loadTrackLyrics(app, track).isEmpty) false
                        else OnlineLyrics.download(app, track, syncedOnly = false, skipRecentMiss = true)
                    }.getOrDefault(false)
                }

                if (ok) onlineVersion++
            }

            if (synced != null) {
                SyncedLyricsView(
                    track = track,
                    lines = synced,
                    positionProvider = positionProvider,
                    onSeekTo = onSeekTo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            } else if (lyrics.isNullOrBlank()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Purple, modifier = Modifier.size(48.dp))
                        Text(text = "Текст песни", color = MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (track == null) "Сначала выбери трек" else "У этого трека нет текста: ни в тегах файла, ни в файле .lrc выбранной папки",
                            color = SecondaryText,
                            fontSize = 13.sp
                        )
                        if (track != null) OnlineLyricsButton(track, syncedOnly = false) { onlineVersion++ }
                    }
                }
            } else {
                // Текст делится на куплеты и рисуется лениво: один большой Text измерялся целиком
                // на главном потоке (в отчёте нагрузки LineBreaker.nComputeLineBreaks до 157 мс).
                val stanzas = remember(lyrics) { splitStanzas(lyrics) }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val widthPx = with(LocalDensity.current) { maxWidth.toPx() }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item(key = "header") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("ТЕКСТ ПЕСНИ", color = Purple, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(18.dp))
                                Text(track?.title.orEmpty(), color = MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                Text(track?.artist.orEmpty(), color = SecondaryText, fontSize = 13.sp, textAlign = TextAlign.Center)
                                if (track != null) OnlineLyricsButton(track, syncedOnly = true) { onlineVersion++ }
                                Spacer(Modifier.height(24.dp))
                            }
                        }

                        items(count = stanzas.size) { index ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                LyricsStanza(lines = stanzas[index], widthPx = widthPx)
                                Spacer(Modifier.height((NocturneThemeState.lyricsSizeSp * 0.9f).dp))
                            }
                        }

                        item(key = "footer") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
    }
}

/** Прогресс и основные кнопки управления для страниц «Песня» и «Текст». */
@Composable
internal fun PlayerTransport(
    track: AudioTrack?,
    positionProvider: () -> Long,
    trackDuration: Long,
    isPlaying: Boolean,
    onSeekChange: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    actions: @Composable () -> Unit = {}
) {

    // Позиция читается здесь: каждые 300 мс перекомпонуется только этот блок.
    val currentPosition = positionProvider()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(16.dp))

            // Прогресс воспроизведения.
            var seekPosition by remember(trackDuration) {
                mutableStateOf(currentPosition)
            }

            val progress = if (trackDuration > 0L) {
                (currentPosition.toFloat() / trackDuration.toFloat())
                    .coerceIn(0f, 1f)
            } else {
                0f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(trackDuration) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                if (trackDuration > 0L && size.width > 0) {
                                    Haptics.tick()

                                    val position = (
                                            offset.x / size.width * trackDuration
                                            ).toLong().coerceIn(0L, trackDuration)

                                    seekPosition = position
                                    onSeekChange(position)
                                }
                            },
                            onDrag = { change, _ ->
                                if (trackDuration > 0L && size.width > 0) {
                                    val position = (
                                            change.position.x / size.width * trackDuration
                                            ).toLong().coerceIn(0L, trackDuration)

                                    seekPosition = position
                                    onSeekChange(position)
                                }
                            },
                            onDragEnd = {
                                Haptics.tick()
                                onSeekFinished(seekPosition)
                            },
                            onDragCancel = {
                                onSeekFinished(seekPosition)
                            }
                        )
                    }
                    .pointerInput(trackDuration) {
                        detectTapGestures { offset ->
                            if (trackDuration > 0L && size.width > 0) {
                                val position = (
                                        offset.x / size.width * trackDuration
                                        ).toLong().coerceIn(0L, trackDuration)

                                seekPosition = position
                                onSeekChange(position)
                                onSeekFinished(position)
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                PlayerProgressVisual(
                    style = PlayerLayout.progressStyle,
                    progress = progress,
                    showThumb = track != null && trackDuration > 0L,
                    playing = isPlaying
                )
            }

            Spacer(Modifier.height(4.dp))

            // Текущее время и длительность трека.
            if (PlayerLayout.showTimes) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(currentPosition),
                        color = Purple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        text = formatDuration(trackDuration),
                        color = SecondaryText,
                        fontSize = 12.sp
                    )
                }
            }

            // Кнопки действий под полосой (если выбрано в настройках плеера).
            if (PlayerLayout.actionsPlacement == ActionsPlacement.UnderProgress && PlayerLayout.anyAction) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actions()
                }
            }

            // Управление воспроизведением
            // Анимация нажатия кнопок.
            val previousInteraction = remember { MutableInteractionSource() }
            val previousPressed by previousInteraction.collectIsPressedAsState()
            val previousScale by animateFloatAsState(
                targetValue = if (previousPressed) 0.90f else 1f,
                animationSpec = spring(),
                label = "PreviousButtonScale"
            )

            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playScale by animateFloatAsState(
                targetValue = if (playPressed) 0.92f else 1f,
                animationSpec = spring(),
                label = "PlayButtonScale"
            )

            val nextInteraction = remember { MutableInteractionSource() }
            val nextPressed by nextInteraction.collectIsPressedAsState()
            val nextScale by animateFloatAsState(
                targetValue = if (nextPressed) 0.90f else 1f,
                animationSpec = spring(),
                label = "NextButtonScale"
            )

            // Управление воспроизведением.
            val sideSize = PlayerLayout.buttonSize.sideDp.dp
            val mainSize = PlayerLayout.buttonSize.mainDp.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (PlayerLayout.buttonsLayout == ButtonsLayout.Compact) {
                    Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)
                } else {
                    Arrangement.SpaceEvenly
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Предыдущий трек.
                Box(
                    modifier = Modifier
                        .size(sideSize)
                        .graphicsLayer {
                            scaleX = previousScale
                            scaleY = previousScale
                        }
                        .background(
                            SecondaryText.copy(alpha = 0.12f),
                            CircleShape
                        )
                        .clickable(
                            interactionSource = previousInteraction,
                            enabled = track != null,
                            onClick = onPrevious
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Предыдущий трек",
                        tint = if (track != null) MainText else SecondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Главная кнопка Play/Pause.
                Box(
                    modifier = Modifier
                        .size(mainSize)
                        .graphicsLayer {
                            scaleX = playScale
                            scaleY = playScale
                        }
                        .accentBackground(CircleShape)
                        .clickable(
                            interactionSource = playInteraction,
                            enabled = track != null,
                            onClick = onPlayPause
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            fadeIn() togetherWith fadeOut()
                        },
                        label = "PlayPauseTransition"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playing) "Пауза" else "Воспроизвести",
                            tint = Background,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Следующий трек.
                Box(
                    modifier = Modifier
                        .size(sideSize)
                        .graphicsLayer {
                            scaleX = nextScale
                            scaleY = nextScale
                        }
                        .background(
                            SecondaryText.copy(alpha = 0.12f),
                            CircleShape
                        )
                        .clickable(
                            interactionSource = nextInteraction,
                            enabled = track != null,
                            onClick = onNext
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Следующий трек",
                        tint = if (track != null) MainText else SecondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

        Spacer(Modifier.height(8.dp))
    }
}

/** Полоса прогресса выбранного вида; касания и перетаскивание обрабатывает внешний контейнер высотой 24 dp. */
@Composable
private fun PlayerProgressVisual(style: ProgressStyle, progress: Float, showThumb: Boolean, playing: Boolean) {
    when (style) {
        ProgressStyle.Wave -> WaveProgress(progress = progress, showThumb = showThumb, playing = playing)

        else -> {
            val trackHeight = when (style) {
                ProgressStyle.Thin -> 2.dp
                ProgressStyle.Thick -> 10.dp
                else -> 4.dp
            }
            val thumbSize = when (style) {
                ProgressStyle.Thin -> 0.dp
                ProgressStyle.Thick -> 20.dp
                else -> 12.dp
            }

            // Фоновая дорожка.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .background(NocturneColors.overlay(0.10f), RoundedCornerShape(50))
            )

            // Заполненная часть.
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(trackHeight)
                    .accentBackground(RoundedCornerShape(50))
            )

            // Круглый ползунок.
            if (showThumb && thumbSize > 0.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(24.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(thumbSize)
                            .background(Purple, CircleShape)
                    )
                }
            }
        }
    }
}

/** Волнистая полоса: сыгранная часть — бегущая волна, остальное — прямая линия. Волна движется, только пока играет музыка. */
@Composable
private fun WaveProgress(progress: Float, showThumb: Boolean, playing: Boolean) {
    if (playing) {
        val transition = rememberInfiniteTransition(label = "WaveShift")
        val shift: State<Float> = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
            label = "WavePhase"
        )

        WaveCanvas(progress = progress, showThumb = showThumb, phase = { shift.value })
    } else {
        WaveCanvas(progress = progress, showThumb = showThumb, phase = { 0f })
    }
}

@Composable
private fun WaveCanvas(progress: Float, showThumb: Boolean, phase: () -> Float) {
    val accent = Purple
    val rest = NocturneColors.overlay(0.14f)

    Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
        val width = size.width
        val centerY = size.height / 2f
        val stroke = 3.dp.toPx()
        val amplitude = 4.dp.toPx()
        val wavelength = 20.dp.toPx()
        val currentPhase = phase()
        val x = width * progress.coerceIn(0f, 1f)

        fun waveY(px: Float): Float {
            // Волна плавно нарастает от начала полосы, чтобы линия не «прыгала» у левого края.
            val ramp = (px / (wavelength * 0.75f)).coerceIn(0f, 1f)

            return centerY + amplitude * ramp * sin((px / wavelength) * 2f * PI.toFloat() - currentPhase)
        }

        drawLine(rest, Offset(x, centerY), Offset(width, centerY), strokeWidth = stroke, cap = StrokeCap.Round)

        if (x > 0f) {
            val path = Path()

            path.moveTo(0f, waveY(0f))

            var px = 2f

            while (px < x) {
                path.lineTo(px, waveY(px))
                px += 2f
            }

            path.lineTo(x, waveY(x))
            drawPath(path, accent, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        if (showThumb) drawCircle(accent, radius = 6.dp.toPx(), center = Offset(x, waveY(x)))
    }
}
