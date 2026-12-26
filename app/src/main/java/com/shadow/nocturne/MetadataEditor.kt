package com.shadow.nocturne

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.MediaStore
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Row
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
 * Прямое редактирование метаданных: название, исполнитель, альбом, жанр, год и номера одного трека или сразу нескольких
 * выбранных. Как и «Заполнить метаданные», правки хранятся в приложении поверх MediaStore (теги самих
 * файлов не меняются). Пустое поле возвращает значение из файла.
 */

private fun commonValue(values: List<String>): String =
    if (values.distinct().size == 1) values[0] else ""

/**
 * Применяет правку к трекам. Любое поле: null — поле не трогать, пустая строка —
 * вернуть значение из файла, иначе — новое значение.
 */
internal suspend fun NocturneViewModel.applyMetadataEdit(
    tracks: List<AudioTrack>,
    title: String?,
    artist: String?,
    album: String?,
    genre: String? = null,
    year: String? = null,
    trackNumber: String? = null,
    discNumber: String? = null
) {
    val merged = LinkedHashMap(metadataOverrides)

    fun number(value: String?, old: Int?) = if (value == null) old else value.toIntOrNull()?.takeIf { it > 0 }

    for (track in tracks) {
        val old = merged[track.id] ?: MetaOverride()
        val next = MetaOverride(
            title = if (title == null) old.title else title.trim().ifBlank { null },
            artist = if (artist == null) old.artist else artist.trim().ifBlank { null },
            album = if (album == null) old.album else album.trim().ifBlank { null },
            year = number(year, old.year),
            trackNumber = number(trackNumber, old.trackNumber),
            discNumber = number(discNumber, old.discNumber)
        )

        if (next == MetaOverride()) merged.remove(track.id) else merged[track.id] = next
    }

    if (genre != null) {
        if (genre.isBlank()) OnlineGenres.forget(context, tracks.map { it.id })
        else tracks.forEach { OnlineGenres.choose(context, it.id, genre.trim()) }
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
    OnlineGenres.forget(context, tracks.map { it.id })
    metadataOverrides = merged
    withContext(Dispatchers.IO) { metadataOverrideStore.save(merged) }
    lastRawTracks = null
    loadAudioTracks()
    metadataSuggestions = null
}

@Composable
internal fun MetadataEditDialog(vm: NocturneViewModel) {
    // Объявлено до проверки: окно закрывается раньше, чем приходит ответ на системный запрос разрешения.
    var pending by remember { mutableStateOf<Pair<List<AudioTrack>, TagFields>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val request = pending
        pending = null

        if (result.resultCode == Activity.RESULT_OK && request != null) {
            vm.coroutineScope.launch { vm.writeTags(request.first, request.second) }
        }
    }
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
    fun commonNumber(values: List<Int>) = commonValue(values.map { if (it > 0) it.toString() else "" })
    val initialGenre = commonValue(tracks.map { vm.detailedGenresByTrackId[it.id].orEmpty().joinToString("; ") })
    val initialYear = commonNumber(tracks.map { it.year })
    val initialNumber = commonNumber(tracks.map { it.trackNumber })
    val initialDisc = commonNumber(tracks.map { it.discNumber })
    var genre by remember(tracks) { mutableStateOf(initialGenre) }
    var year by remember(tracks) { mutableStateOf(initialYear) }
    var number by remember(tracks) { mutableStateOf(initialNumber) }
    var disc by remember(tracks) { mutableStateOf(initialDisc) }
    val context = LocalContext.current.applicationContext
    val chosenGenres = remember(tracks) { OnlineGenres.chosen(context) }
    val hasOverrides = tracks.any { vm.metadataOverrides.containsKey(it.id) || it.id in chosenGenres }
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

                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it.take(200) },
                    label = { Text("Жанр (несколько через ;)") },
                    placeholder = { if (!single && initialGenre.isEmpty()) Text("Разные значения") },
                    singleLine = true,
                    colors = appTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(year, "Год", 4, Modifier.weight(1f)) { year = it }
                    if (single) NumberField(number, "Трек", 3, Modifier.weight(1f)) { number = it }
                    NumberField(disc, "Диск", 2, Modifier.weight(1f)) { disc = it }
                }

                Text(
                    if (single) {
                        "«Сохранить» меняет данные только в Nocturne, пустое поле возвращает значение из файла. «Записать в файлы» меняет сами файлы."
                    } else {
                        "«Сохранить» меняет данные только в Nocturne. «Записать в файлы» пишет заполненные поля в сами файлы."
                    },
                    color = SecondaryText,
                    fontSize = 12.sp
                )

                TextButton(onClick = {
                    // Пишется то, что видно в полях; пустые поля в файле не трогаются. Подставленный приложением
                    // жанр записывается, только если его изменили или выбрали раньше.
                    val fields = TagFields(
                        title = title.takeIf { single },
                        artist = artist,
                        album = album,
                        genre = genre.takeIf { genre != initialGenre || tracks.all { it.id in chosenGenres } },
                        year = year,
                        track = number.takeIf { single },
                        disc = disc
                    )

                    if (fields.isEmpty) {
                        vm.toast("Заполните хотя бы одно поле")
                    } else {
                        pending = tracks to fields
                        val request = MediaStore.createWriteRequest(context.contentResolver, tracks.map { it.uri })
                        permission.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        close()
                    }
                }) { Text("Записать в файлы", color = Purple) }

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
                        album = if (album != initialAlbum) album else null,
                        genre = if (genre != initialGenre) genre else null,
                        year = if (year != initialYear) year else null,
                        trackNumber = if (single && number != initialNumber) number else null,
                        discNumber = if (disc != initialDisc) disc else null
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

@Composable
private fun NumberField(value: String, label: String, length: Int, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter { it.isDigit() }.take(length)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = appTextFieldColors(),
        modifier = modifier
    )
}
