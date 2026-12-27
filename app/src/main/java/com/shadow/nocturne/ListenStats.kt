package com.shadow.nocturne

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.util.Calendar
import java.util.concurrent.Executors

/** Журнал прослушиваний без обрезки: сколько звучал трек и был ли он пропущен. */
object ListenStats {
    class Row(val trackId: Long, val ms: Long, val skips: Int, val plays: Int)

    private var helper: SQLiteOpenHelper? = null
    private val writer = Executors.newSingleThreadExecutor()

    private fun db(c: Context): SQLiteDatabase = synchronized(this) {
        helper ?: object : SQLiteOpenHelper(c.applicationContext, "listen_stats.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE events (track_id INTEGER NOT NULL, time_ms INTEGER NOT NULL, listened_ms INTEGER NOT NULL, played INTEGER NOT NULL, skipped INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX events_time ON events (time_ms)")
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }.also { helper = it }
    }.writableDatabase

    fun record(c: Context, mediaId: String, listenedMs: Long, played: Boolean) {
        val id = mediaId.toLongOrNull() ?: return
        // Меньше двух секунд — случайное пролистывание, его не считаем.
        if (listenedMs < 2_000L) return
        val values = ContentValues().apply {
            put("track_id", id)
            put("time_ms", System.currentTimeMillis())
            put("listened_ms", listenedMs)
            put("played", if (played) 1 else 0)
            put("skipped", if (!played && listenedMs < 30_000L) 1 else 0)
        }
        writer.execute { db(c).insert("events", null, values) }
    }

    private val columns = listOf("track_id", "time_ms", "listened_ms", "played", "skipped")

    fun trackIds(c: Context): Set<Long> =
        db(c).rawQuery("SELECT DISTINCT track_id FROM events", null).use { cursor ->
            val ids = HashSet<Long>()
            while (cursor.moveToNext()) ids.add(cursor.getLong(0))
            ids
        }

    fun remapTracks(c: Context, moves: Map<Long, Long>) = remapTrackColumn(db(c), "events", moves)

    fun export(c: Context): org.json.JSONArray {
        val result = org.json.JSONArray()
        db(c).rawQuery("SELECT ${columns.joinToString()} FROM events", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.put(org.json.JSONArray(columns.indices.map { cursor.getLong(it) }))
            }
        }
        return result
    }

    /** Заменяет журнал записями из копии. */
    fun import(c: Context, events: org.json.JSONArray) {
        val database = db(c)
        database.beginTransaction()
        try {
            database.delete("events", null, null)
            for (i in 0 until events.length()) {
                val row = events.getJSONArray(i)
                val values = ContentValues()
                columns.forEachIndexed { index, name -> values.put(name, row.getLong(index)) }
                database.insert("events", null, values)
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    private fun <T> query(c: Context, sql: String, from: Long, read: (android.database.Cursor) -> T): List<T> =
        db(c).rawQuery(sql, arrayOf(from.toString())).use { cursor ->
            buildList { while (cursor.moveToNext()) add(read(cursor)) }
        }

    fun totals(c: Context, from: Long): List<Row> = query(
        c, "SELECT track_id, SUM(listened_ms), SUM(skipped), SUM(played) FROM events WHERE time_ms >= ? GROUP BY track_id", from
    ) { Row(it.getLong(0), it.getLong(1), it.getInt(2), it.getInt(3)) }

    /** Сводка по треку для умного перемешивания: дослушивания, пропуски, последнее время, прослушивания в этот час. */
    class Signal(val trackId: Long, val plays: Int, val skips: Int, val lastMs: Long, val sameHour: Int, val recentSkips: Int)

    fun signals(c: Context, from: Long, hour: Int, recentFrom: Long): List<Signal> = query(
        c, "SELECT track_id, SUM(played), SUM(skipped), MAX(time_ms), SUM(CASE WHEN played = 1 AND " +
            "((CAST(strftime('%H', time_ms / 1000, 'unixepoch', 'localtime') AS INTEGER) - $hour + 26) % 24) <= 4 " +
            "THEN 1 ELSE 0 END), SUM(CASE WHEN time_ms >= $recentFrom THEN skipped ELSE 0 END) FROM events WHERE time_ms >= ? GROUP BY track_id", from
    ) { Signal(it.getLong(0), it.getInt(1), it.getInt(2), it.getLong(3), it.getInt(4), it.getInt(5)) }

    fun topHours(c: Context, from: Long): List<Int> = query(
        c, "SELECT CAST(strftime('%H', time_ms / 1000, 'unixepoch', 'localtime') AS INTEGER) h FROM events WHERE time_ms >= ? GROUP BY h ORDER BY SUM(listened_ms) DESC LIMIT 3", from
    ) { it.getInt(0) }

    /** Треки, которые за 30 дней пропускали минимум дважды и чаще, чем дослушивали. */
    fun skippedIds(c: Context): Set<Long> =
        totals(c, System.currentTimeMillis() - 30L * 86_400_000L)
            .filter { it.skips >= 2 && it.skips > it.plays }
            .mapTo(HashSet()) { it.trackId }
}

@Composable
fun ListenStatsDialog(tracksById: Map<String, AudioTrack>, genres: Map<Long, String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var year by remember { mutableStateOf(false) }
    val text = remember(year, tracksById, genres) {
        val from = Calendar.getInstance().apply {
            if (year) set(Calendar.DAY_OF_YEAR, 1) else set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
        }.timeInMillis
        val rows = ListenStats.totals(context, from)
        val artists = rows.mapNotNull { row -> tracksById[row.trackId.toString()]?.let { it.artist to row.ms } }
            .groupBy { it.first.lowercase() }
            .values.map { group -> group.first().first to group.sumOf { it.second } }
            .sortedByDescending { it.second }.take(5)
        val topGenres = rows.mapNotNull { row -> genres[row.trackId]?.let { it to row.ms } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
            .entries.sortedByDescending { it.value }.take(5)
        val minutes = rows.sumOf { it.ms } / 60_000
        buildString {
            appendLine("Время: ${minutes / 60} ч ${minutes % 60} мин")
            appendLine("Дослушано: ${rows.sumOf { it.plays }}")
            appendLine("Пропущено: ${rows.sumOf { it.skips }}")
            if (artists.isNotEmpty()) {
                appendLine("\nТоп артистов:")
                artists.forEachIndexed { i, a -> appendLine("${i + 1}. ${a.first} — ${a.second / 60_000} мин") }
                if (topGenres.isNotEmpty()) appendLine("\nЖанры: " + topGenres.joinToString { it.key })
                appendLine("\nЛюбимые часы: " + ListenStats.topHours(context, from).joinToString { "$it:00" })
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (year) "Итоги года" else "Итоги месяца") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        dismissButton = { TextButton(onClick = { year = !year }) { Text(if (year) "За месяц" else "За год") } }
    )
}
