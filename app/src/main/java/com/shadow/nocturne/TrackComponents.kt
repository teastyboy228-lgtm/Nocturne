package com.shadow.nocturne

import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/** Отметка выбора в строке: кружок с галочкой. */
@Composable
internal fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Icon(
        imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
        contentDescription = if (selected) "Выбрано" else "Не выбрано",
        tint = if (selected) Purple else SecondaryText,
        modifier = modifier.size(24.dp)
    )
}

// Строка трека в списках. Долгое нажатие включает выбор нескольких треков (Selection.kt); пока выбор
// включён, нажатие отмечает трек, а кнопки справа заменяются отметкой.
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryTrackRow(
    track: AudioTrack,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    isFavorite: Boolean,
    onMore: (() -> Unit)? = null,
    isCurrent: Boolean = false,
    // Номер трека в альбоме слева от обложки.
    leadingNumber: String? = null,
    // Вместо «исполнитель · альбом», например, формат и длительность.
    subtitle: String? = null
) {
    val selection = LocalSelection.current
    val selecting = selection?.mode == true
    val selected = selection != null && selection.isSelected(track.id)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiTag(UiTags.TrackRow)
            .clip(cardShape(16))
            .background(if (selected) NocturneColors.PurpleSoft else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) selection?.toggle(track.id) else onClick() },
                onLongClick = {
                    when {
                        selection == null -> onMore?.invoke()
                        selecting -> selection.toggle(track.id)
                        else -> selection.begin(track.id)
                    }
                }
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingNumber != null) {
            Text(
                text = leadingNumber,
                color = if (isCurrent) Purple else SecondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp)
            )
        }

        AlbumCover(
            track = track,
            modifier = Modifier.size(50.dp).clip(cardShape(10))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title.ifBlank { "Без названия" }, color = if (isCurrent) Purple else MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                LyricsBadge(track.id)
                Text(
                    subtitle ?: listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Неизвестный исполнитель" },
                    color = SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (selecting) {
            SelectionMark(selected, Modifier.padding(horizontal = 8.dp))
        } else {
            IconButton(onClick = { Haptics.click(); onFavorite() }, modifier = Modifier.size(38.dp)) {
                Icon(imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = if (isFavorite) "Убрать из избранного" else "В избранное", tint = if (isFavorite) Purple else SecondaryText, modifier = Modifier.size(19.dp))
            }
            if (onMore != null) {
                IconButton(onClick = onMore, modifier = Modifier.size(38.dp)) {
                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Действия с треком", tint = SecondaryText, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}

// Строка музыкального трека (экран папок). Кликабельна только область обложки и названия,
// чтобы кнопки справа не перехватывались нажатием строки. Меню действий общее для приложения (TrackActions.kt).
// isSelected — «это играющий сейчас трек»; отметка выбора нескольких треков берётся из LocalSelection.
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRow(
    track: AudioTrack,
    isSelected: Boolean,
    onClick: () -> Unit,
    isFavorite: Boolean,
    onFavoriteClick: () -> Unit,
    onMore: () -> Unit
) {
    val selection = LocalSelection.current
    val selecting = selection?.mode == true
    val picked = selection != null && selection.isSelected(track.id)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (picked || isSelected) NocturneColors.PurpleSoft else Color.Transparent,
                cardShape(16)
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(cardShape(10))
                .combinedClickable(
                    onClick = { if (selecting) selection?.toggle(track.id) else onClick() },
                    onLongClick = {
                        when {
                            selection == null -> onMore()
                            selecting -> selection.toggle(track.id)
                            else -> selection.begin(track.id)
                        }
                    }
                )
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumCover(
                track = track,
                modifier = Modifier.size(50.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isSelected) Purple else MainText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LyricsBadge(track.id)
                    Text(
                        text = track.artist,
                        color = SecondaryText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.width(5.dp))
        Text(
            text = formatDuration(track.duration),
            color = SecondaryText,
            fontSize = 11.sp
        )

        if (selecting) {
            SelectionMark(picked, Modifier.padding(horizontal = 6.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { Haptics.click(); onFavoriteClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "Убрать из избранного" else "Добавить в избранное",
                    tint = if (isFavorite) Purple else SecondaryText,
                    modifier = Modifier.size(19.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Действия с треком",
                    tint = SecondaryText,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
internal fun TrackSortControl(
    selectedOption: String,
    ascending: Boolean,
    onOptionChange: (String) -> Unit,
    onToggleOrder: () -> Unit,
    options: List<String> = listOf("Название", "Исполнитель", "Альбом", "Длительность")
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(cardShape(10))
                .background(Panel)
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = { expanded = true }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Sort, contentDescription = "Сортировка", tint = Purple, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onToggleOrder, modifier = Modifier.size(28.dp)) {
                Icon(if (ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, contentDescription = if (ascending) "По возрастанию" else "По убыванию", tint = SecondaryText, modifier = Modifier.size(15.dp))
            }
        }
        AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    leadingIcon = if (option == selectedOption) { { Icon(Icons.Default.Check, contentDescription = null, tint = Purple) } } else null,
                    text = { Text(option, color = if (option == selectedOption) Purple else MainText) },
                    onClick = { Haptics.tick(); onOptionChange(option); expanded = false }
                )
            }
            HorizontalDivider(color = NocturneColors.overlay(0.08f))
            DropdownMenuItem(
                text = { Text(if (ascending) "Порядок: А → Я" else "Порядок: Я → А", color = MainText) },
                onClick = { onToggleOrder() }
            )
        }
    }
}

@Composable
internal fun AlphabetQuickNav(
    tracks: List<AudioTrack>,
    language: String,
    onLanguageChange: (String) -> Unit,
    onLetter: (Char) -> Unit
) {
    // Короткий список виден почти целиком: буквы только отнимают место.
    if (tracks.size <= 30) return
    val letters = if (language == "RU") "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    val availableLetters = remember(tracks) {
        tracks.asSequence()
            .mapNotNull { it.title.trim().firstOrNull()?.uppercaseChar() }
            .toSet()
    }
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
                .clickable { onLanguageChange(if (language == "RU") "EN" else "RU") }
                .padding(bottom = 3.dp, top = 1.dp)
        )
        letters.forEach { letter ->
            val enabled = letter in availableLetters
            Text(
                letter.toString(),
                color = if (enabled) MainText else SecondaryText.copy(alpha = 0.25f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { Haptics.tick(); onLetter(letter) }
                    .padding(vertical = 1.5.dp)
            )
        }
    }
}

/** Универсальный экран списка треков: История, Недавно добавленные, Часто прослушиваемые. */
@Composable
internal fun TrackListScreen(
    title: String,
    subtitle: String,
    tracks: List<AudioTrack>,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptyMessage: String,
    favoriteIds: Collection<String>,
    modifier: Modifier = Modifier,
    showRank: Boolean = false,
    trailingByTrackId: Map<Long, String> = emptyMap(),
    headerAction: (@Composable RowScope.() -> Unit)? = null,
    headerContent: (@Composable () -> Unit)? = null,
    onBack: () -> Unit,
    onPlay: (List<AudioTrack>, Int) -> Unit,
    onFavorite: (AudioTrack) -> Unit,
    onMore: ((AudioTrack) -> Unit)? = null,
    shuffler: (List<AudioTrack>) -> List<AudioTrack> = { it.shuffled() },
    searchKeys: Map<Long, String>? = null
) {
    var query by remember { mutableStateOf("") }
    val selection = LocalSelection.current

    val filtered = remember(tracks, query, searchKeys) {
        val text = query.trim()

        if (text.isBlank()) {
            tracks
        } else if (searchKeys != null) {
            // Готовый индекс библиотеки: одна проверка строки на трек вместо трёх полей.
            val search = SearchQuery(text)

            tracks.filter { track -> search.matches(searchKeys[track.id].orEmpty()) }
        } else {
            tracks.filter { track -> matchesQuery(text, track.title, track.artist, track.album) }
        }
    }

    PublishSelectionPool(selection, filtered)

    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = title,
            subtitle = subtitle,
            onBack = onBack,
            actions = { headerAction?.invoke(this) }
        )

        // Дополнительные элементы под заголовком (например, фильтр периода) видны и при пустом списке.
        headerContent?.invoke()

        if (tracks.isEmpty()) {
            EmptyState(
                icon = emptyIcon,
                title = emptyTitle,
                message = emptyMessage
            )
        } else {
            if (tracks.size > 6) {
                SearchPill(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Поиск по списку"
                )
            }

            PlayShuffleRow(
                onPlay = { onPlay(filtered, 0) },
                onShuffle = { onPlay(shuffler(filtered), 0) },
                enabled = filtered.isNotEmpty()
            )

            if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Search,
                    title = "Ничего не найдено",
                    message = "Попробуй изменить поисковый запрос."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { index, track -> "$index-${track.id}" }
                    ) { index, track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showRank && query.isBlank()) {
                                Text(
                                    text = "${index + 1}",
                                    color = Purple,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.width(28.dp)
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                LibraryTrackRow(
                                    track = track,
                                    onClick = { onPlay(filtered, index) },
                                    onFavorite = { onFavorite(track) },
                                    isFavorite = track.id.toString() in favoriteIds,
                                    onMore = onMore?.let { more -> { more(track) } }
                                )
                            }

                            trailingByTrackId[track.id]?.let { label ->
                                Text(
                                    text = label,
                                    color = SecondaryText,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Значок «есть текст» перед подписью трека. */
@Composable
private fun LyricsBadge(trackId: Long) {
    if (trackId !in LyricsIndex.ids) return

    Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = "Есть текст", tint = SecondaryText, modifier = Modifier.size(12.dp))
    Spacer(Modifier.width(4.dp))
}
