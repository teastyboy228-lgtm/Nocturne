package com.shadow.nocturne

import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Единое меню действий с треком. Одно меню на всё приложение (`NocturneViewModel.trackMenu`),
 * а не отдельное `DropdownMenu` в каждой строке: строки списков остаются лёгкими,
 * а набор действий одинаков на всех экранах. Экран добавляет только свои пункты через [TrackMenuExtra].
 */
class TrackMenuExtra(
    val label: String,
    val icon: ImageVector,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

class TrackMenuState(
    val track: AudioTrack,
    val extras: List<TrackMenuExtra>
)

internal fun NocturneViewModel.openTrackMenu(track: AudioTrack, extras: List<TrackMenuExtra> = emptyList()) {
    trackMenu = TrackMenuState(track, extras)
}

// Пункты, которые есть в меню на каждой странице со списком треков.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackActionsSheet(vm: NocturneViewModel) {
    OnlineLookupDialog(vm)
    val state = vm.trackMenu ?: return
    val track = state.track
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = { vm.trackMenu = null }
    val isFavorite = track.id.toString() in vm.favoriteTrackIds

    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = sheetState,
        containerColor = NocturneColors.PanelRaisedSolid,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SecondaryText.copy(alpha = 0.5f)) }
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumCover(track = track, modifier = Modifier.size(52.dp).clip(cardShape(12)))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title.ifBlank { "Без названия" },
                        color = MainText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                            .ifBlank { "Неизвестный исполнитель" },
                        color = SecondaryText, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = NocturneColors.overlay(0.08f)
            )

            TrackMenuItem(Icons.Default.PlayArrow, "Воспроизвести следующим") {
                close(); vm.enqueueTrackAsNext(track); vm.toast("Будет играть следующим")
            }
            TrackMenuItem(Icons.Default.QueueMusic, "Добавить в очередь") {
                close(); vm.enqueueTrackAtEnd(track)
            }
            TrackMenuItem(Icons.Default.PlaylistAdd, "Добавить в плейлист") {
                close(); vm.trackToAddToPlaylist = track
            }
            TrackMenuItem(Icons.Default.Share, "Поделиться") {
                close(); vm.shareTrack(track)
            }
            TrackMenuItem(
                if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (isFavorite) "Убрать из избранного" else "В избранное"
            ) {
                close(); vm.toggleFavorite(track)
            }

            TrackMenuItem(Icons.Default.Edit, "Изменить данные трека") {
                close(); vm.metadataEditTracks = listOf(track)
            }

            TrackMenuItem(Icons.Default.Search, "Найти данные в интернете") {
                close(); onlineLookupTrack = track
            }

            TrackMenuItem(Icons.Default.SelectAll, "Выбрать несколько") {
                close(); vm.selection.begin(track.id)
            }

            state.extras.forEach { extra ->
                TrackMenuItem(extra.icon, extra.label, danger = extra.danger) {
                    close(); extra.onClick()
                }
            }

            TrackMenuItem(Icons.Default.VisibilityOff, "Скрыть из библиотеки") {
                close(); vm.hideTracks(listOf(track.id)); vm.toast("Трек скрыт. Вернуть его можно в «Управлении библиотекой»")
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = NocturneColors.overlay(0.08f)
            )
            TrackMenuItem(Icons.Default.DeleteForever, "Удалить с устройства", danger = true) {
                close(); vm.trackToDelete = track
            }
        }
    }
}

// Отправка файла трека в другое приложение (мессенджер, облако, Bluetooth).
internal fun NocturneViewModel.shareTrack(track: AudioTrack) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "audio/*"
        putExtra(android.content.Intent.EXTRA_STREAM, track.uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = android.content.Intent.createChooser(send, null).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(chooser)
    } catch (error: Exception) {
        android.util.Log.e("Nocturne", "Не удалось поделиться треком", error)
        toast("Не удалось поделиться")
    }
}

@Composable
private fun TrackMenuItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) NocturneColors.Danger else Purple

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp)
            .height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = if (danger) NocturneColors.Danger else MainText, fontSize = 15.sp)
    }
}

// Подтверждение удаления одного трека с устройства (системный запрос, как и для папок).
@Composable
internal fun TrackDeleteDialog(vm: NocturneViewModel) {
    val track = vm.trackToDelete ?: return
    val context = androidx.compose.ui.platform.LocalContext.current

    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.trackToDelete = null },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Удалить файл?", color = MainText) },
        text = {
            Text(
                "Файл «${track.title.ifBlank { "Без названия" }}» будет удалён с устройства. Это действие может быть необратимым.",
                color = SecondaryText
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                vm.trackToDelete = null
                try {
                    val request = android.provider.MediaStore.createDeleteRequest(
                        context.contentResolver, listOf(track.uri)
                    )
                    vm.pendingDeleteCount = 1
                    vm.uiActions.launchDeleteRequest(
                        androidx.activity.result.IntentSenderRequest.Builder(request.intentSender).build()
                    )
                } catch (error: Exception) {
                    android.util.Log.e("Nocturne", "Ошибка запроса на удаление файла", error)
                    vm.toast("Не удалось удалить файл")
                }
            }) { Text("Удалить", color = NocturneColors.Danger) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { vm.trackToDelete = null }) {
                Text("Отмена", color = Purple)
            }
        }
    )
}
