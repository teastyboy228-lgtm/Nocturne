@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.softAccentBrush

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
