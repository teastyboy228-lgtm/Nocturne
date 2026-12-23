package com.shadow.nocturne

import java.io.ByteArrayOutputStream

/** Запись плейлиста M3U: путь из файла и подсказки из строки #EXTINF. */
internal class M3uEntry(
    val path: String,
    val artist: String?,
    val title: String?,
    val durationSec: Int
) {
    /** Имя файла без каталогов; разделители бывают и «/», и «\» (файл составлен на Windows). */
    val fileName: String get() = path.substringAfterLast('/').substringAfterLast('\\')

    /** Каталоги пути в нижнем регистре, без пустых частей и диска вида «C:». */
    val directories: List<String>
        get() = path.replace('\\', '/').split('/')
            .dropLast(1)
            .filter { it.isNotEmpty() && it != "." && it != ".." && !(it.length == 2 && it[1] == ':') }
            .map { it.lowercase() }
}

internal class M3uPlaylist(val name: String?, val entries: List<M3uEntry>)

/** Трек библиотеки в виде, нужном для сопоставления (без Android-типов, чтобы проверять модульными тестами). */
internal class M3uCandidate(
    val id: Long,
    val fileName: String,
    val relativeDir: String,
    val title: String,
    val artist: String,
    val durationMs: Long
)

internal class M3uResolution(val ids: List<Long>, val unmatched: List<M3uEntry>)

internal class M3uExportItem(
    val relativeDir: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val durationMs: Long
)

/**
 * Разбор, сопоставление с библиотекой и запись плейлистов M3U/M3U8.
 *
 * Пути в чужих файлах бывают какими угодно: абсолютными с другого телефона или компьютера («D:\Music\a.mp3»),
 * относительными, в виде file://. Поэтому трек ищется не по пути целиком, а по имени файла; если одноимённых
 * несколько — по совпадению каталогов с конца пути; если файла нет — по паре «исполнитель — название».
 */
internal object M3u {
    private const val DURATION_TOLERANCE_SEC = 3L

    fun parse(text: String): M3uPlaylist {
        val entries = ArrayList<M3uEntry>()
        var name: String? = null
        var infoArtist: String? = null
        var infoTitle: String? = null
        var infoDuration = -1

        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()

            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                when {
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val body = line.substring(8)
                        val comma = body.indexOf(',')
                        val head = if (comma >= 0) body.substring(0, comma) else body
                        val caption = if (comma >= 0) body.substring(comma + 1).trim() else ""

                        // Перед запятой может стоять атрибут вида tvg-id="…": длительность — первое число.
                        infoDuration = head.trim().takeWhile { it == '-' || it.isDigit() }.toIntOrNull() ?: -1

                        val separator = caption.indexOf(" - ")

                        if (separator > 0) {
                            infoArtist = caption.substring(0, separator).trim().ifEmpty { null }
                            infoTitle = caption.substring(separator + 3).trim().ifEmpty { null }
                        } else {
                            infoArtist = null
                            infoTitle = caption.ifEmpty { null }
                        }
                    }

                    line.startsWith("#PLAYLIST:", ignoreCase = true) -> name = line.substring(10).trim().ifEmpty { null }
                }

