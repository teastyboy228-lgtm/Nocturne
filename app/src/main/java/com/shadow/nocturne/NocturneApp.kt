package com.shadow.nocturne

import androidx.compose.runtime.SideEffect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.repeatOnLifecycle
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.backgroundBrush
import kotlinx.coroutines.launch

internal val Background: Color get() = NocturneColors.Background

internal val Panel: Color get() = NocturneColors.Panel

internal val Purple: Color get() = NocturneColors.Purple

internal val MainText: Color get() = NocturneColors.MainText

internal val SecondaryText: Color get() = NocturneColors.SecondaryText

@Composable
fun NocturneApp(vm: NocturneViewModel) {

    val context = LocalContext.current

    with(vm) {
        DisposableEffect(statsStore) {
            // Сервис записал прослушивание: обновляем счётчик и журнал без повторного чтения базы.
            val listener: (Long, Long) -> Unit = { id, timeMs ->
                mostPlayedCounts = mostPlayedCounts + (id to ((mostPlayedCounts[id] ?: 0) + 1))
                playLogEntries = (playLogEntries + PlayLog.Entry(id, timeMs)).takeLast(PlayLog.MAX_ENTRIES)
            }

            statsStore.addListener(listener)

            onDispose { statsStore.removeListener(listener) }
        }

        // Системная кнопка «Назад» поднимается по уровням: плеер → подэкраны → раздел → главная → выход.
        BackHandler {
            when {
                // Выбор нескольких треков закрывается первым.
                selection.mode -> selection.clear()

                showEqualizer -> showEqualizer = false

                showMetadataFix -> showMetadataFix = false

                showLibraryManager -> {
                    if (libraryManagerPage != "main") vm.leaveLibraryPage() else showLibraryManager = false
                }

                showPersonalization -> showPersonalization = false

                showingNowPlaying -> {
                    showingNowPlaying = false
                    nowPlayingSection = "Песня"
                }

                selectedPlaylistId != null -> {
                    selectedPlaylistId = null
                    showingPlaylists = returnToPlaylistList
                    returnToPlaylistList = false
                }

                showingPlaylists -> showingPlaylists = false

                comingSoonScreen == "Настройки" && vm.settingsPage.isNotEmpty() -> vm.settingsPage = ""

                comingSoonScreen != null -> {
                    if (comingSoonScreen == "Настройки") selectedTab = "Главная"
                    comingSoonScreen = null
                }

                libraryEntity != null -> {
                    libraryEntity = null
                    libraryEntityType = null
                }

                selectedFolderPath != null -> selectedFolderPath = null

                showingDailyPlaylist || showingFolders || showingFavorites -> {
                    showingDailyPlaylist = false
                    showingFolders = false
                    showingFavorites = false
                    selectedTab = "Главная"
                }

                librarySearchVisible -> {
                    librarySearchVisible = false
                    searchQuery = ""
                }

                selectedTab != "Главная" -> selectedTab = "Главная"

                else -> {
                    val now = System.currentTimeMillis()

                    if (now - lastBackPressAt < 2_000L) {
                        // Музыка продолжает играть в фоне; остановить её можно из уведомления.
                        (context as? android.app.Activity)?.finish()
                    } else {
                        lastBackPressAt = now
                        Toast.makeText(context, "Нажми «Назад» ещё раз, чтобы выйти", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        // Режим повтора выполняет плеер в сервисе; здесь он применяется и запоминается.
        LaunchedEffect(playbackRepeatMode) {
            nocturnePlayer.setRepeatMode(playbackRepeatMode)
            playbackPreferences.edit().putInt("repeat_mode", playbackRepeatMode).apply()
        }

        // Разрешение на уведомления (Android 13+), чтобы показывалось уведомление плеера.
        val notificationPermissionLauncher =
            rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

        fun requestNotificationPermissionIfNeeded() {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // Загрузка списка музыкальных файлов.
        val permissionLauncher =
            rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { isGranted ->
                hasMusicPermission = isGranted
                requestNotificationPermissionIfNeeded()
                if (isGranted) {
                    coroutineScope.launch {
                        loadAudioTracks()
                    }
                } else {
                    Log.d(
                        "Nocturne",
                        "Доступ к музыке не предоставлен"
                    )
                }
            }

        // Результат системного запроса на удаление файлов.
        val deleteRequestLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            val requestedCount = pendingDeleteCount
            pendingDeleteCount = 0

            if (result.resultCode == android.app.Activity.RESULT_OK) {
                coroutineScope.launch { loadAudioTracks() }
                Toast.makeText(context, "Удалено файлов: $requestedCount", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Удаление отменено", Toast.LENGTH_SHORT).show()
            }
        }

        val playlistCoverPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            val playlistId = playlistCoverTargetId
            if (uri != null && playlistId != null) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Некоторые провайдеры не поддерживают постоянное разрешение;
                    // URI всё равно сохраняем и используем в текущем приложении.
                }
                playlistCoverPreferences.edit().putString(playlistId, uri.toString()).apply()
                playlistCoverUris = playlistCoverUris + (playlistId to uri.toString())
            }
            playlistCoverTargetId = null
        }

        val backupExportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json")
        ) { uri: Uri? -> if (uri != null) exportBackupTo(context, uri) }

        val backupImportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? -> if (uri != null) readBackupFrom(context, uri) }

        // Тип octet-stream: система не дописывает своё расширение к имени «….m3u8».
        val m3uExportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri: Uri? -> if (uri != null) exportM3uTo(context, uri) else m3uExportTargetId = null }

        val m3uImportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri: Uri? -> if (uri != null) importM3uFrom(context, uri) }

        val lyricsFolderLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { uri: Uri? -> if (uri != null) setLyricsFolder(context, uri) }

        // Лаунчеры живут в композиции, поэтому экраны вызывают их через мост uiActions.
        SideEffect {
            uiActions.pickPlaylistCover = { playlistCoverPicker.launch(arrayOf("image/*")) }
            uiActions.launchDeleteRequest = { request -> deleteRequestLauncher.launch(request) }
            uiActions.exportBackup = { backupExportLauncher.launch(BackupManager.FILE_NAME) }
            uiActions.importBackup = { backupImportLauncher.launch(arrayOf("*/*")) }
            uiActions.pickLyricsFolder = { lyricsFolderLauncher.launch(null) }
            uiActions.exportM3u = { fileName -> m3uExportLauncher.launch(fileName) }
            uiActions.importM3u = { m3uImportLauncher.launch(arrayOf("*/*")) }
        }

        // Отклик и данные о громкости готовятся заранее, до первого нажатия и первого трека.
        LaunchedEffect(Unit) {
            Haptics.init(context)
            ReplayGainEngine.init(context)
            LyricsFolder.load(context)
        }

        // Растр фонового изображения читается с диска при запуске и при выборе новой картинки.
        LaunchedEffect(AppBackground.version, AppBackground.hasImage) {
            AppBackground.loadBitmap(context)
        }

        // Выбор треков не переживает смену экрана: список, из которого он делался, уже не виден.
        LaunchedEffect(
            selectedTab, comingSoonScreen, selectedPlaylistId, showingPlaylists, showingFolders, showingFavorites,
            showingDailyPlaylist, showingNowPlaying, selectedFolderPath, showEqualizer, showMetadataFix,
            showLibraryManager, showPersonalization
        ) {
            selection.clear()
        }

        LaunchedEffect(Unit) {
            if (MusicPermission.isGranted(context)) {
                loadAudioTracks()
                requestNotificationPermissionIfNeeded()
            } else {
                permissionLauncher.launch(
                    MusicPermission.getPermission()
                )
            }
        }

        // Следим за изменениями медиатеки: новые, удалённые и переименованные файлы
        // подхватываются без перезапуска приложения.
        DisposableEffect(hasMusicPermission) {
            if (!hasMusicPermission) {
                onDispose { }
            } else {
                var reloadJob: kotlinx.coroutines.Job? = null

                val observer = object : android.database.ContentObserver(
                    android.os.Handler(android.os.Looper.getMainLooper())
                ) {
                    override fun onChange(selfChange: Boolean) {
                        // Объединяем серию быстрых уведомлений в одну перезагрузку.
                        reloadJob?.cancel()
                        reloadJob = coroutineScope.launch {
                            kotlinx.coroutines.delay(1_000L)
                            loadAudioTracks()
                        }
                    }
                }

                context.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    observer
                )

                onDispose {
                    reloadJob?.cancel()
                    context.contentResolver.unregisterContentObserver(observer)
                }
            }
        }

        // Пересобираем подборку автоматически, даже если приложение остаётся открытым в течение суток.
        // Ярлык, нажатый при холодном старте, выполняется, когда библиотека загрузилась.
        LaunchedEffect(audioTracks) {
            runPendingShortcut()
        }

        LaunchedEffect(audioTracks) {
            if (audioTracks.isNotEmpty()) {
                while (true) {
                    refreshDailyPlaylist(audioTracks)
                    val firstLaunch = dailyPlaylistPreferences.getLong("first_launch_time", System.currentTimeMillis())
                    val elapsed = (System.currentTimeMillis() - firstLaunch).coerceAtLeast(0L)
                    val untilNextRefresh = 86_400_000L - (elapsed % 86_400_000L)
                    kotlinx.coroutines.delay(untilNextRefresh.coerceAtLeast(1_000L))
                }
            }
        }

        AutoTasksEffect(vm)

        // Недельные миксы: жанры приходят позже треков, поэтому эффект перезапускается и по ним.
        // Цикл просыпается раз в сутки, чтобы новый трёхдневный период начался и в долго открытом приложении.
        LaunchedEffect(audioTracks, genreByTrackId) {
            if (audioTracks.isNotEmpty() && genreByTrackId.isNotEmpty()) {
                while (true) {
                    refreshWeeklyMixes(audioTracks)
                    val firstLaunch = dailyPlaylistPreferences.getLong("first_launch_time", System.currentTimeMillis())
                    val elapsed = (System.currentTimeMillis() - firstLaunch).coerceAtLeast(0L)
                    kotlinx.coroutines.delay((86_400_000L - (elapsed % 86_400_000L)).coerceAtLeast(1_000L))
                }
            }
        }

        DisposableEffect(nocturnePlayer) {
            // Большая очередь достраивается порциями: список в интерфейсе обновляется по ходу.
            nocturnePlayer.onQueueChanged = {
                syncQueueState()
            }

            nocturnePlayer.onTrackChanged = { mediaId ->
                mediaId?.toLongOrNull()?.let { recordTrackHistory(it) }
                // Список id очереди перечитываем, только если очередь изменилась без нашего ведома
                // (например, восстановилась сервисом). На каждой смене трека это O(n).
                if (queueTrackIds.size != nocturnePlayer.getQueueSize()) {
                    syncQueueState()
                }

                val newIndex = mediaId?.toLongOrNull()
                    ?.let { latestLibraryIndexById[it] }
                    ?: -1

                if (newIndex >= 0) {
                    selectedTrack = newIndex
                    loadedTrackId = audioTracks[newIndex].id
                } else if (mediaId == null) {
                    loadedTrackId = null
                    selectedTrack = 0
                    isPlaying = false
                } else {
                    loadedTrackId = mediaId.toLongOrNull()
                }
            }

            onDispose {
                nocturnePlayer.onTrackChanged = null
                nocturnePlayer.onQueueChanged = null
            }
        }

        // Частое обновление позиции нужно только на полноэкранном плеере.
        // В остальных экранах реже опрашиваем MediaPlayer, чтобы не перерисовывать весь интерфейс.
        LaunchedEffect(nocturnePlayer, loadedTrackId, showingNowPlaying) {
            suspend fun pollPlayer() {
                while (true) {
                    // Во время перемотки позицию задаёт ползунок, иначе он дёргался бы назад.
                    if (!isSeeking) {
                        currentPosition = nocturnePlayer.currentPosition().coerceAtLeast(0L)
                    }

                    trackDuration = nocturnePlayer.duration().coerceAtLeast(0L)
                    isPlaying = nocturnePlayer.isPlaying()

                    kotlinx.coroutines.delay(
                        if (showingNowPlaying) 300L else 1_000L
                    )
                }
            }

            // Пока приложение свернуто или экран выключен, интерфейс не нужно обновлять:
            // опрос приостанавливается и сразу возобновляется при возвращении.
            val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle

            if (lifecycle != null) {
                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                    pollPlayer()
                }
            } else {
                pollPlayer()
            }
        }

        DisposableEffect(nocturnePlayer) {
            nocturnePlayer.onTrackEnded = {
                // Повтор трека и очереди выполняет сам плеер, поэтому сюда воспроизведение
                // доходит только в конце очереди. Прослушивания считает сервис.
                isPlaying = false
            }
            onDispose {
                nocturnePlayer.onTrackEnded = null
            }
        }

        // ---- Интерфейс: каркас и экраны ----
        CompositionLocalProvider(LocalSelection provides vm.selection) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            // Сплошную заливку Surface не рисуем: её целиком перекрывает фон-градиент ниже,
            // то есть это был лишний полноэкранный проход GPU на каждом кадре.
            color = androidx.compose.ui.graphics.Color.Transparent
        ) {
            // Своё фоновое изображение (Персонализация → Фон) лежит под всем интерфейсом, в том числе под системными панелями.
            BackgroundImageLayer(Modifier.fillMaxSize())

            // Цвета и фон плеера из обложки играющего трека (Персонализация → Плеер).
            CoverColorsDriver(vm)
            WidgetStyleSync(vm)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backgroundBrush())
                    // На Android 15+ приложение рисуется под системными панелями — отступаем от них.
                    .systemBarsPadding()
                    .exposeTestTags()
            ) {
                if (!showingNowPlaying) {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                    val navigationOnTop = NocturneThemeState.navigationOnTop

                    if (navigationOnTop) AppNavigationBar(vm)
                    LibraryScreen(vm)
                    DailyPlaylistScreen(vm)
                    SecondaryScreens(vm)
                    HomeScreen(vm)
                    FoldersFavoritesScreen(vm)
                    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
                    androidx.compose.runtime.LaunchedEffect(vm.audioTracks.isNotEmpty()) {
                        if (vm.audioTracks.isNotEmpty()) vm.runAutoBackup(appContext)
                    }
                    // В настройках мини-плеер только отнимает место.
                    if (vm.comingSoonScreen != "Настройки") MiniPlayer(vm)
                    if (!navigationOnTop) AppNavigationBar(vm)
                }
            }

            PlayerOverlay(vm)

            // Общая подложка для экранов поверх основного: они сами фон не рисуют (видна картинка фона).
            val playlistDetailOpen = vm.selectedPlaylistId != null && !vm.showingPlaylists &&
                vm.userPlaylists.any { it.id == vm.selectedPlaylistId }

            if (vm.showEqualizer || vm.showMetadataFix || vm.showLibraryManager ||
                vm.showPersonalization || vm.showingPlaylists || playlistDetailOpen
            ) {
                OverlayBackdrop()
            }

            EqualizerOverlay(vm)
            LibraryManagerOverlay(vm)

            // Персонализация закрывает всю страницу, включая навигацию.
            if (vm.showPersonalization) {
                PersonalizationMarket(
                    onDismiss = { vm.showPersonalization = false },
                    modifier = Modifier.systemBarsPadding()
                )
            }
            PlaylistManagementOverlay(vm)
            PlaylistDetailOverlay(vm)
            DiagnosticRunDialog()

            // Панели выбора нескольких треков: поверх всех экранов, пока выбор включён.
            if (vm.selection.mode) {
                Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                    SelectionTopBar(vm, Modifier.align(Alignment.TopCenter))
                    SelectionActionBar(vm, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        }

        FolderDeleteDialog(vm)
        TrackDeleteDialog(vm)
        AddToPlaylistDialog(vm)
        TrackActionsSheet(vm)
        GroupActionsSheet(vm)
        LibraryFilterSheet(vm)
        BulkDeleteDialog(vm)
        MetadataEditDialog(vm)
        PlaybackOptionsSheet(vm)
    }
    }
}
