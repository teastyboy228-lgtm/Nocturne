package com.shadow.nocturne

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Статистика прослушиваний на SQLite: счётчики по трекам и журнал с временем.
 * Каждое прослушивание — одна короткая транзакция (обновить одну строку и добавить одну),
 * а не перезапись всей строки настроек, которая росла вместе с библиотекой.
 *
 * Пишет сервис воспроизведения, читает интерфейс; оба работают в одном процессе, поэтому
 * об изменениях интерфейс узнаёт через [addListener], без повторного чтения базы.
 */
class StatsStore private constructor(private val appContext: Context) :
    SQLiteOpenHelper(appContext, "nocturne_stats.db", null, 1) {

    private val listeners = CopyOnWriteArrayList<(Long, Long) -> Unit>()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE counts (track_id INTEGER PRIMARY KEY, plays INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE plays (id INTEGER PRIMARY KEY AUTOINCREMENT, track_id INTEGER NOT NULL, time_ms INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX plays_time ON plays (time_ms)")

        migrateLegacy(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // Один раз переносим данные из прежних файлов настроек. Сами файлы не трогаем.
    private fun migrateLegacy(db: SQLiteDatabase) {
        val counts = PlayCounts.parse(
            appContext.getSharedPreferences("nocturne_most_played", Context.MODE_PRIVATE)
                .getString("counts", "").orEmpty()
        )

        for ((id, plays) in counts) {
            db.execSQL("INSERT OR REPLACE INTO counts (track_id, plays) VALUES (?, ?)", arrayOf<Any?>(id, plays))
        }

        val log = PlayLog.parse(
            appContext.getSharedPreferences(PlayLog.PREFS, Context.MODE_PRIVATE)
                .getString(PlayLog.KEY, "").orEmpty()
        )

        for (entry in log) {
            db.execSQL("INSERT INTO plays (track_id, time_ms) VALUES (?, ?)", arrayOf<Any?>(entry.id, entry.timeMs))
        }
    }

    /** Записывает одно полностью прослушанное воспроизведение. */
    fun recordPlay(trackId: Long, nowMs: Long) {
        val db = writableDatabase

        db.beginTransaction()

        try {
            db.execSQL(
                "INSERT INTO counts (track_id, plays) VALUES (?, 1) " +
                    "ON CONFLICT(track_id) DO UPDATE SET plays = plays + 1",
                arrayOf<Any?>(trackId)
            )
            db.execSQL("INSERT INTO plays (track_id, time_ms) VALUES (?, ?)", arrayOf<Any?>(trackId, nowMs))
            // Журнал короткий: только последние дни и не больше PlayLog.MAX_ENTRIES записей.
            db.execSQL("DELETE FROM plays WHERE time_ms < ?", arrayOf<Any?>(nowMs - PlayLog.MAX_AGE_MS))
            db.execSQL(
                "DELETE FROM plays WHERE id <= (SELECT MAX(id) FROM plays) - ?",
                arrayOf<Any?>(PlayLog.MAX_ENTRIES)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        for (listener in listeners) listener(trackId, nowMs)
    }

    /** Заменяет счётчики прослушиваний (восстановление из резервной копии). Журнал последних дней не трогается. */
    fun replaceCounts(counts: Map<Long, Int>) {
        val db = writableDatabase

        db.beginTransaction()

        try {
            db.execSQL("DELETE FROM counts")

            counts.forEach { (trackId, plays) ->
                db.execSQL("INSERT INTO counts (track_id, plays) VALUES (?, ?)", arrayOf<Any?>(trackId, plays))
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Переносит счётчики и журнал на новые id треков. */
    fun remapTracks(moves: Map<Long, Long>) {
        replaceCounts(remapKeys(loadCounts(), moves) { a, b -> a + b })
        remapTrackColumn(writableDatabase, "plays", moves)
    }

    fun loadCounts(): Map<Long, Int> {
        val result = HashMap<Long, Int>()

        readableDatabase.rawQuery("SELECT track_id, plays FROM counts", null).use { cursor ->
            while (cursor.moveToNext()) result[cursor.getLong(0)] = cursor.getInt(1)
        }

        return result
    }

    fun loadPlays(): List<PlayLog.Entry> {
        val result = ArrayList<PlayLog.Entry>()

        readableDatabase.rawQuery("SELECT track_id, time_ms FROM plays ORDER BY id", null).use { cursor ->
            while (cursor.moveToNext()) result.add(PlayLog.Entry(cursor.getLong(0), cursor.getLong(1)))
        }

        return result
    }

    fun addListener(listener: (Long, Long) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (Long, Long) -> Unit) {
        listeners.remove(listener)
    }

    companion object {
        @Volatile
        private var instance: StatsStore? = null

        fun get(context: Context): StatsStore {
            return instance ?: synchronized(this) {
                instance ?: StatsStore(context.applicationContext).also { instance = it }
            }
        }
    }
}

// Через отрицательные значения: так обмен id между двумя треками не склеивает их записи.
internal fun remapTrackColumn(db: SQLiteDatabase, table: String, moves: Map<Long, Long>) {
    db.beginTransaction()
    try {
        moves.forEach { (old, new) -> db.execSQL("UPDATE $table SET track_id = ? WHERE track_id = ?", arrayOf<Any?>(-new - 1, old)) }
        db.execSQL("UPDATE $table SET track_id = -track_id - 1 WHERE track_id < 0")
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}
