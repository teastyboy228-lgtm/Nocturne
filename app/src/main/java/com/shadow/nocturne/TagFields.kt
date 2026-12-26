package com.shadow.nocturne

// Какие поля записать в теги файла и разбор испорченных значений. Без Android, есть тесты.

/** null — поле в файле не трогать. */
internal data class TagFields(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val track: String? = null,
    val disc: String? = null
) {
    private fun entries() = listOf(
        "TITLE" to title, "ARTIST" to artist, "ALBUM" to album, "GENRE" to genre,
        "DATE" to year, "TRACKNUMBER" to track, "DISCNUMBER" to disc
    ).mapNotNull { (key, value) -> value?.trim()?.takeIf { it.isNotEmpty() }?.let { key to it } }

    val isEmpty get() = entries().isEmpty()

    /** Остальные теги файла сохраняются. «5/12» у номера не теряет общее число, если номер не менялся. */
    fun mergeInto(existing: Map<String, Array<String>>): HashMap<String, Array<String>> {
        val result = HashMap(existing)

        entries().forEach { (key, value) ->
            val old = result[key]?.firstOrNull().orEmpty()
            val sameNumber = (key == "TRACKNUMBER" || key == "DISCNUMBER") && old.substringBefore('/').trimStart('0') == value
            val sameYear = key == "DATE" && old.startsWith(value)

            if (!sameNumber && !sameYear) result[key] = arrayOf(value)
        }

        return result
    }

    fun matches(written: Map<String, Array<String>>) = mergeInto(written).all { (key, value) ->
        written[key]?.firstOrNull() == value.firstOrNull()
    }
}

/** Что удалось понять из имени файла: «03. Исполнитель - Название.mp3». null — такой части в имени нет. */
internal data class FileNameGuess(val title: String, val artist: String? = null, val track: Int? = null)

private val leadingNumber = Regex("^\\s*(\\d{1,3})\\s*(?:[.)]|\\s-)\\s*")
private val artistSeparator = Regex("\\s+[-–—]\\s+")

internal fun guessFromFileName(fileName: String): FileNameGuess? {
    val name = fileName.substringBeforeLast('.').replace('_', ' ').trim()
    val number = leadingNumber.find(name)
    val rest = if (number == null) name else name.substring(number.range.last + 1).trim()
    val parts = rest.split(artistSeparator, limit = 2).map { it.trim() }

    if (rest.isEmpty()) return null

    val track = number?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

    return if (parts.size == 2 && parts.all { it.isNotEmpty() }) FileNameGuess(parts[1], parts[0], track)
    else FileNameGuess(rest, track = track)
}

private val windows1251 = java.nio.charset.Charset.forName("windows-1251")
private val windows1252 = java.nio.charset.Charset.forName("windows-1252")

/** Байты строки, прочитанной когда-то в [charset]; null — такой строки из этой кодировки получиться не могло. */
private fun originalBytes(text: String, charset: java.nio.charset.Charset): ByteArray? {
    val bytes = java.io.ByteArrayOutputStream()

    for (char in text) {
        val encoder = charset.newEncoder()

        when {
            encoder.canEncode(char) -> bytes.write(char.toString().toByteArray(charset))
            // Байты без своего знака в windows-1252 остаются управляющими символами с тем же кодом.
            charset == windows1252 && char.code < 256 -> bytes.write(char.code)
            else -> return null
        }
    }

    return bytes.toByteArray()
}

private fun strictUtf8(bytes: ByteArray): String? =
    runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }.getOrNull()

/**
 * Чинит «â€™» вместо «’» и «Ïðèâåò» вместо «Привет». null — строка в порядке или восстановить её нельзя.
 * UTF-8, прочитанный не той кодировкой, узнаётся надёжно: обычный текст после обратного перевода не является UTF-8.
 */
internal fun fixEncoding(text: String): String? {
    if (text.all { it.code < 128 }) return null

    for (charset in listOf(windows1252, windows1251)) {
        val fixed = originalBytes(text, charset)?.let(::strictUtf8)

        if (fixed != null && fixed != text) return fixed
    }

    // Русский текст в windows-1251, прочитанный как латиница: почти все буквы с диакритикой.
    val letters = text.filter { it.isLetter() }
    val accented = letters.count { it.code in 0xC0..0xFF }

    if (accented < 3 || accented * 10 < letters.length * 7) return null

    val bytes = originalBytes(text, windows1252) ?: return null
    val fixed = String(bytes, windows1251)

    return fixed.takeIf { value -> value.count { it in 'А'..'я' || it == 'ё' || it == 'Ё' } >= accented }
}
