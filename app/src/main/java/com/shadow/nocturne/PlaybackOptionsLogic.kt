package com.shadow.nocturne

import java.util.Locale

// Чистая логика параметров воспроизведения (без Android): пресеты эквалайзера,
// подписи скорости и таймера сна. Покрыта тестами (PlaybackOptionsLogicTest).

/** Пресет эквалайзера: кривая усиления от низких частот к высоким, значения от -1 до 1; [group] — раздел в списке. */
internal class EqPreset(val title: String, val curve: FloatArray, val group: String = "Базовые")

/** Разделы списка пресетов (порядок вкладок). */
internal val EQ_GROUPS = listOf("Базовые", "Бас", "Жанры", "Голос", "Ситуации")

internal val EQ_PRESETS = listOf(
    EqPreset("Плоский", floatArrayOf(0f, 0f, 0f, 0f, 0f), "Базовые"),
    EqPreset("Бас", floatArrayOf(0.9f, 0.6f, 0f, -0.1f, -0.1f), "Бас"),
    EqPreset("Вокал", floatArrayOf(-0.3f, -0.1f, 0.5f, 0.4f, 0f), "Голос"),
    EqPreset("Высокие", floatArrayOf(-0.2f, -0.1f, 0f, 0.5f, 0.8f), "Базовые"),
    EqPreset("Рок", floatArrayOf(0.6f, 0.2f, -0.3f, 0.3f, 0.6f), "Жанры"),
    EqPreset("Поп", floatArrayOf(-0.1f, 0.3f, 0.5f, 0.2f, -0.2f), "Жанры"),
    // Новые пресеты добавляются только в конец: индекс сохраняется в настройках.
    EqPreset("Глубокий бас", floatArrayOf(1f, 0.7f, 0.1f, -0.1f, -0.2f), "Бас"),
    EqPreset("Меньше баса", floatArrayOf(-0.7f, -0.3f, 0f, 0f, 0f), "Бас"),
    EqPreset("Джаз", floatArrayOf(0.4f, 0.2f, -0.2f, 0.2f, 0.5f), "Жанры"),
    EqPreset("Классика", floatArrayOf(0.5f, 0.3f, -0.2f, 0.3f, 0.4f), "Жанры"),
    EqPreset("Электроника", floatArrayOf(0.7f, 0.3f, -0.2f, 0.3f, 0.6f), "Жанры"),
    EqPreset("Хип-хоп", floatArrayOf(0.8f, 0.5f, -0.1f, 0.1f, 0.3f), "Жанры"),
    EqPreset("Танцы", floatArrayOf(0.7f, 0.4f, 0f, 0.3f, 0.4f), "Жанры"),
    EqPreset("Акустика", floatArrayOf(0.4f, 0.3f, 0.2f, 0.3f, 0.3f), "Жанры"),
    EqPreset("Лаунж", floatArrayOf(-0.2f, 0.2f, 0.3f, 0.1f, -0.3f), "Ситуации"),
    EqPreset("Живой звук", floatArrayOf(-0.2f, 0.1f, 0.4f, 0.4f, 0.2f), "Ситуации"),
    EqPreset("Наушники", floatArrayOf(0.3f, 0.1f, 0f, 0.2f, 0.4f), "Ситуации"),
    EqPreset("Тихо, ночью", floatArrayOf(-0.5f, -0.1f, 0.2f, 0.1f, -0.4f), "Ситуации"),
    EqPreset("Металл", floatArrayOf(0.7f, 0.1f, -0.5f, 0.4f, 0.6f), "Жанры"),
    EqPreset("Панк", floatArrayOf(0.5f, 0.3f, 0.1f, 0.4f, 0.3f), "Жанры"),
    EqPreset("R&B", floatArrayOf(0.6f, 0.4f, 0.1f, -0.1f, 0.2f), "Жанры"),
    EqPreset("Блюз", floatArrayOf(0.3f, 0.2f, 0.3f, 0.2f, -0.1f), "Жанры"),
    EqPreset("Фолк", floatArrayOf(0.2f, 0.3f, 0.4f, 0.3f, 0.3f), "Жанры"),
    EqPreset("Латино", floatArrayOf(0.5f, 0.2f, 0.1f, 0.4f, 0.4f), "Жанры"),
    EqPreset("Инди", floatArrayOf(-0.1f, 0.2f, 0.3f, 0.3f, 0.4f), "Жанры"),
    EqPreset("Лоу-фай", floatArrayOf(0.3f, 0.3f, 0f, -0.4f, -0.7f), "Жанры"),
    EqPreset("Речь", floatArrayOf(-0.7f, -0.2f, 0.5f, 0.5f, 0f), "Голос"),
    EqPreset("Аудиокниги", floatArrayOf(-0.5f, 0f, 0.4f, 0.3f, -0.1f), "Голос"),
    EqPreset("Чёткий голос", floatArrayOf(-0.5f, -0.3f, 0.3f, 0.7f, 0.3f), "Голос"),
    EqPreset("Тёплый звук", floatArrayOf(0.4f, 0.3f, 0.1f, -0.2f, -0.4f), "Базовые"),
    EqPreset("Яркий звук", floatArrayOf(-0.1f, 0f, 0.1f, 0.5f, 0.7f), "Базовые"),
    EqPreset("V-образный", floatArrayOf(0.8f, 0.2f, -0.4f, 0.3f, 0.8f), "Базовые"),
    EqPreset("Кинотеатр", floatArrayOf(0.7f, 0.2f, -0.1f, 0.3f, 0.5f), "Ситуации"),
    EqPreset("Тренировка", floatArrayOf(0.6f, 0.3f, 0.1f, 0.4f, 0.5f), "Ситуации"),
    EqPreset("Маленькие динамики", floatArrayOf(-0.6f, 0.2f, 0.5f, 0.4f, 0.1f), "Ситуации"),
    EqPreset("Мощные колонки", floatArrayOf(-0.3f, -0.2f, 0f, 0.2f, 0.3f), "Ситуации")
)

