package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.NocturneColors
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Оценки треков: 1–5 звёзд, 0 — без оценки. */
object Ratings {
    private fun prefs(c: Context) = c.getSharedPreferences("ratings", Context.MODE_PRIVATE)
    fun get(c: Context, id: Long) = prefs(c).getInt(id.toString(), 0)
    fun set(c: Context, id: Long, stars: Int) = prefs(c).edit().putInt(id.toString(), stars).apply()
}

@Composable
fun RatingStars(trackId: Long) {
    val context = LocalContext.current
    var stars by remember(trackId) { mutableIntStateOf(Ratings.get(context, trackId)) }
    Row {
        for (i in 1..5) {
            Icon(
                if (i <= stars) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Оценка $i",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable {
                    // Повторное нажатие на ту же звезду снимает оценку.
                    stars = if (stars == i) 0 else i
                    Ratings.set(context, trackId, stars)
                }.padding(horizontal = 6.dp).size(32.dp)
            )
        }
    }
}

private data class Rule(val rating: Int, val year: Int, val days: Int, val genre: String = "") {
    val name
        get() = listOfNotNull(
            if (rating > 0) "оценка $rating и выше" else null,
            if (year > 0) "с $year года" else null,
            if (days > 0) "не слушал $days дн." else null,
            genre.ifEmpty { null }
        ).joinToString(", ").ifEmpty { "Все треки" }

    fun select(c: Context, tracks: List<AudioTrack>, genres: Map<Long, List<String>>, detailed: Map<Long, List<String>>): List<AudioTrack> {
        val recent = if (days == 0) emptySet() else
            ListenStats.totals(c, System.currentTimeMillis() - days * 86_400_000L).mapTo(HashSet()) { it.trackId }
        return tracks.filter {
            (rating == 0 || Ratings.get(c, it.id) >= rating) && (year == 0 || it.year >= year) && it.id !in recent &&
                (genre.isEmpty() || genres[it.id]?.contains(genre) == true || detailed[it.id]?.contains(genre) == true)
        }.shuffled().take(200)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPlaylistsDialog(tracks: List<AudioTrack>, genres: Map<Long, List<String>>, detailed: Map<Long, List<String>>, onPlay: (List<AudioTrack>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("smart_playlists", Context.MODE_PRIVATE) }
    var rule by remember { mutableStateOf(Rule(0, 0, 0)) }
    var saved by remember { mutableStateOf(prefs.getStringSet("rules", emptySet()).orEmpty().toSet()) }

    fun store(rules: Set<String>) {
        saved = rules
        prefs.edit().putStringSet("rules", rules).apply()
    }

    val found = remember(rule, tracks, genres) { rule.select(context, tracks, genres, detailed) }
    val genreNames = remember(genres) {
        genres.values.flatten().groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = NocturneColors.PanelRaisedSolid
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .steadySheetScroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Умные плейлисты", color = NocturneColors.MainText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (saved.isNotEmpty()) GroupLabel("Сохранённые")
            saved.sorted().forEach { key ->
                val parts = key.split(";", limit = 4)
                // Правила из v58 сохранены без жанра.
                val item = Rule(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), parts.getOrElse(3) { "" })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { rule = item }, modifier = Modifier.weight(1f)) { Text(item.name) }
                    IconButton(onClick = { store(saved - key) }) { Icon(Icons.Default.Close, contentDescription = "Удалить") }
                }
            }
            GroupLabel("Оценка")
            Choices(listOf(0 to "Любая", 3 to "3+", 4 to "4+", 5 to "5"), rule.rating) { rule = rule.copy(rating = it) }
            GroupLabel("Год выхода")
            Choices(listOf(0 to "Любой", 2000 to "с 2000", 2010 to "с 2010", 2020 to "с 2020"), rule.year) { rule = rule.copy(year = it) }
            GroupLabel("Давность")
            Choices(listOf(0 to "Не важна", 7 to "7 дней", 30 to "30 дней", 90 to "90 дней"), rule.days) { rule = rule.copy(days = it) }
            GroupLabel("Жанр")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf("") + genreNames).forEach { name ->
                    FilterChip(selected = name == rule.genre, onClick = { rule = rule.copy(genre = name) },
                        label = { Text(name.ifEmpty { "Любой" }) })
                }
            }
            Text(
                "Подходит: ${found.size}" + if (found.size == 200) " (предел)" else "",
                color = NocturneColors.SecondaryText, fontSize = 14.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { store(saved + "${rule.rating};${rule.year};${rule.days};${rule.genre}") }) { Text("Сохранить правило") }
                Button(enabled = found.isNotEmpty(), onClick = { onClose(); onPlay(found) }) { Text("Играть") }
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, color = NocturneColors.SecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}
