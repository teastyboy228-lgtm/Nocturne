package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Экран «Управление библиотекой»: сводка, что показывать (минимальная длина, скрытые папки и треки),
 * обслуживание (обновление, дубликаты, теги) и анализ громкости для ReplayGain.
 * Страница хранится в `vm.libraryManagerPage`, чтобы системная кнопка «Назад» поднималась по уровням.
 */
@Composable
internal fun LibraryManagerOverlay(vm: NocturneViewModel) {
    if (!vm.showLibraryManager) return

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        when (vm.libraryManagerPage) {
            "folders" -> FoldersPage(vm)
            "hidden" -> HiddenTracksPage(vm)
            "duplicates" -> DuplicatesPage(vm)
            "editor" -> EditorPage(vm)
            else -> ManagerMain(vm)
        }
    }
}

private fun closeManager(vm: NocturneViewModel) {
    vm.libraryManagerPage = "main"
    vm.showLibraryManager = false
}

@Composable
private fun ManagerCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title.uppercase(), color = SecondaryText, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(18))
                .background(NocturneColors.PanelRaised)
                .padding(vertical = 4.dp),
            content = content
        )
    }
}

@Composable
private fun ManagerRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    arrow: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { Haptics.click(); onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)

            if (subtitle != null) Text(subtitle, color = SecondaryText, fontSize = 11.sp)
        }

        if (value != null) Text(value, color = SecondaryText, fontSize = 13.sp)

        if (arrow) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SecondaryText, modifier = Modifier.size(20.dp))
        }
    }
}

private fun loudnessJobs(vm: NocturneViewModel): List<LoudnessJob> = vm.audioTracks.map { track ->
    LoudnessJob(
        id = track.id,
        uri = track.uri,
        sizeBytes = track.sizeBytes,
        durationMs = track.duration,
        albumKey = if (isUnknownTag(track.album)) "" else "${track.folderPath}|${track.album.trim().lowercase()}"
    )
}

private class LibraryStats(
    val artists: Int,
    val albums: Int,
    val genres: Int,
    val noArtist: Int,
    val noAlbum: Int,
    val noGenre: Int,
    val bytes: Long,
    val formats: List<Triple<String, Int, Long>>
)

