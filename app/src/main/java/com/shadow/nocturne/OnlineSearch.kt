package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.*
import org.json.JSONObject

internal class OnlineCandidate(
    val title: String,
    val artist: String,
    val album: String,
    val year: String,
    val genre: String,
    val durationMs: Long,
    val score: Double,
    /** Жанр узкий, на уровне трека (стили Discogs): его не заменяют общим жанром исполнителя. */
    val precise: Boolean = false
) {
    val confident: Boolean get() = score >= OnlineMatch.CONFIDENT
}

internal object OnlineSearch {
    /** Несколько вариантов запроса: по тегам, по имени файла и только по названию. */
    suspend fun search(track: AudioTrack, pauseMs: Long = 0L, lyrics: String? = null, requireGenre: Boolean = false): List<OnlineCandidate> = withContext(Dispatchers.IO) {
        val version = TrackVersion.of(track)
        var artist = version.artist
        var title = version.title
        val fromName = MetadataGuesser.splitArtistTitle(
            MetadataGuesser.cleanTitle(MetadataGuesser.stripExtension(track.fileName))
        )
        if (artist.isBlank()) {
            (MetadataGuesser.splitArtistTitle(title) ?: fromName)?.let { artist = it.first; title = it.second }
        }

        val queries = listOfNotNull(
            track.album.takeUnless { MetadataGuesser.isMissing(it) }
                ?.let { "$artist ${OnlineMatch.baseTitle(title)} $it".trim() },
            "$artist ${OnlineMatch.baseTitle(title)}".trim(),
            fromName?.let { "${it.first} ${OnlineMatch.baseTitle(it.second)}" },
            OnlineMatch.baseTitle(title)
        ).distinct()
        val cyrillic = (artist + title).any { it in '\u0400'..'\u04FF' }
        val countries = if (cyrillic) listOf("RU", "US") else listOf("US", "RU")
        val found = LinkedHashMap<String, OnlineCandidate>()
        var requests = 0
        var failure: Throwable? = null

        // Остальные источники и жанры исполнителя спрашиваются одновременно с iTunes: между его запросами есть пауза.
        val extras = async { extraCandidates(track, lyrics, artist, title) }
        val discogs = async { runCatching { Discogs.lookup(artist, title) }.getOrNull() }
        val artistGenres = if (artist.isNotBlank()) async { runCatching { ArtistGenres.lookup(artist) }.getOrNull() } else null

        val moreGenres = async { GenreLookup.collect(artist, title, track.duration, withDiscogsAndMusicBrainz = false) }

        loop@ for (query in queries) {
            for (country in countries) {
                if (requests++ > 0) delay(pauseMs)
                val url = "https://itunes.apple.com/search?entity=song&limit=15&country=$country&term=" + Uri.encode(query)
                val results = runCatching { JSONObject(httpGet(url)).getJSONArray("results") }.onFailure { failure = it }.getOrNull() ?: continue
                for (i in 0 until results.length()) {
                    val item = results.getJSONObject(i)
                    val otherTitle = item.optString("trackName")
                    val otherArtist = item.optString("artistName")
                    val ms = item.optLong("trackTimeMillis")
                    // Альбом и год оригинала ремиксу или каверу не подходят.
                    val same = OnlineMatch.sameVersion(title, otherTitle)
                    val candidate = OnlineCandidate(
                        title = otherTitle,
                        artist = otherArtist,
                        album = if (same) item.optString("collectionName") else "",
                        year = if (same) item.optString("releaseDate").take(4) else "",
                        genre = item.optString("primaryGenreName"),
                        durationMs = ms,
                        score = (OnlineMatch.score(title, artist, track.duration, otherTitle, otherArtist, ms) +
                            KnownData.bonus(track, lyrics, item.optString("collectionName"), item.optString("releaseDate").take(4), null))
                            .coerceAtMost(1.0)
                    )
                    if (candidate.score >= 0.35) {
                        found.putIfAbsent("$otherArtist|$otherTitle|${candidate.album}".lowercase(), candidate)
                    }
                }
                if (found.values.any { it.confident }) break@loop
            }
        }

        val merged = mergeCandidates(found.values + extras.await()).take(8)
        val info = discogs.await()
        // Альбом и год из Discogs заполняют пустые поля у лучшего и у уверенных совпадений.
        val top = if (info == null) merged else merged.mapIndexed { index, c ->
            if (index == 0 || c.confident) {
                OnlineCandidate(
                    c.title, c.artist, c.album.ifBlank { info.album }, c.year.ifBlank { info.year },
                    c.genre, c.durationMs, c.score
                )
            } else c
        }
        val artistKnown = artistGenres?.await()
        // Сбой сервера — не то же самое, что «ничего не найдено».
        failure?.let { if (if (requireGenre) top.none { c -> c.genre.isNotBlank() } && info == null else top.isEmpty()) throw it }

        // Жанр решают те же источники и веса, что и при проверке библиотеки; общий жанр iTunes они заменяют.
        val who = artist.ifBlank { top.firstOrNull { it.confident }?.artist.orEmpty() }
        val byArtist = if (artistGenres != null) artistKnown else runCatching { ArtistGenres.lookup(who) }.getOrNull()
        val ballots = moreGenres.await().ballots + listOfNotNull(
            byArtist?.let { GenreBallot(Genres.parse(it).map { g -> g.second }, GenreVote.MUSICBRAINZ_ARTIST) },
            info?.let { GenreBallot(Genres.parse(it.genre).map { g -> g.second }, GenreVote.DISCOGS) }
        )
        val voted = GenreVote.decide(ballots).joinToString("; ")

        if (voted.isEmpty()) return@withContext top

        top.mapIndexed { index, c ->
            if (index != 0 && !c.confident && Genres.squash(c.artist) != Genres.squash(who)) c
            else OnlineCandidate(c.title, c.artist, c.album, c.year, voted, c.durationMs, c.score, precise = true)
        }
    }
}

