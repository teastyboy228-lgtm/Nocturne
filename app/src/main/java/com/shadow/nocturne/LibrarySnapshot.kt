package com.shadow.nocturne

import android.content.Context

/** Библиотека в том виде, в каком её видит приложение: без скрытого, с исправленными метаданными. Общая для экранов и сервиса. */
internal object LibrarySnapshot {
    /** Применяет исправления пользователя, затем единое написание исполнителей; возвращает треки и число объединённых. */
    fun correct(visibleRaw: List<AudioTrack>, overrides: Map<Long, MetaOverride>): Pair<List<AudioTrack>, Int> {
        val corrected = if (overrides.isEmpty()) {
            visibleRaw
        } else {
            visibleRaw.map { track ->
                val fix = overrides[track.id] ?: return@map track

                track.copy(
                    title = fix.title ?: track.title,
                    artist = fix.artist ?: track.artist,
                    album = fix.album ?: track.album,
                    year = fix.year ?: track.year,
                    trackNumber = fix.trackNumber ?: track.trackNumber,
                    discNumber = fix.discNumber ?: track.discNumber
                )
            }
        }
        val canonical = ArtistNames.canonicalMap(corrected.map { it.artist })
        var merged = 0
        val fixed = corrected.map { track ->
            val name = canonical[track.artist]

            if (name != null && name != track.artist) {
                merged++
                track.copy(artist = name)
            } else {
                track
            }
        }

        return fixed to merged
    }

    /** Читает MediaStore и настройки библиотеки (вызывать не на главном потоке). */
    fun load(context: Context): List<AudioTrack> {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("nocturne_library", Context.MODE_PRIVATE)
        val hiddenIds = parseLongSet(prefs.getString("hidden_tracks", null))
        val hiddenDirs = prefs.getStringSet("hidden_folders", null)?.toSet().orEmpty()
        val minSeconds = prefs.getInt("min_seconds", 30).coerceAtLeast(0)
        val raw = MusicRepository(app).getAudioTracks(minSeconds * 1000L)
        val visible = raw.filter { it.id !in hiddenIds && it.folderPath !in hiddenDirs }

        return correct(visible, MetadataOverrideStore(app).load()).first
    }
}
