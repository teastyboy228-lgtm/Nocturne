package com.shadow.nocturne

import android.content.Context
import android.app.Application
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Состояние и логика приложения. Переживает пересоздание Activity и не зависит от Compose:
 * экраны только читают состояние и вызывают методы.
 */
class NocturneViewModel(application: Application) : AndroidViewModel(application) {
    val context: Context get() = getApplication<Application>()

    // Корутины для сохранения данных и фоновой работы: живут, пока жив ViewModel.
    val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Мост к действиям, которым нужна Activity (выбор файла, системные запросы).
    val uiActions = UiActions()

    // ---- Выбор нескольких треков и массовые действия (Selection.kt) ----
    val selection = SelectionState()

    var bulkDeleteTracks by mutableStateOf<List<AudioTrack>?>(null)

    // Треки в окне прямого редактирования метаданных (MetadataEditor.kt).
    var metadataEditTracks by mutableStateOf<List<AudioTrack>?>(null)

    // ---- Управление библиотекой (LibraryScreen.kt, LibraryManager.kt, LibraryPrefs.kt) ----
    val libraryPreferences = run {
        context.getSharedPreferences("nocturne_library", android.content.Context.MODE_PRIVATE)
    }

    // Скрытые из библиотеки треки и папки (RELATIVE_PATH) и минимальная длина трека.
    var hiddenTrackIds by mutableStateOf<Set<Long>>(parseLongSet(libraryPreferences.getString("hidden_tracks", null)))

    var hiddenFolders by mutableStateOf<Set<String>>(libraryPreferences.getStringSet("hidden_folders", null)?.toSet().orEmpty())

    var minTrackSeconds by mutableIntStateOf(libraryPreferences.getInt("min_seconds", 30).coerceAtLeast(0))

    // Все треки MediaStore до скрытия: нужны экрану управления (папки, скрытые, счётчики).
    var libraryRawTracks by mutableStateOf<List<AudioTrack>>(emptyList())

    var librarySongSort by mutableStateOf(libraryPreferences.getString("song_sort", null) ?: "Название")

    var librarySongAscending by mutableStateOf(libraryPreferences.getBoolean("song_asc", true))

    var libraryGroupSort by mutableStateOf(libraryPreferences.getString("group_sort", null) ?: "Имя")

    var libraryGroupAscending by mutableStateOf(libraryPreferences.getBoolean("group_asc", true))

    // Порядок внутри страницы исполнителя, альбома, жанра, года («По порядку» — как в альбоме).
    var libraryEntitySort by mutableStateOf("По порядку")

    var libraryGrid by mutableStateOf(libraryPreferences.getBoolean("grid", false))

    var libraryFilter by mutableStateOf(LibraryFilter())

    var showLibraryFilters by mutableStateOf(false)

    var showLibraryManager by mutableStateOf(false)

    // Страница экрана управления библиотекой: main, folders, hidden, duplicates.
    var libraryManagerPage by mutableStateOf("main")

    var groupMenu by mutableStateOf<GroupMenuState?>(null)

    // Состояние полноценной библиотеки.
    var librarySection by mutableStateOf("Песни")

    var librarySearchVisible by mutableStateOf(false)

    var libraryEntity by mutableStateOf<String?>(null)

    var libraryEntityType by mutableStateOf<String?>(null)

    var showingDailyPlaylist by mutableStateOf(false)

    var dailyPlaylistIds by mutableStateOf<List<String>>(emptyList())

    // Статистика прослушиваний (SQLite): счётчик и журнал ведёт сервис воспроизведения,
    // интерфейс получает готовые изменения через слушатель (см. NocturneApp).
    val statsStore = StatsStore.get(context)

    var mostPlayedCounts: Map<Long, Int> by mutableStateOf(statsStore.loadCounts())

    // Прошлое состояние сырого списка треков: если оно не изменилось, библиотека не пересчитывается.
    internal var lastRawTracks: List<AudioTrack>? = null

    /** Ключи поиска без жанров и года: из них заново собираются полные ключи, когда меняются только жанры. */
    internal var baseSearchKeys: Map<Long, String> = emptyMap()

