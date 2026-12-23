package com.shadow.nocturne

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Чтение встроенного текста песни из потока файла. Без зависимостей от Android.
 *
 * ID3v2 (MP3, WAV с тегом): кадры читаются по очереди, ненужные (обложка и т. п.) пропускаются через
 * skip, поэтому тег с большой обложкой не приходится читать целиком. Поддержаны версии 2.2, 2.3 и 2.4,
 * расширенный заголовок, unsynchronisation, индикатор длины данных и кодировки ID3.
 * Порядок предпочтения: USLT, затем TXXX с описанием LYRICS, затем SYLT (синхронный текст без меток).
 * Vorbis-комментарии (FLAC, OGG): поля UNSYNCEDLYRICS и LYRICS.
 */
internal object LyricsParser {
    private const val MAX_FRAME_BYTES = 1 shl 20
    private const val MAX_SCAN_BYTES = 1 shl 20

    val WINDOWS_1251: Charset = Charset.forName("windows-1251")

    /**
     * [legacy] — кодировка для текста с признаком «ISO-8859-1», если он не читается как UTF-8:
     * русские теги часто пишут в windows-1251.
     */
    fun parse(input: InputStream, legacy: Charset = WINDOWS_1251): String? = parse(input, legacy, preferTimed = false)

    /**
     * То же, но синхронный текст в приоритете: текст USLT/TXXX/Vorbis с метками LRC, затем SYLT с метками
     * времени (возвращается в формате LRC), затем обычный текст.
     */
    fun parsePreferSynced(input: InputStream, legacy: Charset = WINDOWS_1251): String? =
        parse(input, legacy, preferTimed = true)

    private fun parse(input: InputStream, legacy: Charset, preferTimed: Boolean): String? {
        val header = ByteArray(10)

        if (readFully(input, header, 0, 10) < 10) return null

        val isId3 = header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() &&
            header[2] == '3'.code.toByte()

        return if (isId3) parseId3(input, header, legacy, preferTimed) else parseVorbis(input, header)
    }

    private fun parseId3(input: InputStream, header: ByteArray, legacy: Charset, preferTimed: Boolean): String? {
        val version = header[3].toInt() and 0xFF

        if (version !in 2..4) return null

        val flags = header[5].toInt() and 0xFF
        val tagUnsync = flags and 0x80 != 0
        var remaining = synchsafe(header, 6)

        if (remaining <= 0) return null

        // Расширенный заголовок (v2.3 и v2.4) пропускаем целиком.
        if (version >= 3 && flags and 0x40 != 0) {
            val ext = ByteArray(4)

            if (readFully(input, ext, 0, 4) < 4) return null

            remaining -= 4

            val extSize = if (version == 4) synchsafe(ext, 0) - 4 else beInt(ext, 0)

            if (extSize < 0 || extSize > remaining) return null
            if (!skipFully(input, extSize)) return null

            remaining -= extSize
        }

        val idLength = if (version == 2) 3 else 4
        val headerLength = if (version == 2) 6 else 10
        val frameHeader = ByteArray(headerLength)
        var fallback: String? = null
        var uslt: String? = null
        var timed: String? = null

        while (remaining >= headerLength) {
            if (readFully(input, frameHeader, 0, headerLength) < headerLength) break

            remaining -= headerLength

            // Нулевой байт на месте идентификатора — начался блок заполнения.
            if (frameHeader[0].toInt() == 0) break

            val id = String(frameHeader, 0, idLength, Charsets.ISO_8859_1)

            var size = when (version) {
                2 -> ((frameHeader[3].toInt() and 0xFF) shl 16) or
                    ((frameHeader[4].toInt() and 0xFF) shl 8) or
                    (frameHeader[5].toInt() and 0xFF)
                3 -> beInt(frameHeader, 4)
                else -> synchsafe(frameHeader, 4)
            }

            // Часть программ пишет размеры кадров v2.4 обычным числом, а не synchsafe.
            if (version == 4 && size > remaining) {
                val plain = beInt(frameHeader, 4)

                if (plain in 0..remaining) size = plain
            }

            if (size < 0 || size > remaining) break

            remaining -= size

            val wanted = size in 1..MAX_FRAME_BYTES &&
                (id == "USLT" || id == "ULT" || id == "SYLT" || id == "SLT" || id == "TXXX" || id == "TXX")

            if (!wanted) {
                if (!skipFully(input, size)) break
                continue
            }

            val data = ByteArray(size)

            if (readFully(input, data, 0, size) < size) break

            val formatFlags = if (version == 2) 0 else frameHeader[9].toInt() and 0xFF
            val body = frameBody(data, version, formatFlags, tagUnsync) ?: continue

            when (id) {
                "USLT", "ULT" -> parseUslt(body, legacy)?.let { text ->
                    // Обычно первый USLT и есть ответ; в режиме синхронного текста ищем дальше, если он без меток.
                    if (!preferTimed || LrcParser.looksSynced(text)) return text

                    if (uslt == null) uslt = text
                }

                "SYLT", "SLT" -> {
                    if (preferTimed && timed == null) timed = parseSyltTimed(body, legacy)
                    if (fallback == null) fallback = parseSylt(body, legacy)
                }

                else -> {
                    val text = parseTxxx(body, legacy)

                    if (text != null) {
                        if (preferTimed && LrcParser.looksSynced(text)) return text

                        if (fallback == null) fallback = text
                    }
                }
            }
        }

        return if (preferTimed) timed ?: uslt ?: fallback else fallback
    }

