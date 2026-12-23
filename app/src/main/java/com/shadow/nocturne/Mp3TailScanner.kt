package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Находит, насколько раньше «конца по длительности» mp3 реально заканчивается звук.
 *
 * У mp3 без заголовка Xing/Info плеер считает длительность по размеру файла и битрейту первого кадра.
 * Если после последнего аудиокадра лежат теги или обложка, длительность завышена на 2–5 секунд: основной
 * плеер доходит до конца данных посреди кривой кроссфейда, и уходящий трек обрывается. Раньше эта разница
 * узнавалась только после первого обрыва (см. [TrackTails]); сканер определяет её заранее, читая только
 * начало и последние 2 МБ файла.
 *
 * Принцип: аудио — это цепочка подряд идущих кадров с корректными заголовками. Конец последней цепочки в
 * хвосте файла и есть реальный конец звука; всё после него (ID3v1, APE, обложка) звуком не является.
 */
internal object Mp3TailScanner {
    /** Минимальное число подряд идущих кадров, чтобы считать цепочку аудио, а не случайным совпадением. */
    private const val MIN_CHAIN = 4

    /** Сколько кадров с начала файла проверяется на постоянный битрейт. */
    private const val CBR_PROBE_FRAMES = 8

    private const val HEAD_WINDOW = 64 * 1024
    private const val TAIL_WINDOW = 2 * 1024 * 1024

    private const val MIN_TAIL_MS = 250L
    private const val MAX_TAIL_MS = 10_000L

    private val BITRATES_MPEG1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val BITRATES_MPEG2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private val SAMPLE_RATES_MPEG1 = intArrayOf(44_100, 48_000, 32_000)
    private val SAMPLE_RATES_MPEG2 = intArrayOf(22_050, 24_000, 16_000)
    private val SAMPLE_RATES_MPEG25 = intArrayOf(11_025, 12_000, 8_000)

    internal class Layout(
        val firstFrame: Long,
        val bitrateBps: Int,
        val hasVbrHeader: Boolean,
        val isConstantBitrate: Boolean
    )

    /**
     * Читает файл и возвращает «хвост» в миллисекундах: 0 — длительность точна (или это не mp3 без заголовка),
     * больше нуля — на столько звук заканчивается раньше длительности [playerDurationMs]; −1 — файл прочитать не удалось.
     */
    fun scan(context: Context, uri: Uri, playerDurationMs: Long): Long {
        return try {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return -1L

            descriptor.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { stream ->
                    analyze(stream.channel, playerDurationMs)
                }
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun analyze(channel: FileChannel, playerDurationMs: Long): Long {
        val size = channel.size()

        if (size < 8_192L) return 0L

        // Тег ID3v2 в начале: кадры ищутся после него.
        val prefix = readAt(channel, 0L, 10)
        var start = 0L

        if (prefix.size == 10 && prefix[0] == 'I'.code.toByte() && prefix[1] == 'D'.code.toByte() && prefix[2] == '3'.code.toByte()) {
            start = id3v2Size(prefix)
        }

        if (start >= size) return 0L

        val head = readAt(channel, start, minOf(HEAD_WINDOW.toLong(), size - start).toInt())
        val layout = parseFirstFrames(head, head.size, start) ?: return 0L

        // С заголовком Xing/VBRI плеер знает длительность точно; у переменного битрейта без него хвост по формуле не посчитать.
        if (layout.hasVbrHeader || !layout.isConstantBitrate) return 0L

        val windowStart = maxOf(layout.firstFrame, size - TAIL_WINDOW)
        val tail = readAt(channel, windowStart, (size - windowStart).toInt())
        val audioEnd = lastAudioEnd(tail, tail.size, windowStart)

        if (audioEnd < 0L) return 0L

        return tailMs(playerDurationMs, layout, audioEnd)
    }

    private fun readAt(channel: FileChannel, position: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        var offset = position

        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, offset)

            if (read <= 0) break

            offset += read
        }

        return buffer.array().copyOf(buffer.position())
    }

    /** Размер тега ID3v2 вместе с заголовком (и нижним колонтитулом, если он есть). */
    internal fun id3v2Size(header: ByteArray): Long {
        val size = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        val footer = if (header[5].toInt() and 0x10 != 0) 10 else 0

        return 10L + size + footer
    }

