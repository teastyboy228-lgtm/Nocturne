package com.shadow.nocturne

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Прямое редактирование метаданных: название, исполнитель и альбом одного трека или сразу нескольких
 * выбранных. Как и «Заполнить метаданные», правки хранятся в приложении поверх MediaStore (теги самих
 * файлов не меняются). Пустое поле возвращает значение из файла.
 */

private fun commonValue(values: List<String>): String =
    if (values.distinct().size == 1) values[0] else ""

/**
 * Применяет правку к трекам. [title], [artist], [album]: null — поле не трогать, пустая строка —
 * вернуть значение из файла, иначе — новое значение.
 */
internal suspend fun NocturneViewModel.applyMetadataEdit(
    tracks: List<AudioTrack>,
    title: String?,
    artist: String?,
    album: String?
) {
    val merged = LinkedHashMap(metadataOverrides)

    for (track in tracks) {
        val old = merged[track.id] ?: MetaOverride()
        val next = MetaOverride(
            title = if (title == null) old.title else title.trim().ifBlank { null },
            artist = if (artist == null) old.artist else artist.trim().ifBlank { null },
            album = if (album == null) old.album else album.trim().ifBlank { null }
        )

        if (next.title == null && next.artist == null && next.album == null) merged.remove(track.id) else merged[track.id] = next
    }

    metadataOverrides = merged
    withContext(Dispatchers.IO) { metadataOverrideStore.save(merged) }
    lastRawTracks = null
    loadAudioTracks()
    // Список предложений «Заполнить метаданные» устарел: при следующем открытии он пересоберётся.
    metadataSuggestions = null
}

/** Возвращает значения из файлов для выбранных треков. */
internal suspend fun NocturneViewModel.revertMetadata(tracks: List<AudioTrack>) {
    val merged = LinkedHashMap(metadataOverrides)

    tracks.forEach { merged.remove(it.id) }
    metadataOverrides = merged
    withContext(Dispatchers.IO) { metadataOverrideStore.save(merged) }
    lastRawTracks = null
    loadAudioTracks()
    metadataSuggestions = null
}

@Composable
internal fun MetadataEditDialog(vm: NocturneViewModel) {
    val tracks = vm.metadataEditTracks ?: return

    if (tracks.isEmpty()) {
        vm.metadataEditTracks = null
        return
    }

    val single = tracks.size == 1
    val initialTitle = if (single) tracks[0].title else ""
    val initialArtist = commonValue(tracks.map { if (isUnknownTag(it.artist)) "" else it.artist })
    val initialAlbum = commonValue(tracks.map { if (isUnknownTag(it.album)) "" else it.album })
    var title by remember(tracks) { mutableStateOf(initialTitle) }
    var artist by remember(tracks) { mutableStateOf(initialArtist) }
    var album by remember(tracks) { mutableStateOf(initialAlbum) }
    val hasOverrides = tracks.any { vm.metadataOverrides.containsKey(it.id) }
    val close = { vm.metadataEditTracks = null }

    AlertDialog(
        onDismissRequest = { close() },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = {
            Text(
                if (single) "Изменить данные трека" else "Изменить данные: ${formatRussianTrackCount(tracks.size)}",
                color = MainText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (single) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(200) },
                        label = { Text("Название") },
                        singleLine = true,
                        colors = appTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it.take(200) },
                    label = { Text("Исполнитель") },
                    placeholder = { if (!single && initialArtist.isEmpty()) Text("Разные значения") },
                    singleLine = true,
                    colors = appTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it.take(200) },
                    label = { Text("Альбом") },
                    placeholder = { if (!single && initialAlbum.isEmpty()) Text("Разные значения") },
                    singleLine = true,
                    colors = appTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    if (single) {
                        "Пустое поле возвращает значение из файла. Сами файлы не меняются."
                    } else {
                        "Поля, которые ты не трогал, останутся как есть. Очисти поле, чтобы вернуть значение из файлов. Сами файлы не меняются."
                    },
                    color = SecondaryText,
                    fontSize = 11.sp
                )

                if (hasOverrides) {
                    TextButton(
                        onClick = {
                            close()
                            vm.coroutineScope.launch { vm.revertMetadata(tracks) }
                            vm.toast("Исходные данные возвращены")
                        },
                        modifier = Modifier.padding(0.dp)
                    ) { Text("Вернуть данные из файлов", color = Purple) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                close()
                // Не тронутые поля передаём как null, чтобы не затирать прежние правки.
                vm.coroutineScope.launch {
                    vm.applyMetadataEdit(
                        tracks = tracks,
                        title = if (single && title != initialTitle) title else null,
                        artist = if (artist != initialArtist) artist else null,
                        album = if (album != initialAlbum) album else null
                    )
                }
                vm.toast("Сохранено")
            }) { Text("Сохранить", color = Purple) }
        },
        dismissButton = {
            TextButton(onClick = { close() }) { Text("Отмена", color = SecondaryText) }
        }
    )
}
