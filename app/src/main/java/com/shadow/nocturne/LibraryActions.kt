package com.shadow.nocturne

import android.util.Log
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

internal fun NocturneViewModel.refreshDailyPlaylist(tracks: List<AudioTrack>) {
    if (tracks.isEmpty()) {
        dailyPlaylistIds = emptyList()
        return
    }
    val now = System.currentTimeMillis()
    var firstLaunch = dailyPlaylistPreferences.getLong("first_launch_time", 0L)
    if (firstLaunch <= 0L) {
        firstLaunch = now
        dailyPlaylistPreferences.edit().putLong("first_launch_time", firstLaunch).apply()
    }
    val dayIndex = ((now - firstLaunch).coerceAtLeast(0L) / 86_400_000L).toInt()
    val savedDay = dailyPlaylistPreferences.getInt("playlist_day_index", -1)
    val availableIds = tracks.map { it.id.toString() }.toSet()
    val savedIds = dailyPlaylistPreferences.getString("playlist_ids", "")
        .orEmpty().split(',').filter { it.isNotBlank() && it in availableIds }

    if (savedDay == dayIndex && savedIds.size >= 50) {
        // Подборка дня полная: перемешивать всю библиотеку и писать настройки не нужно
        // (раньше это происходило при каждой перезагрузке библиотеки и пересчитывало 20 000 id).
        if (dailyPlaylistIds != savedIds) dailyPlaylistIds = savedIds
        return
    }

    if (savedDay == dayIndex && savedIds.isNotEmpty()) {
        // Если в библиотеке появились новые треки, добавляем их без сброса текущего дня.
        val extra = tracks.map { it.id.toString() }
            .filterNot { it in savedIds }
            .shuffled()
            .take((50 - savedIds.size).coerceAtLeast(0))
        val updated = (savedIds + extra).take(50)
        dailyPlaylistIds = updated
        dailyPlaylistPreferences.edit().putString("playlist_ids", updated.joinToString(",")).apply()
        return
    }

    val history = dailyPlaylistPreferences.getString("playlist_history", "")
        .orEmpty().split('|').filter { it.isNotBlank() }
        .takeLast(7).map { it.split(',').filter(String::isNotBlank).toSet() }
    val recentlyUsed = history.flatten().toSet()
    // Пропорция любимых / нейтральных / новых треков зависит от режима умного перемешивания.
    val countById = HashMap<String, Int>(tracks.size * 2)
    for (track in tracks) countById[track.id.toString()] = mostPlayedCounts[track.id] ?: 0
    val favorites = favoriteTrackIds
    val skipped = ListenStats.skippedIds(context).mapTo(HashSet()) { it.toString() }
    val chosen = MixBuilder.daily(
        ids = tracks.map { it.id.toString() }.distinct().filterNot { it in skipped },
        playsOf = { id -> countById[id] ?: 0 },
        isFavorite = { id -> id in favorites },
        recentlyUsed = recentlyUsed,
        mode = activeShuffleMode,
        size = MixBuilder.DAILY_SIZE,
        weightOf = shuffleWeights().let { w -> { id: String -> w[id.toLongOrNull()] ?: 1.0 } },
        artistOf = tracks.associate { it.id.toString() to it.artist.lowercase(Locale.ROOT) }.let { a -> { id: String -> a[id].orEmpty() } }
    )
    val nextHistory = (history.map { it.joinToString(",") } + chosen.joinToString(","))
        .takeLast(7).joinToString("|")
    dailyPlaylistIds = chosen
    dailyPlaylistPreferences.edit()
        .putInt("playlist_day_index", dayIndex)
        .putString("playlist_ids", chosen.joinToString(","))
        .putString("playlist_history", nextHistory)
        .apply()
}

/**
 * Недельные миксы: читает сохранённые, отбрасывает удалённые треки и собирает новые, когда началась
 * следующая неделя (отсчёт от первого запуска). Вызывать после загрузки жанров.
 */
