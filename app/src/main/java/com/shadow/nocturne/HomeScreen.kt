package com.shadow.nocturne

import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.softAccentBrush
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.HomeLayout
import com.shadow.nocturne.ui.theme.HomeSection

@Composable
internal fun ColumnScope.HomeScreen(vm: NocturneViewModel) {

    with<NocturneViewModel, Unit>(vm) {
            if (selectedTab == "Главная" && comingSoonScreen == null) {
                // Час обновляется дважды в минуту: приветствие меняется, даже если приложение открыто долго.
                var currentHour by remember { mutableIntStateOf(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) }

                LaunchedEffect(Unit) {
                    while (true) {
                        currentHour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                        delay(30_000L)
                    }
                }

                val greeting = when (currentHour) {
                    in 5..11 -> "Доброе утро"
                    in 12..17 -> "Добрый день"
                    in 18..22 -> "Добрый вечер"
                    else -> "Доброй ночи"
                }

                // В избранном считаются только треки, которые есть в медиатеке (удалённые файлы не в счёт).
                val favoriteCount = remember(favoriteTrackIds, tracksById) {
                    favoriteTrackIds.count { it in tracksById }
                }

                // Число доступных треков в каждом плейлисте считается один раз, а не при каждой перекомпозиции.
                val playlistCounts = remember(userPlaylists, libraryTrackById) {
                    userPlaylists.associate { playlist ->
                        playlist.id to playlist.trackIds.count { trackId -> trackId in libraryTrackById }
                    }
                }

                // Быстрые пункты главной: у каждого раздела свой пункт; плейлисты и недельные миксы рисуются отдельно.
                fun quickItemFor(section: HomeSection): QuickAccessItem? = when (section) {
                    HomeSection.History -> QuickAccessItem(
                        title = "История",
                        icon = Icons.Default.History,
                        onClick = { comingSoonScreen = "История" }
                    )

                    HomeSection.Recent -> QuickAccessItem(
                        title = "Недавно добавленные",
                        icon = Icons.Default.QueueMusic,
                        onClick = { comingSoonScreen = "Недавно добавленные" }
                    )

                    HomeSection.Frequent -> QuickAccessItem(
                        title = "Часто прослушиваемые",
                        icon = Icons.Default.GraphicEq,
                        onClick = { comingSoonScreen = "Часто прослушиваемые" }
                    )

                    HomeSection.Daily -> QuickAccessItem(
                        title = "Плейлист дня",
                        icon = Icons.Default.Today,
                        onClick = {
                            showingDailyPlaylist = true
                            comingSoonScreen = null
                            selectedTab = "Библиотека"
                            showingFavorites = false
                            showingFolders = false
                            selectedFolderPath = null
                            libraryEntity = null
                        }
                    )

                    HomeSection.Random -> QuickAccessItem(
                        title = "Случайный микс",
                        icon = Icons.Default.Shuffle,
                        onClick = {
                            rebuildRandomMix()
                            comingSoonScreen = "Случайный микс"
                        }
                    )

                    HomeSection.Again -> QuickAccessItem(
                        title = "Послушать снова",
                        icon = Icons.Default.Repeat,
                        onClick = { comingSoonScreen = "Послушать снова" }
                    )

                    HomeSection.Favorites -> QuickAccessItem(
                        title = "Избранное",
                        icon = Icons.Default.Favorite,
                        onClick = {
                            showingFavorites = true
                            showingFolders = false
                            selectedFolderPath = null
                            selectedTab = "Библиотека"
                        }
                    )

                    HomeSection.Playlists, HomeSection.Weekly -> null
                }

                var smartPlaylistsOpen by remember { mutableStateOf(false) }
                if (smartPlaylistsOpen) {
                    SmartPlaylistsDialog(
                        tracks = audioTracks,
                        genres = genresByTrackId,
                        detailed = detailedGenresByTrackId,
                        onPlay = { list -> playPlaylistTrack(list, 0) },
                        onClose = { smartPlaylistsOpen = false }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 14.dp,
                        bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    // Приветствие вместо крупного логотипа.
                    if (HomeLayout.showGreeting) item {
                        Column {
                            Text(
                                text = greeting,
                                color = MainText,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (audioTracks.isEmpty()) {
                                    "Медиатека пока пуста"
                                } else {
                                    "В медиатеке ${formatRussianTrackCount(audioTracks.size)}"
                                },
                                color = SecondaryText,
                                fontSize = 13.sp
                            )
                        }
                    }

                    item {
                        HomeTabRow(
                            tabs = listOf("Обзор", "Микс"),
                            selected = homeTab,
                            onSelect = { homeTab = it }
                        )
                    }

                    // Разделы главной в порядке и составе, выбранных в Персонализации → Главная.
                    val sections = HomeLayout.visible(homeTab != "Микс")
                    var pendingQuick = ArrayList<QuickAccessItem>()

                    for (section in sections) {
                        val quick = quickItemFor(section)

                        if (quick != null) {
                            pendingQuick.add(quick)
                        } else {
                            // Подряд идущие быстрые пункты собираются в одну карточку.
                            if (pendingQuick.isNotEmpty()) {
                                val group = pendingQuick.toList()

                                pendingQuick = ArrayList()
                                item { QuickAccessGroup(items = group) }
                            }

                            when (section) {
                                HomeSection.Weekly -> if (weeklyMixes.any { it.trackIds.isNotEmpty() }) {
                                    item {
                                        WeeklyMixRow(
                                            mixes = weeklyMixes,
                                            tracksOf = { mix -> mix.trackIds.mapNotNull { tracksById[it] } },
                                            onOpen = { mix ->
                                                selectedMixId = mix.id
                                                comingSoonScreen = "Недельный микс"
                                            }
                                        )
                                    }
                                }

                                HomeSection.Playlists -> {
                        item {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Мои плейлисты",
                                            color = MainText,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(softAccentBrush())
                                                .clickable { showingPlaylists = true },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Управление плейлистами",
                                                tint = Purple,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
    
                                    if (userPlaylists.isEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(cardShape(14))
                                                .background(NocturneColors.PanelRaised)
                                                .clickable { showingPlaylists = true }
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Создай первую подборку",
                                                    color = MainText,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = "Нажми, чтобы управлять плейлистами",
                                                    color = SecondaryText,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = Purple,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    } else {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            contentPadding = PaddingValues(end = 4.dp)
                                        ) {
                                            items(
                                                items = userPlaylists,
                                                key = { playlist -> playlist.id }
                                            ) { playlist ->
                                                Column(
                                                    modifier = Modifier
                                                        .width(128.dp)
                                                        .clip(cardShape(18))
                                                        .clickable {
                                                            returnToPlaylistList = false
                                                            selectedPlaylistId = playlist.id
                                                            showingPlaylists = false
                                                        }
                                                ) {
                                                    // Квадратная обложка 1:1 без рамки и подложки.
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .aspectRatio(1f)
                                                            .clip(cardShape(18))
                                                            .background(NocturneColors.PurpleSurface),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        PlaylistArtwork(
                                                            imageUri = playlistCoverUris[playlist.id],
                                                            modifier = Modifier.fillMaxSize(),
                                                            placeholderSeed = playlist.id.hashCode() and 0x7fffffff,
                                                            tracks = remember(playlist.trackIds, libraryTrackById) { playlist.trackIds.mapNotNull { libraryTrackById[it] } }
                                                        )
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    // Подписи с отступами: скругление карточки (18 dp) иначе срезает
                                                    // начало нижней строки в левом углу.
                                                    Column(modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp)) {
                                                        Text(
                                                            text = playlist.name,
                                                            color = MainText,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = formatRussianTrackCount(playlistCounts[playlist.id] ?: 0),
                                                            color = SecondaryText,
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                                }

                                else -> Unit
                            }
                        }
                    }

                    // Умные плейлисты не скрываются вместе с разделами: плитка стоит последней.
                    pendingQuick.add(
                        QuickAccessItem(
                            title = "Умные плейлисты",
                            icon = Icons.Default.AutoAwesome,
                            onClick = { smartPlaylistsOpen = true }
                        )
                    )
                    val lastGroup = pendingQuick.toList()

                    item { QuickAccessGroup(items = lastGroup) }

                    if (sections.isEmpty()) {
                        item {
                            Text(
                                text = "Все разделы скрыты. Включить их можно в Настройки → Персонализация → Интерфейс → Главная.",
                                color = SecondaryText,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
    }
}
