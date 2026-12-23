package com.shadow.nocturne

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Папка с файлами `.lrc`. Приложение видит только аудио (разрешение READ_MEDIA_AUDIO), поэтому текстовые
 * файлы рядом с треками недоступны напрямую: пользователь один раз выбирает папку через системный выбор
 * (доступ к дереву каталогов сохраняется), а приложение ищет в ней `.lrc` по имени аудиофайла.
 *
 * Имена сопоставляются по порядку: имя аудиофайла без расширения, «исполнитель - название», название.
 */
internal object LyricsFolder {
    private const val PREFS = "nocturne_lyrics_folder"
    private const val KEY_TREE = "tree_uri"
    private const val MAX_ENTRIES = 100_000
    private const val MAX_LRC_BYTES = 512 * 1024

    /** Выбранная папка; null — не выбрана. */
    var treeUri: Uri? by mutableStateOf(null)
        private set

    /** Сколько файлов `.lrc` найдено в папке при последнем обходе (для экрана настроек). */
    var indexedCount by mutableIntStateOf(0)
        private set

    @Volatile
    private var index: Map<String, Uri>? = null

    fun load(context: Context) {
        if (treeUri != null) return

        treeUri = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TREE, null)
            ?.let(Uri::parse)
    }

    /** Запоминает папку (null — отключает поиск) и сбрасывает обход. */
    fun set(context: Context, uri: Uri?) {
        val app = context.applicationContext
        val previous = treeUri

        if (uri != null) {
            runCatching {
                app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        if (previous != null && previous != uri) {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        treeUri = uri
        index = null
        indexedCount = 0
        clearLyricsCache()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (uri == null) remove(KEY_TREE) else putString(KEY_TREE, uri.toString())
        }.apply()
    }

    /** Заново обходит папку (после добавления файлов). Вызывать из фонового потока. */
    fun rescan(context: Context) {
        index = null
        buildIndex(context.applicationContext)
        clearLyricsCache()
    }

    /** Нормализованное имя для сопоставления: без регистра, лишних пробелов и подчёркиваний. */
    internal fun normalize(name: String): String =
        name.lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    @Synchronized
    private fun buildIndex(context: Context): Map<String, Uri> {
        index?.let { return it }

        val tree = treeUri ?: return emptyMap()
        val found = HashMap<String, Uri>()
        val pending = ArrayDeque<String>()

        runCatching { pending.addLast(DocumentsContract.getTreeDocumentId(tree)) }

        var visited = 0

        while (pending.isNotEmpty() && visited < MAX_ENTRIES) {
            val parentId = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)

            runCatching {
                context.contentResolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext() && visited < MAX_ENTRIES) {
                        visited++

                        val documentId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2)

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            pending.addLast(documentId)
                        } else if (name.endsWith(".lrc", ignoreCase = true)) {
                            found.putIfAbsent(
                                normalize(name.dropLast(4)),
                                DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
                            )
                        }
                    }
                }
            }
        }

        index = found
        indexedCount = found.size

        return found
    }

    /** Имя аудиофайла из провайдера (с расширением) или null. */
    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /** Текст файла `.lrc` для трека или null. Вызывать из фонового потока. */
    fun findLyrics(context: Context, track: AudioTrack): String? {
        if (treeUri == null) return null

        val app = context.applicationContext
        val files = buildIndex(app)

        if (files.isEmpty()) return null

        val candidates = ArrayList<String>(3)

        displayName(app, track.uri)?.let { candidates += normalize(it.substringBeforeLast('.', it)) }

        if (track.artist.isNotBlank()) candidates += normalize("${track.artist} - ${track.title}")

        candidates += normalize(track.title)

        val file = candidates.firstNotNullOfOrNull { files[it] } ?: return null

        return runCatching {
            app.contentResolver.openInputStream(file)?.use { input ->
                decodeLrc(readLimited(input, MAX_LRC_BYTES))
            }
        }.getOrNull()
    }

    /** Есть ли для трека файл `.lrc`; сам файл не читается. Вызывать из фонового потока. */
    fun hasFile(context: Context, track: AudioTrack): Boolean {
        if (treeUri == null) return false

        val app = context.applicationContext
        val files = buildIndex(app)

        if (files.isEmpty()) return false

        // Имя аудиофайла спрашивается у провайдера, только если не совпали теги.
        if (normalize("${track.artist} - ${track.title}") in files || normalize(track.title) in files) return true

        val name = displayName(app, track.uri) ?: return false

        return normalize(name.substringBeforeLast('.', name)) in files
    }

    // InputStream.readNBytes есть только с Android 13, а minSdk приложения — 31.
    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)

        while (out.size() < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))

            if (read <= 0) break

            out.write(buffer, 0, read)
        }

        return out.toByteArray()
    }

    /** UTF-8 (с BOM или без); если байты не читаются как UTF-8, windows-1251 — типичная кодировка русских файлов. */
    internal fun decodeLrc(bytes: ByteArray): String {
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0

        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)

        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes, start, bytes.size - start)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(bytes, start, bytes.size - start, LyricsParser.WINDOWS_1251)
        }
    }
}
