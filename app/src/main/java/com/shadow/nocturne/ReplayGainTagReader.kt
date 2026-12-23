package com.shadow.nocturne

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset

/** Источник байт с произвольным доступом: файл или массив (в тестах). */
internal interface RandomSource {
    val length: Long

    /** Читает до [count] байт с позиции [position]; возвращает число прочитанных или -1 в конце. */
    fun readAt(position: Long, buffer: ByteArray, offset: Int, count: Int): Int
}

internal class BytesSource(private val bytes: ByteArray) : RandomSource {
    override val length: Long get() = bytes.size.toLong()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= bytes.size) return -1

        val n = minOf(count.toLong(), bytes.size - position).toInt()

        System.arraycopy(bytes, position.toInt(), buffer, offset, n)

        return n
    }
}

internal class ChannelSource(private val channel: FileChannel) : RandomSource {
    override val length: Long get() = channel.size()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, count: Int): Int =
        channel.read(ByteBuffer.wrap(buffer, offset, count), position)
}

private fun RandomSource.readFully(position: Long, count: Int): ByteArray? {
    if (count < 0 || position < 0 || position + count > length) return null

    val result = ByteArray(count)
    var done = 0

    while (done < count) {
        val n = readAt(position + done, result, done, count - done)

        if (n <= 0) return null

        done += n
    }

    return result
}

private fun be32(b: ByteArray, o: Int): Int =
    ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
        ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

