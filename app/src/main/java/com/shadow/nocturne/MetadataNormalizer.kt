package com.shadow.nocturne

import java.text.Normalizer
import java.util.Locale

// Нормализация метаданных: исполнители и жанры. Без зависимостей от Android, покрыта тестами.

/** Минимум данных о треке, нужный для разбора метаданных (без Uri, чтобы тестировать без Android). */
internal data class TrackMeta(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val folder: String
)

// ---------------------------------------------------------------------------------------------
// Исполнители
// ---------------------------------------------------------------------------------------------

internal object ArtistNames {
    private val dashes = Regex("[\\u2010-\\u2015\\u2212]")
    private val quotes = Regex("[\\u2018\\u2019\\u201B\\u02BC`\\u00B4]")
    private val spaces = Regex("\\s+")

    /** Пробелы по краям и внутри схлопываются. */
    fun tidy(raw: String): String = spaces.replace(raw.trim(), " ")

    /**
     * Ключ сравнения: «Starset», «STARSET», « starset » и «Star set»-подобные отличия только в
     * регистре, пробелах, типографских кавычках и тире дают один ключ.
     */
    fun key(raw: String): String {
        var text = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        text = quotes.replace(text, "'")
        text = dashes.replace(text, "-")
        return tidy(text).lowercase(Locale.ROOT)
    }

    private fun isMixedCase(text: String): Boolean {
        val hasUpper = text.any { it.isUpperCase() }
        val hasLower = text.any { it.isLowerCase() }
        return hasUpper && hasLower
    }

    private val featured = Regex("\\s*[(\\[]?\\s*\\b(feat|ft|featuring)\\b\\.?\\s.*$")

    /** Основной исполнитель: «A feat. B» и «A (ft. B)» считаются тем же A. */
    fun primary(raw: String): String {
        val full = key(raw)

        return featured.replace(full, "").ifEmpty { full }
    }

    /**
     * Для каждого написания из библиотеки возвращает единое. Побеждает самое частое написание;
     * при равенстве — смешанный регистр («Starset»), затем алфавитный порядок (для стабильности).
     * Так «MGMT» (20 треков) не превращается в «Mgmt», а редкий «STARSET» уходит в «Starset».
     */
    fun canonicalMap(artists: Collection<String>): Map<String, String> {
        val variantCounts = HashMap<String, HashMap<String, Int>>()

        artists.forEach { raw ->
            val tidy = tidy(raw)

            if (tidy.isEmpty()) return@forEach

            val counts = variantCounts.getOrPut(key(tidy)) { HashMap() }

            counts[tidy] = (counts[tidy] ?: 0) + 1
        }

        val canonicalByKey = HashMap<String, String>(variantCounts.size * 2)

        variantCounts.forEach { (groupKey, counts) ->
            val best = counts.entries.sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { isMixedCase(it.key) }
                    .thenBy { it.key }
            ).first().key

            canonicalByKey[groupKey] = best
        }

        val result = HashMap<String, String>()

        artists.forEach { raw ->
            if (raw in result) return@forEach

            val tidy = tidy(raw)

            result[raw] = if (tidy.isEmpty()) raw else canonicalByKey[key(tidy)] ?: raw
        }

        return result
    }
}

// ---------------------------------------------------------------------------------------------
// Жанры
// ---------------------------------------------------------------------------------------------

internal class GenreStats(
    val total: Int,
    val tagged: Int,
    val multiGenre: Int,
    val fromAlbum: Int,
    val fromArtist: Int,
    val fromFolder: Int,
    val fromKeywords: Int,
    val unresolved: Int
)

internal class GenreResolution(
    /** Основной жанр трека. Нет записи — жанр определить не удалось. */
    val primaryById: Map<Long, String>,
    /** Все жанры трека (для поиска): из тегов и присвоенный. */
    val allById: Map<Long, List<String>>,
    val stats: GenreStats
)

