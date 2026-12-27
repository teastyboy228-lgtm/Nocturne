package com.shadow.nocturne

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.sqrt

/**
 * Измеряет края треков (первые 12 с и последние 20 с) программным декодером и запоминает результат.
 * Вызывается с главного потока; декодирование идёт в фоне по одному треку.
 */
internal object TrackEdgeStore {
    private const val PREFS = "nocturne_track_edges"
    private const val HEAD_US = 12_000_000L
    private const val TAIL_US = 20_000_000L
    private const val TIMEOUT_MS = 15_000L

    private val cache = HashMap<String, TrackEdges?>()
    private val pending = HashSet<String>()
    private val executor by lazy { Executors.newSingleThreadExecutor() }
    private val main = Handler(Looper.getMainLooper())

    fun get(context: Context, mediaId: String?): TrackEdges? {
        if (mediaId == null) return null
        if (cache.containsKey(mediaId)) return cache[mediaId]

        val stored = prefs(context).getString(mediaId, null)?.split(',') ?: return null
        val edges = if (stored.size == 4) {
            TrackEdges(
                stored[0].toLongOrNull() ?: 0L,
                stored[1].toLongOrNull() ?: 0L,
                stored[2].toLongOrNull() ?: 0L,
                stored[3] == "1"
            )
        } else {
            null
        }

        cache[mediaId] = edges
        return edges
    }

    /** Измеряет края, если они ещё неизвестны; [onReady] вызывается на главном потоке после измерения. */
    fun request(context: Context, mediaId: String?, uri: Uri?, onReady: () -> Unit = {}) {
        val app = context.applicationContext

        if (mediaId == null || uri == null) return
        if (get(app, mediaId) != null || cache.containsKey(mediaId) || !pending.add(mediaId)) return

        executor.execute {
            val edges = measure(app, uri)

            main.post {
                pending.remove(mediaId)
                // Неудача тоже запоминается (до перезапуска), чтобы не декодировать файл по кругу.
                cache[mediaId] = edges

                if (edges != null) {
                    val value = "${edges.leadMs},${edges.endSilenceMs},${edges.fadeOutMs},${if (edges.hardStart) 1 else 0}"

                    prefs(app).edit().putString(mediaId, value).apply()
                    onReady()
                }
            }
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun measure(context: Context, uri: Uri): TrackEdges? {
        val extractor = MediaExtractor()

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

            val audio = format ?: return null

            if (!audio.containsKey(MediaFormat.KEY_DURATION)) return null

            val totalUs = audio.getLong(MediaFormat.KEY_DURATION)

            // У совсем коротких треков края не режутся.
            if (totalUs < HEAD_US + TAIL_US) return null

            val head = levels(extractor, audio, 0L, HEAD_US) ?: return null
            val tail = levels(extractor, audio, totalUs - TAIL_US, Long.MAX_VALUE) ?: return null

            return TrackEdgesMath.analyze(head.second, tail.second, tail.first, totalUs / 1000L)
        } catch (_: Exception) {
            return null
        } finally {
            try { extractor.release() } catch (_: Exception) { }
        }
    }

    /** Уровни RMS по окнам от [fromUs] до [toUs] и фактическое время начала первого окна, мс. */
    private fun levels(extractor: MediaExtractor, format: MediaFormat, fromUs: Long, toUs: Long): Pair<Long, FloatArray>? {
        extractor.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val codec = LoudnessAnalyzer.createAnalysisDecoder(mime)

        try {
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmFloat = false
            val result = ArrayList<Float>()
            var sum = 0.0
            var count = 0
            var startMs = -1L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS

            while (!outputDone) {
                if (SystemClock.elapsedRealtime() > deadline) return null

                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)

                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        val size = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                        val pts = extractor.sampleTime

                        if (size < 0 || pts >= toUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 10_000L)

                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = codec.outputFormat

                    sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    pcmFloat = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (outIndex >= 0) {
                    val buffer = codec.getOutputBuffer(outIndex)

                    if (buffer != null && info.size > 0 && channels > 0) {
                        if (startMs < 0L) startMs = info.presentationTimeUs / 1000L

                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.order(ByteOrder.nativeOrder())

                        val floats = if (pcmFloat) buffer.asFloatBuffer() else null
                        val shorts = if (pcmFloat) null else buffer.asShortBuffer()
                        val samples = if (pcmFloat) info.size / 4 else info.size / 2
                        val window = (sampleRate * TrackEdgesMath.WINDOW_MS / 1000L).toInt() * channels

                        for (i in 0 until samples) {
                            val value = floats?.get(i) ?: (shorts!!.get(i) / 32768f)

                            sum += (value * value).toDouble()

                            if (++count >= window) {
                                result.add(sqrt(sum / count).toFloat())
                                sum = 0.0
                                count = 0
                            }
                        }
                    }

                    codec.releaseOutputBuffer(outIndex, false)

                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }

            return if (result.isEmpty()) null else startMs.coerceAtLeast(0L) to result.toFloatArray()
        } finally {
            try { codec.stop() } catch (_: Exception) { }
            try { codec.release() } catch (_: Exception) { }
        }
    }
}
