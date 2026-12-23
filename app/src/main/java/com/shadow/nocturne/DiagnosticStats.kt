package com.shadow.nocturne

import java.util.Locale

/*
 * Вспомогательные структуры для сбора диагностических данных. Без зависимостей от Android,
 * поэтому покрываются обычными модульными тестами (DiagnosticStatsTest).
 */

/** Кольцевой буфер последних значений для процентилей. Потокобезопасен. */
internal class SampleRing(private val capacity: Int = 512) {
    private val values = LongArray(capacity)
    private var next = 0
    private var size = 0

    @Synchronized
    fun add(value: Long) {
        values[next] = value
        next = (next + 1) % capacity
        if (size < capacity) size++
    }

    /** Порядок значений не важен: буфер используется только для процентилей. */
    @Synchronized
    fun snapshot(): List<Long> = List(size) { values[it] }

    @Synchronized
    fun clear() {
        next = 0
        size = 0
    }
}

/** Журнал последних событий (жизненный цикл, память, плеер, смена экрана). Потокобезопасен. */
internal class EventLog(private val capacity: Int = 300) {
    class Entry(val wallMs: Long, val text: String)

    private val entries = java.util.ArrayDeque<Entry>()

    @Synchronized
    fun add(wallMs: Long, text: String) {
        if (entries.size >= capacity) entries.pollFirst()
        entries.addLast(Entry(wallMs, text))
    }

    @Synchronized
    fun snapshot(): List<Entry> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

/** Подпись стека: первые кадры, по которым одинаковые места блокировок складываются в одну строку. */
internal fun stackSignature(frames: List<String>, maxFrames: Int = 10): String =
    frames.take(maxFrames).joinToString("\n")

/** Первый кадр стека из кода приложения: именно он показывает, какая функция блокирует поток. */
internal fun firstAppFrame(frames: List<String>, prefix: String = "com.shadow.nocturne"): String? =
    frames.firstOrNull { it.startsWith(prefix) }

/** Счётчик одинаковых стеков главного потока, пойманных сторожем во время блокировок. */
internal class StackAggregator {
    private val counts = HashMap<String, Int>()
    private var total = 0

    @Synchronized
    fun add(signature: String) {
        counts[signature] = (counts[signature] ?: 0) + 1
        total++
    }

    @Synchronized
    fun top(limit: Int): List<Pair<String, Int>> =
        counts.entries.map { it.key to it.value }.sortedByDescending { it.second }.take(limit)

    @Synchronized
    fun samples(): Int = total

