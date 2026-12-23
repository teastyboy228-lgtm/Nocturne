package com.shadow.nocturne

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

/**
 * Эффекты одной аудиосессии. У каждого плеера наложения своя сессия: стандартные эквалайзер, бас и объём
 * (Android, NXP) сами управляют громкостью треков сессии и применяют ОДНУ громкость ко всей сумме, если в
 * сессии несколько треков. В общей сессии это давало срез громкости в начале наложения, подъём в конце и
 * ощущение, что плееры поменялись ролями, хотя громкости плееров выставлялись верно. Поэтому сессии разные,
 * а эффекты стоят на обеих и настраиваются одинаково.
 */
internal class SessionEffects(val sessionId: Int) {
    companion object {
        private val problemLog = ArrayDeque<String>()
        private val live = java.util.Collections.synchronizedList(ArrayList<SessionEffects>())

        /** Ошибки создания и включения эффектов с запуска процесса (новые в конце). */
        fun problems(): List<String> = synchronized(problemLog) { problemLog.toList() }

        /** Состояние эффектов на всех живых аудиосессиях приложения. */
        fun statusSummary(): String = synchronized(live) {
            live.joinToString("; ") { it.statusLine() }.ifEmpty { "эффекты не создавались" }
        }

        fun report(text: String) {
            synchronized(problemLog) {
                if (problemLog.size >= 30) problemLog.removeFirst()
                problemLog.addLast("${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())} $text")
            }

            LiveRecorder.line("✖ эффекты: $text")
        }
    }

    init {
        live.add(this)
    }

    private fun problem(what: String, error: Throwable) {
        report("сессия $sessionId, $what: ${error::class.java.simpleName}: ${error.message}")
    }

    /** Проверка результата включения: ненулевой код означает, что эффект не включился. */
    private fun checkEnabled(what: String, code: Int) {
        if (code != AudioEffect.SUCCESS) report("сессия $sessionId, $what: включение вернуло код $code (эффект не включён)")
    }

    private fun checkControl(what: String, effect: AudioEffect) {
        if (!effect.hasControl()) report("сессия $sessionId, $what: управление эффектом у другого приложения или системы")
    }

    fun statusLine(): String {
        fun state(name: String, effect: AudioEffect?) = "$name ${if (effect == null) "нет" else try { if (effect.enabled) "вкл" else "выкл" } catch (_: Exception) { "?" }}"

        return "сессия $sessionId: ${state("эквалайзер", equalizer)}, ${state("бас", bassBoostEffect)}, " +
            "${state("объём", virtualizerEffect)}, ${state("усиление", loudnessEffect)}"
    }

    var equalizer: Equalizer? = null
    var bassBoostEffect: BassBoost? = null
    var virtualizerEffect: Virtualizer? = null
    var loudnessEffect: LoudnessEnhancer? = null

    // Параметры последнего применения: каждый вызов эффектов — обращение к аудиосервису системы.
    var lastKey: List<Any>? = null
    var lastGain = Int.MIN_VALUE

    fun releaseAll() {
        live.remove(this)
        try { equalizer?.release() } catch (_: Exception) { }
        try { bassBoostEffect?.release() } catch (_: Exception) { }
        try { virtualizerEffect?.release() } catch (_: Exception) { }
        try { loudnessEffect?.release() } catch (_: Exception) { }
        equalizer = null
        bassBoostEffect = null
        virtualizerEffect = null
        loudnessEffect = null
        lastKey = null
        lastGain = Int.MIN_VALUE
    }

