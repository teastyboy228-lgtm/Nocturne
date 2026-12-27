package com.shadow.nocturne

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Содержимое резервной копии после разбора файла (идентификаторы треков ещё прежние). */
internal class BackupData(
    val createdAt: Long,
    val tracks: Map<Long, TrackSig>,
    val playlists: List<UserPlaylist>,
    val favorites: List<Long>,
    val hidden: List<Long>,
    val counts: Map<Long, Int>,
    val prefs: Map<String, JSONObject>,
    val events: org.json.JSONArray? = null,
    /** Исправления метаданных (id → правка); null — в копии их нет (копия старше v72), тогда текущие остаются. */
    val overrides: Map<Long, MetaOverride>? = null
) {
    val prefsCount: Int get() = prefs.values.sumOf { it.length() }
}

internal class RestoreResult(
    val playlists: Int,
    val favorites: Int,
    val hidden: Int,
    val counts: Int,
    val settings: Int,
    val unmatchedTracks: Int
)

/**
 * Резервная копия: один JSON-файл с плейлистами, избранным, скрытыми треками, счётчиками прослушиваний и
 * настройками. Треки хранятся вместе с отпечатком (название, исполнитель, длительность, размер), чтобы при
 * восстановлении на другом устройстве или после переустановки найти их в новой библиотеке.
 *
 * Не входят: фоновое изображение, обложки плейлистов и папка с .lrc (доступ к ним привязан к устройству),
 * очередь, история и недавнее (восстанавливаются сами), а также ключи Discogs и Last.fm (секреты не должны
 * лежать открытым текстом в файле копии).
 */
internal object BackupManager {
    private const val FORMAT = "nocturne-backup"
    private const val VERSION = 1

    // Файлы настроек, которые переносятся целиком. Скрытые треки библиотеки обрабатываются отдельно.
    private val settingsFiles = listOf(
        "nocturne_ui",
        "nocturne_playback_options",
        "nocturne_haptics",
        "nocturne_auto_tasks",
        "nocturne_library",
        "ratings",
        "nocturne_chosen_genres",
        "nocturne_online_genres",
        "nocturne_genre_grouping",
        "smart_playlists",
        "auto_resume",
        "nocturne_ui2",
        "nocturne_profiles",
        "nocturne_output_profiles",
        "nocturne_background",
        "nocturne_lyrics_sources",
        "nocturne_online_covers",
        "nocturne_lyric_offsets"
    )
    // Файлы настроек, где ключ — id трека: при восстановлении ключи заменяются id новой библиотеки.
    private val idKeyedFiles = setOf("ratings", "nocturne_chosen_genres", "nocturne_online_genres", "nocturne_lyric_offsets")
    private const val HIDDEN_KEY = "hidden_tracks"
    private const val LIBRARY_FILE = "nocturne_library"

    /** Имя постоянное: новая копия заменяет прежнюю, а не добавляется рядом. */
    const val FILE_NAME = "nocturne-backup.json"

    /** Собирает копию. [library] — все известные треки (включая скрытые) для отпечатков. */
    fun build(
        context: Context,
        library: List<AudioTrack>,
        playlists: List<UserPlaylist>,
        favorites: Set<String>,
        hidden: Set<Long>,
        counts: Map<Long, Int>,
        nowMs: Long
    ): String {
        val favoriteIds = favorites.mapNotNull { it.toLongOrNull() }
        val referenced = LinkedHashSet<Long>().apply {
            playlists.forEach { addAll(it.trackIds) }
            addAll(favoriteIds)
            addAll(hidden)
            addAll(counts.keys)
        }

        // Оценки, выбранные жанры и исправления метаданных привязаны к id: им тоже нужны отпечатки треков.
        idKeyedFiles.forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.keys.forEach { key ->
                key.toLongOrNull()?.let { referenced.add(it) }
            }
        }

        val overrides = MetadataOverrideStore(context).load()

        referenced.addAll(overrides.keys)
        referenced.addAll(ListenStats.trackIds(context))

        val known = library.associateBy { it.id }

        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("createdAt", nowMs)

        val tracks = JSONObject()

