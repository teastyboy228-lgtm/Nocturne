@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.CommandButton
import androidx.media3.common.C
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    internal val shuffleOrderCommand =
        SessionCommand(ACTION_SET_SHUFFLE_ORDER, Bundle.EMPTY)

    internal val pauseAtEndCommand =
        SessionCommand(ACTION_SET_PAUSE_AT_END, Bundle.EMPTY)

    internal val nextTrackCommand =
        SessionCommand(ACTION_NEXT_TRACK, Bundle.EMPTY)

    internal val applyOptionsCommand =
        SessionCommand(ACTION_APPLY_OPTIONS, Bundle.EMPTY)

    internal val sleepTimerCommand =
        SessionCommand(ACTION_SET_SLEEP_TIMER, Bundle.EMPTY)

    internal val mediaButtonPreferences: List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .setSlots(CommandButton.SLOT_BACK)
            .setDisplayName("Назад")
            .build(),

        CommandButton.Builder(CommandButton.ICON_PLAY)
            .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
            .setSlots(CommandButton.SLOT_CENTRAL)
            .setDisplayName("Пауза")
            .build(),

        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setSessionCommand(nextTrackCommand)
            .setDisplayName("Вперёд")
            .setSlots(CommandButton.SLOT_FORWARD)
            .build()
    )

    internal var mediaSession: MediaLibrarySession? = null

    // Каталог для Android Auto, Bluetooth-браузинга и часов; чтение MediaStore идёт в отдельном потоке.
    internal val libraryTree by lazy { LibraryTree(this) }
    internal val browseExecutor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    internal fun <T : Any> guarded(block: () -> LibraryResult<T>): LibraryResult<T> = try {
        block()
    } catch (_: SecurityException) {
        LibraryResult.ofError(LibraryResult.RESULT_ERROR_PERMISSION_DENIED)
    } catch (_: Exception) {
        LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN)
    }
    internal var player: ExoPlayer? = null

    // Слушатели основного плеера переходят вместе с ролью при смене плееров в кроссфейде (см. swapMainPlayer).
    private lateinit var mainListener: Player.Listener
    private lateinit var effectsListener: AnalyticsListener
    private var statsListener: AnalyticsListener? = null

    // Кроссфейд и выравнивание громкости (см. CrossfadeController, ReplayGainEngine).
    internal var crossfade: CrossfadeController? = null
    internal var rgTarget = 1f
    internal var rgVolume = 1f
    internal var rgBoostMb = 0
    internal var sleepFadeActive = false
    private val sessionCallback by lazy { buildSessionCallback() }

    internal lateinit var preferences: SharedPreferences

    internal val handler = Handler(Looper.getMainLooper())

    // ---- Параметры воспроизведения: скорость, пропуск тишины, эквалайзер, таймер сна ----

    // Режим «остановить после текущей песни» из настройки повтора; таймер сна добавляет свой.
    internal var pauseAtEndBase = false

    internal val effectSets = HashMap<Int, SessionEffects>()

    // Смена усиления плавная (около 0,3 с): внезапный скачок на старте трека слышен.
    internal val rgRamp = object : Runnable {
        override fun run() {
            val diff = rgTarget - rgVolume

            if (kotlin.math.abs(diff) < 0.01f) {
                rgVolume = rgTarget
                applyMainVolume()
                return
            }

            rgVolume += diff * 0.25f
            applyMainVolume()
            handler.postDelayed(this, 30L)
        }
    }

    // Именованный класс: у анонимного объекта с видимостью internal метод start() стал бы недоступен.
    internal inner class SleepFade : Runnable {
        private var startedAt = 0L

        fun start() {
            crossfade?.cancel()
            sleepFadeActive = true
            startedAt = SystemClock.elapsedRealtime()
            handler.post(this)
        }

        override fun run() {
            val activePlayer = player ?: return
            val progress = (SystemClock.elapsedRealtime() - startedAt).toFloat() / SLEEP_FADE_MS

            if (progress >= 1f) {
                // Громкость возвращается сразу после паузы, чтобы следующий запуск был обычным.
                activePlayer.pause()
                sleepFadeActive = false
                applyMainVolume()
                PlaybackOptions.clearSleep()
                updatePauseAtEnd()
            } else {
                activePlayer.volume = rgVolume * (1f - progress)
                handler.postDelayed(this, 200L)
            }
        }
    }

    internal val fadeRunnable = SleepFade()

    internal val sleepRunnable = Runnable { fadeRunnable.start() }

    // Счётчик «часто прослушиваемых» ведёт сервис: он работает, даже когда экран выключен
    // или приложение закрыто, в отличие от подсчёта в интерфейсе.
    internal val queueLoader = ProgressiveQueueLoader(handler)

    internal val playCounts = PlayCountTracker { mediaId -> incrementPlayCount(mediaId) }
        .also { it.onFinished = { id, ms, played -> ListenStats.record(applicationContext, id, ms, played) } }

    private fun incrementPlayCount(mediaId: String) {
        val id = mediaId.toLongOrNull() ?: return

        // Одна короткая транзакция вместо перезаписи всей строки счётчиков.
        StatsStore.get(this@PlaybackService).recordPlay(id, System.currentTimeMillis())
    }

    private var saveTicks = 0

    private val saveRunnable = object : Runnable {
        override fun run() {
            player?.let { activePlayer ->
                // Счётчик прослушиваний нужен каждую секунду (он считает время), а позицию
                // для восстановления достаточно писать раз в несколько секунд: запись в
                // SharedPreferences каждую секунду переписывала XML-файл на диске всё время музыки.
                // Пауза, смена трека и перемотка сохраняются сразу по событиям плеера.
                saveTicks++

                if (!activePlayer.isPlaying || saveTicks >= SAVE_EVERY_TICKS) {
                    saveTicks = 0
                    savePlaybackState(activePlayer)
                }

                playCounts.tick(
                    mediaId = activePlayer.currentMediaItem?.mediaId,
                    isPlaying = activePlayer.isPlaying,
                    positionMs = activePlayer.currentPosition,
                    durationMs = activePlayer.duration.coerceAtLeast(0L),
                    nowMs = SystemClock.elapsedRealtime()
                )
            }

            // Когда музыка на паузе, просыпаемся реже: меньше пробуждений процесса.
            val interval = if (player?.isPlaying == true) SAVE_INTERVAL_MS else IDLE_INTERVAL_MS
            handler.postDelayed(this, interval)
        }
    }

    // Все плееры создаются одинаково: роль основного или второго плеера кроссфейда меняется на ходу.
    private fun createPlayer(): ExoPlayer {
        // При включённом кроссфейде программные декодеры вперёд аппаратных: у аппаратных на слабых чипах
        // мало экземпляров, а оба плеера работают одновременно.
        val selector = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
            val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
            val software = all.filter { it.softwareOnly }

            if (PlaybackOptions.crossfadeEnabled && software.isNotEmpty()) software else all
        }

        val created = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setMediaCodecSelector(selector))
            // Держим CPU включённым при воспроизведении локальных файлов с выключенным экраном.
            .setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
            // Локальным файлам не нужен буфер на 50 секунд: короче буфер — меньше памяти и сборок мусора,
            // быстрее старт.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 30_000, 500, 1_000)
                    .build()
            )
            .build()

        // Аудиофокус и пауза при отключении наушников: по умолчанию выключен, включает основной плеер.
        created.setAudioAttributes(MAIN_AUDIO_ATTRIBUTES, false)
        created.preloadConfiguration = ExoPlayer.PreloadConfiguration(5_000_000L)
        created.setHandleAudioBecomingNoisy(true)

        return created
    }

    /**
     * Кроссфейд поменял плееры ролями: [newMain] уже звучит и стоит на входящем треке с полной очередью,
     * [oldMain] остановится сразу после возврата. Слушатели, сессия и аудиофокус переходят к новому плееру.
     */
    private fun swapMainPlayer(newMain: ExoPlayer, oldMain: ExoPlayer) {
        var stepAt = SystemClock.elapsedRealtime()

        fun step(name: String) {
            val now = SystemClock.elapsedRealtime()

            CrossfadeTrace.swapStep(name, now - stepAt)
            stepAt = now
        }

        // Фокус сначала берёт новый основной плеер, потом отпускает прежний: паузы без владельца нет.
        newMain.setAudioAttributes(MAIN_AUDIO_ATTRIBUTES, true)
        oldMain.setAudioAttributes(MAIN_AUDIO_ATTRIBUTES, false)
        step("  аудиофокус")

        oldMain.removeListener(mainListener)
        oldMain.removeAnalyticsListener(effectsListener)
        statsListener?.let { oldMain.removeAnalyticsListener(it) }

        newMain.addListener(mainListener)
        newMain.addAnalyticsListener(effectsListener)
        statsListener = PlaybackStats.attach(newMain)
        player = newMain
        step("  слушатели и статистика")

        mediaSession?.player = newMain
        step("  сессия (mediaSession.player)")

        val item = newMain.currentMediaItem

        applyReplayGain(item, smooth = false)
        step("  громкость и эффекты")

        // Если уходящий трек закончился сам раньше конца кривой, прежний основной плеер уже сообщил о переходе.
        if (playCounts.currentMediaId != item?.mediaId) {
            playCounts.finishedNaturally()
            playCounts.startItem(item?.mediaId, newMain.currentPosition, SystemClock.elapsedRealtime())
        }

        step("  счётчик прослушиваний")

        // Виджет и сохранение состояния не нужны в этот же миг: откладываем, чтобы смена ролей не занимала
        // главный поток (в журналах она занимала до 230 мс).
        lastSavedIndex = -1
        handler.postDelayed({
            val active = player ?: return@postDelayed
            val metadata = active.mediaMetadata

            WidgetUpdater.push(
                applicationContext,
                metadata.title?.toString().orEmpty(),
                metadata.artist?.toString().orEmpty(),
                active.isPlaying,
                active.currentMediaItem?.localConfiguration?.uri
            )
            scheduleQueueSave()
            savePlaybackState(active)
            handler.removeCallbacks(saveRunnable)
            handler.post(saveRunnable)
        }, POST_SWAP_WORK_DELAY_MS)
    }

    override fun onCreate() {
        super.onCreate()

        preferences = getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        )

        PlaybackOptions.load(applicationContext)
        // Профиль текущего выхода (динамик, наушники, Bluetooth) применяется до создания плеера.
        OutputProfiles.start(applicationContext)
        OutputProfiles.applyToPlayer = { handler.post { player?.let { applyPlaybackOptions(it) } } }
        ReplayGainEngine.init(applicationContext)

        val exoPlayer = createPlayer()
        player = exoPlayer
        ABRepeat.player = { player }
        ABRepeat.onChanged = { updatePauseAtEnd() }
        AutoResume.start(applicationContext, handler) { player }
        statsListener = PlaybackStats.attach(exoPlayer)

        // Анализ громкости библиотеки не мешает кроссфейду.
        ReplayGainEngine.pauseBackgroundWhen = { crossfade?.isBusy == true }
        Diagnostics.mark("Сервис воспроизведения: плеер создан")
        ServiceDiagnostics.start(
            context = applicationContext,
            handler = handler,
            player = { player },
            crossfade = { crossfade },
            rg = { Triple(rgVolume, rgTarget, rgBoostMb) },
            sleepFading = { sleepFadeActive },
            controllers = { mediaSession?.connectedControllers?.map { it.packageName }.orEmpty() },
            ownPlaying = {
                (if (player?.isPlaying == true) 1 else 0) + (if (crossfade?.isGhostPlaying() == true) 1 else 0)
            },
            effectsSummary = { SessionEffects.statusSummary() }
        )

        // Корректно управляем аудиофокусом Android: им владеет только основной плеер.
        exoPlayer.setAudioAttributes(MAIN_AUDIO_ATTRIBUTES, true)

        // Заранее готовим следующий трек очереди, чтобы переход был без паузы.
        exoPlayer.preloadConfiguration = ExoPlayer.PreloadConfiguration(5_000_000L)

        // Ставим музыку на паузу при отключении наушников.
        exoPlayer.setHandleAudioBecomingNoisy(true)

        crossfade = CrossfadeController(
            context = this,
            handler = handler,
            initialMain = exoPlayer,
            playerFactory = { createPlayer() },
            rgVolumeOf = { item -> resolveReplayGain(item).volume },
            rgBoostOf = { item -> resolveReplayGain(item).boostMb },
            onMainFactor = { applyMainVolume() },
            onBoostBlend = { applyEffects() },
            sleepFading = { sleepFadeActive },
            queueLoading = { queueLoader.loading },
            onPlayersSwapped = { newMain, oldMain ->
                swapMainPlayer(newMain, oldMain)
                EdgeSkip.apply(this)
            }
        )

        // Данные о громкости приходят из фонового потока: применяем их на главном.
        ReplayGainEngine.onUpdated = { updatedId ->
            handler.post {
                val current = player?.currentMediaItem

                if (updatedId == -1L || updatedId == current?.mediaId?.toLongOrNull()) {
                    applyReplayGain(current, smooth = true)
                }
            }
        }

        // Скорость, пропуск тишины и эквалайзер восстанавливаются вместе с сервисом.
        applyPlaybackOptions(exoPlayer)
        effectsListener = object : AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                applyEffects()
            }
        }
        exoPlayer.addAnalyticsListener(effectsListener)

        // Восстанавливаем очередь и позицию до подключения контроллера.
        restorePlayerState(exoPlayer)
        Diagnostics.mark("Сервис воспроизведения: восстановление очереди запущено")

        mainListener = object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events
                ) {
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                        events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
                    ) {
                        lastSavedIndex = -1
                        scheduleQueueSave()
                    }

                    // Начало и конец воспроизведения сразу возвращают частый цикл замеров.
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                        handler.removeCallbacks(saveRunnable)
                        handler.post(saveRunnable)
                        crossfade?.refresh()
                    }

                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) ||
                        events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                        events.contains(Player.EVENT_MEDIA_METADATA_CHANGED)
                    ) {
                        val metadata = player.mediaMetadata

                        WidgetUpdater.push(
                            applicationContext,
                            metadata.title?.toString().orEmpty(),
                            metadata.artist?.toString().orEmpty(),
                            player.isPlaying,
                            player.currentMediaItem?.localConfiguration?.uri
                        )
                    }

                    savePlaybackState(player)
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    // Перемотка откуда угодно (уведомление, наушники, виджет): сравнение с часами начинаем заново.
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) ServiceDiagnostics.onSeek()
                    crossfade?.onMainDiscontinuity(reason)
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    // Правка очереди делает копию очереди во втором плеере кроссфейда устаревшей.
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                        crossfade?.onPlaylistChanged()
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    crossfade?.onMainTransition(mediaItem, reason)
                    applyReplayGain(mediaItem, smooth = false)
                    EdgeSkip.apply(this@PlaybackService)

                    // AUTO и REPEAT — трек закончился сам; остальное (пропуск, смена списка) не в счёт.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                    ) {
                        playCounts.finishedNaturally()
                    }

                    playCounts.startItem(
                        mediaId = mediaItem?.mediaId,
                        positionMs = player?.currentPosition ?: 0L,
                        nowMs = SystemClock.elapsedRealtime()
                    )
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    // Конец очереди без повтора.
                    if (playbackState == Player.STATE_ENDED) {
                        playCounts.finishedNaturally()
                    }
                }

                override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                    // Временная потеря аудиофокуса (звонок, навигатор, помощник): кто-то забрал звук.
                    if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                        ServiceDiagnostics.onSuppression(playbackSuppressionReason)
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    crossfade?.onPlayWhenReadyChanged(playWhenReady)
                    AutoResume.onPlayWhenReady(reason)
                    ServiceDiagnostics.onPlayWhenReady(playWhenReady, reason)

                    // Режим «остановить после текущей песни».
                    if (!playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                    ) {
                        playCounts.finishedNaturally()

                        // Песня доиграла, таймер «до конца трека» сработал.
                        if (PlaybackOptions.sleepAfterTrack) {
                            PlaybackOptions.sleepAfterTrack = false
                            updatePauseAtEnd()
                        }
                    }
                }
            }
        exoPlayer.addListener(mainListener)

        mediaSession = MediaLibrarySession.Builder(this, exoPlayer, sessionCallback)
            .setBitmapLoader(CoverBitmapLoader(this))
            .setMediaButtonPreferences(mediaButtonPreferences)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

        // Периодически сохраняем позицию, в том числе во время музыки.
        handler.postDelayed(saveRunnable, SAVE_INTERVAL_MS)
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaLibrarySession? {
        return mediaSession
    }

    // Очередь хранится в отдельном файле, а не в SharedPreferences: иначе позиция,
    // которая сохраняется каждую секунду, заставляла бы переписывать весь XML вместе
    // с очередью на тысячи треков.
    internal val queueFile: File by lazy { File(filesDir, QUEUE_FILE_NAME) }

    internal val ioExecutor = Executors.newSingleThreadExecutor()
    internal val queueWriteSeq = AtomicLong(0L)

    internal val saveQueueRunnable = Runnable {
        player?.let { saveQueue(it, sync = false) }
    }

    internal var lastSavedIndex = -1
    internal var lastSavedPosition = -1L
    internal var lastSavedPlayWhenReady: Boolean? = null

    override fun onDestroy() {
        ShakeExtend.stop()
        ABRepeat.clear()
        ABRepeat.player = { null }
        ABRepeat.onChanged = {}
        AutoResume.stop(applicationContext)
        handler.removeCallbacks(saveRunnable)
        handler.removeCallbacks(saveQueueRunnable)
        handler.removeCallbacks(sleepRunnable)
        handler.removeCallbacks(fadeRunnable)
        handler.removeCallbacks(rgRamp)
        OutputProfiles.applyToPlayer = null
        ReplayGainEngine.onUpdated = null
        crossfade?.release()
        crossfade = null
        ServiceDiagnostics.stop()
        PlaybackOptions.clearSleep()
        releaseEffects()

        player?.let { activePlayer ->
            // При остановке сервиса пишем очередь синхронно, чтобы ничего не потерять.
            saveQueue(activePlayer, sync = true)
            savePlaybackState(activePlayer)
        }

        ioExecutor.shutdown()
        browseExecutor.shutdown()

        mediaSession?.release()
        mediaSession = null

        player?.release()
        player = null

        super.onDestroy()
    }

    companion object {
        // Параметры звука у всех плееров одинаковы: смена параметров на играющем плеере пересоздала бы AudioTrack.
        private val MAIN_AUDIO_ATTRIBUTES: androidx.media3.common.AudioAttributes =
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

        const val ACTION_NEXT_TRACK =
            "com.shadow.nocturne.ACTION_NEXT_TRACK"
        const val ACTION_SET_SHUFFLE_ORDER = "com.shadow.nocturne.SET_SHUFFLE_ORDER"
        const val KEY_SHUFFLE_ORDER = "shuffle_order"
        const val ACTION_SET_PAUSE_AT_END = "com.shadow.nocturne.SET_PAUSE_AT_END"
        const val KEY_PAUSE_AT_END = "pause_at_end"
        const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
        const val ACTION_EXTEND_SLEEP = "com.shadow.nocturne.EXTEND_SLEEP"
        const val ACTION_APPLY_OPTIONS = "com.shadow.nocturne.APPLY_OPTIONS"
        const val ACTION_SET_SLEEP_TIMER = "com.shadow.nocturne.SET_SLEEP_TIMER"
        const val KEY_SLEEP_MINUTES = "sleep_minutes"

        // Значение KEY_SLEEP_MINUTES: остановиться после текущей песни (0 — отмена, >0 — минуты).
        const val SLEEP_AFTER_TRACK = -1
        const val SLEEP_FADE_MS = 6_000L
        const val PREFS_NAME = "nocturne_playback_state"
        const val KEY_QUEUE = "queue"
        const val KEY_INDEX = "current_index"
        const val KEY_POSITION = "position"
        const val KEY_PLAY_WHEN_READY = "play_when_ready"

        const val SAVE_INTERVAL_MS = 1000L

        // Через сколько после смены ролей кроссфейда выполняются виджет и сохранение состояния.
        const val POST_SWAP_WORK_DELAY_MS = 600L

        // Позиция пишется на диск каждые SAVE_EVERY_TICKS замеров (по SAVE_INTERVAL_MS) во время музыки.
        const val SAVE_EVERY_TICKS = 5
        const val IDLE_INTERVAL_MS = 5000L
        const val MOST_PLAYED_PREFS = "nocturne_most_played"
        const val MOST_PLAYED_KEY = "counts"
        const val QUEUE_SAVE_DELAY_MS = 1500L
        const val QUEUE_FILE_NAME = "playback_queue.json"
    }
}
