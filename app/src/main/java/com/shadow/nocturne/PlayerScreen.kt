package com.shadow.nocturne

import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
