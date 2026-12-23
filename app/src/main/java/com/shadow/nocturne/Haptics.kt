package com.shadow.nocturne

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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
 * Тактильные отклики. Настройки общие для всего приложения: включение и сила (слабая, средняя, сильная).
 * Использует системные эффекты `VibrationEffect.createPredefined` с типом «касание», поэтому
 * системная настройка «Вибрация при касании» тоже учитывается.
 */
internal object Haptics {
    private const val PREFS = "nocturne_haptics"
    private const val MIN_GAP_MS = 25L

    var enabled by mutableStateOf(true)
    var strength by mutableIntStateOf(1)

    private var vibrator: Vibrator? = null
    private var lastAt = 0L

    fun init(context: Context) {
        if (vibrator != null) return

        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        enabled = prefs.getBoolean("enabled", true)
        strength = prefs.getInt("strength", 1).coerceIn(0, 2)
        vibrator = try {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } catch (_: Exception) {
            null
        }
    }

    fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .putInt("strength", strength)
            .apply()
    }

    fun tick() = perform(HapticKind.TICK)

    fun click() = perform(HapticKind.CLICK)

    fun heavy() = perform(HapticKind.HEAVY)

    fun perform(kind: HapticKind) {
        val device = vibrator ?: return

        if (!enabled || !device.hasVibrator()) return

        // Быстрая прокрутка по буквам не должна превращаться в сплошное жужжание.
        val now = SystemClock.elapsedRealtime()

        if (now - lastAt < MIN_GAP_MS) return

        lastAt = now

        val effectId = when (hapticLevelFor(kind, strength)) {
            HapticLevel.TICK -> VibrationEffect.EFFECT_TICK
            HapticLevel.CLICK -> VibrationEffect.EFFECT_CLICK
            HapticLevel.HEAVY -> VibrationEffect.EFFECT_HEAVY_CLICK
        }

        try {
            val effect = VibrationEffect.createPredefined(effectId)

            if (Build.VERSION.SDK_INT >= 33) {
                device.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                device.vibrate(effect)
            }
        } catch (_: Exception) {
            // Устройство не поддерживает эффект: отклик просто не воспроизводится.
        }
    }
}