internal object Genres {
    private val id3v1 = listOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
        "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
        "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop",
        "Vocal", "Jazz+Funk", "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game",
        "Sound Clip", "Gospel", "Noise", "Alternative Rock", "Bass", "Soul", "Punk", "Space", "Meditative",
        "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic", "Darkwave", "Techno-Industrial",
        "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
        "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave",
        "Psychedelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz",
        "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock"
    )

    /** Значения, которые теги ставят «по умолчанию»: жанра по сути нет. */
    private val placeholders = setOf(
        "", "unknown", "unknowngenre", "other", "none", "genre", "undefined", "null", "na", "misc",
        "miscellaneous", "various", "blank", "notspecified", "неуказан", "жанрнеуказан", "безжанра",
        "неизвестно", "неизвестный", "другое", "разное", "unclassified"
    )

    /** Ключ без регистра, пробелов и знаков: «Hip-Hop», «hip hop» и «HIPHOP» совпадают. */
    fun squash(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val builder = StringBuilder(normalized.length)

        normalized.forEach { ch ->
            if (ch.isLetterOrDigit()) builder.append(ch.lowercaseChar())
            else if (ch == '&' || ch == '+') builder.append(ch)
        }

        return builder.toString()
    }

    // Синонимы → единое название. Ключи записаны через squash().
    private val synonyms: Map<String, String> = buildMap<String, String> {
        fun add(name: String, vararg variants: String) {
            this[squash(name)] = name
            variants.forEach { this[squash(it)] = name }
        }

        add("Hip-Hop", "hip hop", "hiphop", "rap", "hip-hop/rap", "hip hop rap", "rap/hip-hop", "хип-хоп", "хипхоп", "рэп", "рап", "hip-hop & rap")
        add("R&B", "rnb", "r and b", "rhythm and blues", "rhythm & blues", "rhythm n blues", "rnb/soul", "ритм-н-блюз", "рнб")
        add("Rock", "рок", "rock music")
        add("Russian Rock", "русский рок", "русскийрок", "rus rock")
        add("Alternative Rock", "alt rock", "alt-rock", "альтернативный рок")
        add("Alternative", "alt", "альтернатива", "alternative/indie")
        add("Indie Rock", "indie-rock")
        add("Indie", "инди")
        add("Hard Rock", "hardrock", "хард-рок", "хард рок")
        add("Classic Rock", "classicrock")
        add("Punk", "punk rock", "панк", "панк-рок")
        add("Metal", "heavy metal", "heavymetal", "метал", "металл", "хэви-метал", "хеви-метал")
        add("Pop", "поп", "pop music", "поп-музыка")
        add("Electronic", "electronica", "electro", "edm", "electronic dance", "электронная", "электроника", "электронная музыка", "electronic/dance")
        add("Dance", "танцевальная", "dance/electronic", "dance pop")
        add("Drum & Bass", "drum and bass", "drum n bass", "dnb", "drum'n'bass", "drumnbass")
        add("Soundtrack", "ost", "score", "film score", "movie score", "саундтрек", "саундтреки", "soundtracks", "original soundtrack", "game soundtrack")
        add("Classical", "классика", "классическая", "классическая музыка", "classic")
        add("Jazz", "джаз")
        add("Blues", "блюз")
        add("Country", "кантри")
        add("Reggae", "регги")
        add("Folk", "фолк", "folk/world")
        add("Lo-Fi", "lofi", "low fi", "lo-fi hip hop", "lofi hip hop")
        add("Ambient", "амбиент")
        add("K-Pop", "kpop", "k pop")
        add("J-Pop", "jpop", "j pop")
        add("Latin", "latino", "latin pop")
        add("Chillout", "chill out", "chill")
        add("Shoegaze", "shoegazing")
        add("Industrial", "индастриал")
        add("Phonk", "фонк", "drift phonk")
        add("Synthwave", "synth wave", "retrowave", "синтвейв")
        add("Metalcore", "metal core", "металкор")
        add("Nu Metal", "nu-metal", "numetal", "ню-метал")
        add("Post-Hardcore", "post hardcore", "постхардкор")
        add("Post-Punk", "постпанк", "пост-панк")
        add("Pop Punk", "pop-punk", "поп-панк")
        add("Hyperpop", "hyper pop", "гиперпоп")
        add("Dubstep", "дабстеп")
        add("House", "хаус")
        add("Trance", "транс")
        add("Techno", "техно")
        add("Trap", "трэп", "трап")
        add("Chanson", "шансон", "russian chanson", "русский шансон")
        add("Anime", "аниме", "anisong")
    }

    private val knownGenreKeys: Set<String> by lazy {
        (synonyms.keys + id3v1.map { squash(it) }).filter { it.length >= 3 && it !in placeholders }.toSet()
    }

    /** Нормализованное название по ключу squash, если жанр известен; иначе null. */
    fun knownName(squashKey: String): String? {
        synonyms[squashKey]?.let { return it }

        return id3v1.firstOrNull { squash(it) == squashKey && squash(it) !in placeholders }
    }

    fun isPlaceholder(text: String): Boolean = squash(text) in placeholders

    /** «ROCK» → «Rock», «hip-hop» → «Hip-Hop», «Post-Rock» остаётся как есть. Короткие аббревиатуры не трогаем. */
    fun pretty(raw: String): String {
        val text = ArtistNames.tidy(raw)
        val letters = text.filter { it.isLetter() }

        if (letters.isEmpty()) return text

        val uniform = letters.all { it.isUpperCase() } || letters.all { it.isLowerCase() }

        if (!uniform) return text
        if (letters.length <= 3 && letters.all { it.isUpperCase() }) return text

        val builder = StringBuilder(text.length)
        var startOfWord = true

        text.forEach { ch ->
            when {
                ch == ' ' || ch == '-' || ch == '\'' || ch == '/' || ch == '&' || ch == '.' -> {
                    builder.append(ch)
                    startOfWord = ch != '\''
                }

                startOfWord -> {
                    builder.append(ch.titlecaseChar())
                    startOfWord = false
                }

                else -> builder.append(ch.lowercaseChar())
            }
        }

        return builder.toString()
    }

    private val numericRef = Regex("\\((\\d{1,3})\\)")
    private val plainNumber = Regex("^\\d{1,3}$")
    private val separators = Regex("[;/|\\\\,\\u0000]")

    /**
     * Разбор строки жанра из тега на отдельные жанры: «Rock; Metal», «Rock/Pop», «(17)Rock»,
     * числа ID3v1 («17»), мусорные значения («Other», «Unknown») отбрасываются.
     * Возвращает пары «ключ → написание» без повторов, в порядке следования в теге.
     */
    private val regionOnly = setOf("russian", "russia", "русский", "русская", "русское", "россия")

    /** Адреса сайтов и год вместо жанра. */
    private val junk = Regex("www\\.|https?:|\\.(ru|com|net|org)\\b|^(19|20)\\d\\d$", RegexOption.IGNORE_CASE)

    /** «Russian\\Russian Rock», «Russian»: тег указывает страну, а не стиль. */
    fun isVague(raw: String?): Boolean =
        raw != null && separators.split(raw).any { squash(it) in regionOnly }

    fun parse(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrBlank()) return emptyList()

        var text = raw.replace('\u0000', ';')

        text = numericRef.replace(text) { match ->
            val name = match.groupValues[1].toIntOrNull()?.let { id3v1.getOrNull(it) }

            if (name == null) ";" else ";$name;"
        }

        val result = LinkedHashMap<String, String>()

        separators.split(text).forEach { part ->
            var token = ArtistNames.tidy(part).trim('(', ')', '[', ']')

            if (plainNumber.matches(token)) {
                token = token.toIntOrNull()?.let { id3v1.getOrNull(it) } ?: ""
            }

            if (token.isEmpty() || junk.containsMatchIn(token) || isPlaceholder(token) || squash(token) in regionOnly) return@forEach

            val tokenKey = squash(token)

            if (tokenKey.isEmpty()) return@forEach

            // Ключ строится по итоговому названию: «Hip-Hop/Rap» даёт один жанр, а не два одинаковых.
            val name = synonyms[tokenKey] ?: pretty(token)
            val key = squash(name)

            if (key !in result) result[key] = name
        }

        return result.map { it.key to it.value }
    }

    private val keywordRules: List<Pair<Regex, String>> = listOf(
        Regex("(?<![\\p{L}\\p{N}])(ost|soundtrack|original score|motion picture|саундтрек)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to "Soundtrack",
        Regex("lo-?fi", RegexOption.IGNORE_CASE) to "Lo-Fi",
        Regex("(?<![\\p{L}\\p{N}])(symphony|concerto|sonata|симфония|концерт для)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to "Classical"
    )

    /** Жанр по словам в названии и альбоме (последний довод, когда тегов и соседей по исполнителю нет). */
    fun fromKeywords(title: String, album: String): String? {
        val text = "$title $album"

        return keywordRules.firstOrNull { (regex, _) -> regex.containsMatchIn(text) }?.second
    }

    /** Жанр по названию папки («Music/Metal/Starset/» → «Metal»): только точное совпадение названия папки с жанром. */
    fun fromFolder(folder: String): String? {
        val segments = folder.split('/', '\\').map { it.trim() }.filter { it.isNotEmpty() }

        // Идём от вложенной папки к корню: ближайшая к файлу важнее.
        for (segment in segments.asReversed()) {
            val key = squash(segment)

            if (key in knownGenreKeys) return knownName(key) ?: pretty(segment)
        }

        return null
    }
}

private class Votes {
    val counts = HashMap<String, Int>()
    var total = 0

    fun add(genre: String) {
        counts[genre] = (counts[genre] ?: 0) + 1
        total++
    }

    /** Жанр с долей голосов не меньше [minShare]; при равенстве — алфавитный порядок. */
    fun winner(minShare: Double): String? {
        if (total == 0) return null

        val best = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first()

        return if (best.value.toDouble() / total >= minShare) best.key else null
    }
}

private val genericAlbums = setOf("", "unknownalbum", "unknown", "<unknown>", "singles", "single", "music", "download", "downloads")

internal fun resolveGenres(tracks: List<TrackMeta>, rawGenres: Map<Long, String>): GenreResolution {
    // 1. Разбираем теги.
    val parsed = HashMap<Long, List<Pair<String, String>>>(tracks.size * 2)
    val variantCounts = HashMap<String, HashMap<String, Int>>()
    val globalCounts = HashMap<String, Int>()

    tracks.forEach { track ->
        val tokens = Genres.parse(rawGenres[track.id])

        parsed[track.id] = tokens

        tokens.forEach { (key, name) ->
            val variants = variantCounts.getOrPut(key) { HashMap() }

            variants[name] = (variants[name] ?: 0) + 1
            globalCounts[key] = (globalCounts[key] ?: 0) + 1
        }
    }

    // Единое написание жанра по всей библиотеке («Post-Rock» и «Post Rock» → самое частое).
    val displayByKey = HashMap<String, String>()

    variantCounts.forEach { (key, variants) ->
        displayByKey[key] = Genres.knownName(key)
            ?: variants.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
    }

    // 2. Жанры исполнителя по трекам с одним жанром: самый надёжный довод при выборе из нескольких.
    val artistSingle = HashMap<String, HashMap<String, Int>>()

    tracks.forEach { track ->
        val tokens = parsed[track.id].orEmpty()

        if (tokens.size == 1) {
            val counts = artistSingle.getOrPut(ArtistNames.key(track.artist)) { HashMap() }

            counts[tokens[0].first] = (counts[tokens[0].first] ?: 0) + 1
        }
    }

    // 3. Основной жанр для треков с тегами.
    val primaryKeyById = HashMap<Long, String>(tracks.size * 2)
    var multi = 0

    tracks.forEach { track ->
        val tokens = parsed[track.id].orEmpty()

        if (tokens.isEmpty()) return@forEach

        if (tokens.size == 1) {
            primaryKeyById[track.id] = tokens[0].first
        } else {
            multi++

            val local = artistSingle[ArtistNames.key(track.artist)]

            val best = tokens.withIndex().sortedWith(
                compareByDescending<IndexedValue<Pair<String, String>>> { local?.get(it.value.first) ?: 0 }
                    .thenByDescending { globalCounts[it.value.first] ?: 0 }
                    .thenBy { it.index }
            ).first().value.first

            primaryKeyById[track.id] = best
        }
    }

    // 4. Голоса для вывода жанра трекам без тегов: по альбому и по исполнителю (только по размеченным трекам).
    val albumVotes = HashMap<String, Votes>()
    val artistVotes = HashMap<String, Votes>()

    fun albumKey(track: TrackMeta): String? {
        val album = Genres.squash(track.album)

        if (album in genericAlbums) return null

        return ArtistNames.key(track.artist) + "\u0001" + album
    }

    tracks.forEach { track ->
        val genreKey = primaryKeyById[track.id] ?: return@forEach
        val genre = displayByKey[genreKey] ?: return@forEach

        albumKey(track)?.let { albumVotes.getOrPut(it) { Votes() }.add(genre) }
        artistVotes.getOrPut(ArtistNames.key(track.artist)) { Votes() }.add(genre)
    }

    // 5. Результат.
    val primary = HashMap<Long, String>(tracks.size * 2)
    val all = HashMap<Long, List<String>>(tracks.size * 2)
    var fromAlbum = 0
    var fromArtist = 0
    var fromFolder = 0
    var fromKeywords = 0
    var unresolved = 0

    tracks.forEach { track ->
        val tokens = parsed[track.id].orEmpty()

        // Ремиксы, Nightcore и т. п. добавляются к жанрам, не заменяя их (кроме Nightcore как основного).
        val styles = GenreStyles.detect(track.title, track.artist, track.folder)

        fun withStyles(names: List<String>) = (names + styles).distinctBy { Genres.squash(it) }

        if (tokens.isNotEmpty()) {
            primary[track.id] = if ("Nightcore" in styles) "Nightcore"
                else displayByKey[primaryKeyById[track.id]] ?: tokens[0].second
            all[track.id] = withStyles(tokens.map { displayByKey[it.first] ?: it.second })
            return@forEach
        }

        val inferred = albumKey(track)?.let { albumVotes[it]?.winner(0.5) }?.also { fromAlbum++ }
            ?: artistVotes[ArtistNames.key(track.artist)]?.winner(0.5)?.also { fromArtist++ }
            ?: Genres.fromFolder(track.folder)?.also { fromFolder++ }
            ?: Genres.fromKeywords(track.title, track.album)?.also { fromKeywords++ }

        val main = if ("Nightcore" in styles) "Nightcore"
            else inferred ?: styles.firstOrNull { GenreStyles.canBePrimary(it) }

        if (main == null) {
            unresolved++
            if (styles.isNotEmpty()) all[track.id] = styles
        } else {
            primary[track.id] = main
            all[track.id] = withStyles(listOfNotNull(main, inferred))
        }
    }

    val stats = GenreStats(
        total = tracks.size,
        tagged = parsed.count { it.value.isNotEmpty() },
        multiGenre = multi,
        fromAlbum = fromAlbum,
        fromArtist = fromArtist,
        fromFolder = fromFolder,
        fromKeywords = fromKeywords,
        unresolved = unresolved
    )

    return GenreResolution(primary, all, stats)
}
