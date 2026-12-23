package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

/** Что нужно знать о треке, чтобы определить его громкость. */
internal class LoudnessJob(
    val id: Long,
    val uri: Uri,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    // Ключ альбома для расчёта усиления по альбому; пусто — трек вне альбомов.
    val albumKey: String = ""
)

/**
 * Определение громкости треков для ReplayGain. Один фоновый поток на весь процесс; общий для сервиса
 * (трек, который играет сейчас, и два следующих) и интерфейса (анализ всей библиотеки).
 *
 * Для каждого трека сначала читаются теги ReplayGain из файла; если их нет, громкость измеряется
 * ([LoudnessAnalyzer]) и по ней считается усиление до −18 LUFS. Результаты лежат в [LoudnessStore],
 * повторно трек не обрабатывается, пока не изменится размер файла.
 */
internal object ReplayGainEngine {
    private class Task(val id: Long, val run: () -> Unit)

    private lateinit var appContext: Context
    private var store: LoudnessStore? = null
    private val entries = ConcurrentHashMap<Long, LoudnessEntry>()

    @Volatile
    private var loaded = false

    private val lock = Object()
    private val urgent = ArrayDeque<Task>()
    private val background = ArrayDeque<Task>()
    private val queued = HashSet<Long>()
    private var worker: Thread? = null

    @Volatile
    private var scanCancelled = false

    /** Идёт анализ всей библиотеки. */
    var scanRunning by mutableStateOf(false)
        private set

    var scanDone by mutableIntStateOf(0)
        private set

    var scanTotal by mutableIntStateOf(0)
        private set

    /** Сколько треков уже имеют данные о громкости (теги или анализ). */
    var knownCount by mutableIntStateOf(0)
        private set

    /** Вызывается из фонового потока: id трека, по которому появились данные, или -1, если загружена вся база. */
    @Volatile
    var onUpdated: ((Long) -> Unit)? = null

    fun init(context: Context) {
        if (store != null) return

        appContext = context.applicationContext
        store = LoudnessStore(appContext)
        submit(Task(-2L) {
            val all = store?.loadAll().orEmpty()

            entries.putAll(all)
            knownCount = entries.values.count { it.isResolved }
            loaded = true
            onUpdated?.invoke(-1L)
        }, urgent = true)
    }

    fun tagsFor(id: Long): ReplayGainTags? = entries[id]?.effective()

    fun entryFor(id: Long): LoudnessEntry? = entries[id]

    fun isLoaded(): Boolean = loaded

    private fun submit(task: Task, urgent: Boolean) {
        synchronized(lock) {
            if (task.id >= 0L && !queued.add(task.id)) return

            if (urgent) this.urgent.addLast(task) else background.addLast(task)

            if (worker == null) {
                worker = Thread({ loop() }, "nocturne-loudness").apply {
                    isDaemon = true
                    priority = Thread.MIN_PRIORITY
                    start()
                }
            }

            lock.notifyAll()
        }
    }

    /** Пока возвращает true, анализ библиотеки (не срочные задачи) стоит: например, во время кроссфейда. */
    @Volatile
    var pauseBackgroundWhen: () -> Boolean = { false }

    private fun loop() {
        // Анализ — декодирование всего трека: на слабом процессоре он не должен конкурировать с воспроизведением.
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)