    fun update(boostMb: Int) {
        val effectsKey = listOf<Any>(
            PlaybackOptions.eqEnabled,
            PlaybackOptions.eqPreset,
            PlaybackOptions.eqCustom,
            PlaybackOptions.bassBoost,
            PlaybackOptions.virtualizer,
            PlaybackOptions.loudness
        )

        // Усиление ReplayGain меняется с каждым треком: эквалайзер и остальное из-за него не трогаем,
        // иначе настройка эффектов на живой аудиосессии в момент смены трека даёт провал звука.
        if (effectsKey == lastKey) {
            applyLoudness(boostMb)
            return
        }

        lastKey = effectsKey

        if (!PlaybackOptions.eqEnabled) {
            // Эквалайзер выключен: остаётся только усиление выравнивания громкости (ReplayGain).
            try { equalizer?.release() } catch (_: Exception) { }
            try { bassBoostEffect?.release() } catch (_: Exception) { }
            try { virtualizerEffect?.release() } catch (_: Exception) { }
            equalizer = null
            bassBoostEffect = null
            virtualizerEffect = null
            applyLoudness(boostMb)
            return
        }

        try {
            val eq = equalizer ?: Equalizer(0, sessionId).also { equalizer = it; checkControl("эквалайзер", it) }
            val range = eq.bandLevelRange
            val bandCount = eq.numberOfBands.toInt()
            val levels = eqLevels(
                eqEffectiveCurve(PlaybackOptions.eqPreset, PlaybackOptions.eqCustom),
                bandCount,
                range[0].toInt(),
                range[1].toInt()
            )

            levels.forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
            checkEnabled("эквалайзер", eq.setEnabled(true))

            // Подписи ползунков в экране эквалайзера берутся из реальных полос устройства.
            if (PlaybackOptions.eqBandFreqs.size != bandCount) {
                PlaybackOptions.eqBandFreqs = List(bandCount) { eq.getCenterFreq(it.toShort()) / 1000 }
                PlaybackOptions.eqMaxLevel = range[1].toInt()
            }
        } catch (error: Exception) {
            // Устройство не поддерживает эквалайзер: звук идёт без обработки.
            problem("эквалайзер", error)
            releaseAll()
            live.add(this)
            return
        }

        // Остальные эффекты независимы: если устройство не поддерживает один, остальные работают.
        try {
            if (PlaybackOptions.bassBoost > 0) {
                val bass = bassBoostEffect ?: BassBoost(0, sessionId).also { bassBoostEffect = it; checkControl("бас", it) }

                if (bass.strengthSupported) {
                    bass.setStrength(PlaybackOptions.bassBoost.toShort())
                    checkEnabled("бас", bass.setEnabled(true))
                }
            } else {
                try { bassBoostEffect?.release() } catch (_: Exception) { }
                bassBoostEffect = null
            }
        } catch (error: Exception) {
            problem("бас", error)
            bassBoostEffect = null
        }

        try {
            if (PlaybackOptions.virtualizer > 0) {
                val virtualizer = virtualizerEffect ?: Virtualizer(0, sessionId).also { virtualizerEffect = it; checkControl("объём", it) }

                if (virtualizer.strengthSupported) {
                    virtualizer.setStrength(PlaybackOptions.virtualizer.toShort())
                    checkEnabled("объём", virtualizer.setEnabled(true))
                }
            } else {
                try { virtualizerEffect?.release() } catch (_: Exception) { }
                virtualizerEffect = null
            }
        } catch (error: Exception) {
            problem("объём", error)
            virtualizerEffect = null
        }

        applyLoudness(boostMb)
    }

    // Усиление громкости: настройка эквалайзера плюс добавка ReplayGain для тихих треков.
    private fun applyLoudness(boostMb: Int) {
        val gain = (if (PlaybackOptions.eqEnabled) PlaybackOptions.loudness else 0) + boostMb

        if (gain == lastGain) return

        lastGain = gain

        try {
            if (gain > 0) {
                val loudness = loudnessEffect ?: LoudnessEnhancer(sessionId).also { loudnessEffect = it }

                loudness.setTargetGain(gain.coerceAtMost(3000))
                checkEnabled("усиление", loudness.setEnabled(true))
            } else {
                // Эффект не освобождается: создание и удаление эффекта на играющей сессии при смене трека
                // слышно как провал звука на устройствах MediaTek.
                loudnessEffect?.let {
                    it.setTargetGain(0)
                    it.setEnabled(false)
                }
            }
        } catch (error: Exception) {
            problem("усиление", error)
            try { loudnessEffect?.release() } catch (_: Exception) { }
            loudnessEffect = null
            lastGain = Int.MIN_VALUE
        }
    }
}
