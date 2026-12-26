package com.shadow.nocturne

import java.util.Locale

// Локальное заполнение и исправление метаданных (без сети и без зависимостей от Android).
// Источники: имя файла («Исполнитель - Название», номер трека, мусор в скобках), «Исполнитель - Название»
// внутри самого названия и структура папок («Исполнитель/Альбом»). Покрыто тестами (MetadataGuesserTest).

internal data class MetaInput(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    /** Относительный путь папки, например «Music/Starset/Vessels/». */
    val folder: String,
    /** Имя файла с расширением; пустая строка, если неизвестно. */
    val fileName: String
)

internal enum class MetaField(val label: String) {
    TITLE("Название"),
    ARTIST("Исполнитель"),
    ALBUM("Альбом")
}

/** HIGH — по имени файла или чистка мусора; MEDIUM — по структуре папок, стоит проверить глазами. */
internal enum class Confidence { HIGH, MEDIUM }

internal class MetaChange(val field: MetaField, val old: String, val new: String)

internal class MetaSuggestion(
    val id: Long,
    val fileName: String,
    val changes: List<MetaChange>,
    val confidence: Confidence,
    val reason: String
)

/** Сохранённое исправление: null — поле не менялось. */
internal data class MetaOverride(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null
)

internal object MetadataGuesser {
    private val genericFolders = setOf(
        "music", "музыка", "download", "downloads", "загрузки", "telegram", "telegram audio", "whatsapp audio",
        "audio", "audios", "songs", "sdcard", "storage", "emulated", "0", "media", "dcim", "documents",
        "bluetooth", "vkontakte", "vk", "mp3", "my music", "новая папка", "new folder", "ringtones",
        "notifications", "alarms", "recordings", "podcasts", "audiobooks", "android", "data"
    )

    private val missingValues = setOf(
        "", "<unknown>", "unknown", "unknown artist", "unknown album", "неизвестный исполнитель", "неизвестный альбом",
        "неизвестно", "неизвестен", "untitled", "no title", "no artist", "n/a", "-"
    )

    private val missingTitlePatterns = listOf(Regex("^(track|трек|audio|аудио)\\s*[-_]?\\s*\\d*$", RegexOption.IGNORE_CASE))

    private val junkKeywords = "official\\s+(music\\s+)?video|official\\s+audio|official|lyrics?(\\s+video)?|music\\s+video|" +
        "audio|video|hq|hd|4k|clip|mp3|free\\s+download|скачать|клип|текст|премьера"

    private val junkBrackets = Regex("\\s*[(\\[]\\s*($junkKeywords)\\s*[)\\]]", RegexOption.IGNORE_CASE)
    private val siteNames = Regex("\\s*(www\\.\\S+|\\S+\\.(com|ru|net|org|me|fm|su|ua|by|kz)\\b)", RegexOption.IGNORE_CASE)
    private val leadingNumber = Regex("^\\s*\\d{1,3}\\s*[-._)]\\s+")
    private val leadingNumberTight = Regex("^\\s*\\d{1,3}\\s*[-._)](?=\\S)")
    private val dashSplit = Regex("\\s+[-\\u2013\\u2014\\u2012]\\s+")
    private val spaces = Regex("\\s+")
    private val extension = Regex("\\.(mp3|flac|m4a|aac|ogg|opus|wav|wma|alac|ape|mka|3gp|amr)$", RegexOption.IGNORE_CASE)

    private fun key(text: String) = ArtistNames.key(text)

    private fun trimEdges(text: String) = spaces.replace(text, " ").trim(' ', '-', '_', '\u2013', '\u2014')

    fun stripExtension(fileName: String) = extension.replace(fileName.trim(), "")

    fun isMissing(value: String) = key(value) in missingValues

    private fun isMissingTitle(title: String, baseName: String): Boolean {
        val k = key(title)

        return k in missingValues ||
            missingTitlePatterns.any { it.matches(k) } ||
            (baseName.isNotBlank() && (k == key(baseName) || k == key(baseName.replace('_', ' '))))
    }

    /** Убирает мусор из названия: «(Official Video)», «[HQ]», адреса сайтов, номер в начале, подчёркивания. */
    fun cleanTitle(raw: String): String {
        var text = raw.trim()

        if (!text.contains(' ') && text.contains('_')) {
            text = leadingNumberTight.replace(text.replace("_-_", " - "), "").replace('_', ' ')
        }

        text = junkBrackets.replace(text, "")
        text = siteNames.replace(text, "")
        text = leadingNumber.replace(text, "")

        return trimEdges(text)
    }

    /** Делит «Исполнитель - Название» по первому тире с пробелами; null, если шаблона нет. */
    fun splitArtistTitle(text: String): Pair<String, String>? {
        val match = dashSplit.find(text) ?: return null
        val artist = trimEdges(text.substring(0, match.range.first))
        val title = trimEdges(text.substring(match.range.last + 1))

        if (artist.isEmpty() || title.isEmpty() || artist.length > 60) return null

        return artist to title
    }

