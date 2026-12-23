package com.shadow.nocturne

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Профили звука по устройству вывода: у динамика телефона, проводных и Bluetooth-наушников, колонок
 * свои эквалайзер, эффекты, выравнивание громкости (ReplayGain) и кроссфейд.
 *
 * Как это работает (когда режим включён):
 *  - любая правка этих настроек (экран эквалайзера, «Настройки → Воспроизведение») записывается в профиль
 *    выхода, который сейчас играет ([onOptionsSaved], вызывается из `PlaybackOptions.save`);
 *  - при смене выхода (подключили наушники, отключили колонку) профиль нового выхода применяется
 *    к `PlaybackOptions` и плееру; у выхода, который приложение видит впервые, профилем становятся текущие
 *    настройки, и дальше он живёт отдельно.
 *
 * Выход определяется по `AudioDeviceCallback`; на Android 13+ берётся устройство, на которое система
 * реально направляет музыку. Слушатель регистрируется один раз на процесс и живёт вместе с ним.
 */
internal object OutputProfiles {
    private const val PREFS = "nocturne_output_profiles"
    private const val KEY_ENABLED = "enabled"
    private const val PROFILE_PREFIX = "p:"
    private const val NAME_PREFIX = "n:"
    private const val MAX_PROFILES = 24
    private const val ROUTE_DEBOUNCE_MS = 500L

    /** Включён ли режим «свой звук для каждого выхода». */
    var enabled by mutableStateOf(false)
        private set

    /** Выход, на который идёт звук сейчас. */
    var route by mutableStateOf(OutputRoute(OutputKind.Speaker, ""))
        private set

    /** Профили по ключам выходов. */
    val profiles = mutableStateMapOf<String, SoundSnapshot>()

    // Названия устройств Bluetooth для подписей в списке (в ключе остаётся только упрощённое имя).
    val names = mutableStateMapOf<String, String>()

    /** Сервис воспроизведения задаёт сюда применение настроек к плееру; без сервиса профиль лишь записывается. */
    @Volatile
    var applyToPlayer: (() -> Unit)? = null

    private var started = false
    private var applying = false
    private var appContext: Context? = null

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = Runnable { appContext?.let { refreshRoute(it) } }

