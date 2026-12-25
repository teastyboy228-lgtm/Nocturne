@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun GroupsPage(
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
                Text(groupCountLabel(section, groups.size), color = SecondaryText, fontSize = 13.sp, modifier = Modifier.weight(1f))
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

                if (!libraryGrid) ListFabs(listState, null)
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
