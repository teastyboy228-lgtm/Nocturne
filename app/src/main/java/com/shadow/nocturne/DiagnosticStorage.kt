package com.shadow.nocturne

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Сохранение отчёта: копия в «Загрузки/Nocturne» (видна в файловом менеджере) и в папке приложения. */
internal object DiagnosticStorage {
    class SavedReport(
        val publicUri: Uri?,
        val displayPath: String,
        val privateFile: File
    )

    private const val KEEP_LAST = 10

    /** kind: «diagnostics» — полная диагностика, «perf» — отчёт живого мониторинга. */
    fun fileName(timeMs: Long = System.currentTimeMillis(), kind: String = "diagnostics"): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(timeMs))

        return "nocturne-$kind-$stamp.txt"
    }

    /** Папка отчётов в памяти приложения. */
    fun directory(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "diagnostics").apply { mkdirs() }

    /**
     * Запись отчёта по ходу проверки: файл перезаписывается после каждого шага, поэтому при вылете или
     * зависании остаётся всё, что успели собрать. Возвращает имя файла для итогового сохранения.
     */
    fun writeProgress(context: Context, name: String, text: String) {
        try {
            File(directory(context), name).writeText(text)
        } catch (_: Exception) {
        }
    }

    fun save(
        context: Context,
        text: String,
        kind: String = "diagnostics",
        name: String = fileName(kind = kind)
    ): SavedReport {

        // Копия в папке приложения создаётся всегда: она не зависит от доступа к «Загрузкам».
        val directory = directory(context)
        val privateFile = File(directory, name).also { it.writeText(text) }

        var publicUri: Uri? = null
        var displayPath = privateFile.absolutePath

        try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nocturne")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }

            val created = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)

            if (created != null) {
                resolver.openOutputStream(created)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }

                resolver.update(
                    created,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null
                )

                publicUri = created
                displayPath = "Загрузки/Nocturne/$name"
            }
        } catch (_: Exception) {
            // Остаётся копия в папке приложения.
        }

        pruneOld(directory, kind)

        return SavedReport(publicUri, displayPath, privateFile)
    }

    private fun pruneOld(directory: File, kind: String) {
        directory.listFiles { file -> file.name.startsWith("nocturne-$kind-") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP_LAST)
            ?.forEach { it.delete() }
    }

    /** Отправка отчёта через системное меню «Поделиться». */
    fun share(context: Context, saved: SavedReport) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Nocturne: диагностика")

            if (saved.publicUri != null) {
                putExtra(Intent.EXTRA_STREAM, saved.publicUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                // Без публичного файла отправляем начало отчёта текстом.
                putExtra(Intent.EXTRA_TEXT, saved.privateFile.readText().take(100_000))
            }
        }

        context.startActivity(
            Intent.createChooser(intent, "Отправить отчёт").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
