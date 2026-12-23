package com.shadow.nocturne

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Трек в виде элемента очереди: идентификатор — id трека, как везде в приложении. */
internal fun AudioTrack.toPlayableMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            // Альбом нужен кроссфейду: треки одного альбома можно не накладывать друг на друга.
            .setAlbumTitle(if (isUnknownTag(album)) null else album)
            // Обложку для уведомления достаёт CoverBitmapLoader из тегов самого файла.
            .setArtworkUri(uri)
            .build()
    )
    .build()

/**
 * Каталог для Android Auto, Bluetooth-автомагнитол и часов (MediaLibraryService): папки и треки библиотеки.
 *
 * Элементы каталога не содержат адреса файла и несут в extras «контекст» — папку, из которой выбран трек.
 * Когда автомобиль просит воспроизвести такой элемент, сервис собирает очередь из всей папки, чтобы работали
 * «следующий» и «предыдущий». Все методы вызываются из фонового потока.
 */
internal class LibraryTree(context: Context) {
    class Resolved(val items: List<MediaItem>, val startIndex: Int)

    private val app = context.applicationContext
    private val playlists = PlaylistRepository(app)
    private val favorites = FavoritesRepository(app)

    private var cache: List<AudioTrack> = emptyList()
    private var cachedAt = 0L
    private var lastRandom: List<Long> = emptyList()

    @Synchronized
    fun tracks(): List<AudioTrack> {
        val now = SystemClock.elapsedRealtime()

        if (cache.isEmpty() || now - cachedAt > CACHE_TTL_MS) {
            cache = LibrarySnapshot.load(app)
            cachedAt = now
        }

        return cache
    }

    @Synchronized
    fun invalidate() {
        cache = emptyList()
    }

    private fun favoriteIds(): Set<String> = runCatching { runBlocking { favorites.favoriteTrackIds.first() } }.getOrDefault(emptySet())