@Composable
private fun ManagerMain(vm: NocturneViewModel) {
    val tracks = vm.audioTracks
    val raw = vm.libraryRawTracks
    val stats = remember(tracks, vm.genreByTrackId) {
        val formats = tracks.groupBy { formatLabelFromMime(it.mimeType) }
            .map { (format, list) -> Triple(format, list.size, list.sumOf { it.sizeBytes }) }
            .sortedByDescending { it.second }

        LibraryStats(
            artists = tracks.map { artistLabel(it.artist) }.distinct().size,
            albums = tracks.map { albumLabel(it.album) }.distinct().size,
            genres = tracks.mapNotNull { vm.genreByTrackId[it.id] }.distinct().size,
            noArtist = tracks.count { isUnknownTag(it.artist) },
            noAlbum = tracks.count { isUnknownTag(it.album) },
            noGenre = tracks.count { !vm.genreByTrackId.containsKey(it.id) },
            bytes = tracks.sumOf { it.sizeBytes },
            formats = formats
        )
    }
    val hiddenCount = remember(raw, vm.hiddenTrackIds, vm.hiddenFolders) {
        raw.count { it.id in vm.hiddenTrackIds || it.folderPath in vm.hiddenFolders }
    }

    LaunchedEffect(Unit) { ReplayGainEngine.init(vm.context) }

    ScreenHeader(
        title = "Управление библиотекой",
        subtitle = summaryOf(tracks),
        onBack = { closeManager(vm) }
    )
    Spacer(Modifier.height(14.dp))

    Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        ManagerCard("Сводка") {
            ManagerRow("Треков", value = tracks.size.toString())
            ManagerRow("Исполнителей", value = stats.artists.toString())
            ManagerRow("Альбомов", value = stats.albums.toString())
            ManagerRow("Жанров", value = stats.genres.toString())
            ManagerRow("Общая длительность", value = formatTotalDuration(tracks.sumOf { it.duration }))
            ManagerRow("Занято на устройстве", value = formatBytes(stats.bytes))

            if (hiddenCount > 0) ManagerRow("Скрыто из библиотеки", value = hiddenCount.toString())

            if (stats.noArtist + stats.noAlbum + stats.noGenre > 0) {
                ManagerRow(
                    "Без тегов",
                    subtitle = "Исполнитель: ${stats.noArtist} · альбом: ${stats.noAlbum} · жанр: ${stats.noGenre}"
                )
            }
        }

        if (stats.formats.isNotEmpty()) {
            ManagerCard("Форматы") {
                stats.formats.forEach { (format, count, bytes) ->
                    ManagerRow(format, subtitle = formatBytes(bytes), value = formatRussianTrackCount(count))
                }
            }
        }

        ManagerCard("Что показывать") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Не показывать треки короче", color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Рингтоны, голосовые заметки и звуки уведомлений обычно короче полуминуты.", color = SecondaryText, fontSize = 11.sp)
                SegmentedChoice(
                    options = listOf("Все", "15 с", "30 с", "1 мин", "2 мин"),
                    selectedIndex = listOf(0, 15, 30, 60, 120).indexOf(vm.minTrackSeconds).let { if (it < 0) 2 else it },
                    onSelect = {
                        Haptics.tick()
                        vm.setMinTrackSeconds(listOf(0, 15, 30, 60, 120)[it])
                    }
                )
            }
            ManagerRow(
                "Папки",
                subtitle = "Скрыть папку целиком: загрузки, мессенджеры, записи звонков",
                value = if (vm.hiddenFolders.isEmpty()) null else "скрыто ${vm.hiddenFolders.size}",
                arrow = true
            ) { vm.libraryManagerPage = "folders" }
            ManagerRow(
                "Скрытые треки",
                value = vm.hiddenTrackIds.size.takeIf { it > 0 }?.toString(),
                arrow = true
            ) { vm.libraryManagerPage = "hidden" }
        }

        ManagerCard("Обслуживание") {
            ManagerRow("Обновить библиотеку", subtitle = "Перечитать список файлов устройства") {
                vm.reloadLibrary()
                vm.toast("Библиотека обновляется")
            }
            ManagerRow("Найти дубликаты", subtitle = "Одинаковые название, исполнитель и длительность", arrow = true) {
                vm.libraryManagerPage = "duplicates"
            }
            ManagerRow(
                "Редактор метаданных",
                subtitle = "Изменить название, исполнителя и альбом любого трека. Автоподбор — в настройках",
                value = vm.metadataOverrides.size.takeIf { it > 0 }?.let { "правок: $it" },
                arrow = true
            ) {
                vm.libraryManagerPage = "editor"
            }
        }

        ManagerCard("Громкость треков") {
            val modeLabel = when (PlaybackOptions.rgMode) {
                PlaybackOptions.RG_TRACK -> "по трекам"
                PlaybackOptions.RG_ALBUM -> "по альбомам"
                else -> "выключено"
            }

            ManagerRow("Выравнивание громкости", subtitle = "Режим меняется в настройках", value = modeLabel)
            ManagerRow(
                "Изучено треков",
                subtitle = "Есть теги ReplayGain или громкость уже измерена",
                value = "${ReplayGainEngine.knownCount} из ${tracks.size}"
            )

            if (ReplayGainEngine.scanRunning) {
                ManagerRow(
                    "Идёт анализ",
                    subtitle = "${ReplayGainEngine.scanDone} из ${ReplayGainEngine.scanTotal}. Можно пользоваться приложением, но не закрывай его."
                )
                ManagerRow("Остановить анализ") { ReplayGainEngine.cancelScan() }
            } else {
                ManagerRow(
                    "Проанализировать библиотеку",
                    subtitle = "Измерить громкость треков без тегов в фоне; на большой библиотеке это займёт время"
                ) {
                    if (!ReplayGainEngine.isLoaded()) {
                        vm.toast("Данные ещё загружаются, повтори через секунду")
                    } else {
                        ReplayGainEngine.startScan(loudnessJobs(vm), PlaybackOptions.rgAnalyzeFull)
                        vm.toast("Анализ запущен")
                    }
                }
            }

            ManagerRow("Сбросить данные о громкости", subtitle = "Теги и измерения будут прочитаны заново") {
                ReplayGainEngine.clearAll()
                vm.toast("Данные о громкости сброшены")
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

// ---------- Папки ----------

@Composable
private fun ColumnScope.FoldersPage(vm: NocturneViewModel) {
    val folders = remember(vm.libraryRawTracks) {
        vm.libraryRawTracks.groupBy { it.folderPath }
            .map { (path, list) -> Triple(path, list.size, list.sumOf { it.sizeBytes }) }
            .sortedBy { it.first.lowercase() }
    }

    ScreenHeader(
        title = "Папки",
        subtitle = "Скрытые папки не попадают в библиотеку",
        onBack = { vm.libraryManagerPage = "main" }
    )
    Spacer(Modifier.height(12.dp))

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(folders, key = { it.first }) { (path, count, bytes) ->
            val hidden = path in vm.hiddenFolders

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(14))
                    .clickable { Haptics.click(); vm.setFolderHidden(path, !hidden) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        path.trimEnd('/').substringAfterLast('/').ifBlank { "Корень" },
                        color = if (hidden) SecondaryText else MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${formatRussianTrackCount(count)} · ${formatBytes(bytes)} · $path",
                        color = SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }

                AppSwitch(checked = !hidden, onCheckedChange = { vm.setFolderHidden(path, !it) })
            }
        }
    }
}

