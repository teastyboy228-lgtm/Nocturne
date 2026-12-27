@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.math.abs

/**
 * Кроссфейд в сервисе воспроизведения: два одинаковых плеера меняются ролями.
 *
 * Прежние схемы (второй плеер играл только входящий трек, а основной потом перематывался к его позиции и
 * забирал звук обратно) на этом устройстве давали по два пересоздания AudioTrack основного плеера и склейку
 * двух неточно совпадающих сигналов на каждый переход. Теперь возврата нет: входящий трек доигрывает тот же
 * плеер, который его начал.
 *
 * 1. SHADOW. Заранее второй плеер получает следующий трек (на паузе, громкость 0) и порциями копирует
 *    всю очередь основного: к концу наложения у него та же очередь, и в ней он стоит на входящем треке.
 * 2. FADING. Второй плеер начинает играть входящий трек с нарастающей громкостью, основной доигрывает
 *    уходящий с затухающей.
 * 3. Смена ролей в конце кривой. Второй плеер получает настройки основного (повтор, порядок shuffle,
 *    скорость), становится основным плеером сервиса (слушатели, сессия, аудиофокус переходят к нему, см.
 *    [onPlayersSwapped]), а прежний основной останавливается и становится «вторым» для следующего перехода.
 *    Перемоток и подгонки позиций нет вообще.
 *
 * Оба плеера работают в одной аудиосессии: эквалайзер действует на оба и не теряется при смене ролей.
 *
 * Запасной режим (DIP): если второй плеер не подготовился, уходящий трек плавно затихает сам, а следующий
 * нарастает. Звук не обрывается ни в одном случае.
 */
