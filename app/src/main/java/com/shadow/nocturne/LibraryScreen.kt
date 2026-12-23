@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.softAccentBrush
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Вкладка «Библиотека»: разделы «Песни», «Исполнители», «Альбомы», «Жанры», «Годы» (переключаются
 * свайпом и вкладками), фильтры, сортировка, список или сетка, быстрая навигация по буквам,
 * страницы групп, действия над группой и выбор нескольких треков. Управление всей библиотекой
 * (скрытые треки и папки, дубликаты, громкость) — в LibraryManager.kt.
 */
@Composable
internal fun ColumnScope.LibraryScreen(vm: NocturneViewModel) {

    with<NocturneViewModel, Unit>(vm) {
        if (selectedTab == "Библиотека" && comingSoonScreen == null &&
            !showingFavorites && !showingFolders && selectedFolderPath == null && !showingDailyPlaylist
        ) {
            LibraryBody(vm)
        }
    }
}

@Composable
private fun ColumnScope.LibraryBody(vm: NocturneViewModel) {
    with<NocturneViewModel, Unit>(vm) {
        val sections = remember { LibrarySections.map { it.first } }
        val genreOf: (AudioTrack) -> String = { genreByTrackId[it.id] ?: NO_GENRE_LABEL }

        val counts = remember(audioTracks, genreByTrackId) {
            mapOf(
                "Песни" to audioTracks.size,
                "Исполнитель" to audioTracks.map { artistLabel(it.artist) }.distinct().size,
                "Альбом" to audioTracks.map { albumLabel(it.album) }.distinct().size,
                "Жанры" to audioTracks.flatMap { genresByTrackId[it.id] ?: listOf(NO_GENRE_LABEL) }.distinct().size,
                "Год" to audioTracks.map { yearLabel(it.year) }.distinct().size
            )
        }

        val query = searchQuery.trim()
        val searched = remember(audioTracks, query, searchKeys, genreSearchKeys) {
            val search = SearchQuery(query)

            if (search.isEmpty) {
                audioTracks
            } else {
                audioTracks.filter { track ->
                    search.matches(searchKeys[track.id].orEmpty()) ||
                        genreSearchKeys[track.id]?.contains(search.text) == true
                }
            }
        }
        val filter = libraryFilter
        val filtered = remember(searched, filter, favoriteTrackIds, mostPlayedCounts, genreByTrackId) {
            if (!filter.isActive) {
                searched
            } else {
                val now = System.currentTimeMillis() / 1000L

                searched.filter { track ->
                    filter.matches(
                        trackFactsOf(track, favoriteTrackIds, mostPlayedCounts[track.id] ?: 0, genreByTrackId.containsKey(track.id)),
                        now
                    )
                }
            }
        }

        val pagerState = rememberPagerState(
            initialPage = sections.indexOf(librarySection).coerceAtLeast(0),
            pageCount = { sections.size }
        )
        val listStates = sections.map { rememberLazyListState() }
        val gridStates = sections.map { rememberLazyGridState() }
        val entityListState = rememberLazyListState()
        val scope = rememberCoroutineScope()

        // Свайп между разделами обновляет выбранный раздел, а внешний переход (например, из плеера) листает страницы.
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect { page ->
                if (librarySection != sections[page]) librarySection = sections[page]
            }
        }
        LaunchedEffect(librarySection) {
            val page = sections.indexOf(librarySection)

            if (page >= 0 && pagerState.currentPage != page) pagerState.scrollToPage(page)
        }

        // Страница группы всегда открывается с начала.
        LaunchedEffect(libraryEntity, libraryEntityType) { entityListState.scrollToItem(0) }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LibraryHeader(vm)

            if (librarySearchVisible) {
                SearchPill(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Поиск по библиотеке"
                )
            }

            if (libraryEntity == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibrarySections.forEach { (key, label) ->
                        LibraryChip(
                            label = label,
                            count = counts[key] ?: 0,
                            selected = librarySection == key,
                            onClick = {
                                Haptics.tick()
                                librarySection = key
                            }
                        )
                    }
                }
            }

            if (filter.isActive) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NocturneColors.PurpleSoft)
                        .clickable { Haptics.click(); libraryFilter = LibraryFilter() }
                        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Фильтры: ${filter.activeCount} · найдено ${formatRussianTrackCount(filtered.size)}",
                        color = Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Close, contentDescription = "Сбросить фильтры", tint = Purple, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (libraryEntity != null) {
            EntityPage(vm, filtered, genreOf, entityListState)
        } else {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                userScrollEnabled = !selection.mode,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                if (sections[page] == "Песни") {
                    SongsPage(vm, filtered, listStates[page])
                } else {
                    GroupsPage(vm, sections[page], filtered, genreOf, listStates[page], gridStates[page])
                }
            }
        }
    }
}

