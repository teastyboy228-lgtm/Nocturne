package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class ReplayGainTagReaderTest {
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())

    private fun synchsafe(v: Int) = byteArrayOf(((v shr 21) and 0x7F).toByte(), ((v shr 14) and 0x7F).toByte(), ((v shr 7) and 0x7F).toByte(), (v and 0x7F).toByte())

    private fun bytes(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()

        parts.forEach { out.write(it) }

        return out.toByteArray()
    }

    private fun read(data: ByteArray) = ReplayGainTagReader.read(BytesSource(data))

    // ---------- ID3v2 ----------

    private fun txxx(description: String, value: String): ByteArray {
        val body = bytes(byteArrayOf(0), description.toByteArray(Charsets.ISO_8859_1), byteArrayOf(0), value.toByteArray(Charsets.ISO_8859_1))

        return bytes("TXXX".toByteArray(), be32(body.size), byteArrayOf(0, 0), body)
    }

    private fun id3(vararg frames: ByteArray): ByteArray {
        val body = bytes(*frames, ByteArray(20))

        return bytes("ID3".toByteArray(), byteArrayOf(3, 0, 0), synchsafe(body.size), body, ByteArray(64))
    }

    @Test
    fun readsId3TxxxFrames() {
        val tags = read(
            id3(
                txxx("REPLAYGAIN_TRACK_GAIN", "-6.54 dB"),
                txxx("REPLAYGAIN_TRACK_PEAK", "0.987654"),
                txxx("replaygain_album_gain", "-8.10 dB")
            )
        )!!

        assertEquals(-6.54f, tags.trackGainDb!!, 0.001f)
        assertEquals(-8.10f, tags.albumGainDb!!, 0.001f)
        assertEquals(0.987654f, tags.trackPeak!!, 0.00001f)
    }

    @Test
    fun id3WithoutReplayGainGivesNothing() {
        assertNull(read(id3(txxx("MOOD", "happy"))))
    }

    @Test
    fun skipsLargeFramesWithoutReadingThem() {
        val cover = bytes("APIC".toByteArray(), be32(200_000), byteArrayOf(0, 0), ByteArray(200_000))
        val tags = read(id3(cover, txxx("REPLAYGAIN_TRACK_GAIN", "-3.00 dB")))!!

        assertEquals(-3f, tags.trackGainDb!!, 0.001f)
    }

    // ---------- FLAC и Ogg ----------

    private fun vorbisComment(vararg entries: String): ByteArray {
        val vendor = "test".toByteArray()
        val out = ByteArrayOutputStream()

        out.write(le32(vendor.size))
        out.write(vendor)
        out.write(le32(entries.size))
        entries.forEach {
            val b = it.toByteArray(Charsets.UTF_8)

            out.write(le32(b.size))
            out.write(b)
        }

        return out.toByteArray()
    }

    @Test
    fun readsFlacVorbisComment() {
        val streamInfo = ByteArray(34)
        val comment = vorbisComment("TITLE=Song", "REPLAYGAIN_TRACK_GAIN=-7.25 dB", "REPLAYGAIN_TRACK_PEAK=0.95")
        val flac = bytes(
            "fLaC".toByteArray(),
            byteArrayOf(0x00, 0, 0, 34), streamInfo,
            byteArrayOf(0x84.toByte(), (comment.size shr 16).toByte(), (comment.size shr 8).toByte(), comment.size.toByte()), comment,
            ByteArray(100)
        )
        val tags = read(flac)!!

        assertEquals(-7.25f, tags.trackGainDb!!, 0.001f)
        assertEquals(0.95f, tags.trackPeak!!, 0.0001f)
    }

    private fun oggPage(packet: ByteArray): ByteArray {
        val segments = ArrayList<Int>()
        var left = packet.size

        while (left >= 255) {
            segments.add(255)
            left -= 255
        }

        segments.add(left)

        return bytes(
            "OggS".toByteArray(), byteArrayOf(0, 0), ByteArray(8), ByteArray(4), ByteArray(4), ByteArray(4),
            byteArrayOf(segments.size.toByte()), ByteArray(segments.size) { segments[it].toByte() }, packet
        )
    }

    @Test
    fun readsOggVorbisComment() {
        val idHeader = bytes(byteArrayOf(1), "vorbis".toByteArray(), ByteArray(23))
        val commentHeader = bytes(byteArrayOf(3), "vorbis".toByteArray(), vorbisComment("REPLAYGAIN_ALBUM_GAIN=-5.5 dB"), byteArrayOf(1))
        val tags = read(bytes(oggPage(idHeader), oggPage(commentHeader)))!!

        assertEquals(-5.5f, tags.albumGainDb!!, 0.001f)
    }

    @Test
    fun readsOpusR128Gain() {
        val head = bytes("OpusHead".toByteArray(), ByteArray(11))
        val tagsPacket = bytes("OpusTags".toByteArray(), vorbisComment("R128_TRACK_GAIN=-512"))
        val tags = read(bytes(oggPage(head), oggPage(tagsPacket)))!!

        assertEquals(3f, tags.trackGainDb!!, 0.001f)
    }

    @Test
    fun readsOggPacketSpanningSegments() {
        // Комментарий длиннее 255 байт занимает несколько сегментов.
        val filler = "COMMENT=" + "x".repeat(600)
        val idHeader = bytes(byteArrayOf(1), "vorbis".toByteArray(), ByteArray(23))
        val commentHeader = bytes(byteArrayOf(3), "vorbis".toByteArray(), vorbisComment(filler, "REPLAYGAIN_TRACK_GAIN=-2.0 dB"), byteArrayOf(1))
        val tags = read(bytes(oggPage(idHeader), oggPage(commentHeader)))!!

        assertEquals(-2f, tags.trackGainDb!!, 0.001f)
    }

    // ---------- MP4 ----------

    private fun atom(type: String, vararg payload: ByteArray): ByteArray {
        val body = bytes(*payload)

        return bytes(be32(8 + body.size), type.toByteArray(), body)
    }

    @Test
    fun readsMp4FreeformAtoms() {
        val item = atom(
            "----",
            atom("mean", ByteArray(4), "com.apple.iTunes".toByteArray()),
            atom("name", ByteArray(4), "replaygain_track_gain".toByteArray()),
            atom("data", byteArrayOf(0, 0, 0, 1), ByteArray(4), "-7.50 dB".toByteArray())
        )
        val file = bytes(
            atom("ftyp", "M4A ".toByteArray(), ByteArray(4)),
            atom("moov", atom("udta", atom("meta", ByteArray(4), atom("ilst", item)))),
            atom("mdat", ByteArray(50))
        )
        val tags = read(file)!!

        assertEquals(-7.5f, tags.trackGainDb!!, 0.001f)
    }

    // ---------- APEv2 ----------

    private fun apeItem(key: String, value: String): ByteArray {
        val v = value.toByteArray()

        return bytes(le32(v.size), le32(0), key.toByteArray(), byteArrayOf(0), v)
    }

    @Test
    fun readsApeTagAtTheEndOfFile() {
        val items = bytes(apeItem("REPLAYGAIN_TRACK_GAIN", "-4.20 dB"), apeItem("REPLAYGAIN_TRACK_PEAK", "0.8"))
        val footer = bytes("APETAGEX".toByteArray(), le32(2000), le32(items.size + 32), le32(2), le32(0), ByteArray(8))
        val file = bytes(ByteArray(500) { 0x55 }, items, footer)
        val tags = read(file)!!

        assertEquals(-4.2f, tags.trackGainDb!!, 0.001f)
        assertEquals(0.8f, tags.trackPeak!!, 0.0001f)
    }

    // ---------- Прочее ----------

    @Test
    fun unknownDataAndTruncatedFilesAreHandled() {
        assertNull(read(ByteArray(0)))
        assertNull(read(ByteArray(100) { 7 }))
        assertNull(read("ID3".toByteArray()))
        assertNull(read(bytes("fLaC".toByteArray(), byteArrayOf(0x84.toByte(), 0, 1, 0))))
        assertNull(read(bytes("OggS".toByteArray(), ByteArray(10))))
    }
}