    // SYLT с метками в миллисекундах (формат 2) в виде строк LRC; метки в кадрах MPEG не поддерживаются.
    private fun parseSyltTimed(body: ByteArray, legacy: Charset): String? {
        if (body.size < 7) return null

        val encoding = body[0].toInt() and 0xFF
        val timestampFormat = body[4].toInt() and 0xFF

        if (timestampFormat != 2) return null

        var position = textStart(body, 6, encoding)
        val builder = StringBuilder()

        while (position < body.size) {
            val end = findTerminator(body, position, encoding)

            if (end < 0) break

            val timeAt = end + terminatorLength(encoding)

            if (timeAt + 4 > body.size) break

            val timeMs = beInt(body, timeAt).toLong() and 0xFFFFFFFFL
            val piece = decode(body, position, end, encoding, legacy).trim('\n', '\r', ' ')

            builder.append(LrcParser.formatTag(timeMs)).append(piece).append('\n')

            position = timeAt + 4
        }

        return cleanLyrics(builder.toString())?.takeIf { LrcParser.looksSynced(it) }
    }

    /** Данные кадра без служебных байтов; null — кадр сжат или зашифрован, прочитать его нельзя. */
    private fun frameBody(data: ByteArray, version: Int, formatFlags: Int, tagUnsync: Boolean): ByteArray? {
        val compressed: Boolean
        val encrypted: Boolean
        val grouping: Boolean
        val frameUnsync: Boolean
        val lengthIndicator: Boolean

        when (version) {
            3 -> {
                compressed = formatFlags and 0x80 != 0
                encrypted = formatFlags and 0x40 != 0
                grouping = formatFlags and 0x20 != 0
                frameUnsync = false
                lengthIndicator = false
            }
            4 -> {
                compressed = formatFlags and 0x08 != 0
                encrypted = formatFlags and 0x04 != 0
                grouping = formatFlags and 0x40 != 0
                frameUnsync = formatFlags and 0x02 != 0
                lengthIndicator = formatFlags and 0x01 != 0
            }
            else -> {
                compressed = false
                encrypted = false
                grouping = false
                frameUnsync = false
                lengthIndicator = false
            }
        }

        if (compressed || encrypted) return null

        val plain = if (tagUnsync || frameUnsync) resync(data) else data
        var start = 0

        if (grouping) start += 1
        if (lengthIndicator) start += 4
        if (start >= plain.size) return null

        return if (start == 0) plain else plain.copyOfRange(start, plain.size)
    }

