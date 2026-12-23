package com.shadow.nocturne

import android.content.Context
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val relinkLock = Mutex()
private val idPrefs = listOf("ratings", "nocturne_chosen_genres", "nocturne_online_genres", "nocturne_lyric_offsets")

/** Вызывается при каждом изменении списка MediaStore, до того как библиотека использует данные по id. */
internal suspend fun NocturneViewModel.relinkTrackData(rawTracks: List<AudioTrack>) {
    // Пустой список: нет разрешения или хранилище ещё не подключено.
    if (rawTracks.isEmpty()) return

    relinkLock.withLock {
        try {
            val file = AtomicFile(File(context.filesDir, "track_signatures.txt"))
            val library = rawTracks.map { it.toSig() }
            val favorites = favoritesRepository.favoriteTrackIds.first()
            val playlists = playlistRepository.getPlaylists()

            val (known, dataIds) = withContext(Dispatchers.IO) {
                val known = if (file.baseFile.exists()) decodeKnown(String(file.readFully())) else emptyMap()
                val ids = HashSet<Long>()
                idPrefs.forEach { name ->
                    context.getSharedPreferences(name, Context.MODE_PRIVATE).all.keys.forEach { key -> key.toLongOrNull()?.let(ids::add) }
                }
                playlists.forEach { ids.addAll(it.trackIds) }
                favorites.forEach { id -> id.toLongOrNull()?.let(ids::add) }
                ids.addAll(hiddenTrackIds)
                ids.addAll(historyTrackIds)
                ids.addAll(statsStore.loadCounts().keys)
                ids.addAll(statsStore.loadPlays().map { it.id })
                ids.addAll(ListenStats.trackIds(context))
                ids.addAll(metadataOverrides.keys)
                known to ids
            }

            val moves = withContext(Dispatchers.Default) { planRelink(known, library, dataIds) }
            if (moves.isNotEmpty()) applyMoves(moves, playlists, favorites)

            withContext(Dispatchers.IO) {
                val text = encodeKnown(updateKnown(known, library, dataIds, moves))
                val out = file.startWrite()
                try {
                    out.write(text.toByteArray())
                    file.finishWrite(out)
                } catch (e: java.io.IOException) {
                    file.failWrite(out)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Перепривязка не должна мешать загрузке библиотеки.
            android.util.Log.w("Nocturne", "Перепривязка не удалась", e)
        }
    }
}

private suspend fun NocturneViewModel.applyMoves(moves: Map<Long, Long>, playlists: List<UserPlaylist>, favorites: Set<String>) {
    val newHidden = remapIds(hiddenTrackIds.toList(), moves).toSet()
    val newHistory = remapIds(historyTrackIds, moves).distinct()
    val newOverrides = remapKeys(metadataOverrides, moves)

    withContext(Dispatchers.IO) {
        idPrefs.forEach { name ->
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val entries = prefs.all.mapNotNull { (key, value) -> key.toLongOrNull()?.let { it to value } }.toMap()
            if (entries.keys.none { it in moves }) return@forEach

            val editor = prefs.edit()
            entries.keys.forEach { editor.remove(it.toString()) }
            remapKeys(entries, moves).forEach { (id, value) ->
                when (value) {
                    is Int -> editor.putInt(id.toString(), value)
                    is Long -> editor.putLong(id.toString(), value)
                    is String -> editor.putString(id.toString(), value)
                }
            }
            editor.commit()
        }

        playlistRepository.savePlaylists(playlists.map { it.copy(trackIds = remapIds(it.trackIds, moves).distinct()) })
        libraryPreferences.edit().putString("hidden_tracks", newHidden.joinToString(",")).commit()
        historyPreferences.edit().putString("track_ids", newHistory.joinToString(",")).commit()
        statsStore.remapTracks(moves)
        ListenStats.remapTracks(context, moves)
        metadataOverrideStore.save(newOverrides)
    }

    favoritesRepository.replaceAll(favorites.map { id -> id.toLongOrNull()?.let { moves[it]?.toString() } ?: id }.toSet())

    hiddenTrackIds = newHidden
    historyTrackIds = newHistory
    metadataOverrides = newOverrides
    userPlaylists = playlistRepository.getPlaylists()
    mostPlayedCounts = statsStore.loadCounts()
    playLogEntries = statsStore.loadPlays()
    Diagnostics.event("Перепривязка после переиндексации: ${moves.size} треков")
}