    /** Загружает профили, определяет выход и начинает следить за его сменой. Повторные вызовы безвредны. */
    fun start(context: Context) {
        val app = context.applicationContext

        appContext = app

        if (!started) {
            started = true
            load(app)

            try {
                val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

                audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = scheduleRefresh()

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = scheduleRefresh()
                }, handler)
            } catch (_: Throwable) {
                // Без слушателя профили применяются только при запуске: приложение остаётся рабочим.
            }
        }

        refreshRoute(app)
    }

    private fun scheduleRefresh() {
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, ROUTE_DEBOUNCE_MS)
    }

    private fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        enabled = prefs.getBoolean(KEY_ENABLED, false)
        profiles.clear()
        names.clear()

        prefs.all.forEach { (key, value) ->
            val text = value as? String ?: return@forEach

            when {
                key.startsWith(PROFILE_PREFIX) -> SoundSnapshot.decode(text)?.let { profiles[key.removePrefix(PROFILE_PREFIX)] = it }
                key.startsWith(NAME_PREFIX) -> names[key.removePrefix(NAME_PREFIX)] = text
            }
        }
    }

    private fun persistProfile(context: Context, key: String) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val snapshot = profiles[key]

        if (snapshot == null) editor.remove(PROFILE_PREFIX + key) else editor.putString(PROFILE_PREFIX + key, snapshot.encode())

        val name = names[key]

        if (name == null) editor.remove(NAME_PREFIX + key) else editor.putString(NAME_PREFIX + key, name)

        editor.apply()
    }

    /** Определяет выход, куда сейчас пойдёт музыка. */
    private fun detect(context: Context): OutputRoute {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return OutputRoute(OutputKind.Speaker, "")

        val routed: List<AudioDeviceInfo> = try {
            if (Build.VERSION.SDK_INT >= 33) {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()

                audio.getAudioDevicesForAttributes(attributes)
            } else {
                emptyList()
            }
        } catch (_: Throwable) {
            emptyList()
        }

        val devices = routed.ifEmpty {
            try {
                audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
            } catch (_: Throwable) {
                emptyList()
            }
        }

        return OutputRouting.pick(devices.map { it.type to (it.productName?.toString().orEmpty()) })
    }

    private fun refreshRoute(context: Context) {
        val detected = detect(context)

        if (detected.key == route.key && detected.name == route.name) return

        route = detected
        Diagnostics.event("Выход звука: ${detected.title} (ключ ${detected.key})")

        if (enabled) switchTo(context, detected)
    }

    /** Применяет профиль выхода или заводит его из текущих настроек. */
    private fun switchTo(context: Context, target: OutputRoute) {
        val key = target.key
        val snapshot = profiles[key]

        if (snapshot == null) {
            storeCurrent(context, target)
            return
        }

        // Запись настроек из профиля не должна снова записываться в профиль.
        applying = true

        try {
            apply(snapshot)
            PlaybackOptions.save(context)
        } finally {
            applying = false
        }

        applyToPlayer?.invoke()
    }

    private fun storeCurrent(context: Context, target: OutputRoute) {
        val key = target.key

        if (profiles[key] == null && profiles.size >= MAX_PROFILES) return

        profiles[key] = capture()

        if (target.kind == OutputKind.Bluetooth && target.name.isNotBlank()) names[key] = target.name.trim()

        persistProfile(context, key)
    }

    /** Вызывается из `PlaybackOptions.save`: настройки изменены, их нужно запомнить за текущим выходом. */
    fun onOptionsSaved(context: Context) {
        if (!enabled || applying || !started) return

        storeCurrent(context, route)
    }

    fun setEnabled(context: Context, value: Boolean) {
        if (enabled == value) return

        enabled = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, value).apply()

        // При включении текущий выход получает профиль из действующих настроек; остальные заводятся по мере подключения.
        if (value) {
            refreshRoute(context.applicationContext)
            storeCurrent(context.applicationContext, route)
        }
    }

    /** Удаляет профиль выхода. Если это текущий выход и режим включён, он тут же заводится заново из текущих настроек. */
    fun remove(context: Context, key: String) {
        profiles.remove(key)
        names.remove(key)
        persistProfile(context, key)

        if (enabled && key == route.key) storeCurrent(context, route)
    }

    /** Копирует настройки текущего выхода во все остальные профили. */
    fun copyCurrentToAll(context: Context) {
        val current = capture()

        profiles.keys.toList().forEach { key ->
            profiles[key] = current
            persistProfile(context, key)
        }
    }

    private fun capture() = SoundSnapshot(
        eqEnabled = PlaybackOptions.eqEnabled,
        eqPreset = PlaybackOptions.eqPreset,
        eqCustom = PlaybackOptions.eqCustom,
        bassBoost = PlaybackOptions.bassBoost,
        virtualizer = PlaybackOptions.virtualizer,
        loudness = PlaybackOptions.loudness,
        rgMode = PlaybackOptions.rgMode,
        rgPreampDb = PlaybackOptions.rgPreampDb,
        rgFallbackDb = PlaybackOptions.rgFallbackDb,
        rgPreventClip = PlaybackOptions.rgPreventClip,
        crossfadeEnabled = PlaybackOptions.crossfadeEnabled,
        crossfadeSeconds = PlaybackOptions.crossfadeSeconds,
        crossfadeSkipSameAlbum = PlaybackOptions.crossfadeSkipSameAlbum
    )

    private fun apply(snapshot: SoundSnapshot) {
        PlaybackOptions.eqEnabled = snapshot.eqEnabled
        PlaybackOptions.eqPreset = snapshot.eqPreset
        PlaybackOptions.eqCustom = snapshot.eqCustom
        PlaybackOptions.bassBoost = snapshot.bassBoost
        PlaybackOptions.virtualizer = snapshot.virtualizer
        PlaybackOptions.loudness = snapshot.loudness
        PlaybackOptions.rgMode = snapshot.rgMode
        PlaybackOptions.rgPreampDb = snapshot.rgPreampDb
        PlaybackOptions.rgFallbackDb = snapshot.rgFallbackDb
        PlaybackOptions.rgPreventClip = snapshot.rgPreventClip
        PlaybackOptions.crossfadeEnabled = snapshot.crossfadeEnabled
        PlaybackOptions.crossfadeSeconds = snapshot.crossfadeSeconds
        PlaybackOptions.crossfadeSkipSameAlbum = snapshot.crossfadeSkipSameAlbum
    }

    /** Подпись профиля для списка. */
    fun titleOf(key: String): String = OutputRouting.titleOf(key, names[key])

    /** Одна строка о том, что сейчас делает режим: для карточки в настройках. */
    fun statusLine(): String = if (enabled) "Сейчас: ${route.title}" else "Выход: ${route.title}"
}
