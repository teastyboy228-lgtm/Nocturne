package com.shadow.nocturne

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.shadow.nocturne.ui.theme.NocturneColors
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class GenreProposal(
    val id: Long,
    val name: String,
    val current: String,
    val found: String,
    val issue: GenreIssue
)

/** Трек для проверки: данные для запросов и жанры, которые у него сейчас (снимок на момент запуска). */
internal class ScanItem(val track: AudioTrack, val current: List<String>, val vague: Boolean)

/** Итог прогона: нужно ли повторить позже (нет связи с сервером). */
internal class ScanOutcome(val retry: Boolean)

/**
 * Этап 1: поиск и сравнение, библиотека не меняется. Этап 2: применение отмеченного пользователем.
 *
 * Поиск идёт в [GenreScanWorker] (WorkManager с уведомлением), а не в корутине экрана: при погашенном экране
 * система не усыпляет такой процесс и не отключает ему сеть, а при обрыве связи работа сама продолжится с
 * того же места, когда сеть вернётся. Список треков передаётся файлом-снимком: воркеру не нужен ViewModel.
 */
internal object GenreScan {
    const val WORK_NAME = "nocturne_genre_scan"
    private const val PARALLEL = 4
    private const val INPUT_FILE = "genre_scan_input.json"

    private fun prefs(context: Context) = context.getSharedPreferences("nocturne_genre_scan", Context.MODE_PRIVATE)

