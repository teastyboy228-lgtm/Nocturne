package com.shadow.nocturne

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.SystemClock

/** Тип отклика: что произошло, а не какой силы вибрация. Силу выбирает настройка. */
internal enum class HapticKind {
    /** Лёгкий «тик»: смена буквы, выбор пункта, галочка выбора. */
    TICK,

    /** Обычное нажатие: кнопки плеера, избранное, переключатели. */
    CLICK,

    /** Значимое действие: начало выбора, захват для переноса, удаление. */
    HEAVY
}

/** Три ступени вибрации системы. */
internal enum class HapticLevel { TICK, CLICK, HEAVY }

/**
 * Какая системная вибрация соответствует типу отклика при выбранной силе (0 — слабая, 1 — средняя, 2 — сильная).
 * Слабая сдвигает всё на ступень вниз, сильная — на ступень вверх. Чистая функция для тестов.
 */
internal fun hapticLevelFor(kind: HapticKind, strength: Int): HapticLevel {
    val base = when (kind) {
        HapticKind.TICK -> 0
        HapticKind.CLICK -> 1
        HapticKind.HEAVY -> 2
    }
    val shifted = (base + (strength.coerceIn(0, 2) - 1)).coerceIn(0, 2)

    return HapticLevel.values()[shifted]
}

/**
 * Тактильные отклики. Всегда включены средней силы; отключаются вместе с вибрацией при касании
 * в настройках телефона.
 */
internal object Haptics {
    private const val MIN_GAP_MS = 25L

    private var vibrator: Vibrator? = null
    private var lastAt = 0L

    fun init(context: Context) {
        if (vibrator != null) return

        val app = context.applicationContext
        vibrator = try {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } catch (_: Exception) {
            null
        }
    }

    fun tick() = perform(HapticKind.TICK)

    fun click() = perform(HapticKind.CLICK)

    fun heavy() = perform(HapticKind.HEAVY)

    fun perform(kind: HapticKind) {
        val device = vibrator ?: return

        if (!device.hasVibrator()) return

        // Быстрая прокрутка по буквам не должна превращаться в сплошное жужжание.
        val now = SystemClock.elapsedRealtime()

        if (now - lastAt < MIN_GAP_MS) return

        lastAt = now

        val effectId = when (hapticLevelFor(kind, 1)) {
            HapticLevel.TICK -> VibrationEffect.EFFECT_TICK
            HapticLevel.CLICK -> VibrationEffect.EFFECT_CLICK
            HapticLevel.HEAVY -> VibrationEffect.EFFECT_HEAVY_CLICK
        }

        try {
            val effect = VibrationEffect.createPredefined(effectId)

            if (Build.VERSION.SDK_INT >= 33) {
                device.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                // До Android 13 настройка телефона учитывается по назначению звука «системные сигналы».
                @Suppress("DEPRECATION")
                device.vibrate(
                    effect,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
                )
            }
        } catch (_: Exception) {
            // Устройство не поддерживает эффект: отклик просто не воспроизводится.
        }
    }
}
