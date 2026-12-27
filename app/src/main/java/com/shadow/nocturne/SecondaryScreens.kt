package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import com.shadow.nocturne.ui.theme.NocturneColors
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat

@Composable
internal fun ColumnScope.SecondaryScreens(vm: NocturneViewModel) {

    with<NocturneViewModel, Unit>(vm) {
            if (comingSoonScreen == "Настройки") {
                SettingsScreen(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onBack = {
                        selectedTab = "Главная"
                        comingSoonScreen = null
                    },
                    onRunDiagnostics = { DiagnosticRun.start(vm) },
                    smartMix = smartMixEnabled,
                    onSmartMixChange = { enabled ->
                        smartMixEnabled = enabled
                        playbackPreferences.edit().putBoolean("smart_mix", enabled).apply()
                    },
                    onOpenPersonalization = { showPersonalization = true },
                    onOpenMetadataFix = {
                        editorFromSettings = true
                        libraryManagerPage = "editor"
                        showLibraryManager = true
                    },
                    onOpenLibraryManager = { showLibraryManager = true },
                    vm = vm,
                    shuffleMode = shuffleMode,
                    onShuffleModeChange = { mode ->
                        shuffleMode = mode
                        playbackPreferences.edit().putInt("shuffle_mode", mode.id).apply()
                    }
                )
            } else if (comingSoonScreen != null) {
                val listModifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()

                when (comingSoonScreen) {
                    "Часто прослушиваемые" -> {
                        val popularEntries = remember(mostPlayedCounts, libraryTrackById) {
                            mostPlayedCounts.entries
                                .sortedByDescending { it.value }
                                .take(300)
                                .mapNotNull { entry -> libraryTrackById[entry.key]?.let { it to entry.value } }
                        }

                        TrackListScreen(
                            title = "Часто прослушиваемые",
                            subtitle = if (popularEntries.isEmpty()) {
                                "Топ пока пуст"
                            } else {
                                "Топ ${popularEntries.size} · только прослушанные до конца"
                            },
                            tracks = popularEntries.map { it.first },
                            emptyIcon = Icons.Default.GraphicEq,
                            emptyTitle = "Пока нет данных",
                            emptyMessage = "Трек попадёт сюда после воспроизведения от начала до конца.",
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            showRank = true,
                            trailingByTrackId = popularEntries.associate { it.first.id to "${it.second}×" },
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { openTrackMenu(it) }
                        )
                    }

                    "История" -> {
                        val historyTracks = remember(historyTrackIds, tracksById) {
                            historyTrackIds.mapNotNull { id -> tracksById[id.toString()] }
                        }

                        var showStats by androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(false)
                        }
                        if (showStats) ListenStatsDialog(tracksById, genreByTrackId) { showStats = false }

                        TrackListScreen(
                            title = "История",
                            subtitle = "Не больше $HISTORY_LIMIT треков",
                            tracks = historyTracks,
                            emptyIcon = Icons.Default.History,
                            emptyTitle = "История пока пуста",
                            emptyMessage = "Запусти любой трек — он появится здесь.",
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            headerAction = {
                                androidx.compose.material3.TextButton(onClick = { showStats = true }) {
                                    androidx.compose.material3.Text("Итоги")
                                }
                                if (historyTracks.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(NocturneColors.PanelRaised)
                                            .clickable {
                                                historyTrackIds = emptyList()
                                                historyPreferences.edit().putString("track_ids", "").apply()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Очистить историю",
                                            tint = SecondaryText,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { track ->
                                openTrackMenu(
                                    track,
                                    listOf(
                                        TrackMenuExtra("Убрать из истории", Icons.Default.History) {
                                            // Убираем все записи этого трека из истории.
                                            historyTrackIds = historyTrackIds.filterNot { id -> id == track.id }
                                            historyPreferences.edit().putString("track_ids", historyTrackIds.joinToString(",")).apply()
                                        }
                                    )
                                )
                            }
                        )
                    }

                    "Недавно добавленные" -> {
                        var showCustomPeriod by remember { mutableStateOf(false) }
                        // Момент отсчёта фиксируется при открытии экрана и при смене периода.
                        val nowMs = remember(recentWindow) { System.currentTimeMillis() }
                        val recentTracks = remember(audioTracks, dateAddedByTrackId, recentWindow, nowMs) {
                            filterRecent(audioTracks, nowMs, recentWindow) { dateAddedByTrackId[it.id] ?: 0L }
                        }

                        TrackListScreen(
                            title = "Недавно добавленные",
                            subtitle = "${formatRussianTrackCount(recentTracks.size)} ${recentWindow.subtitle()}",
                            tracks = recentTracks,
                            emptyIcon = Icons.Default.QueueMusic,
                            emptyTitle = if (audioTracks.isEmpty()) "Треков пока нет" else "Нет новых треков",
                            emptyMessage = if (audioTracks.isEmpty()) {
                                "Не удалось найти музыку в медиатеке."
                            } else {
                                "За выбранный период ничего не добавлено. Выбери период побольше."
                            },
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            headerContent = {
                                RecentFilterBar(
                                    selected = recentWindow,
                                    onSelect = {
                                        recentWindow = it
                                        recentPreferences.edit().putString("window", it.serialize()).apply()
                                    },
                                    onCustom = { showCustomPeriod = true }
                                )
                            },
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { openTrackMenu(it) }
                        )

                        if (showCustomPeriod) {
                            RecentCustomDialog(
                                initial = recentWindow,
                                onDismiss = { showCustomPeriod = false },
                                onApply = {
                                    recentWindow = it
                                    recentPreferences.edit().putString("window", it.serialize()).apply()
                                    showCustomPeriod = false
                                }
                            )
                        }
                    }

                    "Недельный микс" -> {
                        val mix = weeklyMixes.firstOrNull { it.id == selectedMixId }
                        val mixTracks = remember(mix, tracksById) {
                            mix?.trackIds?.mapNotNull { id -> tracksById[id] }.orEmpty()
                        }
                        val firstLaunch = dailyPlaylistPreferences.getLong("first_launch_time", System.currentTimeMillis())
                        val daysLeft = remember(mix) { WeeklyMixes.daysLeft(System.currentTimeMillis(), firstLaunch) }

                        TrackListScreen(
                            title = mix?.title ?: "Микс",
                            subtitle = "${formatRussianTrackCount(mixTracks.size)} · обновится через $daysLeft дн.",
                            tracks = mixTracks,
                            emptyIcon = Icons.Default.Shuffle,
                            emptyTitle = "Микс пуст",
                            emptyMessage = "Миксы собираются раз в 3 дня из треков медиатеки.",
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { openTrackMenu(it) }
                        )
                    }

                    "Случайный микс" -> {
                        val mixTracks = remember(randomMixIds, tracksById) {
                            randomMixIds.mapNotNull { id -> tracksById[id] }
                        }

                        TrackListScreen(
                            title = "Случайный микс",
                            subtitle = if (mixTracks.isEmpty()) {
                                "Медиатека пуста"
                            } else {
                                formatRussianTrackCount(mixTracks.size)
                            },
                            tracks = mixTracks,
                            emptyIcon = Icons.Default.Shuffle,
                            emptyTitle = "Микс пуст",
                            emptyMessage = "Добавь музыку на устройство, и здесь появится случайная подборка.",
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            headerAction = {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(NocturneColors.PanelRaised)
                                        .clickable { rebuildRandomMix() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Собрать новый микс",
                                        tint = SecondaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { openTrackMenu(it) }
                        )
                    }

                    "Послушать снова" -> {
                        val repeatEntries = remember(playLogEntries, libraryTrackById) {
                            PlayLog.listenAgain(playLogEntries, System.currentTimeMillis())
                                .mapNotNull { repeat -> libraryTrackById[repeat.id]?.let { it to repeat.plays } }
                        }

                        TrackListScreen(
                            title = "Послушать снова",
                            subtitle = if (repeatEntries.isEmpty()) {
                                "Пока нет повторов"
                            } else {
                                formatRussianTrackCount(repeatEntries.size)
                            },
                            tracks = repeatEntries.map { it.first },
                            emptyIcon = Icons.Default.Repeat,
                            emptyTitle = "Пока нет повторов",
                            emptyMessage = "Трек появится здесь, если дослушать его до конца минимум два раза за 72 часа.",
                            favoriteIds = favoriteTrackIds,
                            shuffler = { smartShuffle(it) },
                            searchKeys = searchKeys,
                            modifier = listModifier,
                            trailingByTrackId = repeatEntries.associate { it.first.id to "${it.second}×" },
                            onBack = { comingSoonScreen = null },
                            onPlay = { list, index -> playPlaylistTrack(list, index) },
                            onFavorite = { toggleFavorite(it) },
                            onMore = { openTrackMenu(it) }
                        )
                    }

                    else -> {
                        // Неизвестный раздел: заглушки не показываем, возвращаемся на главную.
                        androidx.compose.runtime.LaunchedEffect(comingSoonScreen) { comingSoonScreen = null }
                    }
                }
            }
    }
}
