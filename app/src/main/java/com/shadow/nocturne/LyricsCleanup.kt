package com.shadow.nocturne

// Чистка скопированного текста от приписок сайтов. Без Android, есть тесты.

internal object LyricsCleanup {
    private val link = Regex(
        "(https?://|www\\.)\\S+|\\b[\\p{L}\\p{N}-]+\\.(com|ru|net|org|ua|by|kz|su|info|me|io|рф)\\b(/\\S*)?",
        RegexOption.IGNORE_CASE
    )
    private val credit = Regex(
        "^\\W*((источник|source|взято (с|из|отсюда)|подробнее( на)?|читать (далее|полностью)( на)?|" +
            "read more( at| on)?|see more( at| on)?|more on|текст(ы)?( песни)? (взят|с сайта|на сайте))\\s*(:.*)?$|©|copyright\\b).*",
        RegexOption.IGNORE_CASE
    )
    private val widget = Regex("^\\s*(you might also like|\\d*\\s*embed)\\s*$", RegexOption.IGNORE_CASE)

    /** Приписки убираются только с конца: строки самой песни не трогаются. */
    fun clean(text: String): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            .filterNot { widget.matches(it) }
            .toMutableList()

        while (lines.isNotEmpty()) {
            val last = lines.last().trim()

            if (last.isEmpty() || link.containsMatchIn(last) || credit.matches(last)) lines.removeAt(lines.lastIndex) else break
        }

        return lines.joinToString("\n").trim()
    }

    /** Похоже ли скопированное на текст песни, а не на отдельное слово или ссылку. */
    fun looksLikeLyrics(text: String): Boolean = text.lines().count { it.isNotBlank() } >= 4
}