    /** Длина кадра mp3 (Layer III) в байтах; 0 — по этому смещению нет корректного заголовка. */
    internal fun frameLength(buf: ByteArray, i: Int, len: Int): Int {
        if (i < 0 || i + 4 > len) return 0
        if (buf[i] != 0xFF.toByte()) return 0

        val b1 = buf[i + 1].toInt() and 0xFF
        val b2 = buf[i + 2].toInt() and 0xFF

        if (b1 and 0xE0 != 0xE0) return 0

        val version = (b1 shr 3) and 3
        val layer = (b1 shr 1) and 3

        if (version == 1 || layer != 1) return 0

        val bitrateIndex = (b2 shr 4) and 0xF
        val rateIndex = (b2 shr 2) and 3

        if (bitrateIndex == 0 || bitrateIndex == 15 || rateIndex == 3) return 0

        val mpeg1 = version == 3
        val bitrate = (if (mpeg1) BITRATES_MPEG1[bitrateIndex] else BITRATES_MPEG2[bitrateIndex]) * 1_000
        val sampleRate = when (version) {
            3 -> SAMPLE_RATES_MPEG1[rateIndex]
            2 -> SAMPLE_RATES_MPEG2[rateIndex]
            else -> SAMPLE_RATES_MPEG25[rateIndex]
        }
        val padding = (b2 shr 1) and 1

        return (if (mpeg1) 144 else 72) * bitrate / sampleRate + padding
    }

    /** Версия, слой и частота кадра: у кадров одной записи они совпадают. */
    private fun signature(buf: ByteArray, i: Int): Int =
        ((buf[i + 1].toInt() and 0x1E) shl 4) or ((buf[i + 2].toInt() shr 2) and 3)

    private fun bitrateBps(buf: ByteArray, i: Int): Int {
        val b1 = buf[i + 1].toInt() and 0xFF
        val index = (buf[i + 2].toInt() shr 4) and 0xF

        return (if ((b1 shr 3) and 3 == 3) BITRATES_MPEG1[index] else BITRATES_MPEG2[index]) * 1_000
    }

    /** Находит первую цепочку кадров в [buf] и описывает запись; null — это не mp3 (или кадров не нашлось). */
    internal fun parseFirstFrames(buf: ByteArray, len: Int, base: Long): Layout? {
        var i = 0

        while (i < len - 4) {
            if (frameLength(buf, i, len) == 0) {
                i++
                continue
            }

            val sig = signature(buf, i)
            val bitrate = bitrateBps(buf, i)
            var pos = i
            var count = 0
            var constant = true

            while (count < CBR_PROBE_FRAMES) {
                val frame = frameLength(buf, pos, len)

                if (frame == 0 || signature(buf, pos) != sig) break

                if (bitrateBps(buf, pos) != bitrate) constant = false

                count++
                pos += frame
            }

            if (count < MIN_CHAIN) {
                i++
                continue
            }

            return Layout(
                firstFrame = base + i,
                bitrateBps = bitrate,
                hasVbrHeader = hasVbrHeader(buf, i, len),
                isConstantBitrate = constant
            )
        }

        return null
    }

    /** Первый кадр с меткой Xing/Info (после заголовка и «побочной информации») или VBRI (смещение 36). */
    private fun hasVbrHeader(buf: ByteArray, frameStart: Int, len: Int): Boolean {
        fun matches(at: Int, text: String): Boolean {
            if (at + text.length > len) return false

            return text.indices.all { buf[at + it] == text[it].code.toByte() }
        }

        for (offset in 4..48) {
            if (matches(frameStart + offset, "Xing") || matches(frameStart + offset, "Info")) return true
        }

        return matches(frameStart + 36, "VBRI")
    }

    /**
     * Конец последней цепочки подряд идущих кадров в [buf] (абсолютное смещение в файле), −1 — цепочек нет.
     * Всё после этой точки — теги, обложка или мусор.
     */
    internal fun lastAudioEnd(buf: ByteArray, len: Int, base: Long): Long {
        var i = 0
        var best = -1L

        while (i < len - 4) {
            if (frameLength(buf, i, len) == 0) {
                i++
                continue
            }

            val sig = signature(buf, i)
            var pos = i
            var count = 0
            var end = i

            while (pos + 4 <= len) {
                val frame = frameLength(buf, pos, len)

                if (frame == 0 || signature(buf, pos) != sig) break

                count++
                end = minOf(pos + frame, len)
                pos += frame

                if (pos >= len) break
            }

            if (count >= MIN_CHAIN) {
                best = base + end
                i = maxOf(end, i + 1)
            } else {
                i++
            }
        }

        return best
    }

    /** Насколько звук заканчивается раньше длительности плеера; значения вне 0,25–10 с считаются нулём. */
    internal fun tailMs(playerDurationMs: Long, layout: Layout, audioEnd: Long): Long {
        if (layout.bitrateBps <= 0 || audioEnd <= layout.firstFrame) return 0L

        val audioMs = (audioEnd - layout.firstFrame) * 8_000L / layout.bitrateBps
        val tail = playerDurationMs - audioMs

        return if (tail in MIN_TAIL_MS..MAX_TAIL_MS) tail else 0L
    }
}
