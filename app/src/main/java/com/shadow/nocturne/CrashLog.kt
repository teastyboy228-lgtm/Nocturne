package com.shadow.nocturne

import java.util.Date
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Сохраняет трассировку последнего необработанного исключения, чтобы показать её в диагностике. */
internal object CrashLog {
    private const val FILE_NAME = "last_crash.txt"
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true

        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()

                // Состояние процесса и последние события помогают понять, что предшествовало сбою.
                val runtime = Runtime.getRuntime()
                val context = buildString {
                    appendLine("Экран: ${Diagnostics.screen}")
                    appendLine("Java-куча: ${(runtime.totalMemory() - runtime.freeMemory()) / 1_048_576L} из ${runtime.maxMemory() / 1_048_576L} МБ")
                    appendLine("Потоков: ${Diagnostics.readThreadCount()}")
                    appendLine("Последние события:")
                    Diagnostics.eventLines(40).forEach { appendLine("  $it") }
                }

                File(appContext.filesDir, FILE_NAME)
                    .writeText("Время: ${Date()}\nПоток: ${thread.name}\n$context\n$trace")
            } catch (_: Throwable) {
                // Запись журнала не должна мешать штатной обработке сбоя.
            }

            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)

        return if (file.exists()) file.readText() else null
    }

    /** Сколько миллисекунд назад записан сбой (-1, если файла нет). */
    fun ageMs(context: Context): Long {
        val file = File(context.filesDir, FILE_NAME)

        return if (file.exists()) System.currentTimeMillis() - file.lastModified() else -1L
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }
}
