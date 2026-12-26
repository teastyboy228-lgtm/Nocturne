package com.shadow.nocturne

import android.content.Context
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewModelScope
import com.shadow.nocturne.ui.theme.NocturneColors
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal object OnlineLyrics {
    private fun dir(context: Context) = File(context.filesDir, "lyrics_online")

    private fun file(context: Context, track: AudioTrack) = File(dir(context), LyricsKey.of(track) + ".lrc")

    // Прежнее имя файла (до v71): хеш из исполнителя, названия и секунд. Нужно, чтобы не потерять загруженное.
    private fun legacyFile(context: Context, track: AudioTrack) =
        File(dir(context), "${track.artist}|${track.title}|${track.duration / 1000}".hashCode().toString() + ".lrc")

    /** «miss» — нет никакого текста, «miss-synced» — нет синхронного. Время файла — когда проверяли. */
    private fun marker(context: Context, track: AudioTrack, kind: String) =
        File(dir(context), LyricsKey.of(track) + "." + kind)

    /** Есть ли загруженный текст; файл не читается. */
    fun hasSaved(context: Context, track: AudioTrack) = file(context, track).exists() || legacyFile(context, track).exists()

    fun saved(context: Context, track: AudioTrack): String? {
        val current = file(context, track)

        if (current.exists()) return current.readText()

        val old = legacyFile(context, track)

        if (!old.exists()) return null

        val text = old.readText()

        // Переносим под новый ключ.
        runCatching {
            current.parentFile?.mkdirs()
            current.writeText(text)
            old.delete()
        }

        return text
    }

    /** Текст, вставленный пользователем: хранится там же, где загруженный. */
    fun saveManual(context: Context, track: AudioTrack, text: String) {
        file(context, track).apply { parentFile?.mkdirs() }.writeText(text)
        marker(context, track, "miss").delete()
        marker(context, track, "miss-synced").delete()
        forgetLyrics(track.id)
        LyricsIndex.add(track.id)
    }

    /** Недавно уже искали и не нашли: повторять запросы рано (кроме явного нажатия кнопки). */
    fun recentMiss(context: Context, track: AudioTrack, syncedOnly: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val kinds = if (syncedOnly) listOf("miss", "miss-synced") else listOf("miss")

        return kinds.any { MissPolicy.fresh(marker(context, track, it).lastModified(), now) }
    }

    private fun markMiss(context: Context, track: AudioTrack, syncedOnly: Boolean) {
        runCatching {
            val target = marker(context, track, if (syncedOnly) "miss-synced" else "miss")

            target.parentFile?.mkdirs()
            target.writeText("")
        }
    }

    /**
     * true — текст найден и сохранён. Сетевые ошибки пробрасываются вызывающему. [skipRecentMiss] — для
     * автоматической и массовой загрузки: не искать то, что недавно не нашлось; кнопка в плеере ищет всегда.
     */
    suspend fun download(context: Context, track: AudioTrack, syncedOnly: Boolean, skipRecentMiss: Boolean = false): Boolean {
        if (skipRecentMiss && recentMiss(context, track, syncedOnly)) return false

        val outcome = LyricsProviders.search(context, track, syncedOnly, readEmbeddedLyrics(context, track.uri, preferSynced = false))
        val text = outcome.text

        if (text == null) {
            // Если источники в основном не отвечали, «не найдено» не запоминаем.
            if (MissPolicy.conclusive(outcome.failures, outcome.asked)) markMiss(context, track, syncedOnly)

            return false
        }

        file(context, track).apply { parentFile?.mkdirs() }.writeText(text)
        marker(context, track, "miss").delete()
        marker(context, track, "miss-synced").delete()
        forgetLyrics(track.id)
        LyricsIndex.add(track.id)
        return true
    }
}

internal object OnlineGenres {
    private fun prefs(context: Context, name: String = "nocturne_online_genres") =
        context.getSharedPreferences(name, Context.MODE_PRIVATE)

    // Выбранные вручную или уверенно перепроверенные жанры: заменяют жанр из файла.
    private const val CHOSEN = "nocturne_chosen_genres"
    /** Жанр из интернета заполняет пустые; выбранный пользователем заменяет и заполненный. */
    fun merge(context: Context, raw: Map<Long, String>): Map<Long, String> {
        val result = HashMap(raw)
        for (name in listOf("nocturne_online_genres", CHOSEN)) {
            prefs(context, name).all.forEach { (key, value) ->
                val id = key.toLongOrNull() ?: return@forEach
                val genre = value as? String ?: return@forEach
                if (genre.isNotEmpty() && (name == CHOSEN || Genres.parse(raw[id]).isEmpty())) result[id] = genre
            }
        }
        return result
    }

    fun choose(context: Context, id: Long, genre: String) {
        prefs(context, CHOSEN).edit().putString(id.toString(), genre).apply()
    }

    /** Жанры, заданные вручную или принятые из проверки: id трека → строка жанров. */
    fun chosen(context: Context): Map<Long, String> = prefs(context, CHOSEN).all.mapNotNull { (key, value) ->
        val id = key.toLongOrNull()
        if (id != null && value is String && value.isNotEmpty()) id to value else null
    }.toMap()

    fun forget(context: Context, ids: List<Long>) {
        prefs(context, CHOSEN).edit().apply { ids.forEach { remove(it.toString()) } }.apply()
    }

    fun reset(vm: NocturneViewModel, context: Context) {
        prefs(context, CHOSEN).edit().clear().apply()
        prefs(context).edit().clear().apply()
        reload(vm)
    }

    /** Пересчитывает только жанры: библиотека целиком не перечитывается. */
    fun reload(vm: NocturneViewModel) {
        vm.viewModelScope.launch { vm.reloadGenresOnly() }
    }
}

@Composable
internal fun OnlineLyricsButton(track: AudioTrack, syncedOnly: Boolean, onFound: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var message by remember(track.id) { mutableStateOf<String?>(null) }
    var busy by remember(track.id) { mutableStateOf(false) }

    TextButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { OnlineLyrics.download(context, track, syncedOnly) }
            }
            busy = false
            message = when (found.getOrNull()) {
                true -> null
                false -> "Не найдено"
                null -> if (found.exceptionOrNull() is NoLyricsSources) "Источники отключены в настройках" else "Ошибка сети, повторить"
            }
            if (found.getOrNull() == true) onFound()
        }
    }) {
        Text(
            if (busy) "Ищем…" else message ?: if (syncedOnly) "Найти синхронный текст" else "Найти в интернете",
            color = NocturneColors.Purple
        )
    }
}
