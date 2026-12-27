package com.shadow.nocturne

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player

/** Повтор отрезка A-B текущего трека. Работает в главном потоке, в том числе при выключенном экране. */
object ABRepeat {
    var a by mutableStateOf<Long?>(null)
        private set
    var b by mutableStateOf<Long?>(null)
        private set
    val active get() = a != null && b != null

    var player: () -> Player? = { null }
    var onChanged: () -> Unit = {}

    private var mediaId: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val p = player() ?: return clear()
            if (p.currentMediaItem?.mediaId != mediaId) return clear()
            val start = a ?: return
            val end = b
            if (end != null && (p.currentPosition >= end || p.currentPosition < start - 1000)) p.seekTo(start)
            handler.postDelayed(this, 80)
        }
    }

    /** Первое нажатие ставит A, второе B. */
    fun mark() {
        val p = player() ?: return
        val start = a
        if (start == null) {
            mediaId = p.currentMediaItem?.mediaId ?: return
            a = p.currentPosition
            handler.post(tick)
        } else if (b == null && p.currentPosition >= start + 1000) {
            val limit = if (p.duration > 0) p.duration - 500 else Long.MAX_VALUE
            b = minOf(p.currentPosition, limit)
            onChanged()
        }
    }

    fun clear() {
        handler.removeCallbacks(tick)
        a = null
        b = null
        onChanged()
    }
}

/** Продолжает музыку, если она встала из-за отключения наушников и их вернули в течение часа. */
object AutoResume {
    private var noisyAt = 0L
    private var callback: AudioDeviceCallback? = null

    private fun prefs(c: Context) = c.getSharedPreferences("auto_resume", Context.MODE_PRIVATE)
    fun isEnabled(c: Context) = prefs(c).getBoolean("on", false)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()

    fun onPlayWhenReady(reason: Int) {
        noisyAt = if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            SystemClock.elapsedRealtime() else 0L
    }

    fun start(c: Context, handler: Handler, player: () -> Player?) {
        val types = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET,
            26 /* TYPE_BLE_HEADSET */
        )
        val resume = Runnable {
            if (noisyAt > 0L && SystemClock.elapsedRealtime() - noisyAt < 3_600_000L && isEnabled(c)) {
                player()?.play()
            }
        }
        callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { it.isSink && it.type in types }) handler.postDelayed(resume, 1500)
            }
        }
        c.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(callback, handler)
    }

    fun stop(c: Context) {
        callback?.let { c.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(it) }
        callback = null
    }
}

/** Пока идёт таймер сна, сильное встряхивание продлевает его. */
object ShakeExtend {
    private var manager: SensorManager? = null
    private var listener: SensorEventListener? = null

    // Одно встряхивание даёт десятки замеров подряд: без паузы таймер рос бы на часы.
    private const val COOLDOWN_MS = 3_000L
    private var lastShakeAt = 0L

    fun start(c: Context, onShake: () -> Unit) {
        stop()
        val sensors = c.getSystemService(SensorManager::class.java) ?: return
        val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val created = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (PlaybackOptions.sleepEndsAt <= SystemClock.elapsedRealtime()) return stop()
                val (x, y, z) = e.values
                // Около 2.5 g: обычное движение в кармане или руке сюда не доходит.
                if (x * x + y * y + z * z <= 600f) return

                val now = SystemClock.elapsedRealtime()

                if (now - lastShakeAt < COOLDOWN_MS) return

                lastShakeAt = now
                Haptics.click()
                onShake()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        manager = sensors
        listener = created
        sensors.registerListener(created, accelerometer, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        listener?.let { manager?.unregisterListener(it) }
        listener = null
    }
}