    var genreByTrackId by mutableStateOf<Map<Long, String>>(emptyMap())
    var genresByTrackId by mutableStateOf<Map<Long, List<String>>>(emptyMap())
    /** Точные жанры до объединения: для проверки в интернете и сохранённых правил. */
    var detailedGenresByTrackId by mutableStateOf<Map<Long, List<String>>>(emptyMap())
    internal var genreEvidence: List<GenreEvidence> = emptyList()

    val dailyPlaylistPreferences = run {
        context.getSharedPreferences("nocturne_daily_playlist", android.content.Context.MODE_PRIVATE)
    }

    init {
    if (dailyPlaylistPreferences.getLong("first_launch_time", 0L) <= 0L) {
        dailyPlaylistPreferences.edit().putLong("first_launch_time", System.currentTimeMillis()).apply()
    }
    }

    val playlistRepository = run {
        PlaylistRepository(context)
    }

    var userPlaylists: List<UserPlaylist> by mutableStateOf(playlistRepository.getPlaylists())

    // Пользовательские обложки плейлистов хранятся отдельно от PlaylistRepository,
    // чтобы не менять существующую модель плейлистов.
    val playlistCoverPreferences = run {
        context.getSharedPreferences("nocturne_playlist_covers", android.content.Context.MODE_PRIVATE)
    }

    // Обложки плейлистов: id плейлиста -> URI выбранной картинки.
    var playlistCoverUris: Map<String, String> by mutableStateOf(loadPlaylistCoverUris())

    fun loadPlaylistCoverUris(): Map<String, String> {
        val result = HashMap<String, String>()

        for ((key, value) in playlistCoverPreferences.all) {
            if (value is String) {
                result[key] = value
            }
        }

        return result
    }

    var playlistCoverTargetId by mutableStateOf<String?>(null)

    var showingPlaylists by mutableStateOf(false)

    var comingSoonScreen by mutableStateOf<String?>(null)

    var selectedPlaylistId by mutableStateOf<String?>(null)

    var returnToPlaylistList by mutableStateOf(false)

    var trackToAddToPlaylist by mutableStateOf<AudioTrack?>(null)

    var folderTracksToAddToPlaylist by mutableStateOf<List<AudioTrack>?>(null)

    var folderPathToDelete by mutableStateOf<String?>(null)

    // Единое меню действий с треком (см. TrackActions.kt) и трек, ожидающий подтверждения удаления.
    var trackMenu by mutableStateOf<TrackMenuState?>(null)

    var trackToDelete by mutableStateOf<AudioTrack?>(null)

    // Шторка параметров воспроизведения (скорость, таймер сна, эквалайзер); см. PlaybackOptionsSheet.kt.
    var showPlaybackOptions by mutableStateOf(false)

    var pendingDeleteCount by mutableStateOf(0)

    val nocturnePlayer = run {
        NocturnePlayer(context)
    }

// Хранилище избранных треков.
    val favoritesRepository = run {
        FavoritesRepository(context)
    }

    // Избранное читается из постоянного хранилища и обновляется при каждом изменении.
    var favoriteTrackIds: Set<String> by mutableStateOf(emptySet())
        private set

    init {
        coroutineScope.launch {
            favoritesRepository.favoriteTrackIds.collect { favoriteTrackIds = it }
        }
    }

    var queuePlaylistSaveInProgress by mutableStateOf(false)

// Какая вкладка сейчас открыта.
    var showingFavorites by mutableStateOf(false)

    // Текст поискового запроса.
    var searchQuery by mutableStateOf("")

    // Режим просмотра библиотеки.
    var showingFolders by mutableStateOf(false)

// Путь открытой папки. null означает список всех папок.
    var selectedFolderPath by mutableStateOf<String?>(null)

    var audioTracks by mutableStateOf<List<AudioTrack>>(emptyList())

    val historyPreferences = run {
        context.getSharedPreferences("nocturne_history", android.content.Context.MODE_PRIVATE)
    }

