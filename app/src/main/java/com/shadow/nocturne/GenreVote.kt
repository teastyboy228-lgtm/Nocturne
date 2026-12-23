package com.shadow.nocturne

// Голосование источников за жанр и отбор тегов. Без Android, есть тесты.

/** Ответ одного источника. Чем ближе он к конкретной записи и чем надёжнее, тем больше [weight]. */
internal class GenreBallot(val genres: List<String>, val weight: Double)

internal object GenreVote {
    const val LASTFM_TRACK = 1.0
    const val DISCOGS = 0.9
    const val MUSICBRAINZ_ARTIST = 0.8
    const val LASTFM_ARTIST = 0.6
    const val DEEZER_ALBUM = 0.5

    private const val REGION = "Russian "
    private const val LIMIT = 3

    /** Жанр остаётся, если набрал не меньше этой доли от веса лидера. */
    private const val SHARE = 0.6

    /**
     * Складывает веса источников по каждому жанру. «Rock» и «Russian Rock» считаются одним жанром, и если
     * хоть один источник назвал региональный вариант, остаётся он. Единственный ответивший принимается как есть.
     */
    fun decide(ballots: List<GenreBallot>): List<String> {
        val scores = LinkedHashMap<String, Double>()
        val names = HashMap<String, String>()

        ballots.sortedByDescending { it.weight }.forEach { ballot ->
            val counted = HashSet<String>()

            ballot.genres.forEach { name ->
                val key = Genres.squash(name.removePrefix(REGION))

                if (key.isEmpty() || !counted.add(key)) return@forEach

                scores[key] = (scores[key] ?: 0.0) + ballot.weight
                val known = names[key]
                if (known == null || (name.startsWith(REGION) && !known.startsWith(REGION))) names[key] = name
            }
        }

        val best = scores.values.maxOrNull() ?: return emptyList()

        // Сортировка устойчивая: при равенстве раньше жанр от более весомого источника.
        return scores.entries.filter { it.value >= best * SHARE - 1e-9 }
            .sortedByDescending { it.value }
            .take(LIMIT)
            .map { names.getValue(it.key) }
    }
}

/** Теги Last.fm ставят пользователи: среди них «seen live», «female vocalists», годы и имя исполнителя. */
internal object GenreTags {
    private val genreWord = Regex("rock|metal|synth|dubstep|drum|blues|country|classical|soundtrack|emo|djent|trap|drill|pop|punk|rap|hip.?hop|core|electro|folk|indie|house|techno|wave|grunge|ska|reggae|jazz|trance|ambient|phonk|shanson|шансон|рок|рэп|поп")
    private val noise = Regex("seen live|favou?ri|vocal|love|emotion|popular|awesome|beautiful|\\d0s|\\d{4}")

    /** Относительный вес тега на Last.fm: от 0 до 100. */
    private const val MIN_COUNT = 10

    fun pick(tags: List<Pair<String, Int>>, artist: String): List<String> {
        val own = Genres.squash(artist)

        return tags.filter { (name, count) ->
            val lower = name.lowercase()
            count >= MIN_COUNT && Genres.squash(name) != own &&
                genreWord.containsMatchIn(lower) && !noise.containsMatchIn(lower)
        }
            .sortedByDescending { it.second }
            .flatMap { Genres.parse(it.first) }
            .map { it.second }
            .distinct()
            .take(3)
    }

    /** Названия Deezer: часть из них не жанры, а разделы витрины. */
    fun fromDeezer(names: List<String>): List<String> = names.mapNotNull {
        when (it.trim()) {
            "", "All", "Asian Music", "African Music", "Indian Music", "Latin Music", "Kids" -> null
            "Films/Games" -> "Soundtrack"
            "Rap/Hip Hop" -> "Hip-Hop"
            "Soul & Funk" -> "Soul"
            else -> it.trim()
        }
    }.flatMap { Genres.parse(it) }.map { it.second }.distinct()
}