internal suspend fun NocturneViewModel.refreshWeeklyMixes(tracks: List<AudioTrack>) {
    if (tracks.isEmpty() || genreByTrackId.isEmpty()) return

    var firstLaunch = dailyPlaylistPreferences.getLong("first_launch_time", 0L)
    val now = System.currentTimeMillis()

    if (firstLaunch <= 0L) {
        firstLaunch = now
        dailyPlaylistPreferences.edit().putLong("first_launch_time", firstLaunch).apply()
    }

    val week = WeeklyMixes.weekIndex(now, firstLaunch)

    if (!weeklyMixesLoaded) {
        val stored = withContext(Dispatchers.IO) { weeklyMixStore.load() }

        if (stored != null) {
            weeklyMixWeek = stored.week
            weeklyMixes = stored.mixes
        }

        weeklyMixesLoaded = true
    }

    val available = tracks.mapTo(HashSet(tracks.size * 2)) { it.id.toString() }

    if (weeklyMixWeek == week && weeklyMixes.isNotEmpty()) {
        // Неделя та же: убираем только удалённые с устройства треки, состав не меняем.
        val cleaned = weeklyMixes
            .map { mix -> if (mix.trackIds.all { it in available }) mix else WeeklyMix(mix.id, mix.title, mix.trackIds.filter { it in available }) }

        if (cleaned.zip(weeklyMixes).any { (a, b) -> a !== b }) {
            weeklyMixes = cleaned
            withContext(Dispatchers.IO) { weeklyMixStore.save(WeeklyMixState(week, cleaned)) }
        }

        return
    }

    val previous = weeklyMixes.flatMapTo(HashSet()) { it.trackIds }
    val counts = mostPlayedCounts
    val favorites = favoriteTrackIds
    val genres = genreByTrackId
    val mode = activeShuffleMode
    val ids = tracks.map { it.id.toString() }

    val weights = shuffleWeights()
    val artists = tracks.associate { it.id.toString() to it.artist.lowercase(Locale.ROOT) }

    val built = withContext(Dispatchers.Default) {
        WeeklyMixes.build(
            ids = ids,
            genreOf = { id -> genres[id.toLongOrNull()].orEmpty() },
            playsOf = { id -> counts[id.toLongOrNull()] ?: 0 },
            isFavorite = { id -> id in favorites },
            previous = previous,
            mode = mode,
            week = week,
            weightOf = { id -> weights[id.toLongOrNull()] ?: 1.0 },
            artistOf = { id -> artists[id].orEmpty() }
        )
    }

    weeklyMixWeek = week
    weeklyMixes = built
    withContext(Dispatchers.IO) { weeklyMixStore.save(WeeklyMixState(week, built)) }
}

internal suspend fun NocturneViewModel.loadAudioTracks() {
    Diagnostics.measureTiming("Загрузка библиотеки") {
        kotlinx.coroutines.coroutineScope {
            // Жанры читаются параллельно с треками, а треки показываются, как только готовы.
            val genreMap = async(Dispatchers.IO) { loadNocturneGenreMap(context) }

            val rawTracks = withContext(Dispatchers.IO) {
                if (!metadataOverridesLoaded) {
                    metadataOverrides = metadataOverrideStore.load()
                    metadataOverridesLoaded = true
                }

                MusicRepository(context).getAudioTracks(minTrackSeconds * 1000L)
            }

            // Список не изменился с прошлой загрузки (MediaStore сообщил о посторонней правке):
            // индексы, поисковые ключи и жанры уже актуальны, пересчёт пропускаем.
            if (rawTracks == lastRawTracks && audioTracks.isNotEmpty()) {
                genreMap.cancel()
                Diagnostics.event("Библиотека: изменений нет, пересчёт пропущен (${rawTracks.size} треков)")
            } else {
                lastRawTracks = rawTracks
                libraryRawTracks = rawTracks

                // Если MediaStore выдал трекам новые id, оценки, плейлисты и прочее переезжают вместе с ними.
                relinkTrackData(rawTracks)

                // Скрытые пользователем треки и папки в библиотеку не попадают.
                val hiddenIds = hiddenTrackIds
                val hiddenDirs = hiddenFolders
                val visibleRaw = if (hiddenIds.isEmpty() && hiddenDirs.isEmpty()) {
                    rawTracks
                } else {
                    rawTracks.filter { it.id !in hiddenIds && it.folderPath !in hiddenDirs }
                }

                // Единое написание исполнителей («Starset» и «STARSET» — один исполнитель) и поисковый
                // индекс считаются в фоне и публикуются вместе с треками.
                val (loadedTracks, keys, addedDates) = withContext(Dispatchers.Default) {
                    // Сначала исправления пользователя (из «Заполнить метаданные»), затем единое написание.
                    val (fixed, merged) = LibrarySnapshot.correct(visibleRaw, metadataOverrides)

                    if (merged > 0) Diagnostics.event("Метаданные: у $merged треков исполнитель приведён к единому написанию")

                    Triple(fixed, buildTrackSearchKeys(fixed), fixed.associate { it.id to it.dateAdded })
                }

                audioTracks = loadedTracks
                // Дата добавления уже прочитана тем же запросом, что и треки: отдельный запрос не нужен.
                dateAddedByTrackId = addedDates
                Diagnostics.mark("Библиотека загружена: ${loadedTracks.size} треков")
                searchKeys = keys
                LyricsIndex.start(context, loadedTracks)
                // Плейлист дня пересобирает LaunchedEffect(audioTracks) в NocturneApp: второй вызов не нужен.

                baseSearchKeys = keys
                publishGenres(loadedTracks, keys, genreMap.await())

                Log.d(
                    "Nocturne",
                    "Найдено аудиофайлов: ${loadedTracks.size}"
                )
            }
        }
    }
}

