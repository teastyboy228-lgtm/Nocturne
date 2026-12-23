package com.shadow.nocturne

import java.util.Locale

// Ключ раздела (его знает и плеер при переходе «к исполнителю») -> подпись на вкладке.
internal val LibrarySections = listOf(
    "Песни" to "Песни",
    "Исполнитель" to "Исполнители",
    "Альбом" to "Альбомы",
    "Жанры" to "Жанры",
    "Год" to "Годы"
)

/** Тип страницы группы для раздела: «Жанры» -> «Жанр». */
internal fun entityTypeOf(section: String): String = if (section == "Жанры") "Жанр" else section

/** Группа в разделах «Исполнители», «Альбомы», «Жанры», «Годы». */
internal class LibraryGroup(
    val name: String,
    val tracks: List<AudioTrack>,
    val subtitle: String,
    val totalMs: Long,
    // Когда добавлен самый свежий трек группы (секунды).
    val addedAt: Long,
    val plays: Int,
    val unknown: Boolean
)

internal fun buildLibraryGroups(
    section: String,
    tracks: List<AudioTrack>,
    genreOf: (AudioTrack) -> String,
    playsOf: (AudioTrack) -> Int,
    genresOf: (AudioTrack) -> List<String> = { listOf(genreOf(it)) }
): List<LibraryGroup> {
    val keyOf: (AudioTrack) -> String = when (section) {
        "Исполнитель" -> { track -> artistLabel(track.artist) }
        "Альбом" -> { track -> albumLabel(track.album) }
        "Год" -> { track -> yearLabel(track.year) }
        else -> genreOf
    }

    // Трек с несколькими жанрами входит в каждую из своих групп.
    val grouped = if (section == "Жанры") {
        tracks.flatMap { track -> genresOf(track).map { it to track } }.groupBy({ it.first }, { it.second })
    } else {
        tracks.groupBy(keyOf)
    }

    return grouped.map { (name, list) ->
        val subtitle = when (section) {
            "Исполнитель" -> {
                val albums = list.map { albumLabel(it.album) }.distinct().size

                "${formatRussianTrackCount(list.size)} · ${russianPlural(albums, "альбом", "альбома", "альбомов")}"
            }

            "Альбом" -> {
                val artists = list.map { artistLabel(it.artist) }.distinct()
                val artist = if (artists.size == 1) artists[0] else "Разные исполнители"

                "$artist · ${formatRussianTrackCount(list.size)}"
            }

            else -> formatRussianTrackCount(list.size)
        }

        LibraryGroup(
            name = name,
            tracks = list,
            subtitle = subtitle,
            totalMs = list.sumOf { it.duration },
            addedAt = list.maxOf { it.dateAdded },
            plays = list.sumOf { playsOf(it) },
            unknown = name == UNKNOWN_ARTIST_LABEL || name == NO_ALBUM_LABEL || name == NO_GENRE_LABEL || name == NO_YEAR_LABEL
        )
    }
}

/** Сортировка групп. «Неизвестные» (без исполнителя, альбома, жанра, года) всегда в конце. */
internal fun sortLibraryGroups(
    groups: List<LibraryGroup>,
    section: String,
    sort: String,
    ascending: Boolean
): List<LibraryGroup> {
    val comparator: Comparator<LibraryGroup> = when (sort) {
        "Треков" -> compareBy { it.tracks.size }
        "Длительность" -> compareBy { it.totalMs }
        "Недавние" -> compareBy { it.addedAt }
        "Прослушивания" -> compareBy { it.plays }
        else -> if (section == "Год") {
            // Годы сравниваются как числа: 1999 раньше 2005.
            compareBy { it.name.toIntOrNull() ?: Int.MAX_VALUE }
        } else {
            compareBy { it.name.lowercase(Locale.getDefault()) }
        }
    }
    val directed = if (ascending) comparator else comparator.reversed()
    val (known, unknown) = groups.partition { !it.unknown }

    return known.sortedWith(directed.thenBy { it.name.lowercase(Locale.getDefault()) }) + unknown
}

