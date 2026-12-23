package com.shadow.nocturne

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal class HttpError(val code: Int) : IOException("HTTP $code") {
    /** Запрос отклонён из-за своего содержимого: повторять его бесполезно. */
    val permanent get() = code in 400..499 && code != 403 && code != 408 && code != 429
}

/**
 * Представление приложения серверам. MusicBrainz требует в User-Agent название, версию и контакт (почта или адрес
 * сайта), иначе отвечает 503 и может закрыть доступ. ЗАМЕНИТЕ [CONTACT] на свою почту или адрес проекта.
 */
internal object NetworkIdentity {
    const val CONTACT = "nocturne.app@example.com"
    const val userAgent = "Nocturne/1.0 ( $CONTACT )"

    /** Заменён ли адрес-заглушка на настоящий. */
    val hasContact get() = !CONTACT.endsWith("@example.com")
}

/** Минимальный интервал между запросами к серверу (правило MusicBrainz: не чаще раза в секунду). */
private val hostGaps = mapOf("musicbrainz.org" to 1100L, "api.discogs.com" to 1100L, "coverartarchive.org" to 600L,
    "ws.audioscrobbler.com" to 250L, "api.deezer.com" to 120L, "lrc.red" to 600L)
private val nextSlot = HashMap<String, Long>()

private fun awaitTurn(host: String) {
    val gap = hostGaps[host] ?: return
    val wait = synchronized(nextSlot) {
        val now = System.nanoTime() / 1_000_000
        val at = maxOf(now, nextSlot[host] ?: now)
        nextSlot[host] = at + gap
        at - now
    }
    if (wait > 0) Thread.sleep(wait)
}

/** GET с очередью по серверу и повторами при перегрузке или обрыве. Вызывать вне главного потока. */
internal fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String =
    String(httpGetBytes(url, headers), Charsets.UTF_8)

/** То же, что [httpGet], но тело ответа не переводится в текст (картинки). */
internal fun httpGetBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
    val address = URL(url)
    var attempt = 1
    while (true) {
        awaitTurn(address.host)
        var connection: HttpURLConnection? = null
        var retryAfter = 0L
        try {
            val open = address.openConnection() as HttpURLConnection
            connection = open
            open.connectTimeout = 8000
            open.readTimeout = 10000
            open.setRequestProperty("User-Agent", NetworkIdentity.userAgent)
            headers.forEach { (name, value) -> open.setRequestProperty(name, value) }
            val code = open.responseCode
            if (code != 200) {
                retryAfter = open.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(0L, 10L) ?: 0L
                throw HttpError(code)
            }
            // Без disconnect(): соединение остаётся в пуле и используется следующим запросом.
            return open.inputStream.use { it.readBytes() }
        } catch (e: IOException) {
            connection?.disconnect()
            val limit = when {
                e is UnknownHostException -> 1
                e is HttpError -> if (e.permanent) 1 else 3
                else -> 2
            }
            if (attempt >= limit) throw e
            Thread.sleep(maxOf(retryAfter * 1000, 1500L * attempt))
            attempt++
        }
    }
}

/** Ответ одного источника: значение или ошибка. Исключение источника не выходит за его пределы. */
internal class Reply<T>(val value: T?, val error: Throwable?) {
    /** Сервер ответил, что таких данных у него нет. */
    val notFound: Boolean get() = (error as? HttpError)?.code == 404

    companion object {
        inline fun <T> of(block: () -> T): Reply<T> = try {
            Reply(block(), null)
        } catch (e: Exception) {
            Reply(null, e)
        }
    }
}

// Запросы источников живут отдельно от вызывающей корутины: блокирующий HTTP-запрос оборвать нельзя, и отмена
// не должна заставлять ждать самый медленный источник.
private val sourceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Запускает запрос к источнику сразу; результат берут через await() в нужном порядке. */
internal fun <T> startSource(block: () -> T): Deferred<Reply<T>> = sourceScope.async { Reply.of(block) }

/**
 * Опрашивает источники одновременно, ждёт не дольше [limitMs]. Для источника, не успевшего ответить, в списке
 * стоит null: его запрос доходит до конца сам, а ответ не используется.
 */
internal suspend fun <T> askAll(limitMs: Long, sources: List<() -> T>): List<Reply<T>?> {
    val slots = AtomicReferenceArray<Reply<T>?>(sources.size)
    val jobs = sources.mapIndexed { index, source -> sourceScope.launch { slots.set(index, Reply.of(source)) } }

    withTimeoutOrNull(limitMs) { jobs.joinAll() }

    return List(sources.size) { slots.get(it) }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

internal fun lrclibSearch(query: String): List<JSONObject> =
    JSONArray(httpGet("https://lrclib.net/api/search?q=" + android.net.Uri.encode(query))).objects()