// ---------- Скрытые треки ----------

@Composable
private fun ColumnScope.HiddenTracksPage(vm: NocturneViewModel) {
    val hidden = remember(vm.libraryRawTracks, vm.hiddenTrackIds) {
        vm.libraryRawTracks.filter { it.id in vm.hiddenTrackIds }
    }

    ScreenHeader(
        title = "Скрытые треки",
        subtitle = formatRussianTrackCount(hidden.size),
        onBack = { vm.libraryManagerPage = "main" },
        actions = {
            if (hidden.isNotEmpty()) {
                TextButton(onClick = { vm.unhideTracks(hidden.map { it.id }) }) { Text("Показать все", color = Purple) }
            }
        }
    )
    Spacer(Modifier.height(12.dp))

    if (hidden.isEmpty()) {
        EmptyState(
            icon = Icons.Default.VisibilityOff,
            title = "Скрытых треков нет",
            message = "Скрыть трек можно в его меню или через выбор нескольких треков."
        )
    } else {
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(hidden, key = { it.id }) { track ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AlbumCover(track = track, modifier = Modifier.size(46.dp).clip(cardShape(10)))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title.ifBlank { "Без названия" }, color = MainText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(artistLabel(track.artist), color = SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { vm.unhideTracks(listOf(track.id)) }) { Text("Показать", color = Purple) }
                }
            }
        }
    }
}

// ---------- Дубликаты ----------

