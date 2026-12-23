@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Трассировка кроссфейда и событий звука. Работает всегда и почти ничего не стоит: пишет журнал в файл
 * (он переживает перезапуск процесса, а в отчёт попадает вместе с прежними запусками), считает показатели
 * каждого перехода и умеет объяснить, что именно пошло не так.
 */
internal object CrossfadeTrace {
    private const val FILE_NAME = "crossfade-journal.log"
    private const val MAX_FILE_BYTES = 420_000L
    private const val KEEP_BYTES = 220_000L
    private const val MAX_ATTEMPTS = 40
    private const val MEMORY_LINES = 600
    private const val STALL_SAMPLE_MS = 140L
    private const val SAMPLE_EVERY_MS = 500L

    private var appContext: Context? = null
    private var file: File? = null
    private var handler: Handler? = null
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nocturne-xfade-journal").apply { isDaemon = true }
    }
    private val memory = ArrayDeque<String>()
    private val attempts = ArrayDeque<FadeAttempt>()
    private var seq = 0
    private var written = 0
    private var monitor: LagMonitor? = null
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null

    // Последняя смена трека на каждом плеере: по ней считается, через сколько пошёл звук.
    private var lastTransitionAt = 0L
    private var lastTransitionLabel = ""

    @Volatile
    var current: FadeAttempt? = null
        private set

    private fun timeStamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())

    // ---------- журнал ----------

    @Synchronized
    fun init(context: Context, mainHandler: Handler) {
        if (appContext != null) return

        appContext = context.applicationContext
        handler = mainHandler
        file = File(context.applicationContext.filesDir, FILE_NAME)
        trimFile()
        log("=== запуск процесса, сборка ${buildLabel(context)} ===")
        log("Настройки: ${settingsLine()}")
    }

    fun buildLabel(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)

        "${info.versionName} (${info.longVersionCode})"
    } catch (_: Throwable) {
        "?"
    }

    /** Строка с настройками воспроизведения, которые влияют на переходы. */
    fun settingsLine(): String =
        "кроссфейд ${if (PlaybackOptions.crossfadeEnabled) "вкл" else "ВЫКЛ"}, ${PlaybackOptions.crossfadeSeconds} с, " +
            "кривая плавная, " +
            "не смешивать альбом: ${if (PlaybackOptions.crossfadeSkipSameAlbum) "да" else "нет"}, " +
            "скорость ${PlaybackOptions.speed}, пропуск тишины: ${if (PlaybackOptions.skipSilence) "да" else "нет"}, " +
            "ReplayGain: ${rgName(PlaybackOptions.rgMode)} (предусиление ${PlaybackOptions.rgPreampDb} дБ, " +
            "запас ${PlaybackOptions.rgFallbackDb} дБ, защита от клиппинга ${if (PlaybackOptions.rgPreventClip) "да" else "нет"}), " +
            "эквалайзер: ${if (PlaybackOptions.eqEnabled) "вкл, пресет ${PlaybackOptions.eqPreset}" else "выкл"}, " +
            "бас ${PlaybackOptions.bassBoost}, виртуализатор ${PlaybackOptions.virtualizer}, усиление ${PlaybackOptions.loudness}"

    private fun rgName(mode: Int) = when (mode) {
        PlaybackOptions.RG_TRACK -> "по треку"
        PlaybackOptions.RG_ALBUM -> "по альбому"
        else -> "выкл"
    }

    /** Добавляет строку в журнал: в память и (фоновым потоком) в файл. Можно вызывать из любого потока. */
    fun log(text: String) {
        val line = "${timeStamp()} $text"

        LiveRecorder.onJournal(text)

        synchronized(memory) {
            if (memory.size >= MEMORY_LINES) memory.pollFirst()
            memory.addLast(line)
        }

        val target = file ?: return

        writer.execute {
            try {
                target.appendText(line + "\n")
                written++

                if (written % 200 == 0 && target.length() > MAX_FILE_BYTES) trimFile()
            } catch (_: Throwable) {
                // Журнал не должен мешать воспроизведению.
            }
        }
    }

    private fun trimFile() {
        val target = file ?: return

        try {
            if (!target.exists() || target.length() <= MAX_FILE_BYTES) return

            val bytes = target.readBytes()
            val from = (bytes.size - KEEP_BYTES.toInt()).coerceAtLeast(0)
            var start = from

            while (start < bytes.size && bytes[start] != '\n'.code.toByte()) start++

            target.writeBytes(bytes.copyOfRange((start + 1).coerceAtMost(bytes.size), bytes.size))
        } catch (_: Throwable) {
        }
    }

    /** Хвост файла журнала (включая прежние запуски процесса), последние [maxLines] строк. */
    fun journalTail(maxLines: Int): List<String> {
        val target = file ?: return emptyList()

        return try {
            // Дать фоновому потоку дописать то, что уже в очереди.
            writer.submit(Runnable { }).get(500, java.util.concurrent.TimeUnit.MILLISECONDS)

            if (!target.exists()) emptyList() else target.readLines().takeLast(maxLines)
        } catch (_: Throwable) {
            synchronized(memory) { memory.toList().takeLast(maxLines) }
        }
    }

    fun journalSize(): Long = file?.takeIf { it.exists() }?.length() ?: 0L

    // ---------- попытка наложения ----------

    /** Начинает новую попытку; незавершённая предыдущая закрывается. */
    fun begin(): FadeAttempt {
        current?.let { finish(it, null) }

        val attempt = FadeAttempt(++seq)

        current = attempt

        synchronized(this) {
            attempts.addLast(attempt)

            while (attempts.size > MAX_ATTEMPTS) attempts.pollFirst()
        }

        attempt.cpuStartMs = Process.getElapsedCpuTime()
        attempt.cpuStartWall = attempt.t0
        attempt.gcStart = gcStats()
        attempt.heapStartMb = heapMb()
        attempt.env = envLine()
        attempt.cfgBefore = activePlaybackCount()
        monitor?.requestStop()
        monitor = LagMonitor(attempt).also { it.start() }
        registerPlaybackCallback(attempt)
        log("#${attempt.seq} начало попытки наложения")

        return attempt
    }

    /** Запись в журнал и в карточку текущей попытки. */
    fun note(text: String) {
        val attempt = current

        if (attempt == null) {
            log("· $text")
        } else {
            attempt.note(text)
            log("#${attempt.seq} $text")
        }
    }

    fun onTick(plannedMs: Long, gapMs: Long) {
        val attempt = current ?: return
        val late = gapMs - plannedMs

        attempt.ticks++

        if (late > attempt.tickMaxLate) attempt.tickMaxLate = late
        if (late >= 100) attempt.tickLate100++
        if (late >= 250) {
            attempt.tickLate250++
            attempt.note("опрос кроссфейда опоздал на $late мс")
        }
    }

    fun fadeStarted(attempt: FadeAttempt) {
        val now = SystemClock.elapsedRealtime()

        attempt.tFadeStart = now
        attempt.cpuFadeMs = Process.getElapsedCpuTime()
        attempt.cpuFadeWall = now
        attempt.cfgPeak = activePlaybackCount()
    }

    fun fadeSample(
        attempt: FadeAttempt,
        progress: Float,
        outGain: Float,
        inGain: Float,
        main: ExoPlayer,
        ghost: ExoPlayer
    ) {
        attempt.lastFadeProgress = progress

        val now = SystemClock.elapsedRealtime()

        if (!attempt.sampleDue(now, SAMPLE_EVERY_MS) || attempt.samples.size >= 90) return

        attempt.samples.add(
            "+${now - attempt.tFadeStart} мс: прогресс ${(progress * 100).toInt()}%, громкость уходящего ${f2(outGain)} → " +
                "основной ${f2(main.volume)}, входящего ${f2(inGain)} → второй ${f2(ghost.volume)}; " +
                "позиция основного ${main.currentPosition}, второго ${ghost.currentPosition}; " +
                "состояния ${stateName(main.playbackState)}/${stateName(ghost.playbackState)}, " +
                "играют ${main.isPlaying}/${ghost.isPlaying}"
        )
    }

    fun swapStep(name: String, ms: Long) {
        val attempt = current ?: return

        attempt.swapSteps[name] = (attempt.swapSteps[name] ?: 0L) + ms
    }

    /** Запоминает позицию нового основного плеера в момент смены: по ней потом проверяется непрерывность. */
    fun swapDone(attempt: FadeAttempt, positionMs: Long, speed: Float) {
        attempt.swapPosMs = positionMs
        attempt.swapAt = SystemClock.elapsedRealtime()
        attempt.swapSpeed = speed
        attempt.envAtSwap = envLine()
        attempt.cfgAfter = activePlaybackCount()
    }

    /** Наблюдение за звуком через некоторое время после смены ролей или отмены. */
    fun probe(afterMs: Long, main: ExoPlayer, ghost: ExoPlayer?) {
        val attempt = current ?: return
        val now = SystemClock.elapsedRealtime()
        val count = activePlaybackCount()

        if (afterMs >= 900L && attempt.cfgAfterLate < 0) attempt.cfgAfterLate = count

        var continuity = ""

        if (attempt.swapAt != 0L && main.isPlaying) {
            val expected = attempt.swapPosMs + ((now - attempt.swapAt) * attempt.swapSpeed).toLong()
            val diff = main.currentPosition - expected

            if (attempt.positionDiffMs == Long.MIN_VALUE || kotlin.math.abs(diff) > kotlin.math.abs(attempt.positionDiffMs)) {
                attempt.positionDiffMs = diff
            }

            continuity = ", отклонение позиции от ожидаемой ${signed(diff)} мс"
        }

        attempt.probes.add(
            "+$afterMs мс после смены: основной ${playerLine(main)}; старый ${ghost?.let { playerLine(it) } ?: "—"}; " +
                "активных потоков вывода $count$continuity"
        )
    }

    /** Итог попытки. Для отмены и запасного режима попытка остаётся открытой для наблюдения. */
    fun outcome(text: String) {
        val attempt = current ?: return

        attempt.outcome = text
        attempt.note("итог: $text")
        log("#${attempt.seq} итог: $text")
    }

    fun hardCut() {
        current?.hardCut = true
    }

    /** Завершает попытку: считает итоговые показатели, пишет карточку в журнал. */
    fun finishCurrent() {
        current?.let { finish(it, null) }
    }

    private fun finish(attempt: FadeAttempt, forcedOutcome: String?) {
        if (attempt.finished) return

        attempt.finished = true

        if (forcedOutcome != null) attempt.outcome = forcedOutcome

        val now = SystemClock.elapsedRealtime()

        attempt.gcEnd = gcStats()
        attempt.heapEndMb = heapMb()

        if (attempt.cpuFadeMs >= 0L) {
            // Нагрузка процессора за время от старта наложения до конца наблюдения (в долях одного ядра).
            val cpuMs = Process.getElapsedCpuTime() - attempt.cpuFadeMs
            val wall = (now - attempt.cpuFadeWall).coerceAtLeast(1L)

            attempt.note("процессор за наложение и наблюдение: ${cpuMs * 100 / wall}% одного ядра")
        }

        monitor?.requestStop()
        monitor = null
        unregisterPlaybackCallback()
        attempt.counters = attempt.counters.ifEmpty { "—" }
        evaluate(attempt)

        if (current === attempt) current = null

        val block = format(attempt, detailed = true)

        synchronized(memory) {
            block.forEach {
                if (memory.size >= MEMORY_LINES) memory.pollFirst()
                memory.addLast("    $it")
            }
        }

        LiveRecorder.block(block)

        val target = file ?: return
        val text = block.joinToString("\n") { "    $it" } + "\n"

        writer.execute {
            try {
                target.appendText(text)
            } catch (_: Throwable) {
            }
        }
    }

    // ---------- события плееров ----------

    /** Событие одного из плееров кроссфейда. [role] — «основной» или «второй» на момент события. */
    fun playerEvent(role: String, text: String, kind: Int = 0) {
        val attempt = current

        when (kind) {
            EVENT_UNDERRUN -> if (attempt != null) if (role == "основной") attempt.underrunMain++ else attempt.underrunGhost++
            EVENT_SINK_ERROR -> attempt?.let { it.sinkErrors++ }
            EVENT_CODEC_ERROR -> attempt?.let { it.codecErrors++ }
            EVENT_PLAYER_ERROR -> attempt?.let { it.playerErrors++ }
            EVENT_TRACK_INIT -> attempt?.let { it.trackInit++ }
            EVENT_TRACK_RELEASED -> attempt?.let { it.trackReleased++ }
        }

        if (attempt != null) {
            attempt.note("$role: $text")
            log("#${attempt.seq} $role: $text")
        } else {
            log("· $role: $text")
        }
    }

    /** Момент смены трека на плеере: от него считается задержка появления звука. */
    fun markTransition(label: String) {
        lastTransitionAt = SystemClock.elapsedRealtime()
        lastTransitionLabel = label
    }

    /** Звук реально пошёл: возвращает подпись с задержкой после последней смены трека. */
    fun soundStartedNote(): String {
        val since = SystemClock.elapsedRealtime() - lastTransitionAt

        return if (lastTransitionAt == 0L || since > 20_000L) "" else
            ", через $since мс после «$lastTransitionLabel»"
    }

    const val EVENT_UNDERRUN = 1
    const val EVENT_SINK_ERROR = 2
    const val EVENT_CODEC_ERROR = 3
    const val EVENT_PLAYER_ERROR = 4
    const val EVENT_TRACK_INIT = 5
    const val EVENT_TRACK_RELEASED = 6

    /** Состояние сервиса для отчёта (задаёт сервис; вызывать с главного потока). */
    @Volatile
    var statusProvider: (() -> List<String>)? = null

    /** Момент последней команды, менявшей позицию скачком (elapsedRealtime). */
    @Volatile
    var lastJumpCommandAt = 0L

    /** Команда плееру от контроллера (интерфейс, уведомление, Bluetooth). Записываются только важные. */
    fun commandNote(command: Int, packageName: String) {
        val name = when (command) {
            androidx.media3.common.Player.COMMAND_PLAY_PAUSE -> "play/pause"
            androidx.media3.common.Player.COMMAND_PREPARE -> "prepare"
            androidx.media3.common.Player.COMMAND_STOP -> "stop"
            androidx.media3.common.Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> "seekToDefaultPosition"
            androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> "seek в треке"
            androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> "предыдущий трек"
            androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS -> "назад (seekToPrevious)"
            androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> "следующий трек"
            androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT -> "вперёд (seekToNext)"
            androidx.media3.common.Player.COMMAND_SEEK_TO_MEDIA_ITEM -> "выбор трека в очереди"
            androidx.media3.common.Player.COMMAND_SET_SPEED_AND_PITCH -> "скорость"
            androidx.media3.common.Player.COMMAND_SET_SHUFFLE_MODE -> "shuffle"
            androidx.media3.common.Player.COMMAND_SET_REPEAT_MODE -> "повтор"
            androidx.media3.common.Player.COMMAND_CHANGE_MEDIA_ITEMS -> "правка очереди"
            androidx.media3.common.Player.COMMAND_SET_MEDIA_ITEM -> "setMediaItem"
            else -> return
        }

        val now = SystemClock.elapsedRealtime()

        // Перемотка и выбор трека скачком меняют позицию: живая проверка «в такт часам» не должна считать это ошибкой.
        if (name.startsWith("seek") || name.startsWith("выбор") || name.startsWith("предыдущий") || name.startsWith("следующий") ||
            name.startsWith("назад") || name.startsWith("вперёд") || name == "setMediaItem" || name == "правка очереди"
        ) {
            lastJumpCommandAt = now
        }

        current?.let { if (name == "play/pause" && it.swapAt != 0L && now >= it.swapAt) it.userPausedAfterSwap = true }

        if (packageName != appContext?.packageName) SystemEventWatcher.onExternalCommand(name, packageName)

        note("команда плееру: $name (от $packageName)")
    }

    // ---------- состояние плеера и окружения ----------

    fun stateName(state: Int): String = when (state) {
        androidx.media3.common.Player.STATE_IDLE -> "IDLE"
        androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
        androidx.media3.common.Player.STATE_READY -> "READY"
        androidx.media3.common.Player.STATE_ENDED -> "ENDED"
        else -> "?$state"
    }

    fun f2(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

    fun signed(value: Long): String = if (value >= 0) "+$value" else value.toString()

    /** Одна строка о состоянии плеера. Вызывать только с потока плеера (главного). */
    fun playerLine(player: ExoPlayer): String = try {
        val counters = player.audioDecoderCounters

        counters?.ensureUpdated()

        "${stateName(player.playbackState)}, играет ${player.isPlaying}, pwr ${player.playWhenReady}, " +
            "поз ${player.currentPosition}/${if (player.duration == C.TIME_UNSET) -1 else player.duration}, " +
            "буфер +${player.totalBufferedDuration} мс, громк ${f2(player.volume)}, сессия ${player.audioSessionId}, " +
            "№${player.currentMediaItemIndex}/${player.mediaItemCount}" +
            (counters?.let {
                ", декодер: выдано ${it.renderedOutputBufferCount}, пропущено ${it.skippedOutputBufferCount + it.skippedInputBufferCount}, " +
                    "сброшено ${it.droppedBufferCount}, запусков ${it.decoderInitCount}"
            } ?: "")
    } catch (error: Throwable) {
        "состояние недоступно (${error::class.java.simpleName})"
    }

    private fun gcStats(): LongArray = longArrayOf(
        stat("art.gc.gc-count"),
        stat("art.gc.gc-time"),
        stat("art.gc.blocking-gc-count"),
        stat("art.gc.blocking-gc-time")
    )

    private fun stat(name: String): Long = try {
        Debug.getRuntimeStat(name)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
        0L
    }

    private fun heapMb(): Int {
        val runtime = Runtime.getRuntime()

        return ((runtime.totalMemory() - runtime.freeMemory()) / 1_048_576L).toInt()
    }

    @Volatile
    private var envCache: String = "—"

    @Volatile
    private var envCacheAt: Long = 0L

    private val envRefreshing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val envExecutor = Executors.newSingleThreadExecutor { Thread(it, "nocturne-env").apply { isDaemon = true } }

    /**
     * Окружение: экран, питание, температура, память, маршрут звука, громкость, потоки.
     * На главном потоке не вызывает Binder (в v52 getCurrentThermalStatus в момент смены ролей держал поток до 299 мс):
     * отдаёт последний снимок, который обновляется в фоне.
     */
    fun envLine(): String {
        if (Looper.myLooper() != Looper.getMainLooper()) return envLineNow()

        val now = SystemClock.elapsedRealtime()

        if (now - envCacheAt > ENV_CACHE_MS && envRefreshing.compareAndSet(false, true)) {
            try {
                envExecutor.execute {
                    try {
                        envCache = envLineNow()
                        envCacheAt = SystemClock.elapsedRealtime()
                    } finally {
                        envRefreshing.set(false)
                    }
                }
            } catch (_: Throwable) {
                envRefreshing.set(false)
            }
        }

        val age = if (envCacheAt == 0L) -1L else now - envCacheAt

        return if (age < 0L) "снимок окружения ещё не готов" else "$envCache (снимок ${age / 1000} с назад)"
    }

    private const val ENV_CACHE_MS = 2_000L

    private fun envLineNow(): String {
        val context = appContext ?: return "—"

        return try {
            val power = context.getSystemService(PowerManager::class.java)
            val audio = context.getSystemService(AudioManager::class.java)
            val activity = context.getSystemService(android.app.ActivityManager::class.java)
            val memInfo = android.app.ActivityManager.MemoryInfo()

            activity?.getMemoryInfo(memInfo)

            val route = try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()

                audio?.getAudioDevicesForAttributes(attrs)?.joinToString("+") { "${it.productName}/тип${it.type}" } ?: "?"
            } catch (_: Throwable) {
                "?"
            }

            val thermalStatus = power?.currentThermalStatus
            val thermal = when (thermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "норма"
                PowerManager.THERMAL_STATUS_LIGHT -> "лёгкий нагрев"
                PowerManager.THERMAL_STATUS_MODERATE -> "умеренный нагрев"
                PowerManager.THERMAL_STATUS_SEVERE -> "сильный нагрев"
                null -> "?"
                else -> "критично ($thermalStatus)"
            }

            "экран ${if (power?.isInteractive == true) "включён" else "ВЫКЛЮЧЕН"}, " +
                "Doze ${if (power?.isDeviceIdleMode == true) "ДА" else "нет"}, " +
                "экономия ${if (power?.isPowerSaveMode == true) "ДА" else "нет"}, нагрев: $thermal, " +
                "ОЗУ свободно ${memInfo.availMem / 1_048_576L} МБ${if (memInfo.lowMemory) " (МАЛО)" else ""}, " +
                "куча ${heapMb()} МБ, потоков ${Diagnostics.readThreadCount()}, " +
                "маршрут: $route, громкость ${audio?.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}, " +
                "режим аудио ${audio?.mode}"
        } catch (error: Throwable) {
            "окружение недоступно (${error::class.java.simpleName})"
        }
    }

    // Система на некоторых прошивках (TECNO KL6, Android 14) отдаёт пустой список потоков даже при играющей музыке.
    // Пока список ни разу не был непустым, число потоков неизвестно (-1), и по нему не делаются выводы.
    @Volatile
    private var configsVisible = false

    private fun ownPlaybackConfigs(): List<String> {
        val audio = appContext?.getSystemService(AudioManager::class.java) ?: return emptyList()

        return try {
            val all = audio.activePlaybackConfigurations.map { it.toString() }
            val marker = "u/pid:${Process.myUid()}/"

            // Обычному приложению система скрывает uid/pid (u/pid:-1/-1) и отдаёт только его собственные потоки.
            val mine = all.filter { it.contains(marker) || it.contains("u/pid:-1/") }

            if (all.isNotEmpty()) configsVisible = true

            if (mine.isNotEmpty() || all.any { it.contains("u/pid:") }) mine else all
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Сколько потоков вывода активно у приложения; -1, если система не показывает их на этом устройстве. */
    fun activePlaybackCount(): Int {
        val count = ownPlaybackConfigs().size

        return if (count == 0 && !configsVisible) -1 else count
    }

    private fun registerPlaybackCallback(attempt: FadeAttempt) {
        unregisterPlaybackCallback()

        val audio = appContext?.getSystemService(AudioManager::class.java) ?: return
        val mainHandler = handler ?: return
        val uid = Process.myUid()

        val callback = object : AudioManager.AudioPlaybackCallback() {
            private var last = -1

            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                val mine = configs.filter {
                    val text = it.toString()

                    text.contains("u/pid:$uid/") || text.contains("u/pid:-1/")
                }
                val count = mine.size

                if (configs.isNotEmpty()) configsVisible = true

                if (count == last) return

                last = count
                attempt.note("система: активных потоков вывода стало $count")
                if (count > attempt.cfgPeak) attempt.cfgPeak = count
            }
        }

        try {
            audio.registerAudioPlaybackCallback(callback, mainHandler)
            playbackCallback = callback
        } catch (_: Throwable) {
        }
    }

    private fun unregisterPlaybackCallback() {
        val callback = playbackCallback ?: return

        playbackCallback = null

        try {
            appContext?.getSystemService(AudioManager::class.java)?.unregisterAudioPlaybackCallback(callback)
        } catch (_: Throwable) {
        }
    }

    // ---------- замер отклика главного потока ----------

    private class LagMonitor(private val attempt: FadeAttempt) : Thread("nocturne-xfade-lag") {
        @Volatile
        private var stopped = false
        private val main = Handler(Looper.getMainLooper())

        init {
            isDaemon = true
        }

        fun requestStop() {
            stopped = true
        }

        override fun run() {
            val mainThread = Looper.getMainLooper().thread

            while (!stopped) {
                val ran = AtomicLong(0L)
                val posted = SystemClock.uptimeMillis()

                main.post { ran.set(SystemClock.uptimeMillis()) }

                var sampled = false

                while (!stopped && ran.get() == 0L) {
                    try {
                        Thread.sleep(10)
                    } catch (_: InterruptedException) {
                        return
                    }

                    if (!sampled && SystemClock.uptimeMillis() - posted > STALL_SAMPLE_MS) {
                        sampled = true

                        val frames = mainThread.stackTrace
                            .take(14)
                            .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }

                        attempt.addStall("+${SystemClock.elapsedRealtime() - attempt.t0} мс главный поток занят дольше $STALL_SAMPLE_MS мс, стек: $frames")
                    }
                }

                val ranAt = ran.get()

                if (ranAt != 0L) attempt.lag(ranAt - posted)

                try {
                    Thread.sleep(30)
                } catch (_: InterruptedException) {
                    return
                }
            }
        }
    }

    // ---------- разбор попытки ----------

    private fun evaluate(a: FadeAttempt) {
        val swapTotal = a.swapSteps["всего"] ?: 0L

        if (swapTotal > 120) a.flags.add("смена ролей заняла $swapTotal мс (порог 120): интерфейс и звук могли подвиснуть")

        if (a.remainingAtTrigger >= 0 && a.remainingAtFade >= 0) {
            val late = a.remainingAtTrigger - a.remainingAtFade

            if (late > 400) a.flags.add("наложение стартовало на $late мс позже расчёта: второй плеер или очередь не были готовы вовремя")
        }

        if (a.tFadeStart != 0L && a.tFadeEnd != 0L && !a.earlyEnd && a.windowMs > 0) {
            val real = a.tFadeEnd - a.tFadeStart

            if (real < a.windowMs * 8 / 10) a.flags.add("наложение закончилось за $real мс при окне ${a.windowMs} мс")
        }

        if (a.tReady != 0L && a.tReady - a.t0 > 1_500) a.flags.add("второй плеер готовился ${a.tReady - a.t0} мс (порог 1500)")
        if (a.tickMaxLate >= 200) a.flags.add("опрос кроссфейда запаздывал до ${a.tickMaxLate} мс")
        if (a.lagMax >= 120) a.flags.add("главный поток откликался с задержкой до ${a.lagMax} мс (≥100 мс: ${a.lag100} раз)")
        if (a.stalls.isNotEmpty()) a.flags.add("зафиксированы зависания главного потока со стеком: ${a.stalls.size}")
        if (a.underrunMain + a.underrunGhost > 0) a.flags.add("нехватка аудиоданных (underrun): основной ${a.underrunMain}, второй ${a.underrunGhost}")
        if (a.sinkErrors > 0) a.flags.add("ошибки аудиовывода: ${a.sinkErrors}")
        if (a.codecErrors > 0) a.flags.add("ошибки аудиодекодера: ${a.codecErrors}")
        if (a.playerErrors > 0) a.flags.add("ошибки плеера: ${a.playerErrors}")
        if (a.hardCut) a.flags.add("входящий трек был оборван резко (звучал и был остановлен без затухания)")
        if (a.cfgAfterLate > 1 && configsVisible) a.flags.add("через секунду после смены активных потоков вывода ${a.cfgAfterLate}: возможно, звучат два плеера сразу")
        if (a.cfgAfterLate == 0 && configsVisible && !a.userPausedAfterSwap) a.flags.add("через секунду после смены нет активных потоков вывода: возможно, звук пропал")

        if (a.positionDiffMs != Long.MIN_VALUE && kotlin.math.abs(a.positionDiffMs) > 250) {
            a.flags.add("позиция после смены отличалась от ожидаемой на ${signed(a.positionDiffMs)} мс (скачок или остановка)")
        }

        val gcBlocking = a.gcEnd[3] - a.gcStart[3]

        if (gcBlocking > 150) a.flags.add("блокирующая сборка мусора за время попытки: $gcBlocking мс")

        if (!a.outcome.startsWith("переход выполнен")) a.flags.add("наложения не получилось: ${a.outcome}")
    }

    private fun format(a: FadeAttempt, detailed: Boolean): List<String> {
        val out = ArrayList<String>()
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(a.wallStartMs))
        val verdict = if (a.flags.isEmpty()) "замечаний нет" else "замечаний: ${a.flags.size}"

        out.add("#${a.seq} $time — ${a.outcome.uppercase(Locale.ROOT)} ($verdict)")

        if (a.outcome.startsWith("не дошло")) {
            out.add("  ${a.outTitle} → ${a.inTitle}; тень запущена при остатке ${a.remainingAtShadow} мс, очередь ${a.queueSize} треков")
            a.events.takeLast(12).forEach { out.add("    $it") }

            return out
        }
        out.add("  уходящий: ${a.outTitle} (id ${a.outId}, ${a.outDurationMs} мс, №${a.outIndex} из ${a.queueSize}); входящий: ${a.inTitle} (id ${a.inId}, ${a.inDurationMs} мс)")
        out.add("  очередь: shuffle ${a.shuffle}, повтор ${a.repeat}, скорость ${a.speed}; хвост ${a.tailMs} мс (${if (a.tailKnown) "известен" else "не измерен"})")
        out.add("  настройки: ${a.settings}")
        out.add(
            "  расчёт: заданное наложение ${a.plannedFadeMs} мс, старт при остатке ${a.triggerMs} мс; " +
                "тень запущена при остатке ${a.remainingAtShadow} мс; порог пересечён при остатке ${a.remainingAtTrigger}; " +
                "наложение стартовало при остатке ${a.remainingAtFade}; окно ${a.windowMs} мс"
        )
        out.add(
            "  подготовка: второй плеер готов через ${if (a.tReady == 0L) "—" else "${a.tReady - a.t0} мс"}" +
                (if (a.ghostDecoder.isNotEmpty()) " (декодер ${a.ghostDecoder}, ${a.ghostDecoderInitMs} мс)" else "") +
                ", очередь скопирована через ${if (a.tCopied == 0L) "—" else "${a.tCopied - a.t0} мс"} (${a.copyCount} треков), перезапусков тени ${a.shadowResets}"
        )
        out.add(
            "  наложение: длилось ${if (a.tFadeStart == 0L || a.tFadeEnd == 0L) "—" else "${a.tFadeEnd - a.tFadeStart} мс"}, " +
                "кривая дошла до ${(a.lastFadeProgress * 100).toInt()}%, файл закончился раньше: ${a.earlyEnd}, очередь менялась: ${a.queueDirty}" +
                (if (a.reconcileNote.isNotEmpty()) " (${a.reconcileNote})" else "")
        )

        if (a.swapSteps.isNotEmpty()) {
            out.add("  смена ролей, мс: " + a.swapSteps.entries.joinToString(", ") { "${it.key} ${it.value}" })
        }

        out.add(
            "  опрос: шагов ${a.ticks}, максимальное опоздание ${a.tickMaxLate} мс (≥100 мс: ${a.tickLate100}, ≥250 мс: ${a.tickLate250}); " +
                "главный поток: замеров ${a.lagSamples}, макс. задержка ${a.lagMax} мс (≥50: ${a.lag50}, ≥100: ${a.lag100}, ≥250: ${a.lag250})"
        )
        out.add(
            "  звук: underrun основной ${a.underrunMain}, второй ${a.underrunGhost}; ошибки вывода ${a.sinkErrors}, декодера ${a.codecErrors}, плеера ${a.playerErrors}; " +
                "AudioTrack создано ${a.trackInit}, освобождено ${a.trackReleased}; активных потоков вывода: до ${a.cfgBefore}, пик ${a.cfgPeak}, " +
                "сразу после смены ${a.cfgAfter}, через секунду ${a.cfgAfterLate}"
        )
        out.add(
            "  ресурсы: сборок мусора ${a.gcEnd[0] - a.gcStart[0]} (${a.gcEnd[1] - a.gcStart[1]} мс, блокирующих ${a.gcEnd[2] - a.gcStart[2]} на ${a.gcEnd[3] - a.gcStart[3]} мс), " +
                "куча ${a.heapStartMb} → ${a.heapEndMb} МБ"
        )
        out.add("  окружение в начале: ${a.env}")

        if (a.envAtSwap.isNotEmpty()) out.add("  окружение при смене: ${a.envAtSwap}")

        a.flags.forEach { out.add("  [ЗАМЕЧАНИЕ] $it") }

        if (a.userPausedAfterSwap) out.add("  [ИНФО] после смены ролей пользователь поставил паузу: отсутствие потоков вывода ожидаемо")

        if (a.diagLagMax > 0L || a.diagStalls.isNotEmpty()) {
            out.add("  [ИНФО] во время попытки работала полная диагностика (задержка главного потока до ${a.diagLagMax} мс): это её нагрузка, к приложению не относится")
        }

        if (detailed) {
            a.stalls.forEach { out.add("  [ЗАВИСАНИЕ] $it") }
            a.probes.forEach { out.add("  наблюдение $it") }
            if (a.samples.isNotEmpty()) out.add("  кривая (каждые ~500 мс):")
            a.samples.forEach { out.add("    $it") }
            if (a.events.isNotEmpty()) out.add("  события:")
            a.events.forEach { out.add("    $it") }
        }

        return out
    }

    // ---------- отчёт ----------

    /** Добавляет в отчёт диагностики всё, что известно о кроссфейде и звуке. */
    fun appendReport(report: DiagnosticReport, context: Context) {
        report.line("Настройки сейчас: ${settingsLine()}")
        report.line("Сборка приложения: ${buildLabel(context)}")
        report.line("Журнал на диске: ${journalSize() / 1024} КБ (хранится ${MAX_FILE_BYTES / 1024} КБ, переживает перезапуск процесса)")

        val finished = synchronized(this) { attempts.filter { it.finished } }
        val open = synchronized(this) { attempts.filter { !it.finished } }

        if (!PlaybackOptions.crossfadeEnabled) {
            report.check(CheckStatus.INFO, "Кроссфейд выключен в настройках: попыток наложения не будет")
        }

        if (finished.isEmpty() && open.isEmpty()) {
            report.line("С запуска процесса попыток наложения не было (нужно, чтобы кроссфейд был включён и подряд играли треки разных альбомов)")
        } else {
            summary(report, finished)

            report.line("Все попытки с запуска процесса (кратко):")
            (finished + open).forEach { a ->
                report.line(
                    "  #${a.seq} ${SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(a.wallStartMs))} ${a.outcome}" +
                        (if (a.flags.isNotEmpty()) " | ${a.flags.joinToString("; ")}" else "")
                )
            }

            val bad = finished.filter { it.flags.isNotEmpty() }
            val detailed = (finished.takeLast(3) + bad.takeLast(6)).distinctBy { it.seq }.sortedBy { it.seq }

            report.line("")
            report.line("Подробно (последние три и проблемные):")

            detailed.forEach { a -> format(a, detailed = true).forEach { report.line(it) } }
            open.forEach { a -> report.line("#${a.seq} ещё идёт: ${a.outcome}") }
        }

        report.line("")
        report.line("Журнал кроссфейда и событий звука (последние строки, включая прежние запуски):")
        journalTail(260).forEach { report.line("  $it") }
    }

    private fun summary(report: DiagnosticReport, finished: List<FadeAttempt>) {
        if (finished.isEmpty()) return

        val ok = finished.count { it.outcome.startsWith("переход выполнен") }
        val swaps = finished.mapNotNull { it.swapSteps["всего"] }
        val lates = finished.mapNotNull { a ->
            if (a.remainingAtTrigger >= 0 && a.remainingAtFade >= 0) a.remainingAtTrigger - a.remainingAtFade else null
        }

        report.line("Попыток наложения: ${finished.size}, успешных смен ролей: $ok")
        report.line("Смена ролей, мс (медиана / p95 / макс): ${percentile(swaps, 50.0)} / ${percentile(swaps, 95.0)} / ${swaps.maxOrNull() ?: 0}")
        report.line("Опоздание старта наложения, мс (медиана / p95 / макс): ${percentile(lates, 50.0)} / ${percentile(lates, 95.0)} / ${lates.maxOrNull() ?: 0}")
        report.line("Задержка главного потока во время наложения, мс (макс по попыткам): ${finished.maxOfOrNull { it.lagMax } ?: 0}")

        val withFlags = finished.count { it.flags.isNotEmpty() }

        report.check(
            if (ok == finished.size) CheckStatus.OK else CheckStatus.WARN,
            "Успешных смен ролей: $ok из ${finished.size}"
        )
        report.check(
            if (withFlags == 0) CheckStatus.OK else CheckStatus.WARN,
            "Попыток с замечаниями: $withFlags из ${finished.size}"
        )

        val cuts = finished.count { it.hardCut }

        if (cuts > 0) report.check(CheckStatus.WARN, "Резких обрывов входящего трека: $cuts")

        val doubles = finished.count { it.cfgAfterLate > 1 }

        if (doubles > 0) report.check(CheckStatus.WARN, "После смены оставалось больше одного потока вывода: $doubles раз (возможное задвоение звука)")

        val slowSwaps = swaps.count { it > 120 }

        if (slowSwaps > 0) report.check(CheckStatus.WARN, "Смена ролей дольше 120 мс: $slowSwaps раз (максимум ${swaps.maxOrNull()} мс)")
    }
}