    /** Убирает нули, вставленные после 0xFF при unsynchronisation. */
    internal fun resync(data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var count = 0
        var index = 0

        while (index < data.size) {
            val value = data[index]

            out[count++] = value

            if (value == 0xFF.toByte() && index + 1 < data.size && data[index + 1] == 0.toByte()) index++

            index++
        }

        return out.copyOf(count)
    }

    // USLT: кодировка (1 байт), язык (ровно 3 байта), описание с завершающим нулём, текст.
    private fun parseUslt(body: ByteArray, legacy: Charset): String? {
        if (body.size < 5) return null

        val encoding = body[0].toInt() and 0xFF
        val textStart = textStart(body, 4, encoding)

        return cleanLyrics(decode(body, textStart, body.size, encoding, legacy))
    }

    // SYLT: кодировка, язык (3), формат меток (1), тип содержимого (1), описание, затем пары «текст, метка 4 байта».
    private fun parseSylt(body: ByteArray, legacy: Charset): String? {
        if (body.size < 7) return null

        val encoding = body[0].toInt() and 0xFF
        var position = textStart(body, 6, encoding)
        val builder = StringBuilder()

        while (position < body.size) {
            val end = findTerminator(body, position, encoding)

            if (end < 0) break

            val piece = decode(body, position, end, encoding, legacy)

            builder.append(piece)
            if (!piece.contains('\n')) builder.append('\n')

            position = end + terminatorLength(encoding) + 4
        }

        return cleanLyrics(builder.toString())
    }

    // TXXX: кодировка, описание, значение. Нужны только поля с текстом песни.
    private fun parseTxxx(body: ByteArray, legacy: Charset): String? {
        if (body.size < 2) return null

        val encoding = body[0].toInt() and 0xFF
        val end = findTerminator(body, 1, encoding)

        if (end < 0) return null

        val description = decode(body, 1, end, encoding, legacy).trim()
        val isLyrics = description.equals("LYRICS", ignoreCase = true) ||
            description.equals("UNSYNCEDLYRICS", ignoreCase = true) ||
            description.equals("UNSYNCED LYRICS", ignoreCase = true) ||
            description.equals("USLT", ignoreCase = true)

        if (!isLyrics) return null

        return cleanLyrics(decode(body, end + terminatorLength(encoding), body.size, encoding, legacy))
    }

    /** Индекс первого байта завершителя строки или -1. Для UTF-16 завершитель — два нуля на чётной границе. */
    private fun findTerminator(bytes: ByteArray, from: Int, encoding: Int): Int {
        if (encoding == 1 || encoding == 2) {
            var index = from

            while (index + 1 < bytes.size) {
                if (bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte()) return index

                index += 2
            }

            return -1
        }

        for (index in from until bytes.size) {
            if (bytes[index] == 0.toByte()) return index
        }

        return -1
    }

    private fun terminatorLength(encoding: Int): Int = if (encoding == 1 || encoding == 2) 2 else 1

    /** Начало данных после строки с завершителем; если завершителя нет — конец массива. */
    private fun textStart(bytes: ByteArray, from: Int, encoding: Int): Int {
        val end = findTerminator(bytes, from, encoding)

        return if (end < 0) bytes.size else end + terminatorLength(encoding)
    }

    private fun decode(bytes: ByteArray, from: Int, to: Int, encoding: Int, legacy: Charset): String {
        if (from >= to) return ""

        return when (encoding) {
            1 -> decodeUtf16(bytes, from, to)
            2 -> String(bytes, from, to - from, Charsets.UTF_16BE)
            3 -> String(bytes, from, to - from, Charsets.UTF_8)
            else -> decodeLegacy(bytes, from, to, legacy)
        }
    }

