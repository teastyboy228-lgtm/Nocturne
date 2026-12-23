@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Диагностика сервиса воспроизведения: пульс записи в реальном времени (состояние плееров, громкость, положение,
 * живые проверки звука), наблюдение за системными событиями и состояние сервиса для отчёта.
 * Сервис передаёт только лямбды чтения своего состояния; в release этого класса нет (заглушка).
 */
internal object ServiceDiagnostics {
    private var handler: Handler? = null
    private var player: () -> ExoPlayer? = { null }
    private var crossfade: () -> CrossfadeController? = { null }
    private var rg: () -> Triple<Float, Float, Int> = { Triple(1f, 1f, 0) }
    private var sleepFading: () -> Boolean = { false }

    private var hbWall = 0L
    private var hbPos = 0L
    private var hbIndex = -1
    private var hbId: String? = null
    private var lastSettingsLine = ""

    fun start(
        context: Context,
        handler: Handler,
        player: () -> ExoPlayer?,
        crossfade: () -> CrossfadeController?,
        rg: () -> Triple<Float, Float, Int>,
        sleepFading: () -> Boolean,
        controllers: () -> List<String>,
        ownPlaying: () -> Int,
        effectsSummary: () -> String
    ) {
        this.handler = handler
        this.player = player
        this.crossfade = crossfade
        this.rg = rg
        this.sleepFading = sleepFading

        CrossfadeTrace.init(context, handler)
        LiveRecorder.init(context)
        SystemEventWatcher.ownPlaying = ownPlaying
        SystemEventWatcher.start(context, handler)
        handler.postDelayed(heartbeat, LiveRecorder.HEARTBEAT_MS)

        CrossfadeTrace.statusProvider = {
            val names = controllers()
            val (volume, target, boost) = rg()

            listOf(
                "Кроссфейд (контроллер): ${crossfade()?.stateLine() ?: "не создан"}",
                "Сессия: подключённых контроллеров ${names.size} (${names.joinToString().ifEmpty { "—" }})",
                "Громкость ReplayGain сейчас: ${CrossfadeTrace.f2(volume)} (цель ${CrossfadeTrace.f2(target)}), усиление сессии $boost мБ",
                "Затухание таймера сна идёт: ${sleepFading()}",
                "Эффекты приложения: ${effectsSummary()}"
            )
        }
    }

    fun stop() {
        handler?.removeCallbacks(heartbeat)
        CrossfadeTrace.statusProvider = null
    }

    fun onCommand(command: Int, packageName: String) = CrossfadeTrace.commandNote(command, packageName)

    fun onSeek() {
        hbWall = 0L
    }

    fun onSuppression(reason: Int) = SystemEventWatcher.onSuppression(reason)

    fun onPlayWhenReady(playWhenReady: Boolean, reason: Int) = SystemEventWatcher.onPlayWhenReady(playWhenReady, reason)

    private val heartbeat = object : Runnable {
        override fun run() {
            handler?.postDelayed(this, LiveRecorder.HEARTBEAT_MS)

            // Смена настроек в записи: по ней видно, при каких параметрах получен каждый переход.
            if (LiveRecorder.enabled) {
                val settingsNow = CrossfadeTrace.settingsLine()

                if (lastSettingsLine.isNotEmpty() && settingsNow != lastSettingsLine) LiveRecorder.line("⚙ настройки изменены: $settingsNow")

                lastSettingsLine = settingsNow
            }

            val active = player() ?: return

            if (!LiveRecorder.enabled || !active.isPlaying) {
                hbWall = 0L
                return
            }

            val now = SystemClock.elapsedRealtime()
            val position = active.currentPosition
            val id = active.currentMediaItem?.mediaId
            val speed = active.playbackParameters.speed

            // Позиция должна идти в такт часам (с учётом скорости); расхождение — пропуск тишины, перемотка,
            // подвисание декодера или буферизация. Сравниваем только в пределах одного трека без перемоток.
            var drift = "—"

            // Перемотка или выбор трека недавно сдвинули позицию скачком: сравнение с часами в этом окне бессмысленно.
            if (now - CrossfadeTrace.lastJumpCommandAt < LiveRecorder.HEARTBEAT_MS * 2) hbWall = 0L

            if (hbWall != 0L && id == hbId && active.currentMediaItemIndex == hbIndex) {
                val wallDelta = now - hbWall
                val posDelta = position - hbPos
                val expected = (wallDelta * speed).toLong()
                val diff = posDelta - expected

                drift = "Δпоз $posDelta мс за $wallDelta мс (ожидалось $expected, отклонение ${CrossfadeTrace.signed(diff)})"

                if (!PlaybackOptions.skipSilence) {
                    LiveRecorder.check("позиция идёт в такт часам", kotlin.math.abs(diff) < 700L, drift)
                }
            }

            hbWall = now
            hbPos = position
            hbId = id
            hbIndex = active.currentMediaItemIndex

            val cross = crossfade()
            val expectedVolume = (rg().first * (cross?.mainFactor ?: 1f)).coerceIn(0f, 1f)

            if (!sleepFading()) {
                LiveRecorder.check(
                    "громкость основного плеера равна расчётной",
                    kotlin.math.abs(active.volume - expectedVolume) < 0.02f,
                    "фактическая ${CrossfadeTrace.f2(active.volume)}, расчётная ${CrossfadeTrace.f2(expectedVolume)}"
                )
            }

            LiveRecorder.check(
                "очередь и индекс согласованы",
                active.currentMediaItemIndex in 0 until active.mediaItemCount,
                "индекс ${active.currentMediaItemIndex}, треков ${active.mediaItemCount}"
            )

            cross?.invariantViolations()?.forEach { LiveRecorder.check("звук: $it", false) }

            val summary = LiveRecorder.summary()

            LiveRecorder.heartbeat(
                "№${active.currentMediaItemIndex + 1}/${active.mediaItemCount}, поз $position/${active.duration}, " +
                    "громк ${CrossfadeTrace.f2(active.volume)}, $drift; ${cross?.heartbeatLine() ?: "кроссфейд не создан"}; " +
                    "проверок: ок ${summary.first}, нарушений ${summary.second}; " +
                    "${CrossfadeTrace.envLine()}"
            )
        }
    }
}
