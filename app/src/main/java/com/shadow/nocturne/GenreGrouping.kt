package com.shadow.nocturne

// Объединение жанров по смыслу, звучанию и происхождению. Без Android, есть тесты.

internal enum class GenreLevel(val label: String) { BROAD("Крупно"), NORMAL("Обычно"), RAW("Как найдено") }

/** Жанры трека: [detailed] — после разбора тегов и интернета, [file] — только из тегов файла. */
internal class GenreEvidence(
    val id: Long,
    val artist: String,
    val title: String,
    val detailed: List<String>,
    val file: List<String>,
    /** В интернете жанр не нашёлся: остаётся написанное в файле. */
    val notFound: Boolean = false
)

internal class GroupedGenres(val primaryById: Map<Long, String>, val allById: Map<Long, List<String>>)

internal object GenreGrouping {
    private class Group(val name: String, val broad: String, vararg val parts: String)

    // Порядок важен: срабатывает первое совпадение («Folk Metal» — метал, «Pop Punk» — панк, «Electropop» — поп).
    private val groups: List<Group> = listOf(
        Group("K-Pop & J-Pop", "Pop", "kpop", "jpop", "jrock", "cpop", "anime", "anisong", "vocaloid", "visualkei", "аниме", "anison", "mandopop", "cantopop", "kayōkyoku"),
        Group("Phonk", "Hip-Hop", "phonk", "фонк"),
        Group("Nightcore", "Electronic", "nightcore"),
        Group("Remix", "Electronic", "remix", "mashup", "spedup", "slowed"),
        Group("Soundtrack", "Classical & Soundtrack", "soundtrack", "саундтрек", "filmscore", "videogame", "gamemusic", "musical", "showtunes", "stage&screen"),
        Group("Chanson", "Folk & World", "chanson", "шансон", "авторскаяпесня", "бард"),
        Group("Pop", "Pop", "electropop", "synthpop", "dancepop", "artpop", "powerpop"),
        Group("Metal", "Metal", "metal", "метал", "deathcore", "djent", "grindcore", "thrash", "doom", "sludge"),
        Group("Electronic", "Electronic", "hardstyle", "happyhardcore", "gabber", "hardcoretechno"),
        Group("Hip-Hop", "Hip-Hop", "hiphop", "trap", "drill", "grime", "boombap", "gangsta", "horrorcore", "crunk", "рэп", "хипхоп"),
        Group("Alternative", "Rock", "indie", "инди", "dreampop", "shoegaze", "bedroompop", "nugaze", "alternative", "альтернатив", "postpunk", "postrock", "grunge", "newwave", "darkwave", "coldwave", "goth", "industrial", "britpop", "mathrock"),
        Group("Punk & Hardcore", "Rock", "punk", "панк", "hardcore", "screamo", "emocore"),
        Group("Rock", "Rock", "rock", "рок", "psychedelic"),
        Group("Ambient & Chill", "Electronic", "ambient", "амбиент", "lofi", "chill", "downtempo", "triphop", "newage", "meditat", "lounge", "drone"),
        Group("Latin", "Folk & World", "latin", "reggaeton", "salsa", "bachata", "flamenco", "tango"),
        Group("Reggae", "Jazz & Soul", "reggae", "регги", "dancehall", "rocksteady"),
        Group("Electronic", "Electronic", "drum&bass", "drumnbass", "drumandbass", "dnb", "dubstep", "breakbeat", "breakcore", "jungle", "futurebass", "neurofunk", "liquidfunk", "ukgarage", "bassmusic",
            "house", "хаус", "techno", "техно", "trance", "транс", "dance", "disco", "rave", "танцевальн", "electro", "электрон", "synth", "edm", "idm", "ebm", "vaporwave", "glitch", "wave"),
        Group("R&B & Soul", "Jazz & Soul", "r&b", "rnb", "soul", "funk", "gospel", "motown"),
        Group("Jazz & Blues", "Jazz & Soul", "jazz", "джаз", "blues", "блюз", "swing", "bossanova"),
        Group("Folk & Country", "Folk & World", "folk", "фолк", "country", "кантри", "bluegrass", "americana", "celtic", "ethnic", "worldmusic", "народн", "этно"),
        Group("Classical", "Classical & Soundtrack", "classical", "классич", "классика", "orchestr", "opera", "baroque", "symphony", "modernclassic"),
        Group("Pop", "Pop", "pop", "поп", "эстрад")
    )

