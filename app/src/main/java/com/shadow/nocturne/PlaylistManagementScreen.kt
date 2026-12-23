package com.shadow.nocturne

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
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = MainText)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Мои плейлисты", color = MainText, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("Твои подборки в одном месте", color = SecondaryText, fontSize = 12.sp)
            }
            Box(modifier = Modifier.size(42.dp).clip(cardShape(13)).background(NocturneColors.PanelHigh), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Purple, modifier = Modifier.size(23.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(modifier = Modifier.fillMaxWidth().clip(cardShape(14)).background(Panel).padding(14.dp)) {
            Text("Создать плейлист", color = MainText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Название подборки", color = SecondaryText, fontSize = 13.sp) },
                    colors = appTextFieldColors()
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { val name = newPlaylistName.trim(); if (name.isNotEmpty()) { onCreatePlaylist(name); newPlaylistName = "" } }, enabled = newPlaylistName.isNotBlank(), modifier = Modifier.size(48.dp).clip(cardShape(14)).background(if (newPlaylistName.isNotBlank()) Purple.copy(alpha = 0.18f) else Panel)) {
                    Icon(Icons.Default.PlaylistAdd, contentDescription = "Создать плейлист", tint = if (newPlaylistName.isNotBlank()) Purple else SecondaryText)
                }
            }
        }
        TextButton(onClick = onImportM3u) {
            Text("Импорт из M3U", color = Purple, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Твои подборки", color = MainText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${playlists.size}", color = Purple, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        if (playlists.isEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Purple.copy(alpha = 0.75f), modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(12.dp))
                Text("Пока здесь пусто", color = MainText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp))
                Text("Создай плейлист и собери любимые треки", color = SecondaryText, fontSize = 12.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(playlists, key = { _, item -> playlistId(item) }) { _, playlist ->
                    Row(modifier = Modifier.fillMaxWidth().clip(cardShape(14)).background(Panel).clickable { onOpenPlaylist(playlist) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(66.dp).clip(cardShape(13))) {
                            PlaylistArtwork(imageUri = playlistArtwork(playlist), modifier = Modifier.fillMaxSize(), placeholderSeed = playlistId(playlist).hashCode() and 0x7fffffff)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(playlistName(playlist), color = MainText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(5.dp))
                            Text(formatRussianTrackCount(playlistTrackCount(playlist)), color = SecondaryText, fontSize = 11.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Открыть подборку", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Purple, modifier = Modifier.size(16.dp))
                            }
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
