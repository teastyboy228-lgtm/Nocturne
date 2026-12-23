package com.shadow.nocturne

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/**
 * Слушатель событий системы, которые могут конфликтовать с воспроизведением: потеря аудиофокуса, звонки и смена
 * режима аудио, чужое воспроизведение, смена маршрута (наушники, Bluetooth), экономия заряда, Doze, нагрев,
 * «Не беспокоить», изменение громкости, установка и обновление других приложений, смена времени.
 * Каждое событие попадает в запись в реальном времени (строки со значком ⚡) и в отчёт диагностики.
 * Слушатели только пишут события, поэтому почти ничего не стоят. Запускается один раз из сервиса воспроизведения.
 */
internal object SystemEventWatcher {
    private const val MAX_EVENTS = 300

    private val events = ArrayDeque<String>()
    private val counters = ConcurrentHashMap<String, Int>()
    private var started = false
    private var appContext: Context? = null
    private var mainHandler: Handler? = null
    private var lastForeign = 0
    private var lastVolume = -1

    /** Сколько плееров приложения звучит прямо сейчас (задаёт сервис). */
    @Volatile
    var ownPlaying: () -> Int = { 0 }

    private fun stamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())

    private fun record(kind: String, text: String) {
        val line = "${stamp()} $text"

        synchronized(events) {
            if (events.size >= MAX_EVENTS) events.removeFirst()
            events.addLast(line)
        }

        counters.merge(kind, 1) { a, b -> a + b }
        LiveRecorder.line("⚡ $text")
    }

    /** Последние события системы, новые в конце. */
    fun recent(limit: Int): List<String> = synchronized(events) { events.toList().takeLast(limit) }

    /** Сколько событий каждого вида случилось с запуска процесса. */
    fun counts(): Map<String, Int> = counters.toMap()

    fun kindLabel(kind: String): String = when (kind) {
        "focus" -> "потери аудиофокуса и подавление звука"
        "foreign" -> "чужое воспроизведение"
        "mode" -> "смена режима аудио (звонки, связь)"
        "route" -> "смена маршрута звука"
        "power" -> "энергосбережение, Doze, экран, зарядка"
        "thermal" -> "нагрев"
        "dnd" -> "«Не беспокоить» и режим звонка"
        "volume" -> "громкость музыки"
        "package" -> "установка/обновление/удаление приложений"
        "time" -> "время, часовой пояс, язык"
        "command" -> "команды плееру от других приложений"
        else -> kind
    }

    fun start(context: Context, handler: Handler) {
        synchronized(this) {
            if (started) return

            started = true
        }

        val ctx = context.applicationContext

        appContext = ctx
        mainHandler = handler

        registerReceivers(ctx)
        registerAudio(ctx, handler)
        registerPower(ctx, handler)
        record("power", "наблюдение за событиями системы запущено")
    }

    private fun registerReceivers(ctx: Context) {
        try {
            val filter = IntentFilter().apply {
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_OKAY)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
                addAction("android.os.action.LOW_POWER_STANDBY_ENABLED_CHANGED")
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }

            ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

            val packages = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }

            ContextCompat.registerReceiver(ctx, receiver, packages, ContextCompat.RECEIVER_EXPORTED)
        } catch (error: Throwable) {
            record("power", "не удалось подписаться на события системы: ${error::class.java.simpleName}")
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

            when (action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY ->
                    record("route", "система: устройство вывода звука отключено (звук «стал шумным»), плеер ставится на паузу")
                Intent.ACTION_HEADSET_PLUG ->
                    record("route", "проводная гарнитура: ${if (intent.getIntExtra("state", 0) == 1) "подключена" else "отключена"}")
                Intent.ACTION_SCREEN_ON -> record("power", "экран включён")
                Intent.ACTION_SCREEN_OFF -> record("power", "экран выключен")
                Intent.ACTION_POWER_CONNECTED -> record("power", "зарядка подключена")
                Intent.ACTION_POWER_DISCONNECTED -> record("power", "зарядка отключена")
                Intent.ACTION_BATTERY_LOW -> record("power", "система: низкий заряд батареи")
                Intent.ACTION_BATTERY_OKAY -> record("power", "система: заряд батареи в норме")
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED ->
                    record("power", "режим экономии заряда: ${if (power?.isPowerSaveMode == true) "ВКЛЮЧЁН" else "выключен"}")
                PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED ->
                    record("power", "Doze (глубокий сон): ${if (power?.isDeviceIdleMode == true) "ВКЛЮЧИЛСЯ" else "закончился"}")
                "android.os.action.LOW_POWER_STANDBY_ENABLED_CHANGED" ->
                    record("power", "режим низкого энергопотребления в ожидании: изменился")
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

                    record("dnd", "«Не беспокоить»: ${ConflictKnowledge.interruptionFilterName(nm?.currentInterruptionFilter ?: 0)}")
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION ->
                    record("dnd", "режим звонка изменён: ${intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)} (0 без звука, 1 вибро, 2 звук)")
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) == AudioManager.STREAM_MUSIC) {
                        val value = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)

                        if (value != lastVolume) {
                            lastVolume = value
                            record("volume", "громкость музыки: $value")
                        }
                    }
                }
                Intent.ACTION_TIME_CHANGED -> record("time", "системное время изменено вручную или по сети")
                Intent.ACTION_TIMEZONE_CHANGED -> record("time", "часовой пояс изменён")
                Intent.ACTION_LOCALE_CHANGED -> record("time", "язык системы изменён")
                Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_REPLACED -> {
                    val name = intent.data?.schemeSpecificPart ?: return
                    val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)

                    when {
                        action == Intent.ACTION_PACKAGE_REPLACED -> record("package", "приложение обновлено: $name")
                        action == Intent.ACTION_PACKAGE_REMOVED && replacing -> Unit
                        action == Intent.ACTION_PACKAGE_ADDED && replacing -> Unit
                        action == Intent.ACTION_PACKAGE_ADDED -> record("package", "приложение установлено: $name")
                        else -> record("package", "приложение удалено: $name")
                    }
                }
            }
        }
    }

    private fun routeTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "динамик"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "разговорный динамик"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "проводные наушники"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO (режим звонка)"
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        else -> "тип $type"
    }

    private fun registerAudio(ctx: Context, handler: Handler) {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val executor = Executor { handler.post(it) }

        try {
            audio.addOnModeChangedListener(executor, AudioManager.OnModeChangedListener { mode ->
                record("mode", "режим аудио: ${ConflictKnowledge.audioModeName(mode)} ($mode)")
            })
        } catch (_: Throwable) {
        }

        try {
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    addedDevices.filter { it.isSink }.forEach {
                        record("route", "устройство вывода подключено: ${routeTypeName(it.type)} ${it.productName}".trim())
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    removedDevices.filter { it.isSink }.forEach {
                        record("route", "устройство вывода отключено: ${routeTypeName(it.type)} ${it.productName}".trim())
                    }
                }
            }, handler)
        } catch (_: Throwable) {
        }

        val recheck = Runnable { checkForeign(ctx, audio) }

        try {
            audio.registerAudioPlaybackCallback(object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                    // Состояние плееров приложения обновляется чуть позже системного сигнала: даём ему установиться.
                    handler.removeCallbacks(recheck)
                    handler.postDelayed(recheck, 1_200L)
                }
            }, handler)
        } catch (_: Throwable) {
        }
    }

    private fun checkForeign(ctx: Context, audio: AudioManager) {
        val (foreign, description) = foreignPlayback(audio)

        if (foreign == lastForeign) return

        lastForeign = foreign

        if (foreign > 0) {
            record("foreign", "чужое воспроизведение звука: $foreign поток(ов) ($description); на переднем плане: ${foregroundHint(ctx)}")
        } else {
            record("foreign", "чужое воспроизведение закончилось")
        }
    }

    /** Число активных потоков вывода других приложений и их назначение; uid чужих потоков система скрывает. */
    @Volatile
    private var lastOwnPlaying = 0

    /**
     * ExoPlayer можно читать только из потока, где он создан. Диагностика работает в фоне,
     * поэтому при вызове не из главного потока значение запрашивается через главный Looper
     * с коротким ожиданием; при неудаче берётся последнее известное.
     */
    private fun ownPlayingSafe(): Int {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return try { ownPlaying().also { lastOwnPlaying = it } } catch (_: Throwable) { lastOwnPlaying }
        }

        val latch = java.util.concurrent.CountDownLatch(1)
        var result = lastOwnPlaying

        Handler(Looper.getMainLooper()).post {
            try {
                result = ownPlaying()
                lastOwnPlaying = result
            } catch (_: Throwable) {
            } finally {
                latch.countDown()
            }
        }

        try {
            latch.await(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }

        return result
    }

    fun foreignPlayback(audio: AudioManager): Pair<Int, String> {
        val usages = try {
            audio.activePlaybackConfigurations.map { it.audioAttributes.usage }
        } catch (_: Throwable) {
            emptyList()
        }

        val own = ownPlayingSafe()
        val foreign = ConflictKnowledge.foreignPlayers(usages, own)
        val text = usages.groupingBy { ConflictKnowledge.usageName(it) }.eachCount()
            .entries.joinToString { "${it.key}×${it.value}" }
            .ifEmpty { "нет активных потоков" }

        return foreign to "всего активных: ${usages.size}, из них у приложения $own; назначения: $text"
    }

    private fun registerPower(ctx: Context, handler: Handler) {
        val power = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return

        try {
            power.addThermalStatusListener(Executor { handler.post(it) }, PowerManager.OnThermalStatusChangedListener { status ->
                record("thermal", "нагрев устройства: уровень $status (0 норма … 3 сильный, 4+ критично)")
            })
        } catch (_: Throwable) {
        }
    }

    // ---- события плеера, которые указывают на конфликт ----

    /** Вызывается из слушателя основного плеера при каждом изменении playWhenReady. */
    fun onPlayWhenReady(playWhenReady: Boolean, reason: Int) {
        val ctx = appContext ?: return

        // Обычные команды пользователя пишет журнал команд; здесь только остановки по вине системы.
        if (!playWhenReady && reason == 3) {
            // Штатная пауза при отключении наушников или смене маршрута: это не вина системы или другого приложения.
            record("route", "плеер поставлен на паузу: ${ConflictKnowledge.playWhenReadyReasonName(reason)}")
        } else if (!playWhenReady && reason != 1 && reason != 5) {
            record("focus", "плеер остановлен: ${ConflictKnowledge.playWhenReadyReasonName(reason)}; на переднем плане: ${foregroundHint(ctx)}")
        }
    }

    fun onSuppression(reason: Int) {
        val ctx = appContext ?: return

        record("focus", "подавление воспроизведения: ${ConflictKnowledge.suppressionReasonName(reason)}; на переднем плане: ${foregroundHint(ctx)}")
    }

    fun onExternalCommand(name: String, packageName: String) {
        record("command", "команда «$name» от другого приложения: $packageName")
    }

    // ---- какое приложение было на экране (нужен «Доступ к статистике использования») ----

    fun usageAccessGranted(context: Context): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) {
        false
    }

    /** Приложения, выходившие на передний план или запускавшие службы за последние [windowMs] мс (новые в конце). */
    fun recentApps(context: Context, windowMs: Long, limit: Int): List<String> {
        if (!usageAccessGranted(context)) return emptyList()

        return try {
            val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val usage = manager.queryEvents(now - windowMs, now)
            val event = UsageEvents.Event()
            val format = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
            val out = ArrayList<String>()

            while (usage.hasNextEvent()) {
                usage.getNextEvent(event)

                if (event.packageName == context.packageName) continue

                val kind = when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> "на экране"
                    19 -> "запустило службу переднего плана"
                    else -> continue
                }
                val line = "${format.format(Date(event.timeStamp))} ${event.packageName} ($kind)"

                if (out.lastOrNull()?.substringAfter(' ') != line.substringAfter(' ')) out.add(line)
            }

            out.takeLast(limit)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun foregroundHint(context: Context): String {
        if (!usageAccessGranted(context)) return "неизвестно (выдайте «Доступ к статистике использования», чтобы видеть)"

        return recentApps(context, 15_000L, 3).joinToString("; ").ifEmpty { "других приложений не было" }
    }
}
