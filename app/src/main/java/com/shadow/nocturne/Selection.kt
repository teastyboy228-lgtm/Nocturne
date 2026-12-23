package com.shadow.nocturne

import android.content.ClipData
import android.content.Intent
import android.provider.MediaStore
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

/** Дополнительное массовое действие экрана (например, «Убрать из плейлиста»). */
class SelectionExtra(
    val label: String,
    val icon: ImageVector,
    val danger: Boolean = false,
    val onClick: (List<AudioTrack>) -> Unit
)

/**
 * Выбор нескольких треков. Общий для всего приложения: строки списков читают его через [LocalSelection],
 * а панели [SelectionTopBar] и [SelectionActionBar] показываются поверх экрана, пока выбор включён.
 *
 * Выбор включается долгим нажатием на трек, дальше треки отмечаются обычным нажатием. Когда снимается
 * последняя отметка, выбор выключается. Экран сообщает, из какого списка выбирать «Выбрать всё»,
 * через [PublishSelectionPool].
 */
class SelectionState {
    var mode by mutableStateOf(false)
        private set

    var ids by mutableStateOf<Set<Long>>(emptySet())
        private set

    // Список текущего экрана: порядок для воспроизведения и источник «Выбрать всё». Не состояние:
    // читается только в обработчиках нажатий.
    var pool: List<AudioTrack> = emptyList()

    var extras: List<SelectionExtra> = emptyList()

    fun isSelected(id: Long): Boolean = id in ids

    /** Включает выбор без отмеченных треков (пункт меню «Выбрать треки»). */
    fun enter() {
        mode = true
        Haptics.heavy()
    }

    fun begin(id: Long) {
        mode = true
        ids = linkedSetOf(id)
        Haptics.heavy()
    }

    fun toggle(id: Long) {
        val next = LinkedHashSet(ids)

        if (!next.remove(id)) next.add(id)

        ids = next
        Haptics.tick()

        if (next.isEmpty()) mode = false
    }

    fun selectAll(tracks: List<AudioTrack>) {
        ids = tracks.mapTo(LinkedHashSet()) { it.id }
        mode = ids.isNotEmpty()
        Haptics.click()
    }

    /** Все ли треки списка уже выбраны. */
    fun allSelected(tracks: List<AudioTrack>): Boolean =
        tracks.isNotEmpty() && tracks.all { it.id in ids }

    fun clear() {
        if (mode || ids.isNotEmpty()) {
            mode = false
            ids = emptySet()
        }
    }
}

internal val LocalSelection = staticCompositionLocalOf<SelectionState?> { null }

/** Экран со списком треков сообщает выбору свой список и свои дополнительные действия. */
@Composable
internal fun PublishSelectionPool(
    selection: SelectionState?,
    tracks: List<AudioTrack>,
    extras: List<SelectionExtra> = emptyList()
) {
    SideEffect {
        selection?.pool = tracks
        selection?.extras = extras
    }
}

/** Выбранные треки в порядке списка экрана. */
internal fun NocturneViewModel.selectedTracks(): List<AudioTrack> {
    val ids = selection.ids

    if (ids.isEmpty()) return emptyList()

    val fromPool = selection.pool.filter { it.id in ids }.distinctBy { it.id }
    val known = fromPool.mapTo(HashSet()) { it.id }
    val rest = ids.filter { it !in known }.mapNotNull { libraryTrackById[it] }

    return fromPool + rest
}

internal fun NocturneViewModel.bulkPlay(shuffle: Boolean) {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    playPlaylistTrack(if (shuffle) smartShuffle(tracks) else tracks, 0)
    selection.clear()
}

internal fun NocturneViewModel.bulkPlayNext() {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    enqueueTracksAsNext(tracks)
    toast("Будут играть следующими: ${formatRussianTrackCount(tracks.size)}")
    selection.clear()
}

internal fun NocturneViewModel.bulkEnqueue() {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    try {
        nocturnePlayer.addAllToQueue(tracks)
        syncQueueState()
        toast("Добавлено в очередь: ${formatRussianTrackCount(tracks.size)}")
    } catch (error: Exception) {
        Log.e("Nocturne", "Не удалось добавить треки в очередь", error)
        toast("Не удалось добавить треки в очередь")
    }

    selection.clear()
}

internal fun NocturneViewModel.bulkAddToPlaylist() {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    folderTracksToAddToPlaylist = tracks
    selection.clear()
}

/** Если все выбранные треки уже в избранном, убирает их оттуда, иначе добавляет все. */
internal fun NocturneViewModel.bulkFavorite() {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    val favorites = favoriteTrackIds
    val add = !tracks.all { it.id.toString() in favorites }

    coroutineScope.launch {
        favoritesRepository.setFavorites(tracks.map { it.id.toString() }, add)
    }

    toast(if (add) "В избранное: ${formatRussianTrackCount(tracks.size)}" else "Убрано из избранного: ${formatRussianTrackCount(tracks.size)}")
    selection.clear()
}

