package com.shadow.nocturne

// Стили версий (ремиксы и т. п.), семейства жанров и проверка расхождений. Без Android, есть тесты.

internal object GenreStyles {
    private fun word(pattern: String) =
        Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

    private val rules = listOf(
        word("nightcore") to "Nightcore",
        word("sped[ _-]?up|speed[ _-]?up") to "Sped Up",
        word("slowed") to "Slowed",
        word("phonk|фонк") to "Phonk",
        word("lo-?fi") to "Lo-Fi",
        word("mash[ -]?up|мэшап") to "Mashup",
        word("remix|rmx|ремикс") to "Remix"
    )

    /** Пометки версии, а не самостоятельные жанры: основным жанром не становятся. */
    private val secondary = setOf("spedup", "slowed", "mashup", "remix")

    fun isStyle(name: String) = Genres.squash(name).let { key -> rules.any { Genres.squash(it.second) == key } }

    fun canBePrimary(name: String) = Genres.squash(name) !in secondary

    fun detect(title: String, artist: String, folder: String): List<String> {
        val dir = folder.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

        return rules.filter { (regex, name) ->
            regex.containsMatchIn(title) ||
                (name != "Remix" && regex.containsMatchIn(dir)) ||
                (name == "Nightcore" && regex.containsMatchIn(artist))
        }.map { it.second }
    }
}

internal enum class GenreIssue(val label: String) {
    FILL("Нет жанра"),
    REFINE("Уточнение"),
    CONFLICT("Расхождение")
}

internal object GenreAudit {
    // Порядок важен: «Pop Punk» — это панк, «Trip-Hop» — электроника.
    private val families = listOf(
        "Metal" to listOf("metal", "deathcore", "djent"),
        "Punk" to listOf("punk", "hardcore", "emo", "ska"),
        "Electronic" to listOf(
            "electro", "house", "techno", "trance", "dubstep", "drum&bass", "synthwave", "ambient",
            "hardstyle", "edm", "dance", "lofi", "triphop", "chill", "breakbeat", "jungle"
        ),
        "Hip-Hop" to listOf("hiphop", "rap", "trap", "drill", "phonk", "grime"),
        "Rock" to listOf("rock", "grunge", "shoegaze", "alternative"),
        "Pop" to listOf("pop", "disco")
    )

    private val broad = setOf("rock", "pop", "metal", "electronic", "hiphop", "alternative", "dance", "punk")

    fun family(name: String): String {
        val key = Genres.squash(name)

        // «emo», «rap» и «ska» ищутся только целиком: иначе «Trap» и «Skate» дают ложные совпадения.
        return families.firstOrNull { (_, parts) ->
            parts.any { if (it.length <= 3 && it != "pop" && it != "edm") key == it || key.endsWith(it) else it in key }
        }?.first ?: key
    }

    /** null — найденное не противоречит текущему и ничего не добавляет. */
    fun classify(current: List<String>, found: List<String>, vague: Boolean = false): GenreIssue? {
        val mine = current.filterNot { GenreStyles.isStyle(it) }
        val theirs = found.filterNot { GenreStyles.isStyle(it) }

        if (theirs.isEmpty()) return null
        if (mine.isEmpty()) return GenreIssue.FILL
        if (vague) return GenreIssue.REFINE

        val myKeys = mine.map { Genres.squash(it) }.toSet()

        if (theirs.all { Genres.squash(it) in myKeys }) return null

        val myFamilies = mine.map { family(it) }.toSet()

        if (theirs.none { family(it) in myFamilies }) return GenreIssue.CONFLICT

        val onlyBroad = myKeys.all { it in broad }
        val moreExact = theirs.any {
            val key = Genres.squash(it)
            key !in broad && key !in myKeys && family(it) in myFamilies
        }

        return if (onlyBroad && moreExact) GenreIssue.REFINE else null
    }

    /** Что записать треку: найденные жанры плюс уже имевшиеся пометки версии. */
    fun merged(current: List<String>, found: List<String>): String =
        (current.filter { GenreStyles.isStyle(it) } + found).distinctBy { Genres.squash(it) }.joinToString("; ")

    private val guest = Regex("\\s+(?:feat\\.?|ft\\.?|featuring|x|vs\\.?)\\s+|\\s*[,;]\\s*", RegexOption.IGNORE_CASE)

    /** «A feat. B» → «A»: MusicBrainz знает исполнителей по отдельности. */
    fun mainArtist(artist: String): String = guest.split(artist).firstOrNull()?.trim().orEmpty()
}
