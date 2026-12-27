package com.shadow.nocturne

import android.app.Activity
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.Icons
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape
import kotlinx.coroutines.launch

private val filters = listOf("Все", "Без исполнителя", "Без альбома", "Без жанра", "Без года", "Без номера", "С правками", "Кодировка")
private val sorts = listOf("Название", "Альбом", "Файл")
private val sections = listOf("Треки", "Предложения", "Интернет")

/** Столько треков проверяется в интернете за один раз: сервер отвечает не быстрее раза в пару секунд. */
private const val ONLINE_LIMIT = 30

/** Столько файлов уходит в один системный запрос на запись. */
private const val WRITE_LIMIT = 500

/** Массовое действие, которое ждёт подтверждения. */
private class BatchPreview(val title: String, val lines: List<String>, val changes: Map<Long, MetaOverride>)

/**
 * Редактор тегов: находит треки с пробелами, правит их пачкой и записывает правки в файлы.
 * Все действия сначала меняют данные только в Nocturne; файлы меняет отдельная кнопка «В файлы».
 */
@Composable
internal fun ColumnScope.TagEditorPage(vm: NocturneViewModel) {
    var section by remember { mutableStateOf(0) }
    var online by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) }
    var sort by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var preview by remember { mutableStateOf<BatchPreview?>(null) }
    var pending by remember { mutableStateOf<List<Pair<AudioTrack, TagFields>>>(emptyList()) }
    val needle = query.trim().lowercase()

    val list = remember(vm.audioTracks, vm.genreByTrackId, vm.metadataOverrides, needle, filter, sort) {
        val found = vm.audioTracks.filter { track ->
            val matches = needle.isEmpty() || listOf(track.title, track.artist, track.album, track.fileName)
                .any { it.lowercase().contains(needle) }

            matches && when (filter) {
                1 -> isUnknownTag(track.artist)
                2 -> isUnknownTag(track.album)
                3 -> !vm.genreByTrackId.containsKey(track.id)
                4 -> track.year <= 0
                5 -> track.trackNumber <= 0
                6 -> track.id in vm.metadataOverrides
                7 -> listOf(track.title, track.artist, track.album).any { fixEncoding(it) != null }
                else -> true
            }
        }

        when (sort) {
            1 -> found.sortedWith(compareBy<AudioTrack> { it.album.lowercase() }.thenBy { it.discNumber }.thenBy { it.trackNumber })
            2 -> found.sortedWith(compareBy<AudioTrack> { it.relativeDir }.thenBy { it.fileName.lowercase() })
            else -> found.sortedBy { it.title.lowercase() }
        }
    }
    // Действия касаются только того, что видно: скрытое фильтром случайно не изменится.
    val picked = list.filter { it.id in selected }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val edits = pending
        pending = emptyList()

        if (result.resultCode == Activity.RESULT_OK && edits.isNotEmpty()) {
            vm.coroutineScope.launch { vm.writeTags(edits) }
        }
    }

    fun change(track: AudioTrack, edit: (MetaOverride) -> MetaOverride) =
        track.id to edit(vm.metadataOverrides[track.id] ?: MetaOverride())

    fun fromFileNames() {
        val guesses = picked.mapNotNull { track -> guessFromFileName(track.fileName)?.let { track to it } }

        preview = BatchPreview(
            title = "Заполнить из имени файла: ${formatRussianTrackCount(guesses.size)}",
            lines = guesses.map { (track, guess) ->
                track.fileName + "\n→ " + listOfNotNull(guess.track?.toString(), guess.artist, guess.title).joinToString(" · ")
            },
            changes = guesses.associate { (track, guess) ->
                change(track) { old ->
                    old.copy(title = guess.title, artist = guess.artist ?: old.artist, trackNumber = guess.track ?: old.trackNumber)
                }
            }
        )
    }

    fun number() {
        preview = BatchPreview(
            title = "Пронумеровать по порядку списка",
            lines = picked.mapIndexed { index, track -> "${index + 1}. ${track.title}" },
            changes = picked.mapIndexed { index, track -> change(track) { it.copy(trackNumber = index + 1) } }.toMap()
        )
    }

    fun repairEncoding() {
        val broken = picked.mapNotNull { track ->
            val title = fixEncoding(track.title)
            val artist = fixEncoding(track.artist)
            val album = fixEncoding(track.album)

            if (title == null && artist == null && album == null) null else track to Triple(title, artist, album)
        }

        preview = BatchPreview(
            title = if (broken.isEmpty()) "Испорченной кодировки нет" else "Исправить кодировку: ${formatRussianTrackCount(broken.size)}",
            lines = broken.flatMap { (track, fixed) ->
                listOfNotNull(
                    fixed.first?.let { "${track.title}\n→ $it" },
                    fixed.second?.let { "${track.artist}\n→ $it" },
                    fixed.third?.let { "${track.album}\n→ $it" }
                )
            },
            changes = broken.associate { (track, fixed) ->
                change(track) { old ->
                    old.copy(title = fixed.first ?: old.title, artist = fixed.second ?: old.artist, album = fixed.third ?: old.album)
                }
            }
        )
    }

    fun writeToFiles() {
        val chosen = OnlineGenres.chosen(vm.context)
        val edits = picked.mapNotNull { track ->
            val own = vm.metadataOverrides[track.id]
            val fields = TagFields(
                title = own?.title, artist = own?.artist, album = own?.album, genre = chosen[track.id],
                year = own?.year?.toString(), track = own?.trackNumber?.toString(), disc = own?.discNumber?.toString()
            )

            if (fields.isEmpty) null else track to fields
        }.take(WRITE_LIMIT)

        if (edits.isEmpty()) {
            vm.toast("У выбранных треков нет несохранённых в файл правок")
            return
        }

        pending = edits
        val request = MediaStore.createWriteRequest(vm.context.contentResolver, edits.map { it.first.uri })
        permission.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }

    /** Альбом и год из уверенных совпадений той же версии; заполняются только пустые поля. */
    fun findOnline() {
        val single = picked.singleOrNull()

        if (single != null) {
            onlineLookupTrack = single
            return
        }

        val targets = picked.filter { isUnknownTag(it.album) || it.year <= 0 }.take(ONLINE_LIMIT)

        if (targets.isEmpty()) {
            vm.toast("У выбранных треков альбом и год уже заполнены")
            return
        }

        scope.launch {
            val lines = ArrayList<String>()
            val changes = LinkedHashMap<Long, MetaOverride>()

            targets.forEachIndexed { index, track ->
                online = "Поиск: ${index + 1} из ${targets.size}"

                val best = try {
                    OnlineSearch.search(track, pauseMs = 1_500L).firstOrNull { it.confident }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                if (best != null) {
                    val album = best.album.takeIf { it.isNotBlank() && isUnknownTag(track.album) }
                    val year = best.year.toIntOrNull()?.takeIf { track.year <= 0 }

                    if (album != null || year != null) {
                        val (id, override) = change(track) { it.copy(album = album ?: it.album, year = year ?: it.year) }

                        changes[id] = override
                        lines.add(track.title + "\n→ " + listOfNotNull(album, year?.toString()).joinToString(" · "))
                    }
                }

                delay(1_500L)
            }

            online = null
            preview = BatchPreview(
                title = if (changes.isEmpty()) "Ничего уверенного не найдено" else "Найдено: ${formatRussianTrackCount(changes.size)}",
                lines = lines,
                changes = changes
            )
        }
    }

    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    ScreenHeader(
        title = "Редактор тегов",
        subtitle = online ?: if (picked.isEmpty()) formatRussianTrackCount(list.size) else "Выбрано: ${picked.size} из ${list.size}",
        onBack = { vm.leaveLibraryPage() },
        actions = {
            if (section == 0) TextButton(onClick = { selected = if (picked.size == list.size) emptySet() else list.map { it.id }.toSet() }) {
                Text(if (list.isNotEmpty() && picked.size == list.size) "Снять" else "Выбрать все", color = Purple)
            }
        }
    )
    Spacer(Modifier.height(8.dp))
    ChipRow(sections, section) { section = it }

    if (section == 1) {
        MetadataFixContent(vm)
        return
    }

    if (section == 2) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DataCard { OnlineGenreSettings(vm) }
            OnlineCoversSettings(vm)
            DiscogsSettings()
            LastFmSettings()
        }
        return
    }

    Spacer(Modifier.height(4.dp))
    SearchPill(value = query, onValueChange = { query = it }, placeholder = "Название, исполнитель, альбом, файл")
    Spacer(Modifier.height(8.dp))
    ChipRow(filters, filter) { filter = it }
    ChipRow(sorts, sort, caption = "Сортировка") { sort = it }
    // Прежнее «Сбросить все»: убирает правки приложения, файлы не трогает.
    if (filter == 6 && vm.metadataOverrides.isNotEmpty()) {
        TextButton(onClick = {
            vm.coroutineScope.launch { vm.resetMetadataOverrides() }
            vm.toast("Все правки сброшены")
        }) { Text("Сбросить все правки", color = Purple) }
    }
    Spacer(Modifier.height(4.dp))

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(list, key = { it.id }) { track ->
            val marked = track.id in selected

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(14))
                    .clickable { Haptics.tick(); selected = if (marked) selected - track.id else selected + track.id }
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionMark(marked)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title.ifBlank { "Без названия" }, color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            artistLabel(track.artist), albumLabel(track.album),
                            track.year.takeIf { it > 0 }?.toString(), track.trackNumber.takeIf { it > 0 }?.let { "№ $it" }
                        ).joinToString(" · "),
                        color = SecondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    // Имя файла нужно, когда по нему и сортируют; в остальных случаях оно повторяет строки выше.
                    if (sort == 2) Text(track.fileName, color = SecondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (track.id in vm.metadataOverrides) Text("изменено", color = Purple, fontSize = 12.sp)
                IconButton(onClick = { vm.metadataEditTracks = listOf(track) }) {
                    Icon(Icons.Default.Edit, contentDescription = "Править", tint = Purple, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    if (picked.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { vm.metadataEditTracks = picked }) { Text("Изменить", color = Purple) }
            TextButton(onClick = { fromFileNames() }) { Text("Из имени файла", color = Purple) }
            TextButton(onClick = { number() }) { Text("Нумерация", color = Purple) }
            TextButton(onClick = { repairEncoding() }) { Text("Исправить кодировку", color = Purple) }
            TextButton(enabled = online == null, onClick = { findOnline() }) { Text("Из интернета", color = Purple) }
            TextButton(onClick = { writeToFiles() }) { Text("В файлы", color = Purple) }
        }
    }

    val batch = preview ?: return

    AlertDialog(
        onDismissRequest = { preview = null },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text(batch.title, color = MainText) },
        text = {
            LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(batch.lines) { Text(it, color = SecondaryText, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = batch.changes.isNotEmpty(), onClick = {
                preview = null
                vm.coroutineScope.launch { vm.saveOverrides(LinkedHashMap(vm.metadataOverrides).apply { putAll(batch.changes) }) }
            }) { Text("Применить", color = Purple) }
        },
        dismissButton = { TextButton(onClick = { preview = null }) { Text("Отмена", color = SecondaryText) } }
    )
}

@Composable
private fun ChipRow(labels: List<String>, selected: Int, caption: String? = null, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (caption != null) Text(caption, color = SecondaryText, fontSize = 12.sp)

        labels.forEachIndexed { index, label ->
            Text(
                label,
                color = if (index == selected) Purple else SecondaryText,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(cardShape(14))
                    .background(NocturneColors.PanelRaised)
                    .clickable { Haptics.tick(); onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}
