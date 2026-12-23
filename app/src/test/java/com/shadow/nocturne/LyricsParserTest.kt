package com.shadow.nocturne

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsParserTest {
    private val lyrics = "Первая строка\nВторая строка\r\nТретья строка"
    private val expected = "Первая строка\nВторая строка\nТретья строка"

    private fun synchsafe(value: Int) = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )

    private fun beInt(value: Int) = byteArrayOf(
        (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte()
    )

    private fun join(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun frame(id: String, data: ByteArray, version: Int = 3, flags: ByteArray = byteArrayOf(0, 0)): ByteArray {
        val size = if (version == 4) synchsafe(data.size) else beInt(data.size)
        return join(id.toByteArray(Charsets.ISO_8859_1), size, flags, data)
    }

    private fun tag(frames: List<ByteArray>, version: Int = 3, flags: Int = 0, extended: ByteArray = ByteArray(0)): ByteArray {
        val body = join(extended, *frames.toTypedArray(), ByteArray(64))

        return join(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, flags.toByte()), synchsafe(body.size), body)
    }

    private fun uslt(text: String, encoding: Int, language: String = "eng", description: ByteArray = ByteArray(0)): ByteArray {
        val terminator = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)
        val bytes = when (encoding) {
            1 -> join(byteArrayOf(0xFF.toByte(), 0xFE.toByte()), text.toByteArray(Charsets.UTF_16LE))
            2 -> text.toByteArray(Charsets.UTF_16BE)
            3 -> text.toByteArray(Charsets.UTF_8)
            else -> text.toByteArray(Charsets.ISO_8859_1)
        }

        return join(byteArrayOf(encoding.toByte()), language.toByteArray(Charsets.ISO_8859_1), description, terminator, bytes)
    }

    private fun parse(bytes: ByteArray): String? = LyricsParser.parse(ByteArrayInputStream(bytes))

    @Test
    fun standardUtf8FrameWithLanguageIsRead() {
        // Именно эта раскладка (язык «eng», пустое описание) раньше не читалась: текст терялся.
        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 3))))))
    }

    @Test
    fun largeCoverBeforeLyricsIsSkipped() {
        val cover = frame("APIC", join("\u0000image/jpeg\u0000".toByteArray(Charsets.ISO_8859_1), byteArrayOf(3, 0), ByteArray(300_000) { 0xAB.toByte() }))

        assertEquals(expected, parse(tag(listOf(cover, frame("USLT", uslt(lyrics, 3))))))
    }

    @Test
    fun utf16FramesAreRead() {
        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 1))))))
        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 2))))))
    }

    @Test
    fun descriptorIsNotMixedIntoText() {
        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 3, description = "lyr".toByteArray()))))))
    }

    @Test
    fun legacyEncodingFallsBackToWindows1251() {
        val data = join(byteArrayOf(0), "rus".toByteArray(), byteArrayOf(0), lyrics.toByteArray(LyricsParser.WINDOWS_1251))

        assertEquals(expected, parse(tag(listOf(frame("USLT", data)))))
    }

    @Test
    fun legacyEncodingWithUtf8BytesIsRead() {
        val data = join(byteArrayOf(0), "eng".toByteArray(), byteArrayOf(0), lyrics.toByteArray(Charsets.UTF_8))

        assertEquals(expected, parse(tag(listOf(frame("USLT", data)))))
    }

    @Test
    fun version24SizesAndDataLengthIndicatorAreHandled() {
        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 3), 4)), version = 4)))

        val withIndicator = join(byteArrayOf(0, 0, 0, 0x10), uslt(lyrics, 3))

        assertEquals(expected, parse(tag(listOf(frame("USLT", withIndicator, 4, byteArrayOf(0, 1))), version = 4)))
    }

    @Test
    fun unsynchronisedFrameIsRestored() {
        val original = uslt("ÿb\nc", 1)
        val unsynced = ByteArrayOutputStream().also { out ->
            original.forEach { byte ->
                out.write(byte.toInt())
                if (byte == 0xFF.toByte()) out.write(0)
            }
        }.toByteArray()

        assertEquals("ÿb\nc", parse(tag(listOf(frame("USLT", unsynced, 4, byteArrayOf(0, 2))), version = 4)))
    }

    @Test
    fun extendedHeaderIsSkipped() {
        val extended = join(beInt(6), byteArrayOf(0x01, 0x20, 0, 0, 0, 0))

        assertEquals(expected, parse(tag(listOf(frame("USLT", uslt(lyrics, 3))), flags = 0x40, extended = extended)))
    }

    @Test
    fun txxxLyricsIsUsedWhenThereIsNoUslt() {
        val data = join(byteArrayOf(3), "LYRICS".toByteArray(), byteArrayOf(0), lyrics.toByteArray())

        assertEquals(expected, parse(tag(listOf(frame("TXXX", data)))))
    }

    @Test
    fun otherTxxxFieldsAreIgnored() {
        val data = join(byteArrayOf(3), "COMMENT".toByteArray(), byteArrayOf(0), lyrics.toByteArray())

        assertNull(parse(tag(listOf(frame("TXXX", data)))))
    }

    @Test
    fun usltIsPreferredOverTxxx() {
        val txxx = join(byteArrayOf(3), "LYRICS".toByteArray(), byteArrayOf(0), "old".toByteArray())

        assertEquals("new", parse(tag(listOf(frame("TXXX", txxx), frame("USLT", uslt("new", 3))))))
    }

    @Test
    fun syncedLyricsBecomePlainLines() {
        val sylt = join(
            byteArrayOf(3), "eng".toByteArray(), byteArrayOf(2, 1), byteArrayOf(0),
            "Hello".toByteArray(), byteArrayOf(0), beInt(1000),
            "World".toByteArray(), byteArrayOf(0), beInt(2000)
        )

        assertEquals("Hello\nWorld", parse(tag(listOf(frame("SYLT", sylt)))))
    }

    private fun parseSynced(bytes: ByteArray): String? = LyricsParser.parsePreferSynced(ByteArrayInputStream(bytes))

    private fun syltMs() = join(
        byteArrayOf(3), "eng".toByteArray(), byteArrayOf(2, 1), byteArrayOf(0),
        "\nHello".toByteArray(), byteArrayOf(0), beInt(1000),
        "\nWorld".toByteArray(), byteArrayOf(0), beInt(65_430)
    )

    @Test
    fun preferSyncedReturnsSyltWithTimestampsAsLrc() {
        val text = parseSynced(tag(listOf(frame("SYLT", syltMs()))))

        assertEquals("[00:01.00]Hello\n[01:05.43]World", text)
    }

    @Test
    fun preferSyncedPicksSyltOverPlainUslt() {
        val frames = listOf(frame("USLT", uslt("обычный текст", 3)), frame("SYLT", syltMs()))

        assertEquals("[00:01.00]Hello\n[01:05.43]World", parseSynced(tag(frames)))
        // Обычный разбор не меняется: USLT по-прежнему первый.
        assertEquals("обычный текст", parse(tag(frames)))
    }

    @Test
    fun preferSyncedKeepsUsltThatAlreadyHasLrcTags() {
        val lrc = "[00:01.00]Один\n[00:02.00]Два"
        val frames = listOf(frame("USLT", uslt(lrc, 3)), frame("SYLT", syltMs()))

        assertEquals(lrc, parseSynced(tag(frames)))
    }

    @Test
    fun preferSyncedFallsBackToPlainUslt() {
        assertEquals(expected, parseSynced(tag(listOf(frame("USLT", uslt(lyrics, 3))))))
    }

    @Test
    fun missingOrBlankLyricsGiveNull() {
        assertNull(parse(tag(listOf(frame("TIT2", join(byteArrayOf(3), "Title".toByteArray()))))))
        assertNull(parse(tag(listOf(frame("USLT", uslt("  \n ", 3))))))
        assertNull(parse(ByteArray(0)))
    }

    @Test
    fun truncatedTagDoesNotCrash() {
        val full = tag(listOf(frame("APIC", ByteArray(50_000)), frame("USLT", uslt(lyrics, 3))))

        assertNull(parse(full.copyOf(5_000)))
    }

    @Test
    fun vorbisCommentIsReadAsUtf8() {
        val comment = "LYRICS=$lyrics".toByteArray(Charsets.UTF_8)
        val block = join("fLaC".toByteArray(), ByteArray(6), byteArrayOf(comment.size.toByte(), (comment.size shr 8).toByte(), 0, 0), comment)

        assertEquals(expected, parse(block))
    }
}
