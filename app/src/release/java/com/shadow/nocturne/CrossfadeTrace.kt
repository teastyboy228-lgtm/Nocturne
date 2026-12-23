package com.shadow.nocturne

import android.content.Context
import android.os.Handler
import androidx.media3.exoplayer.ExoPlayer

/**
 * Заглушка release: журнал и трассировка кроссфейда есть только в сборках debug и diag (src/diag).
 * [begin] отдаёт пустую попытку, которую контроллер заполняет и выбрасывает; [current] всегда null.
 */
internal object CrossfadeTrace {
    const val EVENT_UNDERRUN = 1
    const val EVENT_SINK_ERROR = 2
    const val EVENT_CODEC_ERROR = 3
    const val EVENT_PLAYER_ERROR = 4
    const val EVENT_TRACK_INIT = 5
    const val EVENT_TRACK_RELEASED = 6

    var current: FadeAttempt? = null

    fun init(context: Context, mainHandler: Handler) = Unit

    fun log(text: String) = Unit

    fun settingsLine(): String = ""

    fun begin(): FadeAttempt = FadeAttempt(0)

    fun note(text: String) = Unit

    fun onTick(plannedMs: Long, gapMs: Long) = Unit

    fun fadeStarted(attempt: FadeAttempt) = Unit

    fun fadeSample(attempt: FadeAttempt, progress: Float, outGain: Float, inGain: Float, main: ExoPlayer, ghost: ExoPlayer) = Unit

    fun swapStep(name: String, ms: Long) = Unit

    fun swapDone(attempt: FadeAttempt, positionMs: Long, speed: Float) = Unit

    fun probe(afterMs: Long, main: ExoPlayer, ghost: ExoPlayer?) = Unit

    fun outcome(text: String) = Unit

    fun hardCut() = Unit

    fun finishCurrent() = Unit

    fun playerEvent(role: String, text: String, kind: Int = 0) = Unit

    fun markTransition(label: String) = Unit

    fun soundStartedNote(): String = ""

    fun stateName(state: Int): String = ""

    fun f2(value: Float): String = ""

    fun playerLine(player: ExoPlayer): String = ""
}
