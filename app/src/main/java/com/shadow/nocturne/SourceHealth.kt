package com.shadow.nocturne

import java.io.IOException
import java.net.SocketTimeoutException

// Какие источники сейчас не отвечают. Без Android, есть тесты.

/**
 * Источник, ответивший отказом, на время пропускается: проверка библиотеки идёт дальше по остальным, а не
 * ждёт его на каждом треке. Пауза растёт с каждым отказом подряд, удачный ответ её сбрасывает.
 */
internal object SourceHealth {
    private const val MAX_PAUSE_MS = 10L * 60 * 1000

    private class State(val failures: Int, val until: Long, val reason: String)

    private val states = HashMap<String, State>()
    private val seen = LinkedHashMap<String, String>()
    private val totals = HashMap<String, Int>()

    /** 400, 404 и 422 — это ответ «нет такого», а не сбой. */
    fun isAnswer(error: Throwable) = error is HttpError && (error.code == 400 || error.code == 404 || error.code == 422)

    @Synchronized
    fun ok(name: String) {
        states.remove(name)
    }

    @Synchronized
    fun failed(name: String, error: Throwable, now: Long = System.currentTimeMillis()) {
        val failures = (states[name]?.failures ?: 0) + 1
        val code = (error as? HttpError)?.code
        val step = (failures - 1).coerceAtMost(5)
        val pause = when {
            code == 401 -> MAX_PAUSE_MS
            code == 403 || code == 429 -> 60_000L shl step
            code != null && code >= 500 -> 30_000L shl step
            // Один обрыв связи бывает случайным.
            failures == 1 -> 0L
            else -> 30_000L shl step
        }.coerceAtMost(MAX_PAUSE_MS)
        val reason = when {
            code == 401 -> "ключ отклонён"
            code == 403 || code == 429 -> "лимит запросов, HTTP $code"
            code != null -> "HTTP $code"
            error is SocketTimeoutException -> "не ответил вовремя"
            error is IOException -> "нет соединения"
            else -> "неожиданный ответ"
        }

        states[name] = State(failures, now + pause, reason)
        seen[name] = reason
        totals[name] = (totals[name] ?: 0) + 1
    }

    @Synchronized
    fun isDown(name: String, now: Long = System.currentTimeMillis()) = (states[name]?.until ?: 0L) > now

    /** Через сколько освободится первый из приостановленных источников; 0 — ждать некого. */
    @Synchronized
    fun waitMs(now: Long = System.currentTimeMillis()) =
        states.values.map { it.until - now }.filter { it > 0 }.minOrNull() ?: 0L

    /** Кто на паузе прямо сейчас: «MusicBrainz (не ответил вовремя)». */
    @Synchronized
    fun paused(now: Long = System.currentTimeMillis()) =
        states.entries.filter { it.value.until > now }.joinToString(", ") { "${it.key} (${it.value.reason})" }

    /** Итог с начала проверки: по всем, кто отказывал, с числом сбоев. */
    @Synchronized
    fun report() = seen.entries.joinToString(", ") { "${it.key} (${it.value}, сбоев: ${totals[it.key]})" }

    @Synchronized
    fun reset() {
        states.clear()
        seen.clear()
        totals.clear()
    }
}
