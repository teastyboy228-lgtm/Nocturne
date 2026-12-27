package com.shadow.nocturne

import kotlin.math.abs

/** Оценка того, насколько найденная в интернете запись соответствует треку (без Android, есть тесты). */
internal object OnlineMatch {
    private val brackets = Regex("[\\(\\[][^\\)\\]]*[\\)\\]]")
    private val feat = Regex("\\b(feat|ft)\\.? .*", RegexOption.IGNORE_CASE)
    private val words = Regex("[^\\p{L}\\p{N}]+")
    // Пометка версии → как она может быть записана в названии.
    private val versions = mapOf(
        "remix" to setOf("remix", "ремикс", "rmx"),
        "cover" to setOf("cover", "кавер"),
        "live" to setOf("live"),
        "acoustic" to setOf("acoustic", "акустика"),
        "instrumental" to setOf("instrumental", "инструментал", "минус"),
        "karaoke" to setOf("karaoke", "караоке"),
        "nightcore" to setOf("nightcore"),
        "slowed" to setOf("slowed"),
        "sped" to setOf("sped", "speed")
    )
    // Слова, которые не называют автора версии.
    private val filler = setOf("by", "от", "version", "версия", "edit", "mix", "up", "reverb", "feat", "ft", "official")
    private val dashTail = Regex("\\s[-–|~]\\s([^-–|~]+)$")

    private fun kinds(words: Set<String>) = versions.filterValues { marks -> marks.any { it in words } }.keys

    /** Кто сделал версию: слова рядом с пометкой в скобках или в хвосте после тире. */
    private fun versionAuthor(title: String): Set<String> {
        val parts = brackets.findAll(title).map { it.value } + listOfNotNull(dashTail.find(title)?.groupValues?.get(1))
        val marks = versions.values.flatten().toSet()

        return parts.map { tokens(it) }.filter { kinds(it).isNotEmpty() }
            .flatMapTo(HashSet()) { words -> words - marks - filler }
    }

    /** Одна и та же версия трека: совпадают вид (ремикс, кавер…) и, если назван, автор. */
    fun sameVersion(title: String, otherTitle: String): Boolean {
        val mine = kinds(tokens(title))

        if (mine != kinds(tokens(otherTitle))) return false
        if (mine.isEmpty()) return true

        val author = versionAuthor(title)

        return author.isEmpty() || author == versionAuthor(otherTitle)
    }

    fun baseTitle(title: String): String = feat.replace(brackets.replace(title, " "), " ").trim().ifBlank { title.trim() }

    fun tokens(text: String) = text.lowercase().replace('ё', 'е').split(words).filterTo(HashSet()) { it.isNotEmpty() }

    private fun similarity(a: String, b: String): Double {
        val x = tokens(a)
        val y = tokens(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        return x.count { it in y }.toDouble() / (x + y).size
    }

    /** 0..1. Пустой [artist] — исполнитель неизвестен, такая оценка не бывает уверенной. */
    fun score(title: String, artist: String, durationMs: Long, otherTitle: String, otherArtist: String, otherMs: Long): Double {
        val titleScore = similarity(baseTitle(title), baseTitle(otherTitle))
        val artistScore = if (artist.isBlank()) 0.3 else similarity(artist, otherArtist)
        val diff = abs(durationMs - otherMs)
        val strict = kinds(tokens(title)).isNotEmpty()
        // Версии одной песни различаются в основном длиной, поэтому для них допуск уже.
        val timeScore = when {
            otherMs <= 0 -> 0.0
            diff <= 3_000 -> 1.0
            diff <= 8_000 -> if (strict) 0.3 else 0.6
            diff <= 20_000 -> if (strict) 0.0 else 0.2
            else -> 0.0
        }
        var score = 0.45 * titleScore + 0.35 * artistScore + 0.2 * timeScore
        // Ремикс, кавер, концертная версия или чужой ремикс — это другой трек.
        if (!sameVersion(title, otherTitle)) score *= 0.6
        return score
    }

    const val CONFIDENT = 0.85
}