/** Трек, для которого открыт поиск данных. */
internal var onlineLookupTrack by mutableStateOf<AudioTrack?>(null)

@Composable
internal fun OnlineLookupDialog(vm: NocturneViewModel) {
    val track = onlineLookupTrack ?: return
    val context = LocalContext.current.applicationContext
    var results by remember(track.id) { mutableStateOf<List<OnlineCandidate>?>(null) }
    var failed by remember(track.id) { mutableStateOf(false) }
    var chosen by remember(track.id) { mutableStateOf<OnlineCandidate?>(null) }
    val close = { onlineLookupTrack = null }

    LaunchedEffect(track.id) {
        try {
            val known = withContext(Dispatchers.IO) {
                loadTrackLyrics(context, track).let { it.plain ?: it.synced?.joinToString("\n") { line -> line.text } }
            }
            results = OnlineSearch.search(track, lyrics = known)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    fun apply(c: OnlineCandidate, genreOnly: Boolean) {
        close()
        vm.viewModelScope.launch {
            if (c.genre.isNotBlank()) OnlineGenres.choose(context, track.id, c.genre)
            if (genreOnly) {
                OnlineGenres.reload(vm)
            } else {
                vm.applyMetadataEdit(
                    listOf(track),
                    c.title.ifBlank { null },
                    c.artist.ifBlank { null },
                    c.album.ifBlank { null }
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = close,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Данные из интернета", color = NocturneColors.MainText) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Сейчас: ${track.artist} — ${track.title}\n${track.album} · ${vm.genreByTrackId[track.id] ?: "жанр не указан"}",
                    color = NocturneColors.SecondaryText, fontSize = 12.sp
                )
                val list = results
                val message = when {
                    failed -> "Нет связи с сервером"
                    list == null -> "Ищем…"
                    list.isEmpty() -> "Подходящих записей не найдено"
                    else -> "Выбери запись:"
                }
                Text(message, color = NocturneColors.MainText, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
                list?.forEach { c ->
                    Column(Modifier.fillMaxWidth().clickable { chosen = c }.padding(vertical = 8.dp)) {
                        Text("${c.artist} — ${c.title}", color = if (chosen === c) NocturneColors.Purple else NocturneColors.MainText, fontSize = 14.sp)
                        Text(
                            listOf(c.album, c.year, c.genre, formatDuration(c.durationMs), "совпадение ${(c.score * 100).toInt()}%")
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            color = NocturneColors.SecondaryText, fontSize = 12.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            chosen?.let { c -> TextButton(onClick = { apply(c, false) }) { Text("Применить всё", color = NocturneColors.Purple) } }
        },
        dismissButton = {
            val c = chosen
            if (c != null && c.genre.isNotBlank()) {
                TextButton(onClick = { apply(c, true) }) { Text("Только жанр", color = NocturneColors.Purple) }
            } else {
                TextButton(onClick = close) { Text("Закрыть", color = NocturneColors.Purple) }
            }
        }
    )
}