                continue
            }

            // Потоки и ссылки в интернет локальной библиотеке не соответствуют.
            val isFileUri = line.startsWith("file:", ignoreCase = true)

            if (!isFileUri && line.contains("://")) {
                infoArtist = null
                infoTitle = null
                infoDuration = -1
                continue
            }

            val path = if (isFileUri) percentDecode(line.removePrefix("file://").removePrefix("FILE://").removePrefix("file:")) else line

            entries.add(M3uEntry(path, infoArtist, infoTitle, infoDuration))
            infoArtist = null
            infoTitle = null
            infoDuration = -1
        }

        return M3uPlaylist(name, entries)
    }

    /** %XX → символы (UTF-8). Знак «+» остаётся плюсом: в путях это не пробел. */
    internal fun percentDecode(text: String): String {
        if (!text.contains('%')) return text

        val out = ByteArrayOutputStream(text.length)
        var i = 0

        while (i < text.length) {
            val c = text[i]

            if (c == '%' && i + 2 < text.length) {
                val value = text.substring(i + 1, i + 3).toIntOrNull(16)

                if (value != null) {
                    out.write(value)
                    i += 3
                    continue
                }
            }

            val codePoint = text.codePointAt(i)

            out.write(String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8))
            i += Character.charCount(codePoint)
        }

        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun normalizeName(text: String): String = text.lowercase().trim()

    /** Ключ для сравнения тегов: регистр, ё/е и знаки препинания не важны. */
    internal fun tagKey(text: String): String =
        text.lowercase().replace('ё', 'е').map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    fun resolve(entries: List<M3uEntry>, library: List<M3uCandidate>): M3uResolution {
        val byName = HashMap<String, MutableList<M3uCandidate>>()
        val byTags = HashMap<String, MutableList<M3uCandidate>>()

        for (track in library) {
            if (track.fileName.isNotEmpty()) byName.getOrPut(normalizeName(track.fileName)) { ArrayList() }.add(track)

            byTags.getOrPut(tagKey(track.artist) + "|" + tagKey(track.title)) { ArrayList() }.add(track)
        }

        val ids = ArrayList<Long>(entries.size)
        val unmatched = ArrayList<M3uEntry>()

        for (entry in entries) {
            val found = byFileName(entry, byName) ?: byTags(entry, byTags)

            if (found != null) ids.add(found.id) else unmatched.add(entry)
        }

        return M3uResolution(ids, unmatched)
    }

    private fun byFileName(entry: M3uEntry, byName: Map<String, List<M3uCandidate>>): M3uCandidate? {
        val candidates = byName[normalizeName(entry.fileName)] ?: return null

        if (candidates.size == 1) return candidates[0]

        val directories = entry.directories

        // Больше всего совпавших каталогов с конца пути; при равенстве — ближе по длительности.
        return candidates.maxWithOrNull(
            compareBy<M3uCandidate> { commonSuffix(directories, directoriesOf(it)) }
                .thenBy { -durationGap(entry, it) }
        )
    }

    private fun directoriesOf(track: M3uCandidate): List<String> =
        track.relativeDir.replace('\\', '/').split('/').filter { it.isNotEmpty() }.map { it.lowercase() }

    private fun commonSuffix(a: List<String>, b: List<String>): Int {
        var count = 0

        while (count < a.size && count < b.size && a[a.size - 1 - count] == b[b.size - 1 - count]) count++

        return count
    }

    private fun durationGap(entry: M3uEntry, track: M3uCandidate): Long =
        if (entry.durationSec > 0) kotlin.math.abs(track.durationMs / 1000L - entry.durationSec) else 0L

    private fun byTags(entry: M3uEntry, byTags: Map<String, List<M3uCandidate>>): M3uCandidate? {
        var artist = entry.artist
        var title = entry.title

        // Подсказки #EXTINF нет: имя файла вида «Исполнитель - Название».
        if (title == null) {
            val stem = entry.fileName.substringBeforeLast('.')
            val separator = stem.indexOf(" - ")

            if (separator > 0) {
                artist = stem.substring(0, separator)
                title = stem.substring(separator + 3)
            }
        }

        if (artist == null || title == null) return null

        val candidates = byTags[tagKey(artist) + "|" + tagKey(title)] ?: return null

        if (candidates.size == 1) return candidates[0]

        val closest = candidates.minByOrNull { durationGap(entry, it) } ?: return null

        // Несколько одинаковых по тегам: берём подходящий по длительности, а наугад — только если длительность неизвестна.
        return if (entry.durationSec <= 0 || durationGap(entry, closest) <= DURATION_TOLERANCE_SEC) closest else null
    }

    /** Файл M3U8 (UTF-8): путь — [rootPrefix] + каталог + имя файла; треки без имени файла пропускаются. */
    fun build(name: String, items: List<M3uExportItem>, rootPrefix: String): String {
        val text = StringBuilder("#EXTM3U\n")

        text.append("#PLAYLIST:").append(oneLine(name)).append('\n')

        for (item in items) {
            if (item.fileName.isEmpty()) continue

            val caption = if (item.artist.isBlank()) oneLine(item.title) else oneLine(item.artist) + " - " + oneLine(item.title)
            val seconds = if (item.durationMs > 0L) (item.durationMs + 500L) / 1000L else -1L

            text.append("#EXTINF:").append(seconds).append(',').append(caption).append('\n')
            text.append(rootPrefix).append(item.relativeDir).append(item.fileName).append('\n')
        }

        return text.toString()
    }

    private fun oneLine(text: String): String = text.replace('\r', ' ').replace('\n', ' ').trim()

    /** Имя файла для сохранения: без символов, недопустимых в именах файлов. */
    fun fileNameFor(playlistName: String): String {
        val clean = playlistName.map { if (it in "\\/:*?\"<>|") '_' else it }.joinToString("").trim().ifEmpty { "playlist" }

        return "$clean.m3u8"
    }
}