    /** Осмысленные папки пути (без «Music», «Download» и т. п.), от верхней к нижней. */
    fun meaningfulFolders(folder: String): List<String> {
        return folder.split('/', '\\')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase(Locale.ROOT) !in genericFolders }
    }

    fun suggest(input: MetaInput): MetaSuggestion? {
        val baseName = stripExtension(input.fileName)
        val cleanedBase = cleanTitle(baseName)
        val fromFile = splitArtistTitle(cleanedBase)
        val folders = meaningfulFolders(input.folder)

        val changes = ArrayList<MetaChange>()
        val reasons = LinkedHashSet<String>()
        var medium = false

        var newTitle = input.title
        var newArtist = input.artist
        var newAlbum = input.album

        val artistMissing = isMissing(input.artist)

        // ---- Название ----
        if (isMissingTitle(input.title, baseName)) {
            val candidate = fromFile?.second ?: cleanedBase

            if (candidate.isNotBlank() && key(candidate) != key(input.title)) {
                newTitle = candidate
                reasons.add("название из имени файла")
            }
        } else {
            val cleaned = cleanTitle(input.title)

            if (cleaned.isNotBlank() && cleaned != input.title.trim()) {
                newTitle = cleaned
                reasons.add("очистка названия")
            }
        }

        // ---- Исполнитель ----
        if (artistMissing) {
            val fromTitleTag = if (!isMissingTitle(input.title, baseName)) splitArtistTitle(newTitle) else null

            when {
                fromFile != null -> {
                    newArtist = fromFile.first
                    reasons.add("исполнитель из имени файла")
                }

                fromTitleTag != null -> {
                    newArtist = fromTitleTag.first
                    newTitle = fromTitleTag.second
                    reasons.add("исполнитель из названия")
                }

                folders.size >= 2 -> {
                    newArtist = folders[folders.size - 2]
                    medium = true
                    reasons.add("исполнитель по папке")
                }
            }
        }

        // ---- Альбом ----
        val lastFolder = input.folder.split('/', '\\').map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        val albumIsFolderName = lastFolder.isNotEmpty() && key(input.album) == key(lastFolder) &&
            lastFolder.lowercase(Locale.ROOT) in genericFolders

        // Альбом «Download» или «Music» — не альбом, а имя папки: так MediaStore подписывает файлы без тегов.
        val albumIsGenericFolder = input.album.trim().lowercase(Locale.ROOT) in genericFolders

        if (isMissing(input.album) || albumIsFolderName || albumIsGenericFolder) {
            val candidate = folders.lastOrNull()

            if (candidate != null && key(candidate) != key(newArtist)) {
                newAlbum = candidate
                medium = true
                reasons.add("альбом по папке")
            }
        }

        if (key(newTitle) != key(input.title) || newTitle.trim() != input.title.trim()) {
            changes.add(MetaChange(MetaField.TITLE, input.title, newTitle))
        }

        if (key(newArtist) != key(input.artist)) {
            changes.add(MetaChange(MetaField.ARTIST, input.artist, newArtist))
        }

        if (key(newAlbum) != key(input.album)) {
            changes.add(MetaChange(MetaField.ALBUM, input.album, newAlbum))
        }

        if (changes.isEmpty()) return null

        return MetaSuggestion(
            id = input.id,
            fileName = input.fileName,
            changes = changes,
            confidence = if (medium) Confidence.MEDIUM else Confidence.HIGH,
            reason = reasons.joinToString(", ").replaceFirstChar { it.uppercase() }
        )
    }

    fun suggestAll(inputs: List<MetaInput>): List<MetaSuggestion> = inputs.mapNotNull { suggest(it) }

    // ---- Хранение исправлений: «id<TAB>название<TAB>исполнитель<TAB>альбом», пустое поле — без изменений ----

    fun encodeOverrides(map: Map<Long, MetaOverride>): String = buildString {
        for ((id, item) in map) {
            fun clean(value: String?) = value.orEmpty().replace('\t', ' ').replace('\n', ' ')

            append(id).append('\t').append(clean(item.title)).append('\t')
                .append(clean(item.artist)).append('\t').append(clean(item.album)).append('\t')
                .append(item.year ?: "").append('\t').append(item.trackNumber ?: "").append('\t')
                .append(item.discNumber ?: "").append('\n')
        }
    }

    fun decodeOverrides(text: String): Map<Long, MetaOverride> {
        val result = LinkedHashMap<Long, MetaOverride>()

        for (line in text.lines()) {
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.toLongOrNull() ?: continue

            if (parts.size < 4) continue

            result[id] = MetaOverride(
                title = parts[1].ifBlank { null },
                artist = parts[2].ifBlank { null },
                album = parts[3].ifBlank { null },
                // Старые файлы и копии содержат только четыре колонки.
                year = parts.getOrNull(4)?.toIntOrNull(),
                trackNumber = parts.getOrNull(5)?.toIntOrNull(),
                discNumber = parts.getOrNull(6)?.toIntOrNull()
            )
        }

        return result
    }

    /** Объединяет принятые предложения с уже сохранёнными исправлениями (новые перекрывают старые). */
    fun mergeOverrides(
        existing: Map<Long, MetaOverride>,
        accepted: List<MetaSuggestion>
    ): Map<Long, MetaOverride> {
        val result = LinkedHashMap(existing)

        for (suggestion in accepted) {
            val old = result[suggestion.id] ?: MetaOverride()

            result[suggestion.id] = old.copy(
                title = suggestion.changes.firstOrNull { it.field == MetaField.TITLE }?.new ?: old.title,
                artist = suggestion.changes.firstOrNull { it.field == MetaField.ARTIST }?.new ?: old.artist,
                album = suggestion.changes.firstOrNull { it.field == MetaField.ALBUM }?.new ?: old.album
            )
        }

        return result
    }
}