    // UTF-16 с меткой порядка байтов; без метки чаще всего это little-endian (так пишет Windows).
    private fun decodeUtf16(bytes: ByteArray, from: Int, to: Int): String {
        if (to - from >= 2) {
            val first = bytes[from].toInt() and 0xFF
            val second = bytes[from + 1].toInt() and 0xFF

            if (first == 0xFF && second == 0xFE) return String(bytes, from + 2, to - from - 2, Charsets.UTF_16LE)
            if (first == 0xFE && second == 0xFF) return String(bytes, from + 2, to - from - 2, Charsets.UTF_16BE)
        }

        return String(bytes, from, to - from, Charsets.UTF_16LE)
    }

    // Признак ISO-8859-1 на практике: ASCII, UTF-8 без пометки или национальная однобайтовая кодировка.
    private fun decodeLegacy(bytes: ByteArray, from: Int, to: Int, legacy: Charset): String {
        var hasHighBytes = false

        for (index in from until to) {
            if (bytes[index] < 0) {
                hasHighBytes = true
                break
            }
        }

        if (!hasHighBytes) return String(bytes, from, to - from, Charsets.ISO_8859_1)

        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, from, to - from))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, from, to - from, legacy)
        }
    }

    private fun cleanLyrics(raw: String): String? {
        val text = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\u0000", "")
            .trim { it.isWhitespace() || it == '\uFEFF' }

        return text.ifBlank { null }
    }

    // FLAC и OGG: комментарии Vorbis лежат в начале файла.
    private fun parseVorbis(input: InputStream, header: ByteArray): String? {
        val out = ByteArrayOutputStream()

        out.write(header, 0, header.size)

        val buffer = ByteArray(8192)
        var total = header.size

        while (total < MAX_SCAN_BYTES) {
            val read = input.read(buffer, 0, minOf(buffer.size, MAX_SCAN_BYTES - total))

            if (read <= 0) break

            out.write(buffer, 0, read)
            total += read
        }

        return findVorbisLyrics(out.toByteArray())
    }

    /** Комментарий Vorbis: 4 байта длины (little-endian), затем «ИМЯ=значение» в UTF-8 без завершающего нуля. */
    internal fun findVorbisLyrics(data: ByteArray): String? {
        for (key in listOf("UNSYNCEDLYRICS=", "LYRICS=")) {
            val keyBytes = key.toByteArray(Charsets.US_ASCII)
            var from = 0

            while (true) {
                val at = indexOfIgnoreCase(data, keyBytes, from)

                if (at < 0) break

                from = at + 1

                if (at < 4) continue

                val length = (data[at - 4].toInt() and 0xFF) or
                    ((data[at - 3].toInt() and 0xFF) shl 8) or
                    ((data[at - 2].toInt() and 0xFF) shl 16) or
                    ((data[at - 1].toInt() and 0xFF) shl 24)

                if (length < keyBytes.size || length > data.size - at) continue

                val value = String(data, at + keyBytes.size, length - keyBytes.size, Charsets.UTF_8)

                cleanLyrics(value)?.let { return it }
            }
        }

        return null
    }

    private fun indexOfIgnoreCase(data: ByteArray, pattern: ByteArray, from: Int): Int {
        if (pattern.isEmpty()) return -1

        var start = from

        while (start <= data.size - pattern.size) {
            var matches = true

            for (offset in pattern.indices) {
                val a = data[start + offset].toInt() and 0xFF
                val b = pattern[offset].toInt() and 0xFF
                val aUpper = if (a in 'a'.code..'z'.code) a - 32 else a

                if (aUpper != b) {
                    matches = false
                    break
                }
            }

            if (matches) return start

            start++
        }

        return -1
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun beInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Int {
        var total = 0

        while (total < length) {
            val read = input.read(buffer, offset + total, length - total)

            if (read < 0) break

            total += read
        }

        return total
    }

    private fun skipFully(input: InputStream, count: Int): Boolean {
        var left = count.toLong()

        while (left > 0) {
            val skipped = input.skip(left)

            if (skipped > 0) {
                left -= skipped
            } else {
                // skip может вернуть 0: читаем байт, чтобы отличить конец файла от паузы.
                if (input.read() < 0) return false

                left--
            }
        }

        return true
    }
}