    /** Названия, которые по частям читаются неверно. */
    private val exact = mapOf(
        "classicrock" to "Rock", "symphonicrock" to "Rock", "rocknroll" to "Rock", "rock&roll" to "Rock",
        "trapmetal" to "Hip-Hop", "rapcore" to "Alternative", "raprock" to "Alternative", "rapmetal" to "Metal",
        "rap" to "Hip-Hop", "рап" to "Hip-Hop", "emorap" to "Hip-Hop", "cloudrap" to "Hip-Hop",
        "emo" to "Punk & Hardcore", "midwestemo" to "Punk & Hardcore", "ska" to "Punk & Hardcore",
        "adultcontemporary" to "Pop", "современнаямузыкадлявзрослых" to "Pop",
        "ost" to "Soundtrack", "score" to "Soundtrack", "dub" to "Reggae", "world" to "Folk & Country",
        "classic" to "Classical", "барокко" to "Classical",
        "alternativerock" to "Rock", "glam" to "Rock", "aor" to "Rock",
        "game" to "Soundtrack", "theme" to "Soundtrack",
        "schlager" to "Pop", "bubblegum" to "Pop",
        "handsup" to "Electronic", "eurobeat" to "Electronic", "hinrg" to "Electronic", "minimal" to "Electronic",
        "berlinschool" to "Electronic", "hiphouse" to "Hip-Hop", "gfunk" to "Hip-Hop", "conscious" to "Hip-Hop",
        "renaissance" to "Classical", "noise" to "Alternative", "noisecore" to "Punk & Hardcore",
        "boogie" to "R&B & Soul", "honkytonk" to "Folk & Country", "freeimprovisation" to "Jazz & Blues"
    )

    /** Не жанры, а пометки о записи: сами по себе группу не образуют. */
    private val descriptors = setOf(
        "ballad", "acoustic", "vocal", "experimental", "christian", "comedy", "singer&songwriter",
        "musicvideo", "radioplay", "музыканарусскомязыке"
    )

    fun isDescriptor(name: String) = Genres.squash(name) in descriptors

    /** Куда уходит слишком маленькая группа, если её семейства в библиотеке нет. */
    private val fallback = mapOf(
        "R&B & Soul" to "Pop", "Jazz & Blues" to "Pop", "Folk & Country" to "Pop", "Latin" to "Pop",
        "Reggae" to "Pop", "Chanson" to "Pop", "Classical" to "Soundtrack",
        "Jazz & Soul" to "Pop", "Folk & World" to "Pop", "Classical & Soundtrack" to "Soundtrack"
    )

    /** Семейства, внутри которых точный жанр важнее общего («Alternative Metal» важнее «Rock»). */
    private val narrower = mapOf(
        "rock" to setOf("Rock", "Metal"), "pop" to setOf("Pop"), "electronic" to setOf("Electronic"),
        "dance" to setOf("Electronic"), "alternative" to setOf("Rock", "Metal"), "hiphop" to setOf("Hip-Hop")
    )

    private val broadByName = groups.associate { it.name to it.broad }

    // Семейства, между которыми переход звучит естественно.
    private val neighbours = listOf(
        "Rock" to "Metal", "Rock" to "Pop", "Rock" to "Folk & World", "Pop" to "Electronic", "Pop" to "Hip-Hop",
        "Pop" to "Jazz & Soul", "Pop" to "Folk & World", "Electronic" to "Hip-Hop", "Hip-Hop" to "Jazz & Soul",
        "Folk & World" to "Classical & Soundtrack", "Jazz & Soul" to "Classical & Soundtrack"
    )

    /** Насколько резок переход между жанрами: 0 — тот же, 1 — близкие или неизвестные, 2 — далёкие. */
    fun jump(from: String?, to: String?): Int {
        val a = from?.let { groupOf(it) } ?: return 1
        val b = to?.let { groupOf(it) } ?: return 1

        if (a == b) return 0

        val x = broadByName[a] ?: a
        val y = broadByName[b] ?: b

        // Спокойная музыка внутри электроники далека от танцевальной и тяжёлой.
        if (a == "Ambient & Chill" || b == "Ambient & Chill") {
            val other = if (a == "Ambient & Chill") y else x
            return if (other == "Metal" || other == "Rock") 2 else 1
        }

        return if (x == y || (x to y) in neighbours || (y to x) in neighbours) 1 else 2
    }

