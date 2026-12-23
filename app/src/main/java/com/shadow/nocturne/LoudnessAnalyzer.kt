package com.shadow.nocturne

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.nio.ByteOrder

internal data class LoudnessResult(val lufs: Double, val peak: Float)

/**
 * Измеряет громкость трека: декодирует звук через MediaExtractor и MediaCodec и считает интегральную
 * громкость (см. [LoudnessMeter]). В быстром режиме анализируется фрагмент около 45 с, взятый с 30% трека
 * (для коротких — весь трек), в полном — весь трек. Файл не меняется.
 */
internal object LoudnessAnalyzer {
    private const val SAMPLE_US = 45_000_000L
    private const val LONG_TRACK_US = 90_000_000L
    private const val TIMEOUT_QUICK_MS = 25_000L
    private const val TIMEOUT_FULL_MS = 120_000L

    /**
     * Программный декодер вперёд аппаратных: у аппаратных на слабых чипах мало экземпляров, и анализ громкости
     * отнимал бы декодер у воспроизведения именно в момент смены трека (провал звука на секунды).
     */
    private fun createAnalysisDecoder(mime: String): MediaCodec {
        val software = try {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull {
                !it.isEncoder && it.isSoftwareOnly && it.supportedTypes.any { type -> type.equals(mime, ignoreCase = true) }
            }
        } catch (_: Exception) {
            null
        }

        return if (software != null) {
            try {
                MediaCodec.createByCodecName(software.name)
            } catch (_: Exception) {
                MediaCodec.createDecoderByType(mime)
            }
        } else {
            MediaCodec.createDecoderByType(mime)
        }
    }

    fun analyze(
        context: Context,
        uri: Uri,
        full: Boolean,
        isCancelled: () -> Boolean
    ): LoudnessResult? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)

            var format: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)

                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    extractor.selectTrack(i)
                    format = candidate
                    break
                }
            }

            if (format == null) return null

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val totalUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var startUs = 0L

            if (!full && totalUs > LONG_TRACK_US) {
                startUs = (totalUs * 0.3).toLong()
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val endUs = if (full) Long.MAX_VALUE else startUs + SAMPLE_US
            val decoder = createAnalysisDecoder(mime)

            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmFloat = false
            var meter: LoudnessMeter? = null
            var chunk = FloatArray(0)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + if (full) TIMEOUT_FULL_MS else TIMEOUT_QUICK_MS

            while (!outputDone) {
                if (isCancelled() || SystemClock.elapsedRealtime() > deadline) return null

                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(10_000L)

                    if (inIndex >= 0) {
                        val inBuffer = decoder.getInputBuffer(inIndex)
                        val size = if (inBuffer != null) extractor.readSampleData(inBuffer, 0) else -1
                        val pts = extractor.sampleTime

                        if (size < 0 || pts >= endUs) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(info, 10_000L)

                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = decoder.outputFormat

                    sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    pcmFloat = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    meter = null
                } else if (outIndex >= 0) {
                    val outBuffer = decoder.getOutputBuffer(outIndex)

                    if (outBuffer != null && info.size > 0 && channels > 0) {
                        if (meter == null) meter = LoudnessMeter(sampleRate, channels)

                        outBuffer.position(info.offset)
                        outBuffer.limit(info.offset + info.size)
                        outBuffer.order(ByteOrder.nativeOrder())

                        val samples = if (pcmFloat) info.size / 4 else info.size / 2
                        val frames = samples / channels

                        if (frames > 0) {
                            if (chunk.size < frames * channels) chunk = FloatArray(frames * channels)

                            if (pcmFloat) {
                                val floats = outBuffer.asFloatBuffer()

                                for (i in 0 until frames * channels) chunk[i] = floats.get(i)
                            } else {
                                val shorts = outBuffer.asShortBuffer()

                                for (i in 0 until frames * channels) chunk[i] = shorts.get(i) / 32768f
                            }

                            meter.addInterleaved(chunk, frames, channels)
                        }
                    }

                    decoder.releaseOutputBuffer(outIndex, false)

                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }

            val measured = meter ?: return null
            val lufs = measured.integratedLufs() ?: return null

            return LoudnessResult(lufs, measured.samplePeak)
        } catch (_: Exception) {
            return null
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            try { codec?.release() } catch (_: Exception) { }
            try { extractor.release() } catch (_: Exception) { }
        }
    }
}
