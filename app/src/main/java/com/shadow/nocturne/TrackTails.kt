package com.shadow.nocturne

import android.content.Context
import android.content.SharedPreferences

/**
 * Запоминает, насколько раньше расчётного конца трек реально заканчивается для плеера.
 *
 * У mp3 без заголовка Xing длительность оценивается по размеру файла и битрейту, а после аудио часто лежат
 * теги и обложка: плеер доходит до конца данных на 1,5–3 с раньше «конца» по длительности (в журналах
 * кроссфейда основной плеер сам переходил к следующему треку при 33–65% кривой). Кроссфейд измеряет эту
 * разницу при переходе и в следующий раз заканчивает наложение там, где трек закончится на самом деле.
 */
internal object TrackTails {
    private const val PREFS = "nocturne_track_tails"
    private const val MIN_MS = 250L
    private const val MAX_MS = 10_000L

    // Служебная запись среди хвостов: настоящий mediaId — число, с таким именем конфликта нет.
    private const val LEAD_KEY = "_settle_lead"

    private var prefs: SharedPreferences? = null
    private val cache = HashMap<String, Long>()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return

        val stored = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        prefs = stored
        stored.all.forEach { (key, value) -> if (value is Long) cache[key] = value }
    }

    /** Сколько миллисекунд до расчётного конца трек реально заканчивается (0 — длительность точна). */
    @Synchronized
    fun get(mediaId: String?): Long = mediaId?.let { cache[it] } ?: 0L

    /** Проверялся ли трек (сканером файла или замером при переходе): для него хвост уже известен, даже нулевой. */
    @Synchronized
    fun isKnown(mediaId: String?): Boolean = mediaId != null && cache.containsKey(mediaId)

    /**
     * Записывает хвост: значения вне диапазона считаются точной длительностью (хранится 0, трек больше не проверяется).
     * Нулевое значение сохраняется явно, чтобы сканер не читал файл повторно.
     */
    @Synchronized
    fun record(mediaId: String?, observedMs: Long) {
        if (mediaId == null || mediaId == LEAD_KEY) return

        val value = if (observedMs in MIN_MS..MAX_MS) observedMs else 0L

        if (cache[mediaId] == value) return

        cache[mediaId] = value
        prefs?.edit()?.putLong(mediaId, value)?.apply()
    }

    /** Опережение при сведении позиций, с которым прошлое сведение сошлось: задержка перемотки на устройстве стабильна. */
    @Synchronized
    fun lead(default: Long): Long = cache[LEAD_KEY] ?: default

    @Synchronized
    fun recordLead(leadMs: Long) {
        if (cache[LEAD_KEY] == leadMs) return

        cache[LEAD_KEY] = leadMs
        prefs?.edit()?.putLong(LEAD_KEY, leadMs)?.apply()
    }
}
