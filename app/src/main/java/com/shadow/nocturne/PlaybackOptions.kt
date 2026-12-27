package com.shadow.nocturne

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Параметры воспроизведения: скорость, пропуск тишины, эквалайзер, таймер сна.
 *
 * Состояние общее для интерфейса и сервиса (один процесс). Интерфейс меняет значения, сохраняет
 * их ([save]) и отправляет сервису команду `ACTION_APPLY_OPTIONS`; сервис применяет их к плееру
 * и при запуске читает сохранённые. Таймер сна запускает и сбрасывает только сервис,
 * интерфейс лишь показывает оставшееся время.
 */
internal object PlaybackOptions {
    private const val PREFS = "nocturne_playback_options"

    const val RG_OFF = 0
    const val RG_TRACK = 1
    const val RG_ALBUM = 2

    val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    val SLEEP_MINUTES = listOf(15, 30, 45, 60)

    var speed by mutableFloatStateOf(1f)
    var skipSilence by mutableStateOf(false)
    var eqEnabled by mutableStateOf(false)
    // Индекс пресета или EQ_CUSTOM (кривая из eqCustom).
    var eqPreset by mutableIntStateOf(0)

    // Своя кривая: пять точек, значения -1..1 от полного диапазона устройства.
    var eqCustom by mutableStateOf(List(EQ_DEFAULT_FREQS.size) { 0f })

    // Усиление баса, 0..1000 (как в BassBoost.setStrength).
    var bassBoost by mutableIntStateOf(0)

    // Объёмный звук, 0..1000 (Virtualizer.setStrength).
    var virtualizer by mutableIntStateOf(0)

    // Усиление громкости, 0..1000 мБ (LoudnessEnhancer.setTargetGain).
    var loudness by mutableIntStateOf(0)

    // Пресеты пользователя и избранные встроенные (по индексу).
    var userPresets by mutableStateOf<List<UserEqPreset>>(emptyList())
    var eqFavorites by mutableStateOf<Set<Int>>(emptySet())

    // Данные устройства: заполняет сервис при создании эквалайзера; пусто — устройство ещё не опрошено.
    var eqBandFreqs by mutableStateOf<List<Int>>(emptyList())
    var eqMaxLevel by mutableIntStateOf(1500)

    // ---- Кроссфейд (см. CrossfadeController) ----
    var crossfadeEnabled by mutableStateOf(false)

    // Длина наложения, секунды (1..12).
    var crossfadeSeconds by mutableFloatStateOf(5f)

    // Не накладывать подряд идущие треки одного альбома (альбомы без пауз остаются цельными).
    var crossfadeSkipSameAlbum by mutableStateOf(true)

    // Умный переход: учитывать тишину, затухание и резкий старт треков.
    var crossfadeAuto by mutableStateOf(true)

    // Умное перемешивание избегает резких скачков между жанрами.
    var smoothGenres by mutableStateOf(false)

    // ---- Выравнивание громкости, ReplayGain (см. ReplayGainEngine) ----
    // 0 — выключено, 1 — по трекам, 2 — по альбомам.
    var rgMode by mutableIntStateOf(0)

    // Общая поправка к усилению, дБ (-6..+6).
    var rgPreampDb by mutableFloatStateOf(0f)

    // Усиление для треков, о которых ничего не известно, дБ (-12..0).
    var rgFallbackDb by mutableFloatStateOf(-6f)

    // Не усиливать выше уровня, при котором пик трека достигнет 0 dBFS.
    var rgPreventClip by mutableStateOf(true)

    // Измерять громкость треков без тегов во время воспроизведения.
    var rgAutoAnalyze by mutableStateOf(true)

    // Анализировать трек целиком (медленнее, точнее); иначе фрагмент около 45 с.
    var rgAnalyzeFull by mutableStateOf(false)

    // Конец таймера сна по SystemClock.elapsedRealtime(); 0 — таймер не запущен.
    var sleepEndsAt by mutableLongStateOf(0L)

    // Остановиться после текущей песни.
    var sleepAfterTrack by mutableStateOf(false)

    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        speed = prefs.getFloat("speed", 1f).coerceIn(0.5f, 2f)
        skipSilence = prefs.getBoolean("skip_silence", false)
        eqEnabled = prefs.getBoolean("eq_enabled", false)
        eqPreset = prefs.getInt("eq_preset", 0).coerceIn(EQ_CUSTOM, EQ_PRESETS.lastIndex)
        eqCustom = decodeCurve(prefs.getString("eq_custom", null))
        bassBoost = prefs.getInt("bass_boost", 0).coerceIn(0, 1000)
        virtualizer = prefs.getInt("virtualizer", 0).coerceIn(0, 1000)
        loudness = prefs.getInt("loudness", 0).coerceIn(0, 1000)
        crossfadeEnabled = prefs.getBoolean("crossfade_enabled", false)
        crossfadeSeconds = prefs.getFloat("crossfade_seconds", 5f).coerceIn(1f, 12f)
        crossfadeSkipSameAlbum = prefs.getBoolean("crossfade_skip_album", true)
        crossfadeAuto = prefs.getBoolean("crossfade_auto", true)
        smoothGenres = prefs.getBoolean("smooth_genres", false)
        rgMode = prefs.getInt("rg_mode", 0).coerceIn(0, 2)
        rgPreampDb = prefs.getFloat("rg_preamp", 0f).coerceIn(-6f, 6f)
        rgFallbackDb = prefs.getFloat("rg_fallback", -6f).coerceIn(-12f, 0f)
        rgPreventClip = prefs.getBoolean("rg_prevent_clip", true)
        rgAutoAnalyze = prefs.getBoolean("rg_auto_analyze", true)
        rgAnalyzeFull = prefs.getBoolean("rg_analyze_full", false)
        userPresets = decodeUserPresets(prefs.getString("eq_user_presets", null))
        eqFavorites = decodeIntSet(prefs.getString("eq_favorites", null)).filter { it in EQ_PRESETS.indices }.toSet()
    }

    /** Сохраняет настройки; при включённых профилях по выходам запоминает их за текущим выходом. */
    fun save(context: Context) {
        saveRaw(context)
        OutputProfiles.onOptionsSaved(context.applicationContext)
    }

    fun saveRaw(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("speed", speed)
            .putBoolean("skip_silence", skipSilence)
            .putBoolean("eq_enabled", eqEnabled)
            .putInt("eq_preset", eqPreset)
            .putString("eq_custom", encodeCurve(eqCustom))
            .putInt("bass_boost", bassBoost)
            .putInt("virtualizer", virtualizer)
            .putInt("loudness", loudness)
            .putBoolean("crossfade_enabled", crossfadeEnabled)
            .putFloat("crossfade_seconds", crossfadeSeconds)
            .putBoolean("crossfade_skip_album", crossfadeSkipSameAlbum)
            .putBoolean("crossfade_auto", crossfadeAuto)
            .putBoolean("smooth_genres", smoothGenres)
            .putInt("rg_mode", rgMode)
            .putFloat("rg_preamp", rgPreampDb)
            .putFloat("rg_fallback", rgFallbackDb)
            .putBoolean("rg_prevent_clip", rgPreventClip)
            .putBoolean("rg_auto_analyze", rgAutoAnalyze)
            .putBoolean("rg_analyze_full", rgAnalyzeFull)
            .putString("eq_user_presets", encodeUserPresets(userPresets))
            .putString("eq_favorites", encodeIntSet(eqFavorites))
            .apply()
    }

    fun clearSleep() {
        sleepEndsAt = 0L
        sleepAfterTrack = false
    }
}
