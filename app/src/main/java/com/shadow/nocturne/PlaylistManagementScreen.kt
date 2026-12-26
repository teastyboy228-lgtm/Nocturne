package com.shadow.nocturne

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun <T> PlaylistManagementScreen(
    playlists: List<T>,
    playlistId: (T) -> String,
    playlistName: (T) -> String,
    playlistTrackCount: (T) -> Int,
    playlistArtwork: (T) -> String?,
    playlistTracks: (T) -> List<AudioTrack> = { emptyList() },
    onBack: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onChangeArtwork: (T) -> Unit,
    onPlayPlaylist: (T) -> Unit,
    onEnqueuePlaylist: (T) -> Unit,
    onShufflePlaylist: (T) -> Unit,
    onOpenPlaylist: (T) -> Unit,
    onImportM3u: () -> Unit = {},
    onExportPlaylist: (T) -> Unit = {}
) {
    var newPlaylistName by remember { mutableStateOf("") }
    var playlistToDelete by remember { mutableStateOf<T?>(null) }
    var menuPlaylist by remember { mutableStateOf<T?>(null) }
    var creating by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(NocturneColors.PanelRaised)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = MainText)
            }
            Spacer(Modifier.width(12.dp))
            Text("Мои плейлисты", color = MainText, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { creating = true }, modifier = Modifier.clip(CircleShape).background(NocturneColors.PanelRaised)) {
                Icon(Icons.Default.Add, contentDescription = "Новый плейлист", tint = Purple)
            }
        }
        Spacer(Modifier.height(16.dp))
        if (playlists.isEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Purple.copy(alpha = 0.75f), modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(12.dp))
                Text("Пока здесь пусто", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp))
                Text("Создай плейлист и собери любимые треки", color = SecondaryText, fontSize = 12.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(playlists, key = { _, item -> playlistId(item) }) { _, playlist ->
                    Row(modifier = Modifier.fillMaxWidth().clip(cardShape(14)).background(Panel).clickable { onOpenPlaylist(playlist) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(66.dp).clip(cardShape(14))) {
                            val tracks = remember(playlist) { playlistTracks(playlist) }
                            PlaylistArtwork(imageUri = playlistArtwork(playlist), modifier = Modifier.fillMaxSize(), placeholderSeed = playlistId(playlist).hashCode() and 0x7fffffff, tracks = tracks)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(playlistName(playlist), color = MainText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(5.dp))
                            Text(formatRussianTrackCount(playlistTrackCount(playlist)), color = SecondaryText, fontSize = 12.sp)
                        }
                        Box {
                            IconButton(onClick = { menuPlaylist = playlist }, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Действия с плейлистом", tint = Purple)
                            }
                            AppDropdownMenu(
                                expanded = menuPlaylist == playlist,
                                onDismissRequest = { menuPlaylist = null }
                            ) {
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Purple) }, text = { Text("Воспроизвести", color = MainText, fontSize = 14.sp) }, onClick = { menuPlaylist = null; onPlayPlaylist(playlist) })
                                DropdownMenuItem(text = { Text("Добавить в очередь", color = MainText, fontSize = 14.sp) }, onClick = { menuPlaylist = null; onEnqueuePlaylist(playlist) })
                                DropdownMenuItem(text = { Text("Перемешать всё", color = MainText, fontSize = 14.sp) }, onClick = { menuPlaylist = null; onShufflePlaylist(playlist) })
                                DropdownMenuItem(text = { Text("Изменить обложку", color = MainText, fontSize = 14.sp) }, onClick = { menuPlaylist = null; onChangeArtwork(playlist) })
                                DropdownMenuItem(text = { Text("Экспорт в M3U", color = MainText, fontSize = 14.sp) }, onClick = { menuPlaylist = null; onExportPlaylist(playlist) })
                                DropdownMenuItem(text = { Text("Удалить плейлист", color = NocturneColors.Danger) }, onClick = { menuPlaylist = null; playlistToDelete = playlist })
                            }
                        }
                    }
                }
            }
        }
    }
    if (creating) {
        val create = {
            val name = newPlaylistName.trim()
            if (name.isNotEmpty()) { onCreatePlaylist(name); newPlaylistName = ""; creating = false }
        }
        AlertDialog(
            onDismissRequest = { creating = false },
            containerColor = NocturneColors.PanelRaisedSolid,
            title = { Text("Новый плейлист", color = MainText) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        placeholder = { Text("Название подборки", color = SecondaryText, fontSize = 14.sp) },
                        colors = appTextFieldColors()
                    )
                    TextButton(onClick = { creating = false; onImportM3u() }) { Text("Импорт из M3U", color = Purple) }
                }
            },
            confirmButton = { TextButton(enabled = newPlaylistName.isNotBlank(), onClick = create) { Text("Создать", color = Purple) } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Отмена", color = Purple) } }
        )
    }
    if (playlistToDelete != null) {
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            containerColor = NocturneColors.PanelRaisedSolid,
            title = { Text("Удалить плейлист?", color = MainText) },
            text = { Text("«${playlistName(playlistToDelete!!)}» будет удалён. Это действие нельзя отменить.", color = SecondaryText) },
            confirmButton = { TextButton(onClick = { onDeletePlaylist(playlistId(playlistToDelete!!)); playlistToDelete = null }) { Text("Удалить", color = NocturneColors.Danger) } },
            dismissButton = { TextButton(onClick = { playlistToDelete = null }) { Text("Отмена", color = Purple) } }
        )
    }
}
