package com.shadow.nocturne

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Запись диагностики в реальном времени. Пока она включена, в файл `nocturne-live-ДАТА.txt` сразу, по мере
 * появления, пишутся: события приложения и плеера, весь журнал кроссфейда (с подробным разбором каждой попытки),
 * «пульс» воспроизведения раз в [HEARTBEAT_MS] мс и результаты живых проверок звука (см. [check]).
 * Запись управляется событиями и редким пульсом, поэтому почти ничего не стоит. Файл не теряется при вылете или
 * зависании: каждая строка уходит на диск отдельным фоновым потоком сразу. Из файла и из полной диагностики
 * получается один хронологический материал для разбора.
 */
internal object LiveRecorder {
    const val HEARTBEAT_MS = 5_000L
    private const val PREFS = "nocturne_diag"
    private const val KEY_ENABLED = "live_recording"
    private const val MAX_FILE_BYTES = 3_000_000L
    private const val KEEP_FILES = 6

    /** Включена ли запись (хранится в настройках, по умолчанию включена). */
    var enabled by mutableStateOf(true)
        private set

    private var context: Context? = null
    private var file: File? = null
    private var written = 0L
    private var truncated = false

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nocturne-live-recorder").apply { isDaemon = true }
    }

    private val passed = AtomicInteger(0)
    private val violated = AtomicInteger(0)
    private val lastViolations = ArrayDeque<String>()

    private fun stamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())

    @Synchronized
    fun init(appContext: Context) {
        if (context != null) return

        context = appContext.applicationContext
        enabled = context!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

        if (enabled) openFile()
    }

    fun switchEnabled(value: Boolean) {
        val ctx = context ?: return

        if (value == enabled) return

        enabled = value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, value).apply()

        if (value) {
            openFile()
        } else {
            line("запись выключена пользователем")
        }
    }

    @Synchronized
    private fun openFile() {
        val ctx = context ?: return
        val directory = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "diagnostics").apply { mkdirs() }
        val name = DiagnosticStorage.fileName(kind = "live")
        val target = File(directory, name)

        directory.listFiles { f -> f.name.startsWith("nocturne-live-") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP_FILES - 1)
            ?.forEach { it.delete() }

        file = target
        written = 0L
        truncated = false

        val header = buildString {
            appendLine("Nocturne: запись диагностики в реальном времени")
            appendLine("Начало: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())}")
            appendLine("Сборка: ${CrossfadeTrace.buildLabel(ctx)}; устройство: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}")
            // Настройки здесь не пишутся: файл открывается до их загрузки и показывал бы значения по умолчанию.
            appendLine("Настройки: см. первую строку ◆ «Настройки» после запуска процесса; их изменения пишутся строками ⚙")
            appendLine("Формат: ЧЧ:ММ:СС.мс  · событие | ◆ журнал кроссфейда | ♥ пульс | ✖ нарушение живой проверки | ⚡ событие системы | ⚙ смена настроек")
            appendLine("-".repeat(60))
        }

        writer.execute { try { target.writeText(header) } catch (_: Throwable) { } }
    }

    /** Путь к файлу текущей записи (для отчёта). */
    fun currentFile(): File? = file

    /** Одна строка с временем. Можно вызывать из любого потока. */
    fun line(text: String) {
        if (!enabled) return

        val target = file ?: return
        val out = "${stamp()} $text\n"

        writer.execute {
            try {
                if (written > MAX_FILE_BYTES) {
                    if (!truncated) {
                        truncated = true
                        target.appendText("--- файл достиг ${MAX_FILE_BYTES / 1_000_000} МБ: дальнейшие строки не пишутся, начните новую запись ---\n")
                    }
                    return@execute
                }

                target.appendText(out)
                written += out.length
            } catch (_: Throwable) {
                // Запись не должна мешать воспроизведению.
            }
        }
    }

    /** Событие приложения (из `Diagnostics.event`). Строки кроссфейда пропускаются: их подробно пишет журнал. */
    fun onEvent(text: String) {
        if (text.startsWith("Кроссфейд:")) return

        line("· $text")
    }

    /** Строка журнала кроссфейда. */
    fun onJournal(text: String) = line("◆ $text")

    /** Многострочный блок (разбор попытки наложения): пишется целиком без повторной метки времени на каждой строке. */
    fun block(lines: List<String>) {
        if (!enabled) return

        line("◆ ── разбор попытки наложения ──\n" + lines.joinToString("\n") { "      $it" })
    }

    /**
     * Живая проверка: условие [ok] должно выполняться всегда. Нарушения пишутся сразу и копятся для полной диагностики;
     * успешные проверки только считаются (их число видно в пульсе).
     */
    fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) {
            passed.incrementAndGet()
            return
        }

        violated.incrementAndGet()

        val text = if (detail.isEmpty()) name else "$name: $detail"

        synchronized(lastViolations) {
            if (lastViolations.size >= 40) lastViolations.removeFirst()
            lastViolations.addLast("${stamp()} $text")
        }

        line("✖ $text")
    }

    /** Пульс воспроизведения. */
    fun heartbeat(text: String) = line("♥ $text")

    /** Итоги живых проверок для полной диагностики: (выполнено успешно, нарушено, последние нарушения). */
    fun summary(): Triple<Int, Int, List<String>> =
        Triple(passed.get(), violated.get(), synchronized(lastViolations) { lastViolations.toList() })

    /** Дожидается записи всего, что в очереди (перед чтением или отправкой файла). */
    fun flush() {
        try {
            writer.submit(Runnable { }).get(1, TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
    }
}
