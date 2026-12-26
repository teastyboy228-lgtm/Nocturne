@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

internal sealed interface LibRow {
    data class Header(val label: String) : LibRow
    data class Item(val track: AudioTrack, val index: Int) : LibRow
}

internal fun buildRows(tracks: List<AudioTrack>, headerOf: ((AudioTrack) -> String)?): List<LibRow> {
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
internal fun SectionHeader(label: String) {
    Text(
        text = label,
        color = Purple,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, bottom = 2.dp)
    )
}

@Composable
internal fun SongsPage(vm: NocturneViewModel, filtered: List<AudioTrack>, listState: LazyListState) {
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
                // Итог по всей библиотеке уже есть в заголовке: здесь он нужен, только когда список отфильтрован.
                if (filtered.size != audioTracks.size) {
                    Text(summaryOf(filtered), color = SecondaryText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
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

                ListFabs(listState, currentRow?.let { it + 1 })
            }
        }
    }
}

@Composable
internal fun LibraryEmpty(vm: NocturneViewModel) {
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