/** Сортировка списка треков библиотеки. */
internal fun sortLibraryTracks(
    tracks: List<AudioTrack>,
    sort: String,
    ascending: Boolean,
    playsOf: (AudioTrack) -> Int
): List<AudioTrack> {
    // Строковые ключи считаются один раз на трек: на десятках тысяч треков это заметно быстрее.
    fun byText(key: (AudioTrack) -> String, second: (AudioTrack) -> String): List<AudioTrack> {
        val keyed = tracks.map { Triple(it, key(it).lowercase(Locale.getDefault()), second(it).lowercase(Locale.getDefault())) }
        val comparator = compareBy<Triple<AudioTrack, String, String>> { it.second }.thenBy { it.third }
        val sorted = keyed.sortedWith(if (ascending) comparator else comparator.reversed())

        return sorted.map { it.first }
    }

    return when (sort) {
        "Исполнитель" -> byText({ artistLabel(it.artist) }, { it.title })
        "Альбом" -> byText({ albumLabel(it.album) }, { it.title })
        "Длительность" -> tracks.sortedWith(numeric(ascending) { it.duration })
        "Дата добавления" -> tracks.sortedWith(numeric(ascending) { it.dateAdded })
        "Прослушивания" -> tracks.sortedWith(numeric(ascending) { playsOf(it).toLong() })
        "Год" -> tracks.sortedWith(numeric(ascending) { it.year.toLong() })
        else -> byText({ it.title }, { it.artist })
    }
}

private fun numeric(ascending: Boolean, key: (AudioTrack) -> Long): Comparator<AudioTrack> {
    val base = compareBy<AudioTrack> { key(it) }.thenBy { it.title.lowercase(Locale.getDefault()) }

    return if (ascending) base else base.reversed()
}

/** Порядок на странице группы: альбом — как на диске, исполнитель — по альбомам, остальное — по исполнителям. */
internal fun sortEntityTracks(entityType: String?, tracks: List<AudioTrack>): List<AudioTrack> {
    val title = { t: AudioTrack -> t.title.lowercase(Locale.getDefault()) }

    return when (entityType) {
        "Альбом" -> tracks.sortedWith(
            compareBy<AudioTrack> { it.discNumber }.thenBy { it.trackNumber }.thenBy(title)
        )

        "Исполнитель" -> tracks.sortedWith(
            compareBy<AudioTrack> { albumLabel(it.album).lowercase(Locale.getDefault()) }
                .thenBy { it.discNumber }.thenBy { it.trackNumber }.thenBy(title)
        )

        else -> tracks.sortedWith(
            compareBy<AudioTrack> { artistLabel(it.artist).lowercase(Locale.getDefault()) }
                .thenBy { albumLabel(it.album).lowercase(Locale.getDefault()) }
                .thenBy { it.discNumber }.thenBy { it.trackNumber }.thenBy(title)
        )
    }
}

internal fun trackFactsOf(
    track: AudioTrack,
    favorites: Set<String>,
    plays: Int,
    hasGenre: Boolean
): TrackFacts = TrackFacts(
    favorite = track.id.toString() in favorites,
    plays = plays,
    addedSec = track.dateAdded,
    format = formatLabelFromMime(track.mimeType),
    durationMs = track.duration,
    tagsComplete = !isUnknownTag(track.artist) && !isUnknownTag(track.album) && hasGenre
)

/** Треки группы по типу и имени (для страницы группы и для переходов из плеера). */
internal fun tracksOfEntity(
    type: String?,
    name: String?,
    tracks: List<AudioTrack>,
    genreOf: (AudioTrack) -> String,
    genresOf: (AudioTrack) -> List<String> = { listOf(genreOf(it)) }
): List<AudioTrack> = when (type) {
    "Исполнитель" -> tracks.filter { artistLabel(it.artist) == name }
    "Альбом" -> tracks.filter { albumLabel(it.album) == name }
    "Жанр" -> tracks.filter { name in genresOf(it) }
    "Год" -> tracks.filter { yearLabel(it.year) == name }
    else -> tracks
}

/** Сводка по списку треков: «1 234 трека · 3 д 4 ч». */
internal fun summaryOf(tracks: List<AudioTrack>): String =
    "${formatRussianTrackCount(tracks.size)} · ${formatTotalDuration(tracks.sumOf { it.duration })}"
