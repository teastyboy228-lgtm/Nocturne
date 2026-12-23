package com.shadow.nocturne

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class PlaylistRepository(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("nocturne_playlists", Context.MODE_PRIVATE)

    fun getPlaylists(): List<UserPlaylist> {
        val savedData = preferences.getString("playlists", "[]") ?: "[]"

        return try {
            val jsonArray = JSONArray(savedData)

            List(jsonArray.length()) { index ->
                val item = jsonArray.getJSONObject(index)
                val trackArray = item.getJSONArray("trackIds")

                UserPlaylist(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    trackIds = List(trackArray.length()) { trackIndex ->
                        trackArray.getLong(trackIndex)
                    }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun createPlaylist(name: String): UserPlaylist {
        val playlist = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim()
        )

        savePlaylists(getPlaylists() + playlist)
        return playlist
    }

    fun deletePlaylist(playlistId: String) {
        savePlaylists(
            getPlaylists().filterNot { it.id == playlistId }
        )
    }

    // Добавляет сразу много треков за одну запись в хранилище.
    // Поштучный addTrack на тысячах треков перечитывал и переписывал весь JSON на каждый трек.
    fun addTracks(playlistId: String, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return

        updatePlaylist(playlistId) { playlist ->
            val known = playlist.trackIds.toHashSet()
            val fresh = trackIds.filter { known.add(it) }

            if (fresh.isEmpty()) playlist else playlist.copy(trackIds = playlist.trackIds + fresh)
        }
    }

    fun removeTrack(playlistId: String, trackId: Long) {
        updatePlaylist(playlistId) { playlist ->
            playlist.copy(
                trackIds = playlist.trackIds.filterNot { it == trackId }
            )
        }
    }

    private fun updatePlaylist(
        playlistId: String,
        transform: (UserPlaylist) -> UserPlaylist
    ) {
        val updated = getPlaylists().map { playlist ->
            if (playlist.id == playlistId) {
                transform(playlist)
            } else {
                playlist
            }
        }

        savePlaylists(updated)
    }

    internal fun savePlaylists(playlists: List<UserPlaylist>) {
        val jsonArray = JSONArray()

        playlists.forEach { playlist ->
            val trackArray = JSONArray()

            playlist.trackIds.forEach { trackId ->
                trackArray.put(trackId)
            }

            val item = JSONObject().apply {
                put("id", playlist.id)
                put("name", playlist.name)
                put("trackIds", trackArray)
            }

            jsonArray.put(item)
        }

        preferences.edit()
            .putString("playlists", jsonArray.toString())
            .apply()
    }
}