internal class CrossfadeController(
    internal val context: Context,
    internal val handler: Handler,
    initialMain: ExoPlayer,
    // Создаёт плеер с теми же настройками, что и у основного (буфер, декодер, аудиофокус выключен).
    internal val playerFactory: () -> ExoPlayer,
    // Громкость выравнивания (ReplayGain) для произвольного трека (входящего).
    internal val rgVolumeOf: (MediaItem) -> Float,
    // Усиление выравнивания (мБ) для произвольного трека: оно действует на всю аудиосессию, а не на один плеер.
    internal val rgBoostOf: (MediaItem) -> Int,
    // Попросить сервис применить громкость основного плеера: rgVolume * mainFactor.
    internal val onMainFactor: () -> Unit,
    // Попросить сервис пересчитать усиление сессии: оно плавно переходит от уходящего трека к входящему.
    internal val onBoostBlend: () -> Unit,
    // Идёт ли затухание таймера сна (оно управляет громкостью само).
    private val sleepFading: () -> Boolean,
    // Достраивается ли очередь основного плеера (копировать её, пока она неполная, нельзя).
    private val queueLoading: () -> Boolean,
    // Сервис переводит слушатели, сессию и аудиофокус на новый основной плеер.
    private val onPlayersSwapped: (newMain: ExoPlayer, oldMain: ExoPlayer) -> Unit
) {
    internal enum class Phase { IDLE, SHADOW, FADING, ABORT, DIP_OUT, DIP_IN }

    // Текущий основной плеер: после каждого наложения это другой экземпляр.
    internal var main: ExoPlayer = initialMain

    /**
     * Доля перехода усиления сессии от уходящего трека к входящему (0..1) и усиление входящего. Оба плеера играют в
     * одной аудиосессии, поэтому усиление ReplayGain уходящего трека действовало бы и на входящий, а при смене трека
     * менялось бы скачком: тихий трек наложения вдруг становился громким.
     */
    var boostBlend = 0f
        internal set
    var incomingBoostMb = 0
        internal set
    private var notifiedBlend = 0f

    internal fun updateBoostBlend(value: Float) {
        boostBlend = value.coerceIn(0f, 1f)

        if (abs(boostBlend - notifiedBlend) >= 0.03f || boostBlend == 0f || boostBlend == 1f) {
            if (boostBlend != notifiedBlend) {
                notifiedBlend = boostBlend
                onBoostBlend()
            }
        }
    }

    /** Аудиосессия второго плеера (эффекты сервиса настраиваются и на ней) и усиление его трека. */
    val secondSessionId: Int get() = ghost?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
    val secondBoostMb: Int get() = if (phase == Phase.FADING || phase == Phase.ABORT) incomingBoostMb else 0

    /** Множитель громкости основного плеера во время наложения (1 вне наложения). */
    var mainFactor = 1f
        internal set

    /**
     * Пока идёт наложение, «пропуск тишины» отключён на обоих плеерах. Пропуск тишины двигает позицию быстрее часов:
     * уходящий трек заканчивался посреди кривой, а входящий добирал громкость скачком (в журнале v46 кривая
     * обрывалась на 54% и 86%, позиция уходящего за 5 с уходила вперёд на 11 с). Сервис читает это свойство,
     * чтобы не включить пропуск обратно во время наложения.
     */
    val silenceSkipSuppressed: Boolean
        get() = phase == Phase.FADING || phase == Phase.ABORT

    private fun restoreSilenceSkip(player: ExoPlayer?) {
        if (player != null && player.skipSilenceEnabled != PlaybackOptions.skipSilence) {
            player.skipSilenceEnabled = PlaybackOptions.skipSilence
        }
    }

    /** Идёт ли сейчас подготовка или наложение (сервис в это время откладывает тяжёлую фоновую работу). */
    val isBusy: Boolean get() = phase != Phase.IDLE || nearEnd

    /** Звучит ли сейчас второй плеер (для отличия своих потоков вывода от чужих). */
    fun isGhostPlaying(): Boolean = ghost?.isPlaying == true

    // Трек скоро закончится: тяжёлую фоновую работу (анализ громкости) пора приостановить, чтобы она не отнимала
    // процессор у декодеров в момент смены трека. Значение обновляется в evaluate (читается из других потоков).
    @Volatile
    private var nearEnd = false

    @Volatile
    internal var phase = Phase.IDLE
    internal var ghost: ExoPlayer? = null
    private var warmUpPosted = false
    internal var shadowKey: String? = null
    internal var shadowNextId: String? = null
    internal var shadowStartedAt = 0L

    // С какой позиции второй плеер начал следующий трек (пропущенная тишина в начале).
    internal var ghostStartMs = 0L
    internal var triggerCrossedAt = 0L
    internal var ghostRgVolume = 1f
    internal var expectedNextId: String? = null

    // Трек, для которого наложение не получилось или не нужно: повторно не пытаемся.
    internal var skipKey: String? = null

    // Окно наложения в миллисекундах позиции. Прогресс считается по позиции второго плеера: это то, что слышно,
    // и оно замирает вместе с паузой и буферизацией. По длительности уходящего трека прогресс считать нельзя:
    // она бывает неточной, и кривая обрывалась бы вместе с внезапным концом файла.
    internal var fadeWindowMs = 1L

    // Основной плеер сам закончил уходящий трек раньше конца кривой: смену ролей делаем сразу.
    internal var earlyEnd = false

    // Плавное доведение входящего трека до полной громкости, если уходящий закончился раньше кривой.
    internal var earlyRampStartedAt = 0L
    internal var earlyRampFromGain = 0f
    internal var fadeProgressMs = 0L
    internal var lastStepAt = 0L
    internal var dipWindowMs = 1L
    internal var dipEntryRemaining = 0L
    internal var lastFadeProgress = 0f

    // Опрос: плановая задержка и момент прошлого шага (по ним считаются опоздания, см. CrossfadeTrace).
    private var tickPlanned = 0L
    internal var tickLastAt = 0L

    // Плавная отмена наложения: громкости на момент отмены (см. abortFade).
    internal var abortStartedAt = 0L
    internal var abortGhostVolume = 0f
    internal var abortMainFactor = 1f

    // Очередь основного плеера менялась во время наложения: копию во втором плеере нужно сверить перед сменой ролей.
    internal var queueDirty = false
    internal var lastReconcileAt = 0L

    // Поколение наблюдения за звуком после смены ролей: новая попытка отменяет отложенные замеры прежней.
    internal var postSwapGeneration = 0

    // Копирование очереди во второй плеер.
    internal var copyGeneration = 0
    internal var queueCopied = false

    init {
        TrackTails.init(context)
        CrossfadeTrace.init(context, handler)
        attachLogger(initialMain)
    }

    // Фоновое чтение файла для сканера хвоста (см. Mp3TailScanner): на главном потоке этого делать нельзя.
    internal val scanExecutor by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }
    internal var tailScanId: String? = null

    // Уходящий трек наложения и его «хвост» — насколько раньше расчёта он реально заканчивается.
    internal var outgoingId: String? = null
    internal var outgoingTailMs = 0L
    internal var lastRawRemaining = 0L

    internal val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()

            // Насколько позже плана начался этот шаг: большие значения означают, что главный поток был занят.
            if (tickLastAt != 0L && phase != Phase.IDLE) CrossfadeTrace.onTick(tickPlanned, now - tickLastAt)

            val delay = step()

            tickPlanned = delay
            tickLastAt = if (delay > 0L) now else 0L

            if (delay > 0L) handler.postDelayed(this, delay)
        }
    }

    /** Запускает или останавливает опрос в зависимости от настроек и состояния плеера. */
    fun refresh() {
        handler.removeCallbacks(tick)
        tickLastAt = 0L

        if (!PlaybackOptions.crossfadeEnabled) {
            cancel()
            return
        }

        warmUp()

        if (main.isPlaying || phase != Phase.IDLE) handler.post(tick)
    }

    // Создание ExoPlayer занимает десятки миллисекунд: делаем это заранее, а не в момент наложения.
    private fun warmUp() {
        if (ghost != null || warmUpPosted) return

        warmUpPosted = true
        handler.postDelayed({
            warmUpPosted = false

            if (PlaybackOptions.crossfadeEnabled) ensureGhost()
        }, 1_500L)
    }

    private fun itemKey(item: MediaItem?): String? =
        item?.let { "${it.mediaId}#${main.currentMediaItemIndex}" }

    private fun sameAlbum(a: MediaItem, b: MediaItem): Boolean {
        val albumA = a.mediaMetadata.albumTitle?.toString().orEmpty()
        val albumB = b.mediaMetadata.albumTitle?.toString().orEmpty()

        return albumA.isNotBlank() && albumA == albumB
    }

    private fun skip(key: String?, reason: String) {
        skipKey = key
        resetGhost("пропущен: $reason")
        Diagnostics.event("Кроссфейд: пропущен ($reason)")
    }

    /** Один шаг; возвращает задержку до следующего или 0, если опрос не нужен. */
    private fun step(): Long {
        if (!PlaybackOptions.crossfadeEnabled) {
            cancel()
            return 0L
        }

        // Страховка: вне наложения основной плеер всегда звучит на полной громкости.
        if (phase == Phase.IDLE && mainFactor != 1f) {
            mainFactor = 1f
            onMainFactor()
        }

        return when (phase) {
            Phase.FADING -> fadeStep()
            Phase.ABORT -> abortStep()
            Phase.DIP_OUT -> dipOutStep()
            Phase.DIP_IN -> dipInStep()
            else -> evaluate()
        }
    }

    private fun evaluate(): Long {
        if (!main.isPlaying) return 0L

        val duration = main.duration
        val current = main.currentMediaItem ?: return 1_000L

        if (duration == C.TIME_UNSET || duration <= 0L) return 1_000L

        val key = itemKey(current)

        if (key == skipKey) return 2_000L

        requestTailScan(current, duration)

        if (PlaybackOptions.crossfadeAuto) {
            TrackEdgeStore.request(context, current.mediaId, current.localConfiguration?.uri)
        }

        val nextIndex = main.nextMediaItemIndex

        if (nextIndex == C.INDEX_UNSET ||
            main.repeatMode == Player.REPEAT_MODE_ONE ||
            main.pauseAtEndOfMediaItems ||
            sleepFading() ||
            queueLoading()
        ) {
            if (phase == Phase.SHADOW) {
                resetGhost("условия наложения пропали (нет следующего трека, повтор трека, пауза после трека, затухание сна или достройка очереди)")
            }

            return 1_500L
        }

        val next = main.getMediaItemAt(nextIndex)

        if (PlaybackOptions.crossfadeSkipSameAlbum && sameAlbum(current, next)) {
            skipKey = key
            resetGhost("следующий трек того же альбома")
            CrossfadeTrace.log("· наложение пропущено: следующий трек того же альбома («не смешивать альбом»), №${main.currentMediaItemIndex + 1} → №${nextIndex + 1}")
            return 2_000L
        }

        val speed = main.playbackParameters.speed
        var configuredMs = (PlaybackOptions.crossfadeSeconds * 1000f).toLong()
        var outgoingEdges: TrackEdges? = null

        // Умный переход: тишина в конце не считается частью трека, длина наложения зависит от краёв треков.
        if (PlaybackOptions.crossfadeAuto) {
            TrackEdgeStore.request(context, next.mediaId, next.localConfiguration?.uri)
            outgoingEdges = TrackEdgeStore.get(context, current.mediaId)
            configuredMs = TrackEdgesMath.smartFadeMs(
                configuredMs, outgoingEdges, TrackEdgeStore.get(context, next.mediaId)
            )
        }

        // Длительность с поправкой на выученный «хвост»: см. TrackTails.
        val tailMs = maxOf(TrackTails.get(current.mediaId), outgoingEdges?.endSilenceMs ?: 0L)
        val effectiveDuration = (duration - tailMs).coerceAtLeast(duration / 2)
        val fadeMs = CrossfadeMath.effectiveFadeMs(configuredMs, effectiveDuration)

        if (fadeMs == 0L) {
            skipKey = key
            resetGhost("наложение слишком короткое для этого трека")
            CrossfadeTrace.log("· наложение пропущено: трек слишком короткий для заданного времени (${duration} мс)")
            return 2_000L
        }

        val position = main.currentPosition
        val remaining = effectiveDuration - position

        nearEnd = remaining <= NEAR_END_MS
        val safety = CrossfadeMath.safetyMs(TrackTails.isKnown(current.mediaId) || outgoingEdges != null)
        val trigger = CrossfadeMath.triggerRemainingMs(fadeMs, speed) + safety
        val shadowAhead = CrossfadeMath.PREPARE_AHEAD_MS + QUEUE_COPY_AHEAD_MS

        if (phase == Phase.IDLE) {
            if (remaining > trigger + shadowAhead) {
                return ((remaining - (trigger + shadowAhead)) / 2L).coerceIn(50L, 2_000L)
            }

            // Слишком поздно для наложения (например, перемотали почти в самый конец).
            if (remaining < CrossfadeMath.MIN_FADE_MS * 2) {
                skipKey = key
                CrossfadeTrace.log("· наложение пропущено: слишком поздно (остаток $remaining мс)")
                return 2_000L
            }

            startShadow(current, next, nextIndex, key, speed, remaining, fadeMs, trigger, tailMs)
            return 40L
        }

        // SHADOW: второй плеер загружает следующий трек и копирует очередь.
        val player = ghost ?: return 0L

        if (key != shadowKey || next.mediaId != shadowNextId || remaining > trigger + shadowAhead + 1_500L) {
            val why = when {
                key != shadowKey -> "сменился текущий трек или его номер в очереди"
                next.mediaId != shadowNextId -> "сменился следующий трек"
                else -> "позиция откатилась назад (перемотка)"
            }

            resetGhost(why)
            return 40L
        }

        if (player.playerError != null) {
            startDipOut(key, trigger, "ошибка второго плеера")
            return 30L
        }

        // Слишком короткий следующий трек: после наложения не останется времени до следующего перехода.
        val nextDuration = player.duration

        if (player.playbackState == Player.STATE_READY && nextDuration != C.TIME_UNSET &&
            nextDuration - ghostStartMs < fadeMs + CrossfadeMath.MIN_NEXT_TAIL_MS
        ) {
            skip(key, "следующий трек слишком короткий: $nextDuration мс")
            return 2_000L
        }

        if (remaining <= trigger) {
            val now = SystemClock.elapsedRealtime()

            if (triggerCrossedAt == 0L) {
                triggerCrossedAt = now

                CrossfadeTrace.current?.let {
                    it.tTrigger = now
                    it.remainingAtTrigger = remaining
                    it.note(
                        "порог наложения пересечён: остаток $remaining мс; второй плеер ${CrossfadeTrace.playerLine(player)}, " +
                            "очередь скопирована $queueCopied"
                    )
                }
            }

            // Окно наложения — остаток трека за вычетом запаса: если трек начат или перемотан почти в конец,
            // наложение выходит короче заданного, но всё равно происходит.
            val window = remaining - safety

            if (player.playbackState == Player.STATE_READY && queueCopied) {
                if (window >= CrossfadeMath.MIN_FADE_MS) {
                    startFade(player, current, next, remaining, window, tailMs, speed)
                    return 25L
                }

                startDipOut(key, trigger, "до конца слишком мало для наложения")
                return 30L
            }

            // Второй плеер или очередь ещё не готовы: даём немного времени, потом затихаем сами,
            // а не обрываем трек.
            if (now - triggerCrossedAt > SHADOW_WAIT_MS ||
                remaining < CrossfadeMath.MIN_FADE_MS * 2 + safety
            ) {
                val reason = if (!queueCopied) "очередь не скопирована" else "состояние ${player.playbackState}"

                startDipOut(key, trigger, "второй плеер не подготовился ($reason)")
                return 30L
            }
        }

        return 40L
    }

    /**
     * Смена ролей: второй плеер (он уже звучит и стоит на входящем треке) становится основным, прежний основной
     * останавливается. Возвращает false, если сменить роли нельзя (очередь не совпала): тогда наложение
     * отменяется.
     */
    internal fun promote(): Boolean {
        val incoming = ghost ?: return false
        val outgoing = main
        val startedAt = SystemClock.elapsedRealtime()

        // Индекс входящего трека в очереди должен совпасть с тем, на который перешёл бы основной плеер.
        val targetIndex = if (earlyEnd) outgoing.currentMediaItemIndex else outgoing.nextMediaItemIndex

        if (incoming.playerError != null || incoming.currentMediaItem?.mediaId != expectedNextId) {
            val reason = "ошибка второго плеера: ${incoming.playerError != null}, " +
                "звучит ${incoming.currentMediaItem?.mediaId} вместо $expectedNextId"

            Diagnostics.event("Кроссфейд: смена ролей невозможна ($reason)")
            CrossfadeTrace.note("смена ролей невозможна: $reason")
            return false
        }

        // Последняя проверка: роли не меняются, если следующим в очереди уже стоит другой трек.
        if (!nextStillExpected(outgoing)) {
            Diagnostics.event("Кроссфейд: смена ролей невозможна (следующим в очереди стоит другой трек)")
            CrossfadeTrace.note("смена ролей невозможна: следующим в очереди стоит другой трек")
            return false
        }

        // Очередь менялась или копия не совпала: пересобираем её вокруг звучащего трека (звук не прерывается).
        if (queueDirty || incoming.mediaItemCount != outgoing.mediaItemCount || incoming.currentMediaItemIndex != targetIndex) {
            val failure = reconcileQueue(incoming, outgoing, targetIndex)

            if (failure != null) {
                Diagnostics.event("Кроссфейд: смена ролей невозможна ($failure)")
                CrossfadeTrace.note("смена ролей невозможна: $failure")
                return false
            }

            queueDirty = false
            CrossfadeTrace.current?.reconcileNote = "очередь второго плеера сверена при смене ролей"
        }

        val reconciledAt = SystemClock.elapsedRealtime()

        CrossfadeTrace.swapStep("сверка очереди", reconciledAt - startedAt)

        val shuffle = outgoing.shuffleModeEnabled
        val order = if (shuffle) shuffleOrderOf(outgoing) else null

        if (shuffle && order == null) {
            Diagnostics.event("Кроссфейд: смена ролей невозможна (порядок shuffle не получен)")
            CrossfadeTrace.note("смена ролей невозможна: порядок shuffle не получен")
            return false
        }

        // Настройки основного плеера переходят ко второму.
        incoming.repeatMode = outgoing.repeatMode
        incoming.playbackParameters = outgoing.playbackParameters
        incoming.skipSilenceEnabled = PlaybackOptions.skipSilence
        incoming.pauseAtEndOfMediaItems = outgoing.pauseAtEndOfMediaItems

        if (order != null) {
            incoming.setShuffleOrder(DefaultShuffleOrder(order, System.nanoTime()))
            incoming.shuffleModeEnabled = true
        }

        val propertiesAt = SystemClock.elapsedRealtime()

        CrossfadeTrace.swapStep("настройки и порядок shuffle", propertiesAt - reconciledAt)

        val early = earlyEnd
        val speed = outgoing.playbackParameters.speed

        ghost = outgoing
        main = incoming
        phase = Phase.IDLE
        mainFactor = 1f
        earlyEnd = false
        skipKey = null
        copyGeneration++
        queueCopied = false
        queueDirty = false
        shadowKey = null
        shadowNextId = null

        onPlayersSwapped(incoming, outgoing)

        val serviceAt = SystemClock.elapsedRealtime()

        CrossfadeTrace.swapStep("сервис (сессия, слушатели, громкость, фокус)", serviceAt - propertiesAt)

        // Прежний основной плеер: тишина, остановка; очередь он отдаст при следующей подготовке.
        outgoing.volume = 0f
        outgoing.playWhenReady = false
        outgoing.stop()
        updateBoostBlend(0f)

        val finishedAt = SystemClock.elapsedRealtime()

        CrossfadeTrace.swapStep("остановка старого плеера", finishedAt - serviceAt)
        CrossfadeTrace.swapStep("всего", finishedAt - startedAt)

        CrossfadeTrace.current?.let { CrossfadeTrace.swapDone(it, incoming.currentPosition, speed) }
        CrossfadeTrace.outcome(
            if (early) "переход выполнен (уходящий трек закончился раньше конца кривой)" else "переход выполнен"
        )
        scheduleProbes()

        Diagnostics.event(
            "Кроссфейд: плееры поменялись ролями за ${SystemClock.elapsedRealtime() - startedAt} мс" +
                if (early) " (уходящий трек закончился раньше конца кривой)" else ""
        )

        return true
    }

    /** Основной плеер сменил трек: своё наложение и запасное затухание продолжаются, любое другое отменяет. */
    fun onMainTransition(item: MediaItem?, reason: Int) {
        when (phase) {
            Phase.FADING -> {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && item?.mediaId == expectedNextId) {
                    // Звук в файле закончился раньше расчёта: «хвост» трека запоминается, в следующий раз
                    // наложение начнётся раньше. Роли меняются на ближайшем шаге.
                    TrackTails.record(outgoingId, lastRawRemaining)
                    earlyEnd = true
                    mainFactor = 0f
                    onMainFactor()
                    Diagnostics.event(
                        "Кроссфейд: основной плеер сам закончил трек (прогресс кривой " +
                            "${(lastFadeProgress * 100).toInt()}%, звук в файле закончился раньше расчёта)"
                    )
                    CrossfadeTrace.note(
                        "основной плеер сам закончил уходящий трек при прогрессе ${(lastFadeProgress * 100).toInt()}%: " +
                            "звук в файле кончился на ~$lastRawRemaining мс раньше длительности"
                    )
                } else {
                    abortFade("основной плеер сменил трек (${transitionName(reason)})")
                }
            }

            Phase.SHADOW -> resetGhost("основной плеер сменил трек (${transitionName(reason)})")

            Phase.ABORT -> Unit

            Phase.DIP_OUT -> {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    mainFactor = 0f
                    fadeProgressMs = 0L
                    lastStepAt = SystemClock.elapsedRealtime()
                    phase = Phase.DIP_IN
                } else {
                    cancel()
                }
            }

            Phase.DIP_IN -> cancel()

            Phase.IDLE -> Unit
        }

        // Новый трек: прежняя отметка «пропустить» к нему не относится (кроме текущего нарастания).
        if (phase != Phase.DIP_IN) skipKey = null

        refresh()
    }

    /** Перемотка основного плеера пользователем во время наложения отменяет его. */
    fun onMainDiscontinuity(reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return

        if (phase == Phase.FADING) {
            Diagnostics.event("Кроссфейд: перемотка пользователем, наложение отменено")
            abortFade("перемотка пользователем")
        }
    }

    /** Очередь основного плеера изменили (правка, перетаскивание, порядок shuffle): копия во втором плеере устарела. */
    fun onPlaylistChanged() {
        logQueueChange()

        // Прежнее «пропустить наложение» относилось к старому следующему треку: после правки очереди
        // (тот же альбом, слишком короткий следующий) решение принимается заново.
        if (phase == Phase.IDLE || phase == Phase.SHADOW) skipKey = null

        when (phase) {
            Phase.SHADOW -> resetGhost("очередь основного плеера изменилась: копия во втором плеере устарела")

            Phase.FADING -> {
                // Если следующим по-прежнему идёт звучащий трек, наложение продолжается, а копия очереди сверяется
                // с основной. Иначе пользователь изменил порядок: входящий трек плавно затихает.
                val target = if (earlyEnd) main.currentMediaItemIndex else main.nextMediaItemIndex
                val targetId = if (target in 0 until main.mediaItemCount) main.getMediaItemAt(target).mediaId else null

                CrossfadeTrace.current?.queueDirty = true

                if (targetId != null && targetId == expectedNextId) {
                    queueDirty = true
                    CrossfadeTrace.note("очередь изменена во время наложения, следующим остался тот же трек: копия будет сверена")
                } else {
                    abortFade("очередь изменена: следующим стал другой трек ($targetId вместо $expectedNextId)")
                }
            }

            else -> Unit
        }
    }

    // След для отчёта диагностики: правка очереди под конец трека и что после неё стоит следующим.
    private fun logQueueChange() {
        val duration = main.duration

        if (queueLoading() || duration == C.TIME_UNSET) return

        val remaining = duration - main.currentPosition
        val next = main.nextMediaItemIndex

        if (remaining > NEAR_END_MS || next == C.INDEX_UNSET) return

        Diagnostics.event(
            "Очередь изменена под конец трека: остаток $remaining мс, фаза кроссфейда $phase, " +
                "следующий «${main.getMediaItemAt(next).mediaMetadata.title}» (№${next + 1})"
        )
    }

    /** Стоит ли в очереди основного плеера следующим тот трек, который играет второй. */
    internal fun nextStillExpected(player: Player = main): Boolean {
        val target = if (earlyEnd) player.currentMediaItemIndex else player.nextMediaItemIndex

        return target in 0 until player.mediaItemCount && player.getMediaItemAt(target).mediaId == expectedNextId
    }

    /** Пауза и продолжение основного плеера передаются второму во время наложения. */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean) {
        when (phase) {
            Phase.FADING -> {
                ghost?.playWhenReady = playWhenReady
                lastStepAt = SystemClock.elapsedRealtime()
            }

            Phase.ABORT -> ghost?.playWhenReady = playWhenReady

            // Тень на паузе бесполезна: после продолжения она подготовится заново.
            Phase.SHADOW -> if (!playWhenReady) resetGhost("пауза основного плеера")

            Phase.DIP_OUT, Phase.DIP_IN -> lastStepAt = SystemClock.elapsedRealtime()

            Phase.IDLE -> Unit
        }

        refresh()
    }

    // Тень сброшена до начала наложения: попытка закрывается с причиной. [reason] пустой — тихий сброс без записи.
    internal fun traceNoFade(reason: String) {
        val attempt = CrossfadeTrace.current ?: return

        if (attempt.tFadeStart != 0L || attempt.finished) return

        CrossfadeTrace.outcome("не дошло до наложения: $reason")
        CrossfadeTrace.finishCurrent()
    }

    internal fun finish() {
        // Наложение закончилось без смены ролей: пропуск тишины возвращается по настройке.
        restoreSilenceSkip(main)
        resetGhost()
        mainFactor = 1f
        onMainFactor()
        updateBoostBlend(0f)
    }

    /** Прерывает наложение: второй плеер замолкает, основной возвращается к полной громкости. */
    fun cancel() {
        handler.removeCallbacks(tick)
        tickLastAt = 0L

        if (phase != Phase.IDLE || mainFactor != 1f) {
            // Жёсткая остановка звучащего второго плеера: на слух это резкий обрыв.
            if (phase == Phase.FADING && (ghost?.volume ?: 0f) > 0.05f) {
                CrossfadeTrace.hardCut()
                CrossfadeTrace.note("ЖЁСТКАЯ ОТМЕНА: звучащий второй плеер остановлен без затухания (громкость ${CrossfadeTrace.f2(ghost?.volume ?: 0f)})")
            }

            finish()
        }

        CrossfadeTrace.current?.let {
            if (!it.finished && it.outcome == "в процессе") CrossfadeTrace.outcome("прервано: кроссфейд отменён целиком (выключен, таймер сна или сбой)")
        }

        CrossfadeTrace.finishCurrent()
    }

    fun release() {
        handler.removeCallbacks(tick)
        postSwapGeneration++
        CrossfadeTrace.finishCurrent()
        copyGeneration++
        scanExecutor.shutdown()
        ghost?.release()
        ghost = null
        phase = Phase.IDLE
        mainFactor = 1f
    }

    internal companion object {
        const val EARLY_RAMP_MS = 500L

        // Сколько ждём готовности второго плеера и очереди после расчётного старта наложения.
        const val SHADOW_WAIT_MS = 2_500L

        // За сколько до подготовки второго плеера начинается копирование очереди: оно идёт порциями, а главный
        // поток на этом устройстве занят отрисовкой, и порция проходит раз в десятки-сотни миллисекунд.
        const val QUEUE_COPY_AHEAD_MS = 20_000L
        const val COPY_CHUNK = 400
        const val COPY_STEP_DELAY_MS = 16L

        // За сколько до конца трека приостанавливается фоновый анализ громкости.
        const val NEAR_END_MS = 35_000L

        // Плавная отмена наложения и сверка копии очереди во время наложения.
        const val ABORT_RAMP_MS = 250L
        const val RECONCILE_EVERY_MS = 300L

        // Когда после смены ролей (или отмены) снимаются показания звука и когда попытка закрывается.
        val PROBE_DELAYS_MS = longArrayOf(300L, 1_000L, 2_500L, 6_000L)
        const val PROBE_END_MS = 10_000L
    }
}