/** Пресет пользователя: кривая, бас, объём и громкость на момент сохранения. */
internal class UserEqPreset(
    val name: String,
    val curve: List<Float>,
    val bass: Int,
    val virtualizer: Int,
    val loudness: Int
)

internal const val MAX_USER_EQ_PRESETS = 12

internal fun cleanPresetName(raw: String): String = raw.replace('\t', ' ').replace('\n', ' ').trim().take(20).trim()

/** Хранение: «название<TAB>кривая<TAB>бас<TAB>объём<TAB>громкость» по строке на пресет. */
internal fun encodeUserPresets(list: List<UserEqPreset>): String = list.joinToString("\n") {
    "${cleanPresetName(it.name)}\t${encodeCurve(it.curve)}\t${it.bass}\t${it.virtualizer}\t${it.loudness}"
}

internal fun decodeUserPresets(text: String?): List<UserEqPreset> {
    if (text.isNullOrBlank()) return emptyList()

    return text.lines().mapNotNull { line ->
        val parts = line.split('\t')
        val name = cleanPresetName(parts.getOrNull(0).orEmpty())

        if (parts.size < 5 || name.isEmpty()) {
            null
        } else {
            UserEqPreset(
                name = name,
                curve = decodeCurve(parts[1]),
                bass = parts[2].toIntOrNull()?.coerceIn(0, 1000) ?: 0,
                virtualizer = parts[3].toIntOrNull()?.coerceIn(0, 1000) ?: 0,
                loudness = parts[4].toIntOrNull()?.coerceIn(0, 1000) ?: 0
            )
        }
    }.take(MAX_USER_EQ_PRESETS)
}

internal fun encodeIntSet(set: Set<Int>): String = set.sorted().joinToString(",")

internal fun decodeIntSet(text: String?): Set<Int> =
    text?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet().orEmpty()

/** Индекс «своей» настройки: кривая задаётся ползунками, а не пресетом. */
internal const val EQ_CUSTOM = -1

/** Частоты пяти точек кривой (Гц) — подписи ползунков, пока устройство не сообщило свои полосы. */
internal val EQ_DEFAULT_FREQS = listOf(60, 230, 910, 3600, 14000)