    private fun folder(id: String, title: String, subtitle: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun entry(track: AudioTrack, context: String?, withArt: Boolean): MediaItem = MediaItem.Builder()
        .setMediaId(track.id.toString())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(if (isUnknownTag(track.album)) null else track.album)
                .setArtworkUri(if (withArt) track.uri else null)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { if (context != null) putString(KEY_CONTEXT, context) })
                .build()
        )
        .build()

    fun root(): MediaItem = folder(ROOT, "Nocturne")

    private fun isFolder(id: String): Boolean =
        id == ROOT || id == FAVORITES || id == RECENT || id == RANDOM || id == PLAYLISTS || id == ARTISTS || id == ALBUMS ||
            id.startsWith(PLAYLIST_PREFIX) || id.startsWith(ARTIST_PREFIX) || id.startsWith(ALBUM_PREFIX)

    /** Содержимое папки; null — такой папки нет. */
    fun children(parentId: String): List<MediaItem>? {
        val all = tracks()

        return when (parentId) {
            ROOT -> listOf(
                folder(FAVORITES, "Избранное"),
                folder(RECENT, "Недавно добавленные"),
                folder(RANDOM, "Случайный микс"),
                folder(PLAYLISTS, "Плейлисты"),
                folder(ARTISTS, "Исполнители"),
                folder(ALBUMS, "Альбомы")
            )

            PLAYLISTS -> playlists.getPlaylists().map { folder(PLAYLIST_PREFIX + it.id, it.name) }

            ARTISTS -> all.groupBy { it.artist }.entries
                .sortedBy { it.key.lowercase() }
                .take(MAX_ITEMS)
                .map { folder(ARTIST_PREFIX + it.key, it.key, formatRussianTrackCount(it.value.size)) }

            ALBUMS -> all.groupBy { it.album }.entries
                .sortedBy { it.key.lowercase() }
                .take(MAX_ITEMS)
                .map { folder(ALBUM_PREFIX + it.key, it.key, it.value.first().artist) }

            else -> {
                if (parentId == RANDOM) rebuildRandom(all)

                val list = queueFor(parentId)?.take(MAX_ITEMS) ?: return null
                val withArt = list.size <= ARTWORK_LIMIT

                list.map { entry(it, parentId, withArt) }
            }
        }
    }

    private fun rebuildRandom(all: List<AudioTrack>) {
        lastRandom = MixBuilder.randomMix(all.map { it.id })
    }

    /** Треки папки в порядке воспроизведения; null — такой папки нет. */
    fun queueFor(parentId: String): List<AudioTrack>? {
        val all = tracks()

        return when {
            parentId == FAVORITES -> {
                val favs = favoriteIds()

                all.filter { it.id.toString() in favs }
            }

            parentId == RECENT -> all.sortedByDescending { it.dateAdded }.take(RECENT_SIZE)

            parentId == RANDOM -> {
                if (lastRandom.isEmpty()) rebuildRandom(all)

                val byId = all.associateBy { it.id }

                lastRandom.mapNotNull { byId[it] }
            }

            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val id = parentId.removePrefix(PLAYLIST_PREFIX)
                val byId = all.associateBy { it.id }

                playlists.getPlaylists().firstOrNull { it.id == id }?.trackIds?.mapNotNull { byId[it] }
            }

            parentId.startsWith(ARTIST_PREFIX) -> {
                val name = parentId.removePrefix(ARTIST_PREFIX)

                all.filter { it.artist == name }
                    .sortedWith(compareBy({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
            }

            parentId.startsWith(ALBUM_PREFIX) -> {
                val name = parentId.removePrefix(ALBUM_PREFIX)

                all.filter { it.album == name }.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
            }

            else -> null
        }
    }

    /** Один элемент каталога по идентификатору (папка или трек). */
    fun item(mediaId: String): MediaItem? {
        if (isFolder(mediaId)) return if (mediaId == ROOT) root() else folder(mediaId, titleOf(mediaId))

        val id = mediaId.toLongOrNull() ?: return null

        return tracks().firstOrNull { it.id == id }?.let { entry(it, null, true) }
    }

    private fun titleOf(folderId: String): String = when {
        folderId == FAVORITES -> "Избранное"
        folderId == RECENT -> "Недавно добавленные"
        folderId == RANDOM -> "Случайный микс"
        folderId == PLAYLISTS -> "Плейлисты"
        folderId == ARTISTS -> "Исполнители"
        folderId == ALBUMS -> "Альбомы"
        folderId.startsWith(PLAYLIST_PREFIX) ->
            playlists.getPlaylists().firstOrNull { it.id == folderId.removePrefix(PLAYLIST_PREFIX) }?.name.orEmpty()
        else -> folderId.substringAfter(':')
    }

    /** Поиск по названию, исполнителю и альбому: все слова запроса должны встретиться. */
    fun search(query: String): List<AudioTrack> {
        val words = M3u.tagKey(query).split(' ').filter { it.isNotEmpty() }

        if (words.isEmpty()) return emptyList()

        return tracks().filter { track ->
            val key = M3u.tagKey(track.title + " " + track.artist + " " + track.album)

            words.all { it in key }
        }.take(MAX_ITEMS)
    }

    /**
     * Превращает выбор в машине в очередь: трек из папки — вся папка с нужным треком первым; голосовой запрос — найденные
     * треки; папка целиком — её содержимое. Для элементов с адресом файла (свои запросы приложения) возвращает null.
     */
    fun resolve(items: List<MediaItem>, startIndex: Int): Resolved? {
        if (items.all { it.localConfiguration != null }) return null

        if (items.size == 1) {
            val item = items[0]
            val context = item.mediaMetadata.extras?.getString(KEY_CONTEXT)

            if (context != null) {
                val queue = queueFor(context)
                val index = queue?.indexOfFirst { it.id.toString() == item.mediaId } ?: -1

                if (queue != null && index >= 0) return Resolved(queue.map { it.toPlayableMediaItem() }, index)
            }

            val trackId = item.mediaId.toLongOrNull()

            if (trackId != null) {
                val track = tracks().firstOrNull { it.id == trackId } ?: return null

                return Resolved(listOf(track.toPlayableMediaItem()), 0)
            }

            if (isFolder(item.mediaId)) {
                val queue = queueFor(item.mediaId)?.takeIf { it.isNotEmpty() } ?: return null

                return Resolved(queue.map { it.toPlayableMediaItem() }, 0)
            }

            // Голосовая команда: «включи Starset». Пустой запрос («включи музыку») — случайный микс.
            val query = item.requestMetadata.searchQuery.orEmpty()
            val found = if (query.isBlank()) {
                rebuildRandom(tracks())
                queueFor(RANDOM).orEmpty()
            } else {
                search(query)
            }

            return found.takeIf { it.isNotEmpty() }?.let { Resolved(it.map { track -> track.toPlayableMediaItem() }, 0) }
        }

        val byId = tracks().associateBy { it.id }
        val resolved = items.mapNotNull { item ->
            if (item.localConfiguration != null) item else item.mediaId.toLongOrNull()?.let { byId[it]?.toPlayableMediaItem() }
        }

        return if (resolved.isEmpty()) null else Resolved(resolved, startIndex.coerceIn(0, resolved.lastIndex))
    }

    companion object {
        const val ROOT = "nocturne_root"
        const val FAVORITES = "nocturne_favorites"
        const val RECENT = "nocturne_recent"
        const val RANDOM = "nocturne_random"
        const val PLAYLISTS = "nocturne_playlists"
        const val ARTISTS = "nocturne_artists"
        const val ALBUMS = "nocturne_albums"
        const val PLAYLIST_PREFIX = "playlist:"
        const val ARTIST_PREFIX = "artist:"
        const val ALBUM_PREFIX = "album:"
        const val KEY_CONTEXT = "nocturne_context"

        // Машины запрашивают список целиком, а обложки читаются из файлов: длинные списки обрезаются.
        const val MAX_ITEMS = 300
        const val ARTWORK_LIMIT = 100
        const val RECENT_SIZE = 100
        private const val CACHE_TTL_MS = 30_000L
    }
}