// ---------- Шапка ----------

@Composable
private fun LibraryHeader(vm: NocturneViewModel) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Библиотека", color = MainText, fontSize = 24.sp, fontWeight = FontWeight.Bold)

            if (vm.audioTracks.isNotEmpty()) {
                Text(summaryOf(vm.audioTracks), color = SecondaryText, fontSize = 12.sp)
            }
        }

        IconButton(onClick = {
            vm.librarySearchVisible = !vm.librarySearchVisible
            if (!vm.librarySearchVisible) vm.searchQuery = ""
        }) {
            Icon(
                imageVector = if (vm.librarySearchVisible) Icons.Default.Close else Icons.Default.Search,
                contentDescription = "Поиск по библиотеке",
                tint = Purple
            )
        }

        IconButton(onClick = { vm.showLibraryFilters = true }) {
            Icon(
                imageVector = Icons.Default.FilterList,
                contentDescription = "Фильтры",
                tint = if (vm.libraryFilter.isActive) Purple else SecondaryText
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Меню библиотеки", tint = SecondaryText)
            }

            AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Выбрать треки", color = MainText) },
                    onClick = { menuOpen = false; vm.selection.enter() }
                )
                DropdownMenuItem(
                    text = { Text(if (vm.libraryGrid) "Вид: списком" else "Вид: сеткой", color = MainText) },
                    onClick = { menuOpen = false; vm.libraryGrid = !vm.libraryGrid; vm.saveLibraryPrefs() }
                )
                DropdownMenuItem(
                    text = { Text("Обновить библиотеку", color = MainText) },
                    onClick = { menuOpen = false; vm.reloadLibrary(); vm.toast("Библиотека обновляется") }
                )
                HorizontalDivider(color = NocturneColors.overlay(0.08f))
                DropdownMenuItem(
                    text = { Text("Управление библиотекой", color = Purple) },
                    onClick = { menuOpen = false; vm.showLibraryManager = true }
                )
            }
        }
    }
}

@Composable
private fun LibraryChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) Modifier.background(softAccentBrush())
                else Modifier.background(NocturneColors.PanelRaised)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) Purple else MainText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = count.toString(),
            color = if (selected) Purple else SecondaryText,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

// ---------- Песни ----------

private sealed interface LibRow {
    data class Header(val label: String) : LibRow
    data class Item(val track: AudioTrack, val index: Int) : LibRow
}

private fun buildRows(tracks: List<AudioTrack>, headerOf: ((AudioTrack) -> String)?): List<LibRow> {
    if (headerOf == null) return tracks.mapIndexed { index, track -> LibRow.Item(track, index) }

    val rows = ArrayList<LibRow>(tracks.size + 64)
    var last: String? = null

    tracks.forEachIndexed { index, track ->
        val header = headerOf(track)

        if (header != last) {
            rows.add(LibRow.Header(header))
            last = header
        }

        rows.add(LibRow.Item(track, index))
    }

    return rows
}

private fun headerFor(sort: String): ((AudioTrack) -> String)? = when (sort) {
    "Название" -> { t -> letterOf(t.title).toString() }
    "Исполнитель" -> { t -> letterOf(artistLabel(t.artist)).toString() }
    "Альбом" -> { t -> letterOf(albumLabel(t.album)).toString() }
    "Год" -> { t -> yearLabel(t.year) }
    else -> null
}

@Composable
private fun SectionHeader(label: String) {
    Text(
        text = label,
        color = Purple,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, bottom = 2.dp)
    )
}