    @Synchronized
    fun clear() {
        counts.clear()
        total = 0
    }
}

/** Загрузка одного потока процессора: тики из /proc/self/task/<tid>/stat (utime + stime). */
internal class ThreadCpu(val tid: Int, val name: String, val ticks: Long)

internal class ThreadDelta(val name: String, val ticks: Long)

/**
 * Разбирает строку stat потока. Имя потока стоит в скобках и может содержать пробелы и скобки,
 * поэтому закрывающая скобка ищется с конца. После неё: состояние, ppid, ... utime — 12-е поле, stime — 13-е.
 */
internal fun parseThreadStat(tid: Int, line: String): ThreadCpu? {
    val open = line.indexOf('(')
    val close = line.lastIndexOf(')')

    if (open < 0 || close < open) return null

    val rest = line.substring(close + 1).trim().split(' ')
    val utime = rest.getOrNull(11)?.toLongOrNull() ?: return null
    val stime = rest.getOrNull(12)?.toLongOrNull() ?: return null

    return ThreadCpu(tid, line.substring(open + 1, close), utime + stime)
}

/** Самые «горячие» потоки за интервал: разница тиков относительно базовой точки (tid -> тики). */
internal fun topThreadDeltas(before: Map<Int, Long>, after: List<ThreadCpu>, limit: Int): List<ThreadDelta> =
    after.map { ThreadDelta(it.name, it.ticks - (before[it.tid] ?: 0L)) }
        .filter { it.ticks > 0L }
        .sortedByDescending { it.ticks }
        .take(limit)

/** Разбор /proc/meminfo: имя поля -> значение в КБ. */
internal fun parseMeminfo(text: String): Map<String, Long> {
    val result = HashMap<String, Long>()

    text.lineSequence().forEach { line ->
        val colon = line.indexOf(':')

        if (colon <= 0) return@forEach

        val value = line.substring(colon + 1).trim().split(' ', '\t')
            .firstOrNull { it.isNotEmpty() }
            ?.toLongOrNull()
            ?: return@forEach

        result[line.substring(0, colon).trim()] = value
    }

    return result
}

/** Группа потоков по имени: «pool-3-thread-2» и «pool-4-thread-1» считаются одной группой. */
internal fun threadGroupName(name: String): String =
    name.ifBlank { "?" }.replace(Regex("\\d+"), "N")

/** Название уровня onTrimMemory. */
internal fun trimLevelName(level: Int): String = when {
    level >= 80 -> "COMPLETE (80): процесс следующий на выгрузку"
    level >= 60 -> "MODERATE (60)"
    level >= 40 -> "BACKGROUND (40)"
    level >= 20 -> "UI_HIDDEN (20): интерфейс скрыт"
    level >= 15 -> "RUNNING_CRITICAL (15): памяти критически мало"
    level >= 10 -> "RUNNING_LOW (10): памяти мало"
    level >= 5 -> "RUNNING_MODERATE (5)"
    else -> "уровень $level"
}

/** Сборка мусора ART из журнала: вид, самая длинная пауза и общая длительность, мс. */
internal class GcLogEvent(val kind: String, val worstPauseMs: Double, val totalMs: Double)

private fun durationToMs(token: String): Double? {
    val text = token.trim()

    return when {
        text.endsWith("us") -> text.removeSuffix("us").toDoubleOrNull()?.div(1000.0)
        text.endsWith("ms") -> text.removeSuffix("ms").toDoubleOrNull()
        text.endsWith("s") -> text.removeSuffix("s").toDoubleOrNull()?.times(1000.0)
        else -> null
    }
}

/**
 * Разбирает строку вида «... Background concurrent copying GC freed 123(4MB) AllocSpace objects, ...,
 * paused 140us,12us total 25.5ms». Возвращает null, если это не запись о сборке мусора.
 */
internal fun parseGcLogLine(line: String): GcLogEvent? {
    val marker = "GC freed"
    val at = line.indexOf(marker)

    if (at < 0) return null

    val kind = line.substring(0, at).substringAfterLast(": ").trim().ifBlank { "?" }
    val pausedAt = line.indexOf("paused ")
    val totalAt = line.indexOf(" total ")

    val worstPause = if (pausedAt >= 0) {
        val end = if (totalAt > pausedAt) totalAt else line.length

        line.substring(pausedAt + "paused ".length, end)
            .split(',')
            .mapNotNull { durationToMs(it) }
            .maxOrNull() ?: 0.0
    } else {
        0.0
    }

    val total = if (totalAt >= 0) {
        durationToMs(line.substring(totalAt + " total ".length).takeWhile { !it.isWhitespace() }) ?: 0.0
    } else {
        0.0
    }

    return GcLogEvent(kind, worstPause, total)
}

/** MIME из MediaStore -> тип кодека, по которому ищется декодер в MediaCodecList. */
internal fun decoderMimeFor(mime: String): String {
    val value = mime.lowercase(Locale.ROOT)

    return when (value) {
        "audio/mp4", "audio/aac", "audio/x-m4a", "audio/aacp", "audio/3gpp2", "audio/x-aac", "audio/m4a" -> "audio/mp4a-latm"
        "audio/x-wav", "audio/wav", "audio/wave", "audio/vnd.wave" -> "audio/raw"
        "audio/x-flac" -> "audio/flac"
        "audio/x-ms-wma", "audio/wma" -> "audio/x-ms-wma"
        "audio/ogg", "application/ogg", "audio/x-ogg" -> "audio/vorbis"
        else -> value
    }
}

/** Состав библиотеки по форматам, размерам и битрейтам. */
internal class FormatStats {
    class Group {
        var count = 0
        var bytes = 0L
    }

    val byMime = HashMap<String, Group>()
    val bitrateBuckets = LongArray(BITRATE_LABELS.size)

    var count = 0
        private set
    var totalBytes = 0L
        private set
    var maxBytes = 0L
        private set
    var largeFiles = 0
        private set
    var noBitrate = 0
        private set