    // Старая история (до 200 записей) при чтении обрезается до лимита; файл перезаписывается при следующей записи.
    var historyTrackIds: List<Long> by mutableStateOf(historyPreferences.getString("track_ids", "").orEmpty()
            .split(',').mapNotNull { it.toLongOrNull() }.distinct().take(HISTORY_LIMIT))

    // Дата добавления трека (секунды Unix, из MediaStore); заполняется вместе с библиотекой.
    var dateAddedByTrackId by mutableStateOf<Map<Long, Long>>(emptyMap())

    // Выбранный период вкладки «Недавно добавленные»; запоминается между запусками.
    val recentPreferences = run {
        context.getSharedPreferences("nocturne_recent", android.content.Context.MODE_PRIVATE)
    }

    var recentWindow by mutableStateOf(RecentWindow.parse(recentPreferences.getString("window", null)))

    var hasMusicPermission by mutableStateOf(MusicPermission.isGranted(context))

    var selectedTrack by mutableIntStateOf(0)

    var loadedTrackId by mutableStateOf<Long?>(null)

    var currentPosition by mutableStateOf(0L)

    var trackDuration by mutableStateOf(0L)

    var isSeeking by mutableStateOf(false)

    var isPlaying by mutableStateOf(false)

    var selectedTab by mutableStateOf("Главная")

    var trackSortOption by mutableStateOf("Название")

    var trackSortAscending by mutableStateOf(true)

// Показываем ли полноэкранный плеер.
    var showingNowPlaying by mutableStateOf(false)

    // Текущий раздел полноэкранного плеера: Песня, Текст или Очередь.
    var nowPlayingSection by mutableStateOf("Песня")

    // Время последнего нажатия «Назад» на главном экране: два нажатия подряд закрывают приложение.
    var lastBackPressAt by mutableStateOf(0L)

// ID треков в текущей очереди воспроизведения.
    var queueTrackIds by mutableStateOf<List<String>>(emptyList())

    // 0 — остановиться после текущего трека; 1 — повторять текущий;
    // 2 — играть очередь до конца; 3 — повторять очередь.
    val playbackPreferences = run {
        context.getSharedPreferences("nocturne_playback", android.content.Context.MODE_PRIVATE)
    }

    var playbackRepeatMode by mutableIntStateOf(playbackPreferences.getInt("repeat_mode", 2).coerceIn(0, 3))

    // Умное перемешивание: очередь и подборки собираются в пропорции выбранного режима
    // (любимые : нейтральные : новые), см. SmartShuffle.kt.
    var smartMixEnabled by mutableStateOf(playbackPreferences.getBoolean("smart_mix", true))

    internal var shuffleMode by mutableStateOf(ShuffleMode.fromId(playbackPreferences.getInt("shuffle_mode", 0)))

    // Режим для текущего момента: null, если умное перемешивание выключено.
    internal val activeShuffleMode: ShuffleMode? get() = if (smartMixEnabled) shuffleMode else null

    init {
        nocturnePlayer.skippedIds = { ListenStats.skippedIds(context) }
        nocturnePlayer.shuffleSource = {
            activeShuffleMode?.let { ShuffleSource(
                mostPlayedCounts, favoriteTrackIds, it, shuffleWeights(),
                if (PlaybackOptions.smoothGenres) genreByTrackId else emptyMap()
            ) }
        }
    }

    // Недельные миксы (вкладка «Микс»): состав, номер недели и выбранный для просмотра микс.
    internal val weeklyMixStore = WeeklyMixStore(context)

    internal var weeklyMixes by mutableStateOf<List<WeeklyMix>>(emptyList())

    internal var weeklyMixWeek = -1

    internal var weeklyMixesLoaded = false

    var selectedMixId by mutableStateOf<String?>(null)

    // Исправления метаданных поверх MediaStore (см. MetadataGuesser.kt, MetadataFixScreen.kt).
    internal val metadataOverrideStore = MetadataOverrideStore(context)

    internal var metadataOverrides: Map<Long, MetaOverride> = emptyMap()

    internal var metadataOverridesLoaded = false

    var showMetadataFix by mutableStateOf(false)

    // Редактор тегов открыт прямо из настроек: «Назад» возвращает в них, а не в «Управление библиотекой».
    var editorFromSettings = false

