package com.shadow.nocturne

/** Строка синхронного текста: время появления в миллисекундах и сам текст (пустой — музыкальная пауза). */
internal class LrcLine(val timeMs: Long, val text: String)

/**
 * Разбор формата LRC: `[мм:сс.хх] текст`. Поддержаны несколько меток в одной строке (припев),
 * сдвиг `[offset:±мс]`, доли секунды из 1–3 цифр, расширенные метки слов `<мм:сс.хх>` (отбрасываются) и
 * служебные теги `[ar:…]`, `[ti:…]` (игнорируются). Строки без метки времени пропускаются.
 */
internal object LrcParser {
    private val timeAtStart = Regex("""^\s*\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val anyTime = Regex("""\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val wordTag = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    /** Похож ли текст на синхронный: хотя бы две метки времени. */
    fun looksSynced(text: String): Boolean {
        var count = 0

        for (ignored in anyTime.findAll(text)) {
            if (++count >= 2) return true
        }

        return false
    }

    /** Строки по возрастанию времени или null, если текст не синхронный. */
    fun parse(text: String): List<LrcLine>? {
        if (!looksSynced(text)) return null

        // По спецификации положительный offset показывает текст раньше.
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = ArrayList<LrcLine>()

        for (rawLine in text.lineSequence()) {
            var rest = rawLine
            val times = ArrayList<Long>(1)

            while (true) {
                val match = timeAtStart.find(rest) ?: break

                times += toMillis(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                rest = rest.substring(match.range.last + 1)
            }

            if (times.isEmpty()) continue

            val content = rest.replace(wordTag, "").trim()

            for (time in times) lines += LrcLine((time - offset).coerceAtLeast(0L), content)
        }

        if (lines.size < 2) return null

        // Стабильная сортировка: строки с одинаковым временем остаются в исходном порядке.
        return lines.sortedBy { it.timeMs }
    }

    private fun toMillis(minutes: String, seconds: String, fraction: String): Long {
        val fractionMs = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100L
            2 -> fraction.toLong() * 10L
            else -> fraction.take(3).toLong()
        }

        return minutes.toLong() * 60_000L + seconds.toLong() * 1_000L + fractionMs
    }

    /** Индекс строки, звучащей в позиции [positionMs]; -1, если первая строка ещё не началась. */
    fun activeIndex(lines: List<LrcLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.lastIndex
        var found = -1

        while (low <= high) {
            val middle = (low + high) ushr 1

            if (lines[middle].timeMs <= positionMs) {
                found = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }

        return found
    }

    /** Строка LRC для времени [timeMs]: `[мм:сс.хх]`. */
    fun formatTag(timeMs: Long): String {
        val total = timeMs.coerceAtLeast(0L)
        val minutes = total / 60_000L
        val seconds = (total / 1_000L) % 60L
        val hundredths = (total % 1_000L) / 10L

        return "[%02d:%02d.%02d]".format(java.util.Locale.US, minutes, seconds, hundredths)
    }
}
