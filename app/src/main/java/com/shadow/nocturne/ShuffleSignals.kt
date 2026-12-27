package com.shadow.nocturne

import java.util.Calendar
import kotlin.math.sqrt

/** Что известно о треке для умного перемешивания. */
internal class TrackSignals(
    val rating: Int = 0,
    val plays: Int = 0,
    val skips: Int = 0,
    val hoursSinceLast: Long? = null,
    val daysSinceAdded: Long? = null,
    val artistAffinity: Double = 0.0,
    val genreAffinity: Double = 0.0,
    val sameHourPlays: Int = 0,
    /** Пропуски за последние две недели (входят и в [skips]). */
    val recentSkips: Int = 0
)

/** Вес трека внутри своей группы: чем больше, тем раньше он вероятнее сыграет. */
internal fun shuffleWeight(s: TrackSignals): Double {
    var weight = when (s.rating) { 5 -> 2.0; 4 -> 1.5; 2 -> 0.5; 1 -> 0.2; else -> 1.0 }

    // Доля дослушиваний: часто пропускаемые опускаются.
    // Свежие пропуски считаются вдвойне: очередь быстрее подстраивается под настроение.
    val skips = s.skips + s.recentSkips
    if (s.plays + skips > 0) weight *= 0.4 + 1.2 * (s.plays + 1.0) / (s.plays + skips + 2.0)

    // Только что звучавшее отдыхает, давно забытое поднимается.
    val last = s.hoursSinceLast
    if (last != null) weight *= when { last < 6 -> 0.25; last < 48 -> 0.6; last > 24 * 30 -> 1.3; else -> 1.0 }

    val added = s.daysSinceAdded
    if (added != null) weight *= when { added < 14 -> 1.5; added < 60 -> 1.2; else -> 1.0 }

    weight *= (1.0 + 0.5 * s.artistAffinity) * (1.0 + 0.3 * s.genreAffinity)
    if (s.sameHourPlays > 0) weight *= 1.2

    return weight
}

/** Веса всей библиотеки: оценки, журнал за 90 дней, давность, исполнитель, жанр, время суток. */
internal fun NocturneViewModel.shuffleWeights(): Map<Long, Double> {
    val tracks = audioTracks
    val now = System.currentTimeMillis()
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val journal = ListenStats.signals(context, now - 90L * 86_400_000L, hour, now - 14L * 86_400_000L).associateBy { it.trackId }
    val counts = mostPlayedCounts
    val genres = genreByTrackId

    fun <K> affinity(keyOf: (AudioTrack) -> K?): Map<K, Double> {
        val sums = HashMap<K, Int>()
        for (track in tracks) {
            val key = keyOf(track) ?: continue
            sums[key] = (sums[key] ?: 0) + (counts[track.id] ?: 0)
        }
        val max = sums.values.maxOrNull()?.takeIf { it > 0 } ?: return emptyMap()
        return sums.mapValues { sqrt(it.value.toDouble() / max) }
    }

    val artists = affinity { track -> track.artist.lowercase().takeUnless { MetadataGuesser.isMissing(it) } }
    val genreScores = affinity { genres[it.id] }

    return tracks.associate { track ->
        val entry = journal[track.id]
        track.id to shuffleWeight(
            TrackSignals(
                rating = Ratings.get(context, track.id),
                plays = entry?.plays ?: 0,
                skips = entry?.skips ?: 0,
                hoursSinceLast = entry?.let { (now - it.lastMs) / 3_600_000L },
                daysSinceAdded = if (track.dateAdded > 0) (now / 1000 - track.dateAdded) / 86_400L else null,
                artistAffinity = artists[track.artist.lowercase()] ?: 0.0,
                genreAffinity = genres[track.id]?.let { genreScores[it] } ?: 0.0,
                sameHourPlays = entry?.sameHour ?: 0,
                recentSkips = entry?.recentSkips ?: 0
            )
        )
    }
}