internal fun NocturneViewModel.shareTracks(tracks: List<AudioTrack>) {
    if (tracks.isEmpty()) return

    if (tracks.size == 1) {
        shareTrack(tracks[0])
        return
    }

    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "audio/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(tracks.map { it.uri }))
        // Доступ к файлам выдаётся через ClipData: без него приложение-получатель не сможет их прочитать.
        clipData = ClipData.newUri(context.contentResolver, "audio", tracks[0].uri).also { clip ->
            tracks.drop(1).forEach { clip.addItem(ClipData.Item(it.uri)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    try {
        context.startActivity(chooser)
    } catch (error: Exception) {
        Log.e("Nocturne", "Не удалось поделиться треками", error)
        toast("Не удалось поделиться")
    }
}

internal fun NocturneViewModel.bulkShare() {
    shareTracks(selectedTracks())
    selection.clear()
}

internal fun NocturneViewModel.bulkHide() {
    val tracks = selectedTracks()

    if (tracks.isEmpty()) return

    hideTracks(tracks.map { it.id })
    toast("Скрыто из библиотеки: ${formatRussianTrackCount(tracks.size)}")
    selection.clear()
}

internal fun NocturneViewModel.bulkAskDelete() {
    val tracks = selectedTracks()

    if (tracks.isNotEmpty()) bulkDeleteTracks = tracks
}

/** Запрос на удаление файлов у системы; после подтверждения библиотека обновится в NocturneApp. */
internal fun NocturneViewModel.requestDeleteTracks(tracks: List<AudioTrack>) {
    if (tracks.isEmpty()) return

    try {
        val request = MediaStore.createDeleteRequest(context.contentResolver, tracks.map { it.uri })

        pendingDeleteCount = tracks.size
        uiActions.launchDeleteRequest(IntentSenderRequest.Builder(request.intentSender).build())
    } catch (error: Exception) {
        Log.e("Nocturne", "Ошибка запроса на удаление файлов", error)
        toast("Не удалось удалить файлы")
    }
}

// ---------- Интерфейс ----------

@Composable
internal fun SelectionTopBar(vm: NocturneViewModel, modifier: Modifier = Modifier) {
    val selection = vm.selection

    if (!selection.mode) return

    val allSelected = selection.allSelected(selection.pool)

    Column(modifier = modifier.fillMaxWidth().background(NocturneColors.Background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable { selection.clear() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Отменить выбор", tint = MainText, modifier = Modifier.size(22.dp))
            }

            Spacer(Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text("Выбрано: ${selection.ids.size}", color = MainText, fontSize = 18.sp, fontWeight = FontWeight.Bold)

                val total = vm.selectedTracks().sumOf { it.duration }

                Text(formatTotalDuration(total), color = SecondaryText, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier
                    .clip(cardShape(12))
                    .clickable {
                        if (allSelected) selection.clear() else selection.selectAll(selection.pool)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.SelectAll, contentDescription = null, tint = Purple, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (allSelected) "Снять всё" else "Выбрать всё", color = Purple, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        HorizontalDivider(color = NocturneColors.overlay(0.08f))
    }
}

@Composable
internal fun SelectionActionBar(vm: NocturneViewModel, modifier: Modifier = Modifier) {
    val selection = vm.selection

    if (!selection.mode) return

    Column(modifier = modifier.fillMaxWidth().background(NocturneColors.Background)) {
        HorizontalDivider(color = NocturneColors.overlay(0.08f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val allFavorite = vm.selectedTracks().let { list ->
                list.isNotEmpty() && list.all { it.id.toString() in vm.favoriteTrackIds }
            }

            BarAction(Icons.Default.PlayArrow, "Играть") { vm.bulkPlay(shuffle = false) }
            BarAction(Icons.Default.Shuffle, "Перемешать") { vm.bulkPlay(shuffle = true) }
            BarAction(Icons.Default.SkipNext, "Следующими") { vm.bulkPlayNext() }
            BarAction(Icons.Default.QueueMusic, "В очередь") { vm.bulkEnqueue() }
            BarAction(Icons.Default.PlaylistAdd, "В плейлист") { vm.bulkAddToPlaylist() }
            BarAction(Icons.Default.Favorite, if (allFavorite) "Убрать" else "В избранное") { vm.bulkFavorite() }
            BarAction(Icons.Default.Share, "Поделиться") { vm.bulkShare() }
            BarAction(Icons.Default.Edit, "Изменить") {
                val picked = vm.selectedTracks()

                if (picked.isNotEmpty()) {
                    vm.metadataEditTracks = picked
                    selection.clear()
                }
            }

            selection.extras.forEach { extra ->
                BarAction(extra.icon, extra.label, danger = extra.danger) {
                    val tracks = vm.selectedTracks()

                    if (tracks.isNotEmpty()) {
                        extra.onClick(tracks)
                        selection.clear()
                    }
                }
            }

            BarAction(Icons.Default.VisibilityOff, "Скрыть") { vm.bulkHide() }
            BarAction(Icons.Default.DeleteForever, "Удалить", danger = true) { vm.bulkAskDelete() }
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) NocturneColors.Danger else Purple

    Column(
        modifier = Modifier
            .width(76.dp)
            .clip(cardShape(12))
            .clickable {
                Haptics.click()
                onClick()
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (danger) NocturneColors.Danger else MainText,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

/** Подтверждение удаления выбранных файлов с устройства. */
@Composable
internal fun BulkDeleteDialog(vm: NocturneViewModel) {
    val tracks = vm.bulkDeleteTracks ?: return

    AlertDialog(
        onDismissRequest = { vm.bulkDeleteTracks = null },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Удалить файлы?", color = MainText) },
        text = {
            Text(
                "С устройства будут удалены файлы: ${formatRussianTrackCount(tracks.size)}. Это действие может быть необратимым.",
                color = SecondaryText
            )
        },
        confirmButton = {
            TextButton(onClick = {
                vm.bulkDeleteTracks = null
                vm.selection.clear()
                vm.requestDeleteTracks(tracks)
            }) { Text("Удалить", color = NocturneColors.Danger) }
        },
        dismissButton = {
            TextButton(onClick = { vm.bulkDeleteTracks = null }) { Text("Отмена", color = Purple) }
        }
    )
}
