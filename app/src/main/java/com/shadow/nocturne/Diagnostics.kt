package com.shadow.nocturne

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Лёгкая часть диагностики, которая работает всегда: журнал событий, отметки запуска, чтение потоков и сборщика
 * мусора для полной диагностики. Мониторинг нагрузки (FPS, этапы кадра, сторож главного потока, перекомпозиции)
 * вырезан в v47: он сам нагружал устройство и мешал замерам кроссфейда.
 */
internal object Diagnostics {
    private val events = EventLog(1500)
    private val marks = ArrayList<Pair<String, Long>>()
    private var installed = false

    /** Идёт ли полная диагностика: её нагрузка не должна попадать в разбор переходов как дефект приложения. */
    @Volatile
    var suiteActive = false

    /** Название экрана, который сейчас на виду (попадает в журнал сбоев и отчёты). */
    @Volatile
    var screen: String = "—"
        private set

    /** Время от старта процесса до первого кадра (приблизительно), мс; -1, если ещё не измерено. */
    var startupMs = -1L
        private set

    /** Записывает событие с текущим временем. Вызывать можно из любого потока. */
    fun event(text: String) {
        events.add(System.currentTimeMillis(), text)
        LiveRecorder.onEvent(text)
    }

    /** Отметка этапа запуска: время от старта процесса, мс. Попадает и в журнал событий. */
    fun mark(name: String) {
        val sinceStart = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

        synchronized(marks) { marks.add(name to sinceStart) }
        event("$name (+$sinceStart мс от старта процесса)")
    }

    /** Подписывается на сигналы системы о нехватке памяти. Вызывается один раз из MainActivity. */
    fun install(context: Context) {
        if (installed) return
        installed = true

        context.applicationContext.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                event("Система просит освободить память: ${trimLevelName(level)}")
            }

            override fun onConfigurationChanged(newConfig: Configuration) {
                event("Изменилась конфигурация (поворот, тема, масштаб шрифта и т. п.)")
            }

            @Deprecated("Заменён onTrimMemory")
            override fun onLowMemory() {
                event("onLowMemory: системе не хватает памяти")
            }
        })
    }

    fun markFirstFrame() {
        if (startupMs < 0) {
            startupMs = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
            mark("Первый кадр")
        }
    }

    /** Строки хронологии запуска. */
    fun startupLines(): List<String> {
        val copy = synchronized(marks) { marks.toList() }
        var previous = 0L

        return copy.map { (name, at) ->
            val line = "  +$at мс (шаг ${at - previous} мс): $name"
            previous = at
            line
        }
    }

    /** Последние события, новые в конце. */
    fun eventLines(limit: Int): List<String> {
        val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

        return events.snapshot().takeLast(limit).map { "${format.format(Date(it.wallMs))} ${it.text}" }
    }

    /** Сообщает, какой экран сейчас на виду (вызывается из композиции после смены экрана). */
    fun setScreen(name: String) {
        if (name == screen) return

        screen = name
        event("Экран: $name")
    }

    // ---- процесс: потоки, сборщик мусора ----

    /** Загрузка всех потоков процесса (тики процессора); пустой список, если /proc недоступен. */
    fun readThreadCpu(): List<ThreadCpu> {
        val directory = File("/proc/self/task")

        return directory.listFiles()?.mapNotNull { file ->
            val tid = file.name.toIntOrNull() ?: return@mapNotNull null

            try {
                parseThreadStat(tid, File(file, "stat").readText())
            } catch (_: Exception) {
                null
            }
        } ?: emptyList()
    }

    fun readThreadCount(): Int {
        return try {
            File("/proc/self/status").readLines()
                .firstOrNull { it.startsWith("Threads:") }
                ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        }
    }

    /** Тиков процессора в секунду (обычно 100). */
    fun clockTicksPerSecond(): Long {
        return try {
            android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).takeIf { it > 0 } ?: 100L
        } catch (_: Throwable) {
            100L
        }
    }

    /** Счётчики сборщика мусора ART: [число сборок, время мс, блокирующих сборок, время блокирующих мс]. */
    fun gcSnapshot(): LongArray {
        fun stat(key: String): Long = try {
            Debug.getRuntimeStat(key)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        }

        return longArrayOf(
            stat("art.gc.gc-count"),
            stat("art.gc.gc-time"),
            stat("art.gc.blocking-gc-count"),
            stat("art.gc.blocking-gc-time")
        )
    }

    // ---- метки для Perfetto (без накопления данных) ----

    /** Помечает блок в системной трассировке и возвращает его результат. Только для кода без приостановок. */
    inline fun <T> measure(name: String, block: () -> T): T {
        Trace.beginSection(name)

        try {
            return block()
        } finally {
            Trace.endSection()
        }
    }

    /** Совместимость со старыми вызовами: время больше не накапливается. */
    inline fun <T> measureTiming(@Suppress("UNUSED_PARAMETER") name: String, block: () -> T): T = block()
}
