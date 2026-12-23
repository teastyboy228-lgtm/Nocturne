package com.shadow.nocturne

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Данные о громкости одного трека: теги ReplayGain из файла и результат собственного анализа.
 * Теги главнее анализа: см. [effective].
 */
internal data class LoudnessEntry(
    val trackId: Long,
    val size: Long = 0L,
    val tagRead: Boolean = false,
    val tagTrackGain: Float? = null,
    val tagAlbumGain: Float? = null,
    val tagTrackPeak: Float? = null,
    val tagAlbumPeak: Float? = null,
    // 0 — анализа не было, 1 — готово, 2 — не удалось.
    val analysisState: Int = 0,
    val lufs: Double? = null,
    val analysisPeak: Float? = null,
    val analysisAlbumGain: Float? = null
) {
    val hasTags: Boolean get() = tagTrackGain != null || tagAlbumGain != null

    /** Данные о громкости есть (теги или анализ), повторять чтение не нужно. */
    val isResolved: Boolean get() = tagRead && (hasTags || analysisState != 0)

    fun effective(): ReplayGainTags? {
        val trackGain = tagTrackGain ?: lufs?.let { ReplayGainMath.gainFromLoudness(it) }
        val albumGain = tagAlbumGain ?: analysisAlbumGain
        val result = ReplayGainTags(
            trackGainDb = trackGain,
            albumGainDb = albumGain,
            trackPeak = tagTrackPeak ?: analysisPeak,
            albumPeak = tagAlbumPeak ?: analysisPeak
        )

        return if (result.isEmpty) null else result
    }
}

/** Хранилище громкости на SQLite: файл `nocturne_loudness.db`. */
internal class LoudnessStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "nocturne_loudness.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE loudness (" +
                "track_id INTEGER PRIMARY KEY, size INTEGER NOT NULL DEFAULT 0, " +
                "tag_read INTEGER NOT NULL DEFAULT 0, tg REAL, ag REAL, tp REAL, ap REAL, " +
                "an_state INTEGER NOT NULL DEFAULT 0, lufs REAL, an_peak REAL, an_album_gain REAL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun android.database.Cursor.floatOrNull(i: Int): Float? = if (isNull(i)) null else getFloat(i)

    fun loadAll(): Map<Long, LoudnessEntry> {
        val result = HashMap<Long, LoudnessEntry>()

        readableDatabase.rawQuery(
            "SELECT track_id, size, tag_read, tg, ag, tp, ap, an_state, lufs, an_peak, an_album_gain FROM loudness",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)

                result[id] = LoudnessEntry(
                    trackId = id,
                    size = c.getLong(1),
                    tagRead = c.getInt(2) != 0,
                    tagTrackGain = c.floatOrNull(3),
                    tagAlbumGain = c.floatOrNull(4),
                    tagTrackPeak = c.floatOrNull(5),
                    tagAlbumPeak = c.floatOrNull(6),
                    analysisState = c.getInt(7),
                    lufs = if (c.isNull(8)) null else c.getDouble(8),
                    analysisPeak = c.floatOrNull(9),
                    analysisAlbumGain = c.floatOrNull(10)
                )
            }
        }

        return result
    }

    fun upsert(entries: Collection<LoudnessEntry>) {
        if (entries.isEmpty()) return

        val db = writableDatabase

        db.beginTransaction()

        try {
            for (e in entries) {
                val values = ContentValues().apply {
                    put("track_id", e.trackId)
                    put("size", e.size)
                    put("tag_read", if (e.tagRead) 1 else 0)
                    put("tg", e.tagTrackGain)
                    put("ag", e.tagAlbumGain)
                    put("tp", e.tagTrackPeak)
                    put("ap", e.tagAlbumPeak)
                    put("an_state", e.analysisState)
                    put("lufs", e.lufs)
                    put("an_peak", e.analysisPeak)
                    put("an_album_gain", e.analysisAlbumGain)
                }

                db.insertWithOnConflict("loudness", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearAll() {
        writableDatabase.execSQL("DELETE FROM loudness")
    }
}