    fun add(mime: String?, bytes: Long, bitrateBps: Long) {
        count++
        totalBytes += bytes
        if (bytes > maxBytes) maxBytes = bytes
        if (bytes >= LARGE_FILE_BYTES) largeFiles++

        val group = byMime.getOrPut(mime?.lowercase(Locale.ROOT) ?: "?") { Group() }

        group.count++
        group.bytes += bytes

        if (bitrateBps <= 0L) {
            noBitrate++
        } else {
            bitrateBuckets[bitrateBucket(bitrateBps / 1000L)]++
        }
    }

    companion object {
        const val LARGE_FILE_BYTES = 100L * 1_048_576L

        val BITRATE_LABELS = listOf("≤128", "129–192", "193–256", "257–320", "321–999", "≥1000 (lossless)")

        fun bitrateBucket(kbps: Long): Int = when {
            kbps <= 128L -> 0
            kbps <= 192L -> 1
            kbps <= 256L -> 2
            kbps <= 320L -> 3
            kbps < 1000L -> 4
            else -> 5
        }
    }
}

/** Счётчики событий воспроизведения (ведутся в сервисе, читаются диагностикой). Потокобезопасны. */
internal class PlaybackCounters {
    private val lock = Any()
    private val formats = HashMap<String, Int>()
    private val errorNames = HashMap<String, Int>()
    private val decoders = HashMap<String, Int>()
    private val transitionReasons = HashMap<String, Int>()

    val bufferingMs = SampleRing(128)
    val decoderInitMs = SampleRing(128)

    private var underruns = 0
    private var worstUnderrunMs = 0L
    private var rebuffers = 0
    private var errors = 0
    private var transitions = 0

    fun onUnderrun(elapsedSinceLastFeedMs: Long) {
        synchronized(lock) {
            underruns++
            if (elapsedSinceLastFeedMs > worstUnderrunMs) worstUnderrunMs = elapsedSinceLastFeedMs
        }
    }

    fun onRebuffer() {
        synchronized(lock) { rebuffers++ }
    }

    fun onError(name: String) {
        synchronized(lock) {
            errors++
            errorNames[name] = (errorNames[name] ?: 0) + 1
        }
    }

    fun onTransition(reason: String) {
        synchronized(lock) {
            transitions++
            transitionReasons[reason] = (transitionReasons[reason] ?: 0) + 1
        }
    }

    fun onFormat(label: String) {
        synchronized(lock) { formats[label] = (formats[label] ?: 0) + 1 }
    }

    fun onDecoder(name: String, initMs: Long) {
        decoderInitMs.add(initMs)
        synchronized(lock) { decoders[name] = (decoders[name] ?: 0) + 1 }
    }

    val errorCount: Int get() = synchronized(lock) { errors }
    val underrunCount: Int get() = synchronized(lock) { underruns }

    fun lines(): List<String> {
        val result = mutableListOf<String>()
        val buffering = bufferingMs.snapshot()
        val init = decoderInitMs.snapshot()

        synchronized(lock) {
            result += "Переходов между треками: $transitions" +
                    if (transitionReasons.isEmpty()) "" else " (${transitionReasons.entries.joinToString { "${it.key}: ${it.value}" }})"
            result += "Повторных буферизаций во время игры: $rebuffers"
            result += "Нехватка аудиоданных (underrun): $underruns" +
                    if (underruns > 0) ", худшая пауза подачи $worstUnderrunMs мс" else ""
            result += "Ошибок плеера: $errors" +
                    if (errorNames.isEmpty()) "" else " (${errorNames.entries.joinToString { "${it.key}: ${it.value}" }})"

            if (formats.isNotEmpty()) {
                result += "Форматы воспроизведённого аудио:"
                formats.entries.sortedByDescending { it.value }.take(8).forEach { result += "  ${it.key}: ${it.value}" }
            }

            if (decoders.isNotEmpty()) {
                result += "Использованные декодеры: ${decoders.entries.sortedByDescending { it.value }.joinToString { "${it.key} ×${it.value}" }}"
            }
        }

        if (buffering.isNotEmpty()) {
            result += String.format(
                Locale.ROOT,
                "Буферизация до готовности трека: среднее %.0f / p95 %d / максимум %d мс (%d замеров)",
                buffering.average(), percentile(buffering, 95.0), buffering.max(), buffering.size
            )
        }

        if (init.isNotEmpty()) {
            result += String.format(
                Locale.ROOT,
                "Инициализация декодера: среднее %.0f / p95 %d / максимум %d мс (%d замеров)",
                init.average(), percentile(init, 95.0), init.max(), init.size
            )
        }

        return result
    }
}
