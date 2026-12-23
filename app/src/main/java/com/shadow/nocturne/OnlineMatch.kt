package com.shadow.nocturne

import kotlin.math.abs

/** Оценка того, насколько найденная в интернете запись соответствует треку (без Android, есть тесты). */
internal object OnlineMatch {
    private val brackets = Regex("[\\(\\[][^\\)\\]]*[\\)\\]]")
    private val feat = Regex("\\b(feat|ft)\\.? .*", RegexOption.IGNORE_CASE)
    private val words = Regex("[^\\p{L}\\p{N}]+")
    private val versions = listOf("remix", "live", "acoustic", "instrumental", "karaoke", "cover", "nightcore", "slowed", "sped")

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
        val timeScore = when { otherMs <= 0 -> 0.0; diff <= 3_000 -> 1.0; diff <= 8_000 -> 0.6; diff <= 20_000 -> 0.2; else -> 0.0 }
        var score = 0.45 * titleScore + 0.35 * artistScore + 0.2 * timeScore
        // Ремикс, концертная или инструментальная версия — это другой трек.
        val mine = tokens(title)
        val theirs = tokens(otherTitle)
        if (versions.any { (it in mine) != (it in theirs) }) score *= 0.6
        return score
    }

    const val CONFIDENT = 0.85
}