        referenced.forEach { id ->
            val track = known[id] ?: return@forEach

            tracks.put(
                id.toString(),
                JSONObject()
                    .put("t", track.title)
                    .put("a", track.artist)
                    .put("al", track.album)
                    .put("d", track.duration)
                    .put("s", track.sizeBytes)
            )
        }

        root.put("tracks", tracks)
        root.put(
            "playlists",
            JSONArray().also { array ->
                playlists.forEach { playlist ->
                    array.put(
                        JSONObject()
                            .put("id", playlist.id)
                            .put("name", playlist.name)
                            .put("trackIds", JSONArray(playlist.trackIds))
                    )
                }
            }
        )
        root.put("favorites", JSONArray(favoriteIds))
        root.put("hidden", JSONArray(hidden.toList()))
        root.put("counts", JSONObject().also { obj -> counts.forEach { (id, plays) -> obj.put(id.toString(), plays) } })

        val prefs = JSONObject()

        settingsFiles.forEach { name ->
            val values = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            val file = JSONObject()

            values.forEach { (key, value) ->
                if (name == LIBRARY_FILE && key == HIDDEN_KEY) return@forEach

                encode(value)?.let { file.put(key, it) }
            }

            prefs.put(name, file)
        }

        root.put("prefs", prefs)
        root.put("overrides", MetadataGuesser.encodeOverrides(overrides))
        root.put("events", ListenStats.export(context))