/** Пресеты используют 70% диапазона устройства: так они не клиппируют. */
internal const val EQ_PRESET_HEADROOM = 0.7f

/** Значение кривой в точке [position] от 0 (низкие частоты) до 1 (высокие), линейная интерполяция. */
internal fun interpolateCurve(curve: FloatArray, position: Float): Float {
    if (curve.isEmpty()) return 0f
    if (curve.size == 1) return curve[0]

    val scaled = position.coerceIn(0f, 1f) * (curve.size - 1)
    val lower = scaled.toInt().coerceIn(0, curve.size - 2)
    val fraction = scaled - lower

    return curve[lower] + (curve[lower + 1] - curve[lower]) * fraction
}

/**
 * Итоговая кривая (значения -1..1 от полного диапазона устройства): у пресета с запасом
 * [EQ_PRESET_HEADROOM], у своей настройки [custom] как есть.
 */
internal fun eqEffectiveCurve(presetIndex: Int, custom: List<Float>): FloatArray {
    if (presetIndex == EQ_CUSTOM) {
        return FloatArray(EQ_DEFAULT_FREQS.size) { custom.getOrElse(it) { 0f }.coerceIn(-1f, 1f) }
    }

    val preset = EQ_PRESETS.getOrElse(presetIndex) { EQ_PRESETS[0] }

    return FloatArray(preset.curve.size) { preset.curve[it] * EQ_PRESET_HEADROOM }
}

/** Уровни полос в миллибелах по итоговой кривой [curve] для устройства с [bandCount] полосами. */
internal fun eqLevels(curve: FloatArray, bandCount: Int, minLevel: Int, maxLevel: Int): IntArray {
    if (bandCount <= 0) return IntArray(0)

    return IntArray(bandCount) { band ->
        val position = if (bandCount == 1) 0.5f else band.toFloat() / (bandCount - 1)
        val gain = interpolateCurve(curve, position)
        val level = if (gain >= 0f) gain * maxLevel else -gain * minLevel

        level.toInt().coerceIn(minLevel, maxLevel)
    }
}

/** «+3.5 дБ», «−2 дБ», «0 дБ» для усиления [gain] (-1..1) при максимуме [maxMillibel]. */
internal fun formatGainDb(gain: Float, maxMillibel: Int): String {
    val db = Math.round(gain * maxMillibel / 100f * 2f) / 2f

    if (db == 0f) return "0 дБ"

    val text = String.format(Locale.ROOT, "%.1f", Math.abs(db)).removeSuffix(".0")

    return (if (db > 0f) "+" else "−") + text + " дБ"
}

/** «60 Гц», «910 Гц», «3.6 кГц», «14 кГц». */
internal fun formatFrequency(hz: Int): String {
    if (hz < 1000) return "$hz Гц"

    val text = String.format(Locale.ROOT, "%.1f", hz / 1000f).removeSuffix(".0")

    return "$text кГц"
}

/** Кривая в строку и обратно для хранения: «0.5,0,-0.25,0,0». */
internal fun encodeCurve(curve: List<Float>): String = curve.joinToString(",") { String.format(Locale.ROOT, "%.3f", it) }

internal fun decodeCurve(text: String?): List<Float> {
    val parsed = text?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }.orEmpty()

    return List(EQ_DEFAULT_FREQS.size) { parsed.getOrElse(it) { 0f }.coerceIn(-1f, 1f) }
}

/** «1×», «1.25×», «1.5×». */
internal fun formatSpeed(speed: Float): String {
    val text = String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.')

    return "$text×"
}

/** Сколько осталось до конца таймера сна: «меньше минуты», «14 мин», «1 ч 05 мин». */
internal fun formatSleepLeft(leftMs: Long): String {
    if (leftMs <= 0L) return "меньше минуты"

    val minutes = ((leftMs + 59_999L) / 60_000L).toInt()

    return when {
        minutes < 1 -> "меньше минуты"
        minutes < 60 -> "$minutes мин"
        else -> String.format(Locale.ROOT, "%d ч %02d мин", minutes / 60, minutes % 60)
    }
}