@Composable
private fun SongsPage(vm: NocturneViewModel, filtered: List<AudioTrack>, listState: LazyListState) {
    with<NocturneViewModel, Unit>(vm) {
        val scope = rememberCoroutineScope()
        val sort = librarySongSort
        val ascending = librarySongAscending
        val sorted = remember(filtered, sort, ascending, if (sort == "Прослушивания") mostPlayedCounts else null) {
            sortLibraryTracks(filtered, sort, ascending) { mostPlayedCounts[it.id] ?: 0 }
        }
        val rows = remember(sorted, sort) { buildRows(sorted, headerFor(sort)) }
        val showRail = sort in listOf("Название", "Исполнитель", "Альбом") && sorted.size > 30
        val letterIndex = remember(rows, showRail) {
            val map = HashMap<Char, Int>()

            if (showRail) {
                rows.forEachIndexed { i, row ->
                    if (row is LibRow.Header) map.putIfAbsent(row.label.first(), i)
                }
            }

            map
        }
        var alphabetLanguage by remember { mutableStateOf("RU") }
        val currentRow = remember(rows, loadedTrackId) {
            rows.indexOfFirst { it is LibRow.Item && it.track.id == loadedTrackId }.takeIf { it >= 0 }
        }

        PublishSelectionPool(selection, sorted)

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(summaryOf(filtered), color = SecondaryText, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TrackSortControl(
                    selectedOption = sort,
                    ascending = ascending,
                    options = SONG_SORTS,
                    onOptionChange = {
                        librarySongSort = it
                        // Для чисел и дат удобнее начинать с больших значений.
                        librarySongAscending = it in listOf("Название", "Исполнитель", "Альбом")
                        saveLibraryPrefs()
                    },
                    onToggleOrder = { librarySongAscending = !librarySongAscending; saveLibraryPrefs() }
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxHeight().uiTag(UiTags.LibrarySongs),
                        contentPadding = PaddingValues(start = 20.dp, end = if (showRail) 6.dp else 20.dp, top = 4.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item(key = "songs-head") {
                            PlayShuffleRow(
                                onPlay = { if (sorted.isNotEmpty()) playPlaylistTrack(sorted, 0) },
                                onShuffle = { if (sorted.isNotEmpty()) playPlaylistTrack(smartShuffle(sorted), 0) },
                                enabled = sorted.isNotEmpty(),
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }

                        items(
                            count = rows.size,
                            key = { i -> val row = rows[i]; if (row is LibRow.Item) "s-${row.track.id}" else "h-$i" },
                            contentType = { i -> if (rows[i] is LibRow.Item) 0 else 1 }
                        ) { i ->
                            when (val row = rows[i]) {
                                is LibRow.Header -> SectionHeader(row.label)
                                is LibRow.Item -> LibraryTrackRow(
                                    track = row.track,
                                    onClick = { playPlaylistTrack(sorted, row.index) },
                                    onFavorite = { toggleFavorite(row.track) },
                                    isFavorite = row.track.id.toString() in favoriteTrackIds,
                                    onMore = { openTrackMenu(row.track) },
                                    isCurrent = row.track.id == loadedTrackId
                                )
                            }
                        }

                        if (sorted.isEmpty()) item(key = "songs-empty") { LibraryEmpty(vm) }
                    }

                    if (showRail) {
                        AlphabetRail(
                            available = letterIndex.keys,
                            language = alphabetLanguage,
                            onLanguageChange = { alphabetLanguage = it },
                            onLetter = { letter ->
                                // Первый элемент списка — кнопки «Играть» и «Перемешать».
                                letterIndex[letter]?.let { target -> scope.launch { listState.scrollToItem(target + 1) } }
                            }
                        )
                    }
                }

                ListFabs(listState, currentRow?.let { it + 1 }, if (showRail) 40.dp else 16.dp)
            }
        }
    }
}

@Composable
private fun LibraryEmpty(vm: NocturneViewModel) {
    with<NocturneViewModel, Unit>(vm) {
        val filterBlocks = libraryFilter.isActive && audioTracks.isNotEmpty()

        EmptyState(
            icon = Icons.Default.Search,
            title = when {
                !hasMusicPermission -> "Нужен доступ к музыке"
                audioTracks.isEmpty() -> "В библиотеке пока нет музыки"
                filterBlocks -> "Фильтры ничего не оставили"
                else -> "Ничего не найдено"
            },
            message = when {
                !hasMusicPermission -> "Разреши приложению доступ к аудиофайлам устройства."
                audioTracks.isEmpty() -> "Добавь аудиофайлы на устройство или проверь скрытые папки в разделе «Управление библиотекой»."
                filterBlocks -> "Сбрось фильтры или измени условия."
                else -> "Попробуй изменить запрос."
            }
        )
    }
}

// ---------- Исполнители, альбомы, жанры, годы ----------