@Composable
private fun ColumnScope.DuplicatesPage(vm: NocturneViewModel) {
    var groups by remember { mutableStateOf<List<List<AudioTrack>>?>(null) }
    var marked by remember { mutableStateOf<Set<Long>>(emptySet()) }

    // Лучшая копия в группе (больше файл, при равенстве — добавленная раньше) остаётся, остальные отмечены.
    fun autoMark(list: List<List<AudioTrack>>): Set<Long> = list.flatMap { group ->
        val keep = group.maxWithOrNull(compareBy<AudioTrack> { it.sizeBytes }.thenByDescending { it.dateAdded })

        group.filter { it !== keep }.map { it.id }
    }.toSet()

    LaunchedEffect(vm.audioTracks) {
        val found = withContext(Dispatchers.Default) {
            findDuplicateGroups(vm.audioTracks, { it.title }, { it.artist }, { it.duration })
                .sortedByDescending { it.size }
        }

        groups = found
        marked = autoMark(found)
    }

    val list = groups
    val markedTracks = remember(list, marked) { list.orEmpty().flatten().filter { it.id in marked } }

    ScreenHeader(
        title = "Дубликаты",
        subtitle = when {
            list == null -> "Поиск…"
            list.isEmpty() -> "Не найдено"
            else -> "Групп: ${list.size} · отмечено ${formatRussianTrackCount(markedTracks.size)} (${formatBytes(markedTracks.sumOf { it.sizeBytes })})"
        },
        onBack = { vm.libraryManagerPage = "main" }
    )
    Spacer(Modifier.height(12.dp))

    when {
        list == null -> Unit

        list.isEmpty() -> EmptyState(
            icon = Icons.Default.VisibilityOff,
            title = "Дубликатов нет",
            message = "Треки с одинаковыми названием и исполнителем не найдены."
        )

        else -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { marked = autoMark(list) }) { Text("Автовыбор", color = Purple) }
                Spacer(Modifier.weight(1f))
                TextButton(
                    enabled = markedTracks.isNotEmpty(),
                    onClick = { vm.hideTracks(markedTracks.map { it.id }); vm.toast("Скрыто: ${formatRussianTrackCount(markedTracks.size)}") }
                ) { Text("Скрыть", color = if (markedTracks.isNotEmpty()) Purple else SecondaryText) }
                TextButton(enabled = markedTracks.isNotEmpty(), onClick = { vm.bulkDeleteTracks = markedTracks }) {
                    Text("Удалить", color = if (markedTracks.isNotEmpty()) NocturneColors.Danger else SecondaryText)
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { group -> group.first().id }) { group ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape(16))
                            .background(NocturneColors.PanelRaised)
                            .padding(vertical = 6.dp)
                    ) {
                        group.forEach { track ->
                            val isMarked = track.id in marked

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        Haptics.tick()
                                        marked = if (isMarked) marked - track.id else marked + track.id
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SelectionMark(isMarked)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${track.title.ifBlank { "Без названия" }} — ${artistLabel(track.artist)}",
                                        color = MainText, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${formatLabelFromMime(track.mimeType)} · ${formatBytes(track.sizeBytes)} · ${formatDuration(track.duration)} · ${track.folderPath}",
                                        color = SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Редактор метаданных ----------

@Composable
private fun ColumnScope.EditorPage(vm: NocturneViewModel) {
    var query by remember { mutableStateOf("") }
    val needle = query.trim().lowercase()
    val list = remember(vm.audioTracks, needle) {
        if (needle.isEmpty()) {
            vm.audioTracks
        } else {
            vm.audioTracks.filter {
                it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) || it.album.lowercase().contains(needle)
            }
        }
    }

    ScreenHeader(
        title = "Редактор метаданных",
        subtitle = "Нажми на трек, чтобы изменить его данные",
        onBack = { vm.libraryManagerPage = "main" },
        actions = {
            if (vm.metadataOverrides.isNotEmpty()) {
                TextButton(onClick = {
                    vm.coroutineScope.launch { vm.resetMetadataOverrides() }
                    vm.toast("Все правки сброшены")
                }) { Text("Сбросить все", color = Purple) }
            }
        }
    )
    Spacer(Modifier.height(12.dp))
    SearchPill(value = query, onValueChange = { query = it }, placeholder = "Название, исполнитель, альбом")
    Spacer(Modifier.height(8.dp))

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(list, key = { it.id }) { track ->
            val edited = vm.metadataOverrides.containsKey(track.id)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(14))
                    .clickable { Haptics.click(); vm.metadataEditTracks = listOf(track) }
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumCover(track = track, modifier = Modifier.size(46.dp).clip(cardShape(10)))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title.ifBlank { "Без названия" }, color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${artistLabel(track.artist)} · ${albumLabel(track.album)}",
                        color = SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }

                if (edited) Text("изменено", color = Purple, fontSize = 11.sp)
            }
        }
    }
}
