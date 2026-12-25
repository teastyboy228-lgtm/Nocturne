package com.shadow.nocturne

import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FolderDeleteDialog(vm: NocturneViewModel) {
    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
        if (folderPathToDelete != null) {
            val deletingPath = folderPathToDelete!!
            val deletingTracks = remember(audioTracks, deletingPath) { audioTracks.filter { it.folderPath == deletingPath } }
            AlertDialog(
                onDismissRequest = { folderPathToDelete = null },
                containerColor = NocturneColors.PanelRaisedSolid,
                title = { Text("Удалить папку?", color = MainText) },
                text = { Text("Будут удалены аудиофайлы из папки «${deletingPath.trimEnd('/').substringAfterLast('/')}». Это действие может быть необратимым.", color = SecondaryText) },
                confirmButton = {
                    TextButton(onClick = {
                        folderPathToDelete = null
                        if (deletingTracks.isEmpty()) {
                            Toast.makeText(context, "В папке нет файлов для удаления", Toast.LENGTH_LONG).show()
                        } else {
                            // На Android 11+ чужие медиафайлы можно удалить только
                            // через системный запрос с подтверждением пользователя.
                            try {
                                val deleteRequest = MediaStore.createDeleteRequest(
                                    context.contentResolver,
                                    deletingTracks.map { it.uri }
                                )
                                pendingDeleteCount = deletingTracks.size
                                uiActions.launchDeleteRequest(
                                    IntentSenderRequest.Builder(deleteRequest.intentSender).build()
                                )
                            } catch (error: Exception) {
                                Log.e("Nocturne", "Ошибка запроса на удаление папки", error)
                                Toast.makeText(context, "Не удалось удалить файлы папки", Toast.LENGTH_LONG).show()
                            }
                        }
                    }) { Text("Удалить", color = NocturneColors.Danger) }
                },
                dismissButton = { TextButton(onClick = { folderPathToDelete = null }) { Text("Отмена", color = Purple) } }
            )
        }
    }
}

@Composable
internal fun AddToPlaylistDialog(vm: NocturneViewModel) {
    val context = LocalContext.current

    with<NocturneViewModel, Unit>(vm) {
        if (trackToAddToPlaylist != null || folderTracksToAddToPlaylist != null) {
            AlertDialog(
                onDismissRequest = {
                    trackToAddToPlaylist = null
                    folderTracksToAddToPlaylist = null
                },
                containerColor = NocturneColors.PanelRaisedSolid,
                titleContentColor = MainText,
                textContentColor = SecondaryText,
                title = {
                    Text(if (folderTracksToAddToPlaylist != null) "Добавить в плейлист: ${formatRussianTrackCount(folderTracksToAddToPlaylist?.size ?: 0)}" else "Добавить в плейлист", color = MainText)
                },
                text = {
                    Column {
                    NewPlaylistInline(vm)
                    if (userPlaylists.isEmpty()) {
                        Text(
                            "Плейлистов пока нет: создай первый в поле выше.",
                            color = SecondaryText
                        )
                    } else {
                        Column {
                            userPlaylists.forEach { playlist ->
                                TextButton(
                                    onClick = {
                                        val singleTrack = trackToAddToPlaylist
                                        val selectedFolderTracks = folderTracksToAddToPlaylist
                                        coroutineScope.launch {
                                            try {
                                                val idsToAdd = selectedFolderTracks?.map { it.id } ?: listOfNotNull(singleTrack?.id)
                                                if (idsToAdd.isNotEmpty()) {
                                                    withContext(Dispatchers.IO) {
                                                        playlistRepository.addTracks(playlist.id, idsToAdd)
                                                    }
                                                    val refreshed = withContext(Dispatchers.IO) { playlistRepository.getPlaylists() }
                                                    userPlaylists = refreshed
                                                    val savedPlaylist = refreshed.firstOrNull { it.id == playlist.id }
                                                    val savedCount = idsToAdd.count { id -> savedPlaylist?.trackIds?.contains(id) == true }
                                                    if (savedCount == idsToAdd.size) {
                                                        Toast.makeText(context, if (selectedFolderTracks != null) "Добавлено треков: $savedCount" else "Добавлено в «${playlist.name}»", Toast.LENGTH_SHORT).show()
                                                        trackToAddToPlaylist = null
                                                        folderTracksToAddToPlaylist = null
                                                    } else {
                                                        Toast.makeText(context, "Добавлено треков: $savedCount из ${idsToAdd.size}", Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            } catch (error: Exception) {
                                                Log.e("Nocturne", "Ошибка добавления в плейлист", error)
                                                Toast.makeText(context, "Ошибка добавления в плейлист", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = playlist.name,
                                        color = MainText,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            trackToAddToPlaylist = null
                            folderTracksToAddToPlaylist = null
                        }
                    ) {
                        Text("Закрыть", color = Purple)
                    }
                }
            )
        }
    }
}

/** Создание плейлиста прямо в окне «Добавить в плейлист»: выбранные треки сразу попадают в новый плейлист. */
@Composable
private fun NewPlaylistInline(vm: NocturneViewModel) {
    var name by remember { mutableStateOf("") }
    val context = LocalContext.current

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            singleLine = true,
            placeholder = { Text("Новый плейлист") },
            colors = appTextFieldColors(),
            modifier = Modifier.weight(1f)
        )
        TextButton(
            enabled = name.isNotBlank(),
            onClick = {
                val title = name.trim()
                val single = vm.trackToAddToPlaylist
                val many = vm.folderTracksToAddToPlaylist

                vm.coroutineScope.launch {
                    try {
                        val ids = many?.map { it.id } ?: listOfNotNull(single?.id)

                        withContext(Dispatchers.IO) {
                            val created = vm.playlistRepository.createPlaylist(title)

                            if (ids.isNotEmpty()) vm.playlistRepository.addTracks(created.id, ids)
                        }
                        vm.userPlaylists = withContext(Dispatchers.IO) { vm.playlistRepository.getPlaylists() }
                        Toast.makeText(context, "Создан плейлист «$title»", Toast.LENGTH_SHORT).show()
                        vm.trackToAddToPlaylist = null
                        vm.folderTracksToAddToPlaylist = null
                    } catch (error: Exception) {
                        Log.e("Nocturne", "Не удалось создать плейлист", error)
                        Toast.makeText(context, "Не удалось создать плейлист", Toast.LENGTH_LONG).show()
                    }
                }
            }
        ) { Text("Создать", color = if (name.isNotBlank()) Purple else SecondaryText) }
    }
}
