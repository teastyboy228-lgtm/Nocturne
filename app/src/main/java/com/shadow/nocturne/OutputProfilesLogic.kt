package com.shadow.nocturne

import android.media.AudioDeviceInfo
import java.util.Locale

/** Тип выхода звука. Id хранится в настройках — не менять. */
internal enum class OutputKind(val id: String, val title: String) {
    Speaker("speaker", "Динамик телефона"),
    Wired("wired", "Проводные наушники"),
    Bluetooth("bluetooth", "Bluetooth"),
    Usb("usb", "USB-аудио"),
    Other("other", "Другой выход")
}

/**
 * Текущий выход звука. [name] — название устройства из системы (у Bluetooth это имя наушников или
 * колонки), по нему у каждого Bluetooth-устройства свой профиль.
 */
internal data class OutputRoute(val kind: OutputKind, val name: String) {
    /** Ключ профиля: у Bluetooth с известным именем — по имени, иначе по типу выхода. */
    val key: String
        get() = OutputRouting.keyFor(kind, name)

    /** Название для интерфейса: «Bluetooth · WH-1000XM4» или «Динамик телефона». */
    val title: String
        get() = if (kind == OutputKind.Bluetooth && name.isNotBlank()) name.trim() else kind.title
}

/** Чистая логика выбора выхода (без Android-объектов, покрыта тестами `OutputProfilesTest`). */
internal object OutputRouting {
    const val BLUETOOTH_PREFIX = "bt:"

    /** Тип выхода по `AudioDeviceInfo.type`; null — устройство не подходит для воспроизведения музыки. */
    fun kindOf(type: Int): OutputKind? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> OutputKind.Speaker

        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutputKind.Wired

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_HEARING_AID -> OutputKind.Bluetooth

        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputKind.Usb

        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_DOCK -> OutputKind.Other

        else -> null
    }

    // Чем выше число, тем выше приоритет: подключённые наушники важнее динамика.
    private fun priority(kind: OutputKind, type: Int): Int = when (kind) {
        OutputKind.Bluetooth -> if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) 50 else 100
        OutputKind.Usb -> 80
        OutputKind.Wired -> 70
        OutputKind.Other -> 60
        OutputKind.Speaker -> 10
    }

    /** Из списка выходов (тип, название) выбирает тот, куда пойдёт музыка. Без подходящих — динамик. */
    fun pick(devices: List<Pair<Int, String>>): OutputRoute {
        var best: OutputRoute? = null
        var bestPriority = -1

        for ((type, name) in devices) {
            val kind = kindOf(type) ?: continue
            val priority = priority(kind, type)

            if (priority > bestPriority) {
                best = OutputRoute(kind, name.trim())
                bestPriority = priority
            }
        }

        return best ?: OutputRoute(OutputKind.Speaker, "")
    }

    fun keyFor(kind: OutputKind, name: String): String {
        val clean = name.trim().lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").take(40)

        return if (kind == OutputKind.Bluetooth && clean.isNotEmpty()) BLUETOOTH_PREFIX + clean else kind.id
    }

    /** Подпись профиля в списке: у Bluetooth-устройства — его имя, иначе название типа. */
    fun titleOf(key: String, storedName: String?): String {
        if (key.startsWith(BLUETOOTH_PREFIX)) return storedName?.takeIf { it.isNotBlank() } ?: "Bluetooth"

        return OutputKind.entries.firstOrNull { it.id == key }?.title ?: key
    }
}

/**
 * Звуковые настройки одного выхода: эквалайзер, эффекты, выравнивание громкости и кроссфейд.
 * Скорость, пропуск тишины и таймер сна от выхода не зависят. Хранится строкой «ключ=значение;…».
 */
internal data class SoundSnapshot(
    val eqEnabled: Boolean,
    val eqPreset: Int,
    val eqCustom: List<Float>,
    val bassBoost: Int,
    val virtualizer: Int,
    val loudness: Int,
    val rgMode: Int,
    val rgPreampDb: Float,
    val rgFallbackDb: Float,
    val rgPreventClip: Boolean,
    val crossfadeEnabled: Boolean,
    val crossfadeSeconds: Float,
    val crossfadeSkipSameAlbum: Boolean
) {
    fun encode(): String {
        fun b(value: Boolean) = if (value) "1" else "0"
        fun f(value: Float) = String.format(Locale.ROOT, "%.3f", value)

        return listOf(
            "eq=${b(eqEnabled)}",
            "pr=$eqPreset",
            "cu=${encodeCurve(eqCustom)}",
            "bb=$bassBoost",
            "vz=$virtualizer",
            "ld=$loudness",
            "rm=$rgMode",
            "rp=${f(rgPreampDb)}",
            "rf=${f(rgFallbackDb)}",
            "rc=${b(rgPreventClip)}",
            "cf=${b(crossfadeEnabled)}",
            "cs=${f(crossfadeSeconds)}",
            "ca=${b(crossfadeSkipSameAlbum)}"
        ).joinToString(";")
    }

    /** Короткое описание для списка профилей. */
    fun summary(presetTitle: (Int) -> String): String {
        val parts = ArrayList<String>()

        parts += if (eqEnabled) "Эквалайзер: ${presetTitle(eqPreset)}" else "Эквалайзер выкл."

        if (bassBoost > 0 || virtualizer > 0 || loudness > 0) parts += "эффекты"

        parts += when (rgMode) {
            1 -> "громкость по трекам"
            2 -> "громкость по альбомам"
            else -> "без выравнивания"
        }

        parts += if (crossfadeEnabled) "кроссфейд ${crossfadeSeconds.toInt()} с" else "без кроссфейда"

        return parts.joinToString(" · ")
    }

    companion object {
        /** Разбор строки; null, если строка пуста или не похожа на сохранённый снимок. */
        fun decode(text: String?): SoundSnapshot? {
            if (text.isNullOrBlank()) return null

            val map = HashMap<String, String>()

            text.split(';').forEach { part ->
                val index = part.indexOf('=')

                if (index > 0) map[part.substring(0, index).trim()] = part.substring(index + 1).trim()
            }

            if (map["pr"] == null || map["eq"] == null) return null

            fun flag(key: String, default: Boolean) = map[key]?.let { it == "1" } ?: default
            fun int(key: String, default: Int) = map[key]?.toIntOrNull() ?: default
            fun float(key: String, default: Float) = map[key]?.toFloatOrNull() ?: default

            return SoundSnapshot(
                eqEnabled = flag("eq", false),
                eqPreset = int("pr", 0).coerceIn(EQ_CUSTOM, EQ_PRESETS.lastIndex),
                eqCustom = decodeCurve(map["cu"]),
                bassBoost = int("bb", 0).coerceIn(0, 1000),
                virtualizer = int("vz", 0).coerceIn(0, 1000),
                loudness = int("ld", 0).coerceIn(0, 1000),
                rgMode = int("rm", 0).coerceIn(0, 2),
                rgPreampDb = float("rp", 0f).coerceIn(-6f, 6f),
                rgFallbackDb = float("rf", -6f).coerceIn(-12f, 0f),
                rgPreventClip = flag("rc", true),
                crossfadeEnabled = flag("cf", false),
                crossfadeSeconds = float("cs", 5f).coerceIn(1f, 12f),
                crossfadeSkipSameAlbum = flag("ca", true)
            )
        }
    }
}