    private val russianMark = Regex("^(russian|rus|русский|русская|русское)\\s*", RegexOption.IGNORE_CASE)
    private val regional = setOf("Rock", "Pop", "Hip-Hop")

    /** Группа для названия жанра; null — модель такого не знает. */
    fun groupOf(name: String): String? {
        val key = Genres.squash(russianMark.replace(name.trim(), ""))

        if (key.isEmpty() || key in descriptors) return null

        exact[key]?.let { return it }
        // «Southern Rap», «Pop Rap»: всё, что кончается на «rap», — хип-хоп.
        if (key.endsWith("rap") || key.endsWith("рэп")) return "Hip-Hop"

        return groups.firstOrNull { g -> g.parts.any { it in key } }?.name
    }

    private fun isRussianText(text: String): Boolean {
        val lower = text.lowercase()

        // Украинские и белорусские буквы: происхождение не русское.
        return lower.any { it in 'а'..'я' || it == 'ё' } && lower.none { it in "іїєґў" }
    }

    private fun isRussian(e: GenreEvidence) =
        (e.file + e.detailed).any { russianMark.containsMatchIn(it) } || isRussianText(e.artist)

    private val positionWeight = doubleArrayOf(1.0, 0.7, 0.5)

    private fun vote(scores: MutableMap<String, Double>, names: List<String>, exactFamilies: Set<String>) {
        val best = HashMap<String, Double>()
        // Пометки места в списке не занимают.
        val genres = names.filter { groupOf(it) != null }

        genres.forEachIndexed { i, name ->
            val group = groupOf(name) ?: return@forEachIndexed
            var weight = positionWeight[minOf(i, 2)]
            if (narrower[Genres.squash(name)]?.any { it in exactFamilies } == true) weight *= 0.6
            best[group] = maxOf(best[group] ?: 0.0, weight)
        }

        // Один источник голосует за группу один раз, сколько бы поджанров он ни перечислил.
        best.forEach { (group, weight) -> scores[group] = (scores[group] ?: 0.0) + weight }
    }