@Composable
private fun GroupsPage(
    vm: NocturneViewModel,
    section: String,
    filtered: List<AudioTrack>,
    genreOf: (AudioTrack) -> String,
    listState: LazyListState,
    gridState: LazyGridState
) {
    with<NocturneViewModel, Unit>(vm) {
        val scope = rememberCoroutineScope()
        val sort = libraryGroupSort
        val ascending = libraryGroupAscending
        val built = remember(filtered, section, genreByTrackId, if (sort == "Прослушивания") mostPlayedCounts else null) {
            buildLibraryGroups(section, filtered, genreOf, { mostPlayedCounts[it.id] ?: 0 }) {
                vm.genresByTrackId[it.id] ?: listOf(NO_GENRE_LABEL)
            }
        }
        val groups = remember(built, section, sort, ascending) { sortLibraryGroups(built, section, sort, ascending) }
        val round = section == "Исполнитель"
        val showRail = sort == "Имя" && section != "Год" && groups.size > 25
        val letterIndex = remember(groups, showRail) {
            val map = HashMap<Char, Int>()

            if (showRail) groups.forEachIndexed { i, group -> if (!group.unknown) map.putIfAbsent(letterOf(group.name), i) }

            map
        }
        var alphabetLanguage by remember { mutableStateOf("RU") }
        val sectionLabel = LibrarySections.first { it.first == section }.second.lowercase()

        fun open(group: LibraryGroup) {
            Haptics.tick()
            libraryEntitySort = "По порядку"
            libraryEntityType = entityTypeOf(section)
            libraryEntity = group.name
        }

        fun menu(group: LibraryGroup) {
            Haptics.heavy()
            groupMenu = GroupMenuState(group.name, group.subtitle, group.tracks) { open(group) }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${groups.size} $sectionLabel", color = SecondaryText, fontSize = 13.sp, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { libraryGrid = !libraryGrid; saveLibraryPrefs() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (libraryGrid) Icons.Default.ViewList else Icons.Default.GridView,
                        contentDescription = if (libraryGrid) "Показать списком" else "Показать сеткой",
                        tint = Purple, modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                TrackSortControl(
                    selectedOption = sort,
                    ascending = ascending,
                    options = GROUP_SORTS,
                    onOptionChange = {
                        libraryGroupSort = it
                        libraryGroupAscending = it == "Имя"
                        saveLibraryPrefs()
                    },
                    onToggleOrder = { libraryGroupAscending = !libraryGroupAscending; saveLibraryPrefs() }
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (libraryGrid) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(140.dp),
                            state = gridState,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentPadding = PaddingValues(start = 20.dp, end = if (showRail) 6.dp else 20.dp, top = 4.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(groups, key = { "$section-${it.name}" }) { group ->
                                LibraryGroupCard(group, round, onClick = { open(group) }, onLongClick = { menu(group) })
                            }

                            if (groups.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "groups-empty") { LibraryEmpty(vm) }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentPadding = PaddingValues(start = 20.dp, end = if (showRail) 6.dp else 20.dp, top = 4.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(groups, key = { "$section-${it.name}" }) { group ->
                                LibraryGroupRow(group, round, onClick = { open(group) }, onLongClick = { menu(group) }, onMore = { menu(group) })
                            }

                            if (groups.isEmpty()) item(key = "groups-empty") { LibraryEmpty(vm) }
                        }
                    }

                    if (showRail) {
                        AlphabetRail(
                            available = letterIndex.keys,
                            language = alphabetLanguage,
                            onLanguageChange = { alphabetLanguage = it },
                            onLetter = { letter ->
                                letterIndex[letter]?.let { target ->
                                    scope.launch {
                                        if (libraryGrid) gridState.scrollToItem(target) else listState.scrollToItem(target)
                                    }
                                }
                            }
                        )
                    }
                }

                if (!libraryGrid) ListFabs(listState, null, if (showRail) 40.dp else 16.dp)
            }
        }
    }
}