private fun le32(b: ByteArray, o: Int): Int =
    (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
        ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

private fun synchsafe(b: ByteArray, o: Int): Int =
    ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or
        ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

private fun ascii(b: ByteArray, o: Int, n: Int): String = String(b, o, n, Charsets.ISO_8859_1)

private fun startsWith(b: ByteArray, text: String, offset: Int = 0): Boolean =
    b.size >= offset + text.length && ascii(b, offset, text.length) == text

/** Собирает значения ReplayGain из пар «ключ — значение» любого контейнера. */
private class TagCollector {
    var trackGain: Float? = null
    var albumGain: Float? = null
    var trackPeak: Float? = null
    var albumPeak: Float? = null
    private var r128Track: Float? = null
    private var r128Album: Float? = null

    fun put(rawKey: String, value: String) {
        when (rawKey.trim().uppercase()) {
            "REPLAYGAIN_TRACK_GAIN" -> trackGain = ReplayGainMath.parseGain(value) ?: trackGain
            "REPLAYGAIN_ALBUM_GAIN" -> albumGain = ReplayGainMath.parseGain(value) ?: albumGain
            "REPLAYGAIN_TRACK_PEAK" -> trackPeak = ReplayGainMath.parsePeak(value) ?: trackPeak
            "REPLAYGAIN_ALBUM_PEAK" -> albumPeak = ReplayGainMath.parsePeak(value) ?: albumPeak
            "R128_TRACK_GAIN" -> r128Track = ReplayGainMath.parseR128Gain(value) ?: r128Track
            "R128_ALBUM_GAIN" -> r128Album = ReplayGainMath.parseR128Gain(value) ?: r128Album
        }
    }

    fun build(): ReplayGainTags? {
        val result = ReplayGainTags(
            trackGainDb = trackGain ?: r128Track,
            albumGainDb = albumGain ?: r128Album,
            trackPeak = trackPeak,
            albumPeak = albumPeak
        )

        return if (result.isEmpty) null else result
    }
}

/**
 * Читает теги ReplayGain из ID3v2 (MP3 и др.), APEv2 (MP3Gain), FLAC, Ogg Vorbis/Opus и MP4/M4A.
 * Обложки и прочие большие блоки пропускаются без чтения. Без Android, тесты `ReplayGainTagReaderTest`.
 */
internal object ReplayGainTagReader {
    private const val MAX_BLOCK = 8 * 1024 * 1024

    fun read(source: RandomSource): ReplayGainTags? {
        val head = source.readFully(0, 12) ?: return null

        val found = try {
            when {
                startsWith(head, "ID3") -> readId3(source)
                startsWith(head, "fLaC") -> readFlac(source)
                startsWith(head, "OggS") -> readOgg(source)
                startsWith(head, "ftyp", 4) -> readMp4(source)
                else -> null
            }
        } catch (_: Exception) {
            null
        }

        if (found != null) return found

        // MP3Gain и foobar2000 пишут теги APEv2 в конец файла.
        return try {
            readApe(source)
        } catch (_: Exception) {
            null
        }
    }

    // ---------- ID3v2 ----------

    private fun readId3(src: RandomSource): ReplayGainTags? {
        val header = src.readFully(0, 10) ?: return null
        val major = header[3].toInt()

        if (major !in 2..4) return null

        val flags = header[5].toInt()
        val end = 10L + synchsafe(header, 6)
        var pos = 10L

        if (major >= 3 && (flags and 0x40) != 0) {
            val ext = src.readFully(pos, 4) ?: return null

            pos += if (major == 4) synchsafe(ext, 0).toLong() else be32(ext, 0) + 4L
        }

        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10
        val collector = TagCollector()

        while (pos + headerLength <= end) {
            val fh = src.readFully(pos, headerLength) ?: break

            if (fh[0].toInt() == 0) break

            val id = ascii(fh, 0, idLength)
            val size = when (major) {
                2 -> ((fh[3].toInt() and 0xFF) shl 16) or ((fh[4].toInt() and 0xFF) shl 8) or (fh[5].toInt() and 0xFF)
                3 -> be32(fh, 4)
                else -> synchsafe(fh, 4)
            }

            if (size <= 0 || pos + headerLength + size > end) break

            if ((id == "TXXX" || id == "TXX") && size <= 4096) {
                src.readFully(pos + headerLength, size)?.let { parseTxxx(it, collector) }
            }

            pos += headerLength + size
        }

        return collector.build()
    }

    private fun charsetOf(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun parseTxxx(body: ByteArray, collector: TagCollector) {
        if (body.size < 2) return

        val encoding = body[0].toInt()
        val wide = encoding == 1 || encoding == 2
        var end = 1

        // Описание заканчивается нулём (для UTF-16 — парой нулей на чётной границе).
        if (wide) {
            while (end + 1 < body.size && !(body[end].toInt() == 0 && body[end + 1].toInt() == 0)) end += 2
        } else {
            while (end < body.size && body[end].toInt() != 0) end++
        }

        if (end >= body.size) return

        val charset = charsetOf(encoding)
        val description = String(body, 1, end - 1, charset)
        val valueStart = end + if (wide) 2 else 1

        if (valueStart > body.size) return

        val value = String(body, valueStart, body.size - valueStart, charset).trimEnd('\u0000')

        collector.put(description, value)
    }

    // ---------- Vorbis-комментарии (FLAC, Ogg) ----------

    private fun parseVorbisComment(buf: ByteArray, offset: Int, collector: TagCollector) {
        var p = offset

        if (p + 4 > buf.size) return

        val vendor = le32(buf, p)

        if (vendor < 0) return

        p += 4 + vendor

        if (p + 4 > buf.size) return

        val count = le32(buf, p)

        p += 4

        for (i in 0 until count) {
            if (p + 4 > buf.size) return

            val length = le32(buf, p)

            p += 4

            if (length < 0 || p + length > buf.size) return

            // Встроенные картинки (METADATA_BLOCK_PICTURE) не декодируем.
            if (length <= 4096) {
                val entry = String(buf, p, length, Charsets.UTF_8)
                val eq = entry.indexOf('=')

                if (eq > 0) collector.put(entry.substring(0, eq), entry.substring(eq + 1))
            }

            p += length
        }
    }

    private fun readFlac(src: RandomSource): ReplayGainTags? {
        var pos = 4L

        while (true) {
            val bh = src.readFully(pos, 4) ?: return null
            val last = (bh[0].toInt() and 0x80) != 0
            val type = bh[0].toInt() and 0x7F
            val length = ((bh[1].toInt() and 0xFF) shl 16) or ((bh[2].toInt() and 0xFF) shl 8) or (bh[3].toInt() and 0xFF)

            if (type == 4 && length <= MAX_BLOCK) {
                val body = src.readFully(pos + 4, length) ?: return null
                val collector = TagCollector()

                parseVorbisComment(body, 0, collector)

                return collector.build()
            }

            if (last) return null

            pos += 4L + length
        }
    }

    private fun readOgg(src: RandomSource): ReplayGainTags? {
        var pos = 0L
        var packetIndex = 0
        var opus = false
        val current = ByteArrayOutputStream()
        var pages = 0

        while (pages < 2000) {
            val header = src.readFully(pos, 27) ?: return null

            if (!startsWith(header, "OggS")) return null

            val segments = header[26].toInt() and 0xFF
            val table = src.readFully(pos + 27, segments) ?: return null
            var bodyPos = pos + 27 + segments

            for (segment in table) {
                val length = segment.toInt() and 0xFF

                if (packetIndex <= 1) {
                    val chunk = src.readFully(bodyPos, length) ?: return null

                    current.write(chunk)

                    if (current.size() > MAX_BLOCK) return null
                }

                bodyPos += length

                if (length < 255) {
                    val packet = current.toByteArray()

                    if (packetIndex == 0) {
                        opus = startsWith(packet, "OpusHead")

                        if (!opus && !(packet.isNotEmpty() && packet[0].toInt() == 1 && startsWith(packet, "vorbis", 1))) {
                            return null
                        }

                        current.reset()
                    } else if (packetIndex == 1) {
                        val collector = TagCollector()

                        parseVorbisComment(packet, if (opus) 8 else 7, collector)

                        return collector.build()
                    }

                    packetIndex++
                }
            }

            pos = bodyPos
            pages++
        }

        return null
    }

    // ---------- MP4 / M4A ----------

    private class Atom(val type: String, val contentStart: Long, val end: Long)

    private fun atoms(src: RandomSource, start: Long, end: Long): Sequence<Atom> = sequence {
        var pos = start

        while (pos + 8 <= end) {
            val h = src.readFully(pos, 8) ?: break
            var size = be32(h, 0).toLong() and 0xFFFFFFFFL
            var headerLength = 8

            if (size == 1L) {
                val ext = src.readFully(pos + 8, 8) ?: break

                size = (be32(ext, 0).toLong() shl 32) or (be32(ext, 4).toLong() and 0xFFFFFFFFL)
                headerLength = 16
            } else if (size == 0L) {
                size = end - pos
            }

            if (size < headerLength || pos + size > end) break

            yield(Atom(ascii(h, 4, 4), pos + headerLength, pos + size))

            pos += size
        }
    }

    private fun readMp4(src: RandomSource): ReplayGainTags? {
        val moov = atoms(src, 0, src.length).firstOrNull { it.type == "moov" } ?: return null
        val udta = atoms(src, moov.contentStart, moov.end).firstOrNull { it.type == "udta" } ?: return null
        val meta = atoms(src, udta.contentStart, udta.end).firstOrNull { it.type == "meta" } ?: return null
        // meta — «полный» атом: перед вложенными идут 4 байта версии и флагов.
        val ilst = atoms(src, meta.contentStart + 4, meta.end).firstOrNull { it.type == "ilst" } ?: return null
        val collector = TagCollector()

        for (item in atoms(src, ilst.contentStart, ilst.end)) {
            if (item.type != "----") continue

            var name: String? = null
            var value: String? = null

            for (child in atoms(src, item.contentStart, item.end)) {
                val size = (child.end - child.contentStart).toInt()

                if (size <= 4 || size > 4096) continue

                val bytes = src.readFully(child.contentStart, size) ?: continue

                when (child.type) {
                    "name" -> name = String(bytes, 4, size - 4, Charsets.UTF_8)
                    "data" -> if (size > 8) value = String(bytes, 8, size - 8, Charsets.UTF_8)
                }
            }

            if (name != null && value != null) collector.put(name, value)
        }

        return collector.build()
    }

    // ---------- APEv2 ----------

    private fun readApe(src: RandomSource): ReplayGainTags? {
        val length = src.length

        // Футер APE стоит в самом конце файла или перед 128-байтным ID3v1.
        for (footerPos in longArrayOf(length - 32, length - 160)) {
            if (footerPos < 0) continue

            val footer = src.readFully(footerPos, 32) ?: continue

            if (!startsWith(footer, "APETAGEX")) continue

            val size = le32(footer, 12)
            val count = le32(footer, 16)

            if (size < 32 || size > MAX_BLOCK) continue

            val data = src.readFully(footerPos + 32 - size, size - 32) ?: continue
            val collector = TagCollector()
            var p = 0

            for (i in 0 until count) {
                if (p + 8 > data.size) break

                val valueSize = le32(data, p)

                p += 8

                var keyEnd = p

                while (keyEnd < data.size && data[keyEnd].toInt() != 0) keyEnd++

                if (keyEnd >= data.size || valueSize < 0 || keyEnd + 1 + valueSize > data.size) break

                val key = String(data, p, keyEnd - p, Charsets.ISO_8859_1)

                if (valueSize <= 4096) collector.put(key, String(data, keyEnd + 1, valueSize, Charsets.UTF_8))

                p = keyEnd + 1 + valueSize
            }

            collector.build()?.let { return it }
        }

        return null
    }
}