    fun apply(evidence: List<GenreEvidence>, level: GenreLevel): GroupedGenres {
        val primary = HashMap<Long, String>()
        val all = HashMap<Long, List<String>>()

        if (level == GenreLevel.RAW) return GroupedGenres(primary, all)

        val scored = evidence.map { e ->
            val scores = LinkedHashMap<String, Double>()

            // Пометки версии («Remix», «Slowed») голосуют, только если других жанров нет.
            fun main(names: List<String>) = names.filter { GenreStyles.canBePrimary(it) }.ifEmpty { names }

            // Не найден в интернете: при жанре в файле он остаётся как есть, без него — выведенный по соседям.
            if (!e.notFound || e.file.isEmpty()) {
                // Семейства, для которых у трека есть точное название (в интернете или в файле).
                val exactFamilies = (e.detailed + e.file).filter { Genres.squash(it) !in narrower }
                    .mapNotNullTo(HashSet()) { name -> groupOf(name)?.let { broadByName[it] } }

                vote(scores, main(e.detailed), exactFamilies)
                vote(scores, main(e.file), exactFamilies)
            }
            e to scores
        }

        // Что обычно играет исполнитель: решает споры между равными вариантами.
        val artistTotals = HashMap<String, HashMap<String, Double>>()

        scored.forEach { (e, scores) ->
            val totals = artistTotals.getOrPut(ArtistNames.key(e.artist)) { HashMap() }
            scores.forEach { (group, value) -> totals[group] = (totals[group] ?: 0.0) + value }
        }

        val picked = HashMap<Long, List<String>>()

        scored.forEach { (e, scores) ->
            if (scores.isEmpty()) return@forEach

            val totals = artistTotals[ArtistNames.key(e.artist)].orEmpty()
            val sum = totals.values.sum().takeIf { it > 0 } ?: 1.0
            val ranked = scores.mapValues { (group, value) -> value + 0.3 * (totals[group] ?: 0.0) / sum }
                .entries.sortedByDescending { it.value }
            val top = ranked.first().value
            val russian = isRussian(e)

            picked[e.id] = ranked.filter { it.value >= top * 0.75 }.take(2).map { (group, _) ->
                val name = if (level == GenreLevel.BROAD) broadByName[group] ?: group else group
                if (russian && name in regional) "Russian $name" else name
            }.distinct()
        }

        // Группа из одного-двух треков вливается в своё семейство.
        val sizes = picked.values.flatten().groupingBy { it }.eachCount()
        // Порог растёт с библиотекой: от 5 треков в маленькой до 20 в большой.
        val minGroup = (evidence.size / 80).coerceIn(MIN_GROUP, MAX_MIN_GROUP)

        fun fold(name: String): String {
            if ((sizes[name] ?: 0) >= minGroup) return name

            val russian = name.startsWith("Russian ")
            val plain = name.removePrefix("Russian ")
            val broad = broadByName[plain] ?: plain
            fun regionalName(base: String) = if (russian && base in regional) "Russian $base" else base

            val targets = listOfNotNull(broad, fallback[plain])
            // Русский шансон ближе всего к русской эстраде.
            val close = if (plain == "Chanson") listOf("Russian Pop") else emptyList()

            return (close + targets.map(::regionalName) + targets)
                .firstOrNull { it != name && (sizes[it] ?: 0) >= minGroup } ?: name
        }

        fun written(e: GenreEvidence) = e.file.ifEmpty { e.detailed }.filterNot { Genres.squash(it) == NOT_A_GENRE }

        val writtenSizes = evidence.filter { it.id !in picked }.flatMap { written(it) }.groupingBy { it }.eachCount()

        // Редкий жанр из файла вливается в свою группу, если она в библиотеке есть.
        fun foldWritten(name: String): String {
            if ((writtenSizes[name] ?: 0) >= minGroup) return name

            val group = groupOf(name) ?: return name
            val folded = fold(if (level == GenreLevel.BROAD) broadByName[group] ?: group else group)

            return if ((sizes[folded] ?: 0) >= minGroup) folded else name
        }

        evidence.forEach { e ->
            val names = picked[e.id]?.map(::fold)?.distinct()
                // Жанр не определён: остаётся записанное в файле.
                ?: written(e).map(::foldWritten).distinct()

            if (names.isNotEmpty()) {
                primary[e.id] = names.first()
                all[e.id] = names
            }
        }

        return GroupedGenres(primary, all)
    }

    private const val MIN_GROUP = 5
    private const val MAX_MIN_GROUP = 20

    /** Пометка о языке из тегов: в список жанров не попадает. */
    private val NOT_A_GENRE = Genres.squash("Музыка на русском языке")

    /** Таблица для разбора: какие жанры есть в библиотеке и куда они попали. */
    fun report(evidence: List<GenreEvidence>, level: GenreLevel): String = buildString {
        val result = apply(evidence, level)
        val byName = evidence.flatMap { e -> (e.detailed + e.file).distinct().map { it to e } }.groupBy({ it.first }, { it.second })
        val shown = result.allById.values.flatten().groupingBy { it }.eachCount()

        appendLine("Уровень: ${level.label}; треков ${evidence.size}; жанров было ${byName.size}, стало ${if (level == GenreLevel.RAW) byName.size else shown.size}")
        appendLine("\n[Итоговые жанры] жанр\tтреков")
        shown.entries.sortedByDescending { it.value }.forEach { appendLine("${it.key}\t${it.value}") }
        appendLine("\n[Найденные жанры] жанр\tгруппа\tтреков\tв тегах файлов\tпримеры исполнителей")
        byName.entries.sortedByDescending { it.value.size }.forEach { (name, list) ->
            val inFile = list.count { name in it.file }
            val artists = list.map { it.artist }.distinct().take(3).joinToString(", ")
            appendLine("$name\t${groupOf(name) ?: if (isDescriptor(name)) "пометка" else "?"}\t${list.size}\t$inFile\t$artists")
        }
    }
}
