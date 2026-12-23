package com.shadow.nocturne

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * У каких треков есть текст — для значка в списках. Сначала проверяются загруженные тексты и папка `.lrc`,
 * затем в фоне теги файлов. Результат чтения тегов запоминается, поэтому каждый файл читается один раз.
 */
internal object LyricsIndex {
    var ids: Set<Long> by mutableStateOf(emptySet())
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var appContext: Context? = null
    private var tracks: List<AudioTrack> = emptyList()

    @Synchronized
    fun start(context: Context, library: List<AudioTrack>) {
        appContext = context.applicationContext
        tracks = library
        rescan()
    }

    /** Повторная проверка, например после смены папки `.lrc`. */
    @Synchronized
    fun rescan() {
        val context = appContext ?: return
        val library = tracks

        job?.cancel()
        job = scope.launch {
            try {
                scan(context, library)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Nocturne", "Не удалось проверить наличие текстов", e)
            }
        }
    }

    @Synchronized
    fun add(trackId: Long) {
        ids = ids + trackId
    }

    private fun CoroutineScope.scan(context: Context, library: List<AudioTrack>) {
        LyricsFolder.load(context)

        val found = HashSet<Long>()
        val unknown = ArrayList<AudioTrack>()
        val cacheFile = File(context.filesDir, "lyrics_embedded.txt")
        val tagged = HashMap<String, Boolean>()

        if (cacheFile.exists()) {
            cacheFile.forEachLine { line ->
                if (line.length > 2) tagged[line.substring(2)] = line[0] == '1'
            }
        }

        for (track in library) {
            ensureActive()

            val inTags = tagged[LyricsKey.of(track)]

            when {
                inTags == true || OnlineLyrics.hasSaved(context, track) || LyricsFolder.hasFile(context, track) -> found.add(track.id)
                inTags == null -> unknown.add(track)
            }
        }

        publish(found)

        var read = 0

        for (track in unknown) {
            ensureActive()

            // Ошибка чтения не запоминается: файл проверится в следующий раз.
            val has = runCatching {
                context.contentResolver.openInputStream(track.uri)?.use { input ->
                    !LyricsParser.parse(input, legacyLyricsCharset()).isNullOrBlank()
                }
            }.getOrNull() ?: continue

            tagged[LyricsKey.of(track)] = has
            if (has) found.add(track.id)

            if (++read % 100 == 0) {
                publish(found)
                save(cacheFile, tagged)
            }
        }

        publish(found)
        if (read > 0) save(cacheFile, tagged)
    }

    @Synchronized
    private fun CoroutineScope.publish(found: Set<Long>) {
        // Отменённый обход не должен затирать результат нового.
        ensureActive()
        ids = HashSet(found)
    }

    private fun save(file: File, tagged: Map<String, Boolean>) {
        file.writeText(tagged.entries.joinToString("\n") { (key, has) -> (if (has) "1 " else "0 ") + key })
    }
}
