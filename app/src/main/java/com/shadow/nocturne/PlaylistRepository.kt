package com.shadow.nocturne

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.util.UUID

/**
 * Плейлисты в SQLite (`nocturne_playlists.db`). До этого весь список лежал одной JSON-строкой в
 * SharedPreferences `nocturne_playlists`. Она переносится при создании базы и остаётся нетронутой:
 * это запасная копия на момент переноса.
 */
private class PlaylistDb(private val appContext: Context) :
    SQLiteOpenHelper(appContext, "nocturne_playlists.db", null, 1) {

    // onCreate идёт в транзакции: при сбое переноса база не создаётся и перенос повторится.
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE playlists (id TEXT PRIMARY KEY, name TEXT NOT NULL, position INTEGER NOT NULL)")
        db.execSQL(
            "CREATE TABLE playlist_tracks (playlist_id TEXT NOT NULL, position INTEGER NOT NULL, " +
                "track_id INTEGER NOT NULL, PRIMARY KEY (playlist_id, position))"
        )

        val saved = appContext.getSharedPreferences("nocturne_playlists", Context.MODE_PRIVATE)
            .getString("playlists", null) ?: return

        // Повреждённая строка не должна ронять приложение при каждом запуске: она остаётся в настройках.
        val old = try {
            val array = JSONArray(saved)

            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val ids = item.getJSONArray("trackIds")

                UserPlaylist(item.getString("id"), item.getString("name"), List(ids.length()) { ids.getLong(it) })
            }
        } catch (_: org.json.JSONException) {
            return
        }

        old.forEachIndexed { position, playlist ->
            db.insertPlaylist(playlist.id, playlist.name, position)
            db.insertTracks(playlist.id, playlist.trackIds, 0)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object {
        @Volatile
        private var instance: PlaylistDb? = null

        fun get(context: Context): PlaylistDb = instance ?: synchronized(this) {
            instance ?: PlaylistDb(context.applicationContext).also { instance = it }
        }
    }
}

private fun SQLiteDatabase.insertPlaylist(id: String, name: String, position: Int) {
    insertWithOnConflict(
        "playlists", null,
        ContentValues().apply { put("id", id); put("name", name); put("position", position) },
        SQLiteDatabase.CONFLICT_REPLACE
    )
}

private fun SQLiteDatabase.insertTracks(playlistId: String, trackIds: List<Long>, start: Int) {
    val statement = compileStatement("INSERT OR REPLACE INTO playlist_tracks VALUES (?, ?, ?)")

    statement.use {
        trackIds.forEachIndexed { index, trackId ->
            it.bindString(1, playlistId)
            it.bindLong(2, (start + index).toLong())
            it.bindLong(3, trackId)
            it.executeInsert()
        }
    }
}

private inline fun <T> SQLiteDatabase.inTransaction(block: SQLiteDatabase.() -> T): T {
    beginTransaction()

    return try {
        block().also { setTransactionSuccessful() }
    } finally {
        endTransaction()
    }
}

class PlaylistRepository(context: Context) {
    private val helper = PlaylistDb.get(context)

    /** Открывает базу заранее (здесь же идёт перенос из старого хранилища). Вызывать из фона. */
    fun warmUp() {
        helper.writableDatabase
    }

    fun getPlaylists(): List<UserPlaylist> = helper.writableDatabase.inTransaction {
        val tracks = HashMap<String, MutableList<Long>>()

        rawQuery("SELECT playlist_id, track_id FROM playlist_tracks ORDER BY playlist_id, position", null).use {
            while (it.moveToNext()) tracks.getOrPut(it.getString(0)) { ArrayList() }.add(it.getLong(1))
        }

        rawQuery("SELECT id, name FROM playlists ORDER BY position", null).use {
            buildList {
                while (it.moveToNext()) {
                    add(UserPlaylist(it.getString(0), it.getString(1), tracks[it.getString(0)].orEmpty()))
                }
            }
        }
    }

    fun createPlaylist(name: String): UserPlaylist {
        val playlist = UserPlaylist(id = UUID.randomUUID().toString(), name = name.trim())

        helper.writableDatabase.inTransaction {
            val next = rawQuery("SELECT COALESCE(MAX(position), -1) + 1 FROM playlists", null).use {
                it.moveToFirst()
                it.getInt(0)
            }

            insertPlaylist(playlist.id, playlist.name, next)
        }

        return playlist
    }

    fun deletePlaylist(playlistId: String) {
        helper.writableDatabase.inTransaction {
            delete("playlist_tracks", "playlist_id = ?", arrayOf(playlistId))
            delete("playlists", "id = ?", arrayOf(playlistId))
        }
    }

    // Добавляет сразу много треков одной транзакцией; уже имеющиеся пропускаются.
    fun addTracks(playlistId: String, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return

        helper.writableDatabase.inTransaction {
            val exists = rawQuery("SELECT 1 FROM playlists WHERE id = ?", arrayOf(playlistId)).use { it.moveToFirst() }

            if (exists) {
                val known = HashSet<Long>()
                var next = 0

                rawQuery(
                    "SELECT track_id, position FROM playlist_tracks WHERE playlist_id = ?",
                    arrayOf(playlistId)
                ).use {
                    while (it.moveToNext()) {
                        known.add(it.getLong(0))
                        next = maxOf(next, it.getInt(1) + 1)
                    }
                }

                insertTracks(playlistId, trackIds.filter { known.add(it) }, next)
            }
        }
    }

    fun removeTrack(playlistId: String, trackId: Long) {
        helper.writableDatabase.delete(
            "playlist_tracks", "playlist_id = ? AND track_id = ?", arrayOf(playlistId, trackId.toString())
        )
    }

    /** Заменяет все плейлисты разом: восстановление из копии и перепривязка id. */
    internal fun savePlaylists(playlists: List<UserPlaylist>) {
        helper.writableDatabase.inTransaction {
            delete("playlist_tracks", null, null)
            delete("playlists", null, null)

            playlists.forEachIndexed { position, playlist ->
                insertPlaylist(playlist.id, playlist.name, position)
                insertTracks(playlist.id, playlist.trackIds, 0)
            }
        }
    }
}