        while (true) {
            var isBackground = false

            val task = synchronized(lock) {
                while (urgent.isEmpty() && background.isEmpty()) lock.wait()

                if (urgent.isNotEmpty()) {
                    urgent.removeFirst()
                } else {
                    isBackground = true
                    background.removeFirst()
                }
            }

            if (isBackground) {
                while (pauseBackgroundWhen()) {
                    try {
                        Thread.sleep(300L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }

            try {
                task.run()
            } catch (_: Exception) {
                // Один плохой файл не должен останавливать очередь.
            } finally {
                synchronized(lock) { queued.remove(task.id) }
            }
        }
    }

    /** Трек, который играет сейчас или скоро начнёт: обрабатывается вне очереди анализа библиотеки. */
    fun request(job: LoudnessJob, analyze: Boolean) {
        if (!loaded) return

        val existing = entries[job.id]

        if (existing != null && existing.isResolved && (job.sizeBytes <= 0L || existing.size == job.sizeBytes)) return

        submit(Task(job.id) { process(job, analyze, forced = false) }, urgent = true)
    }

    /** Анализ всей библиотеки: только треки без данных, в фоне, с остановкой по [cancelScan]. */
    fun startScan(jobs: List<LoudnessJob>, full: Boolean) {
        if (!loaded || scanRunning) return

        val todo = jobs.filter { job ->
            val e = entries[job.id]

            e == null || !e.isResolved || (job.sizeBytes > 0L && e.size != job.sizeBytes)
        }

        scanCancelled = false
        scanDone = 0
        scanTotal = todo.size
        scanRunning = todo.isNotEmpty()

        if (todo.isEmpty()) {
            finalizeAlbums(jobs)
            return
        }

        for (job in todo) {
            submit(Task(job.id) {
                if (!scanCancelled) {
                    process(job, analyze = true, forced = true, full = full)
                    scanDone++
                }
            }, urgent = false)
        }

        submit(Task(-1L) {
            if (!scanCancelled) finalizeAlbums(jobs)

            scanRunning = false
        }, urgent = false)
    }

    fun cancelScan() {
        scanCancelled = true

        synchronized(lock) {
            background.clear()
            queued.removeAll { it >= 0L }
        }

        scanRunning = false
    }

    /** Удаляет все сохранённые данные о громкости. */
    fun clearAll() {
        cancelScan()
        submit(Task(-3L) {
            store?.clearAll()
            entries.clear()
            knownCount = 0
            onUpdated?.invoke(-1L)
        }, urgent = true)
    }

    private fun process(job: LoudnessJob, analyze: Boolean, forced: Boolean, full: Boolean = false) {
        var entry = entries[job.id] ?: LoudnessEntry(job.id)

        // Файл изменился: старые данные недействительны.
        if (job.sizeBytes > 0L && entry.size != 0L && entry.size != job.sizeBytes) {
            entry = LoudnessEntry(job.id)
        }

        if (!entry.tagRead) {
            val tags = readTags(job.uri)

            entry = entry.copy(
                size = job.sizeBytes,
                tagRead = true,
                tagTrackGain = tags?.trackGainDb,
                tagAlbumGain = tags?.albumGainDb,
                tagTrackPeak = tags?.trackPeak,
                tagAlbumPeak = tags?.albumPeak
            )
        }

        if (!entry.hasTags && entry.analysisState == 0 && (analyze && (forced || PlaybackOptions.rgAutoAnalyze))) {
            val result = LoudnessAnalyzer.analyze(
                appContext, job.uri, full || PlaybackOptions.rgAnalyzeFull
            ) { scanCancelled && forced }

            entry = if (result != null) {
                entry.copy(analysisState = 1, lufs = result.lufs, analysisPeak = result.peak)
            } else if (scanCancelled && forced) {
                entry
            } else {
                entry.copy(analysisState = 2)
            }
        }

        val wasResolved = entries[job.id]?.isResolved == true

        entries[job.id] = entry
        store?.upsert(listOf(entry))

        if (!wasResolved && entry.isResolved) knownCount++

        onUpdated?.invoke(job.id)
    }

    private fun readTags(uri: Uri): ReplayGainTags? {
        return try {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { stream ->
                    ReplayGainTagReader.read(ChannelSource(stream.channel))
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Усиление по альбому для альбомов, где все треки измерены, а тегов альбома нет. */
    private fun finalizeAlbums(jobs: List<LoudnessJob>) {
        val updated = ArrayList<LoudnessEntry>()

        for ((key, group) in jobs.filter { it.albumKey.isNotBlank() }.groupBy { it.albumKey }) {
            if (group.size < 2) continue

            val measured = group.mapNotNull { job ->
                val e = entries[job.id]
                val lufs = e?.lufs ?: e?.tagTrackGain?.let { ReplayGainMath.REFERENCE_LUFS - it }

                if (e != null && lufs != null) Triple(e, lufs, job.durationMs) else null
            }

            // Альбом считается, только если измерены все его треки.
            if (measured.size != group.size || key.isBlank()) continue

            val combined = ReplayGainMath.combineLoudness(measured.map { it.second }, measured.map { it.third }) ?: continue
            val gain = ReplayGainMath.gainFromLoudness(combined)

            for ((e, _, _) in measured) {
                if (e.tagAlbumGain == null && e.analysisAlbumGain != gain) {
                    val next = e.copy(analysisAlbumGain = gain)

                    entries[e.trackId] = next
                    updated.add(next)
                }
            }
        }

        store?.upsert(updated)
        onUpdated?.invoke(-1L)
    }
}