/**
 * Жанры и поисковые ключи с жанрами и годом. Теги разбираются (несколько жанров, числа ID3, «Unknown»), а трекам
 * без жанра жанр выводится по альбому, исполнителю, папке и названию. [baseKeys] — ключи поиска без жанров.
 */
internal suspend fun NocturneViewModel.publishGenres(tracks: List<AudioTrack>, baseKeys: Map<Long, String>, fileGenres: Map<Long, String>) {
    val rawGenres = OnlineGenres.merge(context, fileGenres)
    val level = GenreGroupingSettings.level(context)
    val notFound = GenreScan.notFoundIds(context)
    val resolution = withContext(Dispatchers.Default) {
        resolveGenres(
            tracks.map { TrackMeta(it.id, it.title, it.artist, it.album, it.folderPath) },
            rawGenres
        )
    }
    val chosen = OnlineGenres.chosen(context)
    val evidence = withContext(Dispatchers.Default) {
        tracks.map { t ->
            // Выбранный пользователем жанр заменяет тег файла и при группировке.
            val own = chosen[t.id]

            GenreEvidence(
                t.id, t.artist, t.title,
                detailed = resolution.allById[t.id].orEmpty(),
                file = Genres.parse(own ?: fileGenres[t.id]).map { it.second },
                notFound = own == null && t.id.toString() in notFound
            )
        }
    }
    val grouped = withContext(Dispatchers.Default) { GenreGrouping.apply(evidence, level) }
    val primary = if (level == GenreLevel.RAW) resolution.primaryById else grouped.primaryById
    val all = if (level == GenreLevel.RAW) resolution.allById else grouped.allById
    // Поиск находит и по группе, и по точному поджанру.
    val searchable = withContext(Dispatchers.Default) {
        tracks.associate { it.id to (all[it.id].orEmpty() + resolution.allById[it.id].orEmpty()).distinct() }
            .filterValues { it.isNotEmpty() }
    }
    val genreKeys = withContext(Dispatchers.Default) {
        searchable.mapValues { entry -> entry.value.joinToString("\u0001").lowercase(Locale.ROOT) }
    }
    val stats = resolution.stats

    Diagnostics.event(
        "Жанры: с тегом ${stats.tagged}, несколько жанров ${stats.multiGenre}, " +
            "выведено по альбому ${stats.fromAlbum}, исполнителю ${stats.fromArtist}, " +
            "папке ${stats.fromFolder}, названию ${stats.fromKeywords}, не определено ${stats.unresolved}"
    )

    genreSearchKeys = genreKeys
    // Поиск на всех экранах находит и по жанрам, и по году — там, где они заполнены.
    searchKeys = tracks.associate { track ->
        track.id to buildSearchKey(
            baseKeys[track.id],
            searchable[track.id]?.joinToString(" "),
            track.year.takeIf { it > 0 }?.toString()
        )
    }
    genreEvidence = evidence
    detailedGenresByTrackId = resolution.allById
    genresByTrackId = all
    genreByTrackId = primary
}

/**
 * Пересчёт только жанров (после выбора жанра из интернета и проверки жанров): без запроса треков, без
 * исправлений метаданных и без пересборки поисковых ключей. Без загруженной библиотеки — полная загрузка.
 */
internal suspend fun NocturneViewModel.reloadGenresOnly() {
    val tracks = audioTracks
    val baseKeys = baseSearchKeys

    if (tracks.isEmpty() || baseKeys.isEmpty()) {
        lastRawTracks = null
        loadAudioTracks()
        return
    }

    val fileGenres = withContext(Dispatchers.IO) { loadNocturneGenreMap(context) }

    publishGenres(tracks, baseKeys, fileGenres)
}

internal fun NocturneViewModel.sortTracksForDisplay(tracks: List<AudioTrack>): List<AudioTrack> = Diagnostics.measure("Сортировка списка") {
    val sorted = when (trackSortOption) {
        "Исполнитель" -> sortByKey(tracks) { it.artist.trim().ifBlank { "Неизвестный исполнитель" }.lowercase(Locale.ROOT) }
        "Альбом" -> sortByKey(tracks) { it.album.trim().ifBlank { "Без альбома" }.lowercase(Locale.ROOT) }
        "Длительность" -> sortByKey(tracks) { it.duration }
        else -> sortByKey(tracks) { it.title.trim().lowercase(Locale.ROOT) }
    }
    if (trackSortAscending) sorted else sorted.asReversed()
}