    // Открытый раздел настроек; пустая строка — список разделов.
    var settingsPage by mutableStateOf("")

    fun leaveLibraryPage() {
        libraryManagerPage = "main"

        if (editorFromSettings) {
            editorFromSettings = false
            showLibraryManager = false
        }
    }

    // Предложения последнего сканирования; null — сканирование ещё не запускалось.
    internal var metadataSuggestions by mutableStateOf<List<MetaSuggestion>?>(null)

    // Персонализация на всю страницу (см. PersonalizationMarket.kt).
    var showPersonalization by mutableStateOf(false)

    // Полноэкранный эквалайзер (см. EqualizerScreen.kt).
    var showEqualizer by mutableStateOf(false)

    // Вкладка главной: «Обзор» или «Микс».
    var homeTab by mutableStateOf("Обзор")

    // Состав «Случайного микса» (до 100 треков); пересобирается по запросу.
    var randomMixIds by mutableStateOf<List<String>>(emptyList())

    // Журнал полных прослушиваний с временем для «Послушать снова».
    var playLogEntries: List<PlayLog.Entry> by mutableStateOf(statsStore.loadPlays())

    var playbackTracks by mutableStateOf<List<AudioTrack>>(emptyList())

// Порядок элементов очереди по их индексам в плеере.
    var displayedQueueIndices by mutableStateOf<List<Int>?>(null)

    // Индексы библиотеки для быстрого поиска треков по ID (пересчитываются только при смене audioTracks).
    // Файлы, открытые из других приложений и не найденные в библиотеке (идентификаторы отрицательные).
    // Живут до закрытия приложения; чтобы очередь и мини-плеер находили их, они входят в карты ниже.
    var externalTracks by mutableStateOf<List<AudioTrack>>(emptyList())

    // Прочитанная резервная копия, ожидающая подтверждения восстановления.
    internal var pendingBackup by mutableStateOf<BackupData?>(null)

    // Действие ярлыка, дожидающееся загрузки библиотеки (см. Shortcuts.kt).
    internal var pendingShortcut: String? = null

    // Плейлист, который сейчас сохраняется в M3U (выбор файла идёт через системный диалог).
    internal var m3uExportTargetId: String? = null

    val tracksById: Map<String, AudioTrack> by derivedStateOf {
        (audioTracks + externalTracks).associateBy { it.id.toString() }
    }

    val libraryTrackById: Map<Long, AudioTrack> by derivedStateOf {
        (audioTracks + externalTracks).associateBy { it.id }
    }

    val libraryIndexById: Map<Long, Int> by derivedStateOf {
        HashMap<Long, Int>(audioTracks.size * 2).also { map ->
            audioTracks.forEachIndexed { index, track -> map.putIfAbsent(track.id, index) }
        }
    }

    val latestLibraryIndexById: Map<Long, Int> get() = libraryIndexById

    // Поисковые строки считаются в фоне при загрузке библиотеки (см. loadAudioTracks): расчёт на
    // главном потоке занимал бы 30–200 мс при первом показе списка. Поиск по ним в разы быстрее
    // сравнения без учёта регистра по каждому полю каждого трека.
    var searchKeys: Map<Long, String> by mutableStateOf(emptyMap())

    var genreSearchKeys: Map<Long, String> by mutableStateOf(emptyMap())

    // Текущий трек, отображаемый в нижней панели.
    val currentTrack: AudioTrack? get() = loadedTrackId?.let { libraryTrackById[it] }

    override fun onCleared() {
        coroutineScope.cancel()
        nocturnePlayer.release()
        super.onCleared()
    }
}

/** Действия, которые может выполнить только экран (Activity Result API). Заполняются в NocturneApp. */
class UiActions {
    var pickPlaylistCover: () -> Unit = {}
    var launchDeleteRequest: (IntentSenderRequest) -> Unit = {}
    var exportBackup: () -> Unit = {}
    var importBackup: () -> Unit = {}
    var pickLyricsFolder: () -> Unit = {}
    var exportM3u: (String) -> Unit = {}
    var importM3u: () -> Unit = {}
}