        return root.toString()
    }

    private fun encode(value: Any?): JSONObject? = when (value) {
        is String -> JSONObject().put("t", "s").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.filterIsInstance<String>()))
        else -> null
    }

    private fun SharedPreferences.Editor.put(key: String, entry: JSONObject) {
        when (entry.optString("t")) {
            "s" -> putString(key, entry.getString("v"))
            "i" -> putInt(key, entry.getInt("v"))
            "l" -> putLong(key, entry.getLong("v"))
            "f" -> putFloat(key, entry.getDouble("v").toFloat())
            "b" -> putBoolean(key, entry.getBoolean("v"))
            "ss" -> {
                val array = entry.getJSONArray("v")

                putStringSet(key, LinkedHashSet<String>().apply { for (i in 0 until array.length()) add(array.getString(i)) })
            }
        }
    }

    /** Разбирает файл; null — это не копия Nocturne или она повреждена или новее приложения. */
    fun parse(text: String): BackupData? = try {
        val root = JSONObject(text)

        if (root.optString("format") != FORMAT || root.optInt("version", 0) !in 1..VERSION) {
            null
        } else {
            val tracks = HashMap<Long, TrackSig>()
            val trackObject = root.optJSONObject("tracks") ?: JSONObject()

            trackObject.keys().forEach { key ->
                val id = key.toLongOrNull() ?: return@forEach
                val item = trackObject.getJSONObject(key)

                tracks[id] = TrackSig(
                    id = id,
                    title = item.optString("t"),
                    artist = item.optString("a"),
                    album = item.optString("al"),
                    durationMs = item.optLong("d"),
                    sizeBytes = item.optLong("s")
                )
            }

            val playlists = root.optJSONArray("playlists")?.let { array ->
                List(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    val ids = item.getJSONArray("trackIds")

                    UserPlaylist(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        trackIds = List(ids.length()) { ids.getLong(it) }
                    )
                }
            }.orEmpty()

            val prefs = LinkedHashMap<String, JSONObject>()
            val prefsObject = root.optJSONObject("prefs") ?: JSONObject()

            prefsObject.keys().forEach { name -> if (name in settingsFiles) prefs[name] = prefsObject.getJSONObject(name) }

            BackupData(
                createdAt = root.optLong("createdAt"),
                tracks = tracks,
                playlists = playlists,
                favorites = root.optJSONArray("favorites").toLongList(),
                hidden = root.optJSONArray("hidden").toLongList(),
                counts = root.optJSONObject("counts")?.let { obj ->
                    obj.keys().asSequence().mapNotNull { key -> key.toLongOrNull()?.let { it to obj.getInt(key) } }.toMap()
                }.orEmpty(),
                prefs = prefs,
                events = root.optJSONArray("events"),
                overrides = if (root.has("overrides")) MetadataGuesser.decodeOverrides(root.optString("overrides")) else null
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun JSONArray?.toLongList(): List<Long> =
        if (this == null) emptyList() else List(length()) { getLong(it) }

    /**
     * Записывает данные копии на место текущих. Идентификаторы треков заменяются идентификаторами новой
     * библиотеки; несопоставленные пропускаются. Вызывать из фонового потока; после успеха приложение
     * перезапускается, чтобы все хранилища были прочитаны заново.
     */
    suspend fun restore(
        context: Context,
        data: BackupData,
        library: List<AudioTrack>,
        favorites: FavoritesRepository,
        stats: StatsStore
    ): RestoreResult {
        val matcher = TrackMatcher(library.map { it.toSig() })
        val resolved = HashMap<Long, Long?>()
        var unmatched = 0

        fun resolve(oldId: Long): Long? = resolved.getOrPut(oldId) {
            data.tracks[oldId]?.let(matcher::match)
        }

        val playlists = data.playlists.map { playlist ->
            val mapped = playlist.trackIds.mapNotNull { oldId -> resolve(oldId).also { if (it == null) unmatched++ } }

            playlist.copy(trackIds = mapped)
        }

        val favoriteIds = data.favorites.mapNotNull { resolve(it) }.map { it.toString() }.toSet()
        val hiddenIds = data.hidden.mapNotNull { resolve(it) }.toSet()
        val counts = HashMap<Long, Int>()

        data.counts.forEach { (oldId, plays) ->
            val id = resolve(oldId)

            if (id != null) counts[id] = (counts[id] ?: 0) + plays else unmatched++
        }

        val libraryIds = library.mapTo(HashSet()) { it.id }
        val backupIds = data.tracks.keys

        // Настройки: файл заменяется целиком, скрытые треки — сопоставленными. Ключи-id (оценки, жанры) переезжают
        // на id новой библиотеки.
        data.prefs.forEach { (name, file) ->
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()

            file.keys().forEach { key ->
                val oldId = if (name in idKeyedFiles) key.toLongOrNull() else null

                if (oldId == null) {
                    editor.put(key, file.getJSONObject(key))
                } else {
                    val newId = remapKeyedId(oldId, backupIds, libraryIds, ::resolve)

                    if (newId != null) editor.put(newId.toString(), file.getJSONObject(key))
                }
            }

            if (name == LIBRARY_FILE) editor.putString(HIDDEN_KEY, hiddenIds.joinToString(","))

            editor.commit()
        }

        if (!data.prefs.containsKey(LIBRARY_FILE)) {
            context.getSharedPreferences(LIBRARY_FILE, Context.MODE_PRIVATE).edit()
                .putString(HIDDEN_KEY, hiddenIds.joinToString(","))
                .commit()
        }

        PlaylistRepository(context).savePlaylists(playlists)

        data.overrides?.let { saved ->
            val mapped = LinkedHashMap<Long, MetaOverride>()

            saved.forEach { (oldId, item) ->
                remapKeyedId(oldId, backupIds, libraryIds, ::resolve)?.let { mapped[it] = item }
            }

            MetadataOverrideStore(context).save(mapped)
        }

        // Журнал прослушиваний переезжает на id новой библиотеки; неопознанные записи пропускаются.
        data.events?.let { saved ->
            val mapped = JSONArray()

            for (i in 0 until saved.length()) {
                val row = saved.getJSONArray(i)
                val newId = remapKeyedId(row.getLong(0), backupIds, libraryIds, ::resolve) ?: continue

                mapped.put(JSONArray().put(newId).also { copy -> for (j in 1 until row.length()) copy.put(row.getLong(j)) })
            }

            ListenStats.import(context, mapped)
        }

        favorites.replaceAll(favoriteIds)
        stats.replaceCounts(counts)

        return RestoreResult(
            playlists = playlists.size,
            favorites = favoriteIds.size,
            hidden = hiddenIds.size,
            counts = counts.size,
            settings = data.prefsCount,
            unmatchedTracks = unmatched
        )
    }
}