    var proposals by mutableStateOf<List<GenreProposal>>(emptyList())
        private set
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var status by mutableStateOf<String?>(null)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        proposals = runCatching {
            val array = JSONArray(prefs(context).getString("proposals", "[]"))
            (0 until array.length()).map {
                val item = array.getJSONObject(it)
                GenreProposal(
                    item.getLong("id"), item.getString("name"), item.getString("current"),
                    item.getString("found"), GenreIssue.valueOf(item.getString("issue"))
                )
            }
        }.getOrDefault(emptyList())
        selected = defaultSelection(proposals)
        status = prefs(context).getString("status", null)
    }

    /** Расхождения по умолчанию не отмечены: их лучше проверить глазами. */
    private fun defaultSelection(list: List<GenreProposal>) =
        list.filter { it.issue != GenreIssue.CONFLICT }.mapTo(HashSet()) { it.id }

    private fun save(context: Context, checked: Set<String>? = null, notFound: Set<String>? = null) {
        val array = JSONArray()
        proposals.forEach {
            array.put(
                JSONObject().put("id", it.id).put("name", it.name).put("current", it.current)
                    .put("found", it.found).put("issue", it.issue.name)
            )
        }
        val editor = prefs(context).edit().putString("proposals", array.toString()).putString("status", status)
        if (checked != null) editor.putStringSet("checked", checked)
        if (notFound != null) editor.putStringSet("not_found", notFound)
        editor.apply()
    }

    /** Треки, для которых ни один источник не дал жанр. */
    fun notFoundIds(context: Context): Set<String> = prefs(context).getStringSet("not_found", emptySet()).orEmpty()

    fun clear(context: Context) {
        proposals = emptyList()
        selected = emptySet()
        status = null
        prefs(context).edit().clear().apply()
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }

    /** Снимок непроверенных треков (по исполнителям: один запрос к MusicBrainz обслуживает все его треки) и запуск воркера. */
    fun start(vm: NocturneViewModel, context: Context, unmetered: Boolean = false) {
        val app = context.applicationContext
        load(app)
        val checked = prefs(app).getStringSet("checked", emptySet()).orEmpty()

        vm.viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) { loadNocturneGenreMap(app) }
            val items = vm.audioTracks.filter { it.id.toString() !in checked }
                .sortedBy { ArtistNames.key(it.artist) }
                .map { ScanItem(it, vm.detailedGenresByTrackId[it.id].orEmpty(), Genres.isVague(raw[it.id])) }

            withContext(Dispatchers.IO) { writeInput(app, items) }
            status = "Проверка поставлена в очередь"

            val request = OneTimeWorkRequestBuilder<GenreScanWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                // Быстрый запуск, пока приложение на экране; без квоты работа идёт как обычная.
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(app).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    private fun writeInput(context: Context, items: List<ScanItem>) {
        val array = JSONArray()
        items.forEach {
            val t = it.track
            array.put(
                JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album)
                    .put("duration", t.duration).put("year", t.year).put("file", t.fileName)
                    .put("current", JSONArray(it.current)).put("vague", it.vague)
            )
        }
        File(context.filesDir, INPUT_FILE).writeText(array.toString())
    }

    fun readInput(context: Context): List<ScanItem> {
        val file = File(context.filesDir, INPUT_FILE)
        if (!file.exists()) return emptyList()

        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map {
                val item = array.getJSONObject(it)
                val genres = item.getJSONArray("current")
                ScanItem(
                    AudioTrack(
                        id = item.getLong("id"), title = item.getString("title"), artist = item.getString("artist"),
                        album = item.getString("album"), uri = android.net.Uri.EMPTY, duration = item.getLong("duration"),
                        year = item.optInt("year"), fileName = item.optString("file")
                    ),
                    (0 until genres.length()).map { i -> genres.getString(i) },
                    item.optBoolean("vague")
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Сам поиск. [report] получает строку состояния (воркер показывает её в уведомлении и в настройках). */
    suspend fun run(app: Context, items: List<ScanItem>, report: suspend (String) -> Unit): ScanOutcome {
        load(app)
        val checked = HashSet(prefs(app).getStringSet("checked", emptySet()).orEmpty())
        val notFound = HashSet(notFoundIds(app))
        var missed = 0
        var postponed = 0
        var errors = 0
        SourceHealth.reset()
        LastFm.rejected = false
        var reason = ""
        var lostConnection = false

        suspend fun say(text: String) {
            status = text
            report(text)
        }

        try {
            coroutineScope {
            // Следующие треки опрашиваются заранее; результаты разбираются по порядку.
            val ahead = HashMap<Long, Deferred<Result<Found>>>()

            for ((index, item) in items.withIndex()) {
                val track = item.track
                // При повторном запуске после обрыва связи уже проверенные треки пропускаются.
                if (track.id.toString() in checked) continue
                val down = SourceHealth.paused().let { if (it.isEmpty()) "" else ". Сейчас на паузе: $it" }
                say("Проверка: ${index + 1} из ${items.size}, несоответствий ${proposals.size}$down")
                items.subList(index, minOf(index + PARALLEL, items.size)).forEach { next ->
                    if (next.track.id.toString() !in checked) {
                        ahead.getOrPut(next.track.id) { async { runCatching { findGenres(next.track) } } }
                    }
                }
                var attempt = 0
                while (true) {
                    try {
                        val result = ahead.remove(track.id)?.await()?.getOrThrow() ?: findGenres(track)
                        val found = result.genres
                        if (found.isEmpty()) {
                            if (result.complete) {
                                missed++
                                notFound.add(track.id.toString())
                            } else postponed++
                        } else {
                            notFound.remove(track.id.toString())
                            val issue = GenreAudit.classify(item.current, found, item.vague)
                            if (issue != null) {
                                val proposal = GenreProposal(
                                    track.id, "${track.artist} — ${track.title}",
                                    item.current.joinToString("; "), GenreAudit.merged(item.current, found), issue
                                )
                                proposals = proposals.filterNot { it.id == track.id } + proposal
                                if (issue != GenreIssue.CONFLICT) selected = selected + track.id
                            }
                        }
                        // Если кто-то из источников промолчал и жанр не найден, трек проверится в следующий раз.
                        if (found.isNotEmpty() || result.complete) checked.add(track.id.toString())
                        errors = 0
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Отклонённый запрос не должен останавливать проверку на одном и том же треке.
                        if (e is HttpError && e.permanent) {
                            missed++
                            checked.add(track.id.toString())
                            break
                        }
                        if (attempt >= 2) {
                            errors++ // Трек останется непроверенным до следующего запуска.
                            postponed++
                            break
                        }
                        attempt++
                        val pause = SourceHealth.waitMs().coerceIn(5_000L, 60_000L)
                        say("Ни один источник не ответил (${SourceHealth.report()}), повтор через ${pause / 1000} с…")
                        delay(pause)
                    }
                }
                if (errors >= 3) {
                    lostConnection = true
                    break
                }
                if (index % 20 == 19) save(app, HashSet(checked), HashSet(notFound))
            }

            ahead.values.forEach { it.cancel() }
            }
            val down = SourceHealth.report()
            status = if (lostConnection) "Нет связи: $down. Проверка продолжится с этого места"
            else buildString {
                append("Проверка завершена: несоответствий ${proposals.size}, не найдено $missed")
                if (postponed > 0) append(", отложено $postponed (запустите ещё раз)")
                if (down.isNotEmpty()) append(". Сбои за проверку: $down")
            }
            return ScanOutcome(retry = lostConnection)
        } catch (e: CancellationException) {
            status = "Остановлено, несоответствий ${proposals.size}"
            throw e
        } finally {
            save(app, HashSet(checked), HashSet(notFound))
        }
    }

    private class Found(val genres: List<String>, val complete: Boolean)

    /** Исключение — только если не ответил вообще никто: тогда это связь, а не отсутствие данных. */
    private suspend fun findGenres(track: AudioTrack): Found {
        val artist = TrackVersion.of(track).artist
        val votes = GenreLookup.collect(artist, track.title, track.duration)
        val voted = GenreVote.decide(votes.ballots)

        if (voted.isNotEmpty()) return Found(voted, true)

        // Остальные не знают трек или не ответили: пробуем iTunes (он медленный, поэтому только здесь).
        var itunesAnswered = false
        if (!SourceHealth.isDown("iTunes")) {
            val reply = withContext(Dispatchers.IO) {
                try {
                    Reply(ITunesGenre.lookup(track), null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Reply<List<String>>(null, e)
                }
            }
            val error = reply.error

            if (error == null || SourceHealth.isAnswer(error)) {
                SourceHealth.ok("iTunes")
                itunesAnswered = true
            } else {
                SourceHealth.failed("iTunes", error)
            }

            reply.value?.takeIf { it.isNotEmpty() }?.let { return Found(it, true) }
        }

        val complete = votes.complete && itunesAnswered
        if (!complete && votes.answered == 0 && !itunesAnswered) throw IOException("Источники не отвечают")

        return Found(emptyList(), complete)
    }

    /** Применяет всё, кроме расхождений с тегами файла: их пользователь проверяет сам. */
    fun applySafe(vm: NocturneViewModel, context: Context) {
        val app = context.applicationContext
        load(app)
        val safe = proposals.filter { it.issue != GenreIssue.CONFLICT }
        if (safe.isEmpty()) return
        safe.forEach { OnlineGenres.choose(app, it.id, it.found) }
        val ids = safe.mapTo(HashSet()) { it.id }
        proposals = proposals.filterNot { it.id in ids }
        selected = selected - ids
        status = "Применено автоматически: ${safe.size}"
        save(app)
        OnlineGenres.reload(vm)
    }

    fun applySelected(vm: NocturneViewModel, context: Context) {
        val app = context.applicationContext
        val chosen = proposals.filter { it.id in selected }
        if (chosen.isEmpty()) return
        chosen.forEach { OnlineGenres.choose(app, it.id, it.found) }
        proposals = proposals.filterNot { it.id in selected }
        selected = emptySet()
        status = "Применено: ${chosen.size}"
        save(app)
        OnlineGenres.reload(vm)
    }
}

@Composable
internal fun OnlineGenreSettings(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    var showResults by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { GenreScan.load(context) }

    // Состояние берётся у WorkManager: оно верно и после перезапуска процесса, пока работа идёт в фоне.
    val works by WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(GenreScan.WORK_NAME)
        .collectAsState(initial = emptyList())
    val active = works.firstOrNull { !it.state.isFinished }
    val running = active != null
    val liveStatus = active?.progress?.getString(GenreScanWorker.PROGRESS_STATUS)
    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (wasRunning && !running) OnlineGenres.reload(vm)
        wasRunning = running
    }

    Column {
        GenreGroupingControls(vm)
        val status = liveStatus ?: GenreScan.status
        if (status != null) {
            Text(status, color = NocturneColors.SecondaryText, fontSize = 12.sp)
        } else {
            Hint(
                "Сначала проверка, потом ты выбираешь замены. Названия и исполнители уходят в интернет.",
                "Источники: MusicBrainz, Deezer, iTunes и, если заданы ключи, Last.fm и Discogs. Проверка идёт в фоне и не прерывается погашенным экраном."
            )
        }
        TextButton(onClick = { if (running) GenreScan.stop(context) else GenreScan.start(vm, context) }) {
            Text(if (running) "Остановить" else "Проверить жанры", color = NocturneColors.Purple)
        }
        if (GenreScan.proposals.isNotEmpty()) {
            TextButton(enabled = !running, onClick = { showResults = true }) {
                Text("Несоответствия: ${GenreScan.proposals.size}", color = NocturneColors.Purple)
            }
        }
        TextButton(enabled = !running, onClick = {
            GenreScan.clear(context)
            ArtistGenres.clear()
            LastFm.clear()
            DeezerGenres.clear()
            OnlineGenres.reset(vm, context)
        }) {
            Text("Отменить замены и проверить заново", color = NocturneColors.SecondaryText)
        }
    }

    if (showResults) GenreScanDialog(vm) { showResults = false }
}

@Composable
private fun GenreScanDialog(vm: NocturneViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val list = remember(GenreScan.proposals) { GenreScan.proposals.sortedWith(compareBy({ it.issue }, { it.name })) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Несоответствия жанров", color = NocturneColors.MainText) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { GenreScan.selected = list.mapTo(HashSet()) { it.id } }) {
                        Text("Все", color = NocturneColors.Purple)
                    }
                    TextButton(onClick = { GenreScan.selected = emptySet() }) {
                        Text("Ничего", color = NocturneColors.Purple)
                    }
                }
                LazyColumn(Modifier.height(380.dp)) {
                    items(list, key = { it.id }) { item ->
                        val checked = item.id in GenreScan.selected
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(checked) {
                                    GenreScan.selected = if (it) GenreScan.selected + item.id else GenreScan.selected - item.id
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(item.name, color = NocturneColors.MainText, fontSize = 14.sp, maxLines = 1)
                                Text(
                                    "${item.issue.label}: ${item.current.ifEmpty { "—" }} → ${item.found}",
                                    color = NocturneColors.SecondaryText, fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = GenreScan.selected.isNotEmpty(), onClick = {
                GenreScan.applySelected(vm, context)
                onDismiss()
            }) { Text("Применить (${GenreScan.selected.size})", color = NocturneColors.Purple) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = NocturneColors.Purple) } }
    )
}