@Composable
private fun LibraryGroupRow(
    group: LibraryGroup,
    round: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumCover(
            track = group.tracks.firstOrNull(),
            modifier = Modifier
                .size(56.dp)
                .clip(if (round) CircleShape else cardShape(12))
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                color = MainText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = group.subtitle,
                color = SecondaryText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onMore, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = SecondaryText, modifier = Modifier.size(20.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = SecondaryText,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun LibraryGroupCard(group: LibraryGroup, round: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp)
    ) {
        AlbumCover(
            track = group.tracks.firstOrNull(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(if (round) CircleShape else cardShape(14))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            group.name, color = MainText, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            group.subtitle, color = SecondaryText, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---------- Страница группы ----------

@Composable
private fun ColumnScope.EntityPage(
    vm: NocturneViewModel,
    filtered: List<AudioTrack>,
    genreOf: (AudioTrack) -> String,
    listState: LazyListState
) {
    with<NocturneViewModel, Unit>(vm) {
        val type = libraryEntityType
        val name = libraryEntity ?: return
        val scope = rememberCoroutineScope()
        var entityAscending by remember(libraryEntity) { mutableStateOf(true) }
        val sort = libraryEntitySort
        val raw = remember(filtered, type, name, genreByTrackId) { tracksOfEntity(type, name, filtered, genreOf) {
            vm.genresByTrackId[it.id] ?: listOf(NO_GENRE_LABEL)
        } }
        val tracks = remember(raw, sort, entityAscending, type) {
            if (sort == "По порядку") {
                sortEntityTracks(type, raw)
            } else {
                sortLibraryTracks(raw, sort, entityAscending) { mostPlayedCounts[it.id] ?: 0 }
            }
        }
        val discs = remember(tracks, type, sort) {
            type == "Альбом" && sort == "По порядку" && tracks.map { it.discNumber }.filter { it > 0 }.distinct().size > 1
        }
        val rows = remember(tracks, discs) {
            val discHeader: ((AudioTrack) -> String)? = if (discs) {
                { t: AudioTrack -> if (t.discNumber > 0) "Диск ${t.discNumber}" else "Диск" }
            } else {
                null
            }

            buildRows(tracks, discHeader)
        }
        val albums = remember(tracks, type) {
            if (type == "Исполнитель") {
                buildLibraryGroups("Альбом", tracks, genreOf, { 0 }).let { sortLibraryGroups(it, "Альбом", "Имя", true) }
            } else {
                emptyList()
            }
        }
        val albumArtist = remember(tracks, type) {
            if (type == "Альбом") tracks.map { artistLabel(it.artist) }.distinct().singleOrNull() else null
        }
        val albumYear = remember(tracks, type) {
            if (type == "Альбом") tracks.map { it.year }.filter { it > 0 }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key else null
        }
        val currentRow = remember(rows, loadedTrackId) {
            rows.indexOfFirst { it is LibRow.Item && it.track.id == loadedTrackId }.takeIf { it >= 0 }
        }

        PublishSelectionPool(selection, tracks)

        fun back() {
            libraryEntity = null
            libraryEntityType = null
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "entity-head") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        val subtitle = listOfNotNull(
                            type,
                            albumYear?.toString(),
                            formatRussianTrackCount(tracks.size),
                            formatTotalDuration(tracks.sumOf { it.duration })
                        ).joinToString(" · ")

                        ScreenHeader(
                            title = name,
                            subtitle = subtitle,
                            onBack = { back() },
                            actions = {
                                IconButton(onClick = {
                                    groupMenu = GroupMenuState(name, subtitle, tracks, onOpen = null)
                                }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = SecondaryText)
                                }
                                AlbumCover(
                                    track = tracks.firstOrNull(),
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(if (type == "Исполнитель") CircleShape else cardShape(12))
                                )
                            }
                        )

                        if (albumArtist != null && albumArtist != UNKNOWN_ARTIST_LABEL) {
                            Text(
                                text = "Исполнитель: $albumArtist",
                                color = Purple, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(cardShape(8))
                                    .clickable {
                                        libraryEntitySort = "По порядку"
                                        libraryEntityType = "Исполнитель"
                                        libraryEntity = albumArtist
                                    }
                                    .padding(vertical = 2.dp)
                            )
                        }

                        PlayShuffleRow(
                            onPlay = { if (tracks.isNotEmpty()) playPlaylistTrack(tracks, 0) },
                            onShuffle = { if (tracks.isNotEmpty()) playPlaylistTrack(smartShuffle(tracks), 0) },
                            enabled = tracks.isNotEmpty()
                        )

                        if (albums.size > 1) {
                            Text("Альбомы", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(albums, key = { "album-${it.name}" }) { album ->
                                    Column(
                                        modifier = Modifier
                                            .width(116.dp)
                                            .clip(cardShape(12))
                                            .combinedClickable(
                                                onClick = {
                                                    Haptics.tick()
                                                    libraryEntitySort = "По порядку"
                                                    libraryEntityType = "Альбом"
                                                    libraryEntity = album.name
                                                },
                                                onLongClick = {
                                                    Haptics.heavy()
                                                    groupMenu = GroupMenuState(album.name, album.subtitle, album.tracks, onOpen = {
                                                        libraryEntitySort = "По порядку"
                                                        libraryEntityType = "Альбом"
                                                        libraryEntity = album.name
                                                    })
                                                }
                                            )
                                            .padding(4.dp)
                                    ) {
                                        AlbumCover(
                                            track = album.tracks.firstOrNull(),
                                            modifier = Modifier.size(108.dp).clip(cardShape(12))
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(album.name, color = MainText, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(formatRussianTrackCount(album.tracks.size), color = SecondaryText, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                            Text("Все треки", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        if (tracks.size > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Spacer(Modifier.weight(1f))
                                TrackSortControl(
                                    selectedOption = sort,
                                    ascending = entityAscending,
                                    options = listOf("По порядку") + SONG_SORTS,
                                    onOptionChange = {
                                        libraryEntitySort = it
                                        entityAscending = it in listOf("Название", "Исполнитель", "Альбом")
                                    },
                                    onToggleOrder = { entityAscending = !entityAscending }
                                )
                            }
                        }
                    }
                }

                items(
                    count = rows.size,
                    key = { i -> val row = rows[i]; if (row is LibRow.Item) "e-${row.track.id}" else "eh-$i" },
                    contentType = { i -> if (rows[i] is LibRow.Item) 0 else 1 }
                ) { i ->
                    when (val row = rows[i]) {
                        is LibRow.Header -> SectionHeader(row.label)
                        is LibRow.Item -> LibraryTrackRow(
                            track = row.track,
                            onClick = { playPlaylistTrack(tracks, row.index) },
                            onFavorite = { toggleFavorite(row.track) },
                            isFavorite = row.track.id.toString() in favoriteTrackIds,
                            onMore = { openTrackMenu(row.track) },
                            isCurrent = row.track.id == loadedTrackId,
                            leadingNumber = if (type == "Альбом" && row.track.trackNumber > 0) row.track.trackNumber.toString() else null
                        )
                    }
                }

                if (tracks.isEmpty()) item(key = "entity-empty") { LibraryEmpty(vm) }
            }

            ListFabs(listState, currentRow?.let { it + 1 }, 16.dp)
        }
    }
}

// ---------- Быстрая навигация и кнопки прокрутки ----------

/** Правая полоса быстрого перехода по буквам: «#» для цифр и знаков, русский и английский алфавит. */
@Composable
internal fun AlphabetRail(
    available: Set<Char>,
    language: String,
    onLanguageChange: (String) -> Unit,
    onLetter: (Char) -> Unit
) {
    val alphabet = if (language == "RU") "АБВГДЕЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    val letters = remember(language) { "#$alphabet".toList() }

    Column(
        modifier = Modifier
            .width(30.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            language,
            color = Purple,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clickable { Haptics.tick(); onLanguageChange(if (language == "RU") "EN" else "RU") }
                .padding(bottom = 3.dp, top = 1.dp)
        )

        letters.forEach { letter ->
            val enabled = letter in available

            Text(
                letter.toString(),
                color = if (enabled) MainText else SecondaryText.copy(alpha = 0.25f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { Haptics.tick(); onLetter(letter) }
                    .padding(vertical = 1.5.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.ListFabs(listState: LazyListState, currentIndex: Int?, endPadding: Dp) {
    val scope = rememberCoroutineScope()
    val showUp by remember { derivedStateOf { listState.firstVisibleItemIndex > 15 } }
    val showLocate by remember(currentIndex) {
        derivedStateOf {
            currentIndex != null && listState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }
        }
    }

    Column(
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = endPadding, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showLocate && currentIndex != null) {
            FabButton(Icons.Default.MyLocation, "Показать играющий трек") {
                Haptics.click()
                scope.launch { listState.scrollToItem(currentIndex) }
            }
        }

        if (showUp) {
            FabButton(Icons.Default.KeyboardArrowUp, "Наверх") {
                Haptics.click()
                scope.launch { listState.scrollToItem(0) }
            }
        }
    }
}

@Composable
private fun FabButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(NocturneColors.PanelRaised)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Purple, modifier = Modifier.size(22.dp))
    }
}

// ---------- Фильтры ----------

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
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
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
