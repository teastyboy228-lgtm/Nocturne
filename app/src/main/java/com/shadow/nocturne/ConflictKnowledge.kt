package com.shadow.nocturne

/**
 * Справочник известных источников конфликтов и чистая логика их оценки (без зависимостей от Android,
 * поэтому покрывается юнит-тестами). Названия пакетов, которых нет на устройстве, просто не находятся.
 */
internal enum class ConflictGroup(val label: String) {
    BATTERY("менеджер энергосбережения / «убийца» фоновых приложений"),
    CLEANER("очистка памяти и оптимизаторы"),
    AUDIO_FX("системный или сторонний обработчик звука"),
    AUTOMATION("автоматизация (может ставить на паузу, закрывать и запускать приложения)"),
    ASSISTANT("голосовой помощник (занимает микрофон и аудиофокус)"),
    NAVIGATION("навигатор (голосовые подсказки перехватывают аудиофокус)")
}

internal class KnownPackage(val name: String, val title: String, val group: ConflictGroup)

internal object ConflictKnowledge {
    val packages: List<KnownPackage> = listOf(
        // Transsion (TECNO, Infinix, itel) и MediaTek.
        KnownPackage("com.transsion.phonemaster", "Phone Master (TECNO/Infinix)", ConflictGroup.BATTERY),
        KnownPackage("com.mediatek.duraspeed", "MediaTek DuraSpeed", ConflictGroup.BATTERY),
        KnownPackage("com.transsion.powersaving", "Transsion: энергосбережение", ConflictGroup.BATTERY),
        // Xiaomi, Huawei/Honor, Oppo/Realme/OnePlus, Vivo, Samsung, Asus, Meizu.
        KnownPackage("com.miui.powerkeeper", "Xiaomi PowerKeeper", ConflictGroup.BATTERY),
        KnownPackage("com.miui.securitycenter", "Xiaomi Security", ConflictGroup.BATTERY),
        KnownPackage("com.huawei.systemmanager", "Huawei Phone Manager", ConflictGroup.BATTERY),
        KnownPackage("com.hihonor.systemmanager", "Honor Phone Manager", ConflictGroup.BATTERY),
        KnownPackage("com.coloros.oppoguardelf", "Oppo/Realme Guard", ConflictGroup.BATTERY),
        KnownPackage("com.oplus.battery", "Oplus Battery", ConflictGroup.BATTERY),
        KnownPackage("com.coloros.safecenter", "ColorOS Safe Center", ConflictGroup.BATTERY),
        KnownPackage("com.iqoo.secure", "Vivo/iQOO iManager", ConflictGroup.BATTERY),
        KnownPackage("com.vivo.abe", "Vivo: управление фоном", ConflictGroup.BATTERY),
        KnownPackage("com.samsung.android.lool", "Samsung Device Care", ConflictGroup.BATTERY),
        KnownPackage("com.asus.mobilemanager", "Asus Mobile Manager", ConflictGroup.BATTERY),
        KnownPackage("com.meizu.safe", "Meizu Security", ConflictGroup.BATTERY),
        // Сторонние «чистильщики».
        KnownPackage("com.oasisfeng.greenify", "Greenify", ConflictGroup.CLEANER),
        KnownPackage("com.cleanmaster.mguard", "Clean Master", ConflictGroup.CLEANER),
        KnownPackage("com.piriform.ccleaner", "CCleaner", ConflictGroup.CLEANER),
        KnownPackage("com.avast.android.cleaner", "Avast Cleanup", ConflictGroup.CLEANER),
        // Обработка звука.
        KnownPackage("com.dolby.daxappui", "Dolby Atmos (интерфейс)", ConflictGroup.AUDIO_FX),
        KnownPackage("com.dolby.daxservice", "Dolby Atmos (служба)", ConflictGroup.AUDIO_FX),
        KnownPackage("com.dolby.ds1appUI", "Dolby Digital Plus", ConflictGroup.AUDIO_FX),
        KnownPackage("com.pittvandewitt.wavelet", "Wavelet", ConflictGroup.AUDIO_FX),
        KnownPackage("com.maxmpz.equalizer", "Poweramp Equalizer", ConflictGroup.AUDIO_FX),
        KnownPackage("james.dsp", "JamesDSP", ConflictGroup.AUDIO_FX),
        KnownPackage("com.audlabs.viperfx", "ViPER4Android", ConflictGroup.AUDIO_FX),
        KnownPackage("com.samsung.android.soundassistant", "Samsung Sound Assistant", ConflictGroup.AUDIO_FX),
        // Автоматизация.
        KnownPackage("net.dinglisch.android.taskerm", "Tasker", ConflictGroup.AUTOMATION),
        KnownPackage("com.llamalab.automate", "Automate", ConflictGroup.AUTOMATION),
        KnownPackage("com.arlosoft.macrodroid", "MacroDroid", ConflictGroup.AUTOMATION),
        // Помощники и навигаторы.
        KnownPackage("com.google.android.googlequicksearchbox", "Google (Ассистент)", ConflictGroup.ASSISTANT),
        KnownPackage("ru.yandex.searchplugin", "Яндекс (Алиса)", ConflictGroup.ASSISTANT),
        KnownPackage("ru.yandex.yandexnavi", "Яндекс Навигатор", ConflictGroup.NAVIGATION),
        KnownPackage("ru.yandex.yandexmaps", "Яндекс Карты", ConflictGroup.NAVIGATION),
        KnownPackage("com.google.android.apps.maps", "Google Карты", ConflictGroup.NAVIGATION),
        KnownPackage("ru.dublgis.dgismobile", "2ГИС", ConflictGroup.NAVIGATION),
        KnownPackage("com.waze", "Waze", ConflictGroup.NAVIGATION)
    )

    /** Производители, прошивки которых известны агрессивным завершением фоновых приложений. */
    private val aggressiveVendors = setOf(
        "tecno", "infinix", "itel", "transsion", "xiaomi", "redmi", "poco", "huawei", "honor",
        "oppo", "realme", "oneplus", "vivo", "iqoo", "meizu", "asus", "samsung"
    )

    fun isAggressiveVendor(manufacturer: String, brand: String): Boolean {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()

        return aggressiveVendors.any { it == m || it == b }
    }

    fun standbyBucketName(bucket: Int): String = when (bucket) {
        10 -> "ACTIVE (активное)"
        20 -> "WORKING_SET (рабочий набор)"
        30 -> "FREQUENT (частое)"
        40 -> "RARE (редкое): фоновая работа ограничена"
        45 -> "RESTRICTED (ограниченное): фоновая работа почти запрещена"
        50 -> "NEVER (не использовалось)"
        -1 -> "не определено"
        else -> "код $bucket"
    }

    fun importanceName(importance: Int): String = when {
        importance <= 100 -> "на экране ($importance)"
        importance <= 125 -> "служба переднего плана ($importance)"
        importance <= 230 -> "заметный пользователю ($importance)"
        importance <= 300 -> "фоновая служба ($importance)"
        importance <= 350 -> "тяжёлый процесс ($importance)"
        importance <= 400 -> "кэшированный ($importance)"
        else -> "готов к завершению ($importance)"
    }

    fun playWhenReadyReasonName(reason: Int): String = when (reason) {
        1 -> "команда (пользователь или внешний контроллер)"
        2 -> "ПОТЕРЯН АУДИОФОКУС (другое приложение взяло звук)"
        3 -> "отключение наушников / смена маршрута"
        4 -> "удалённое управление"
        5 -> "конец трека (режим «остановить после»)"
        6 -> "воспроизведение слишком долго было подавлено"
        else -> "код $reason"
    }

    fun suppressionReasonName(reason: Int): String = when (reason) {
        0 -> "нет"
        1 -> "ВРЕМЕННАЯ потеря аудиофокуса (звонок, навигатор, помощник)"
        2 -> "неподходящее устройство вывода"
        3 -> "нет устройства вывода"
        else -> "код $reason"
    }

    fun audioModeName(mode: Int): String = when (mode) {
        0 -> "обычный"
        1 -> "звонок (рингтон)"
        2 -> "телефонный разговор"
        3 -> "связь (VoIP/мессенджер)"
        4 -> "перенаправление вызова"
        5 -> "вызов по Wi-Fi/VoLTE"
        else -> "код $mode"
    }

    fun interruptionFilterName(filter: Int): String = when (filter) {
        1 -> "не беспокоить выключен"
        2 -> "только приоритетные"
        3 -> "полная тишина"
        4 -> "только будильники"
        else -> "не определено"
    }

    fun usageName(usage: Int): String = when (usage) {
        1 -> "MEDIA"
        2 -> "VOICE_COMMUNICATION"
        3 -> "VOICE_COMMUNICATION_SIGNALLING"
        4 -> "ALARM"
        5 -> "NOTIFICATION"
        6 -> "NOTIFICATION_RINGTONE"
        10 -> "NOTIFICATION_EVENT"
        11 -> "ASSISTANCE_ACCESSIBILITY"
        12 -> "ASSISTANCE_NAVIGATION_GUIDANCE"
        13 -> "ASSISTANCE_SONIFICATION"
        14 -> "GAME"
        16 -> "ASSISTANT"
        else -> "usage$usage"
    }

    /** Сколько активных потоков вывода у чужих приложений: всё, что не MEDIA, и MEDIA сверх собственных плееров. */
    fun foreignPlayers(usages: List<Int>, ownPlaying: Int): Int {
        val media = usages.count { it == 1 }
        val other = usages.size - media

        return other + (media - ownPlaying).coerceAtLeast(0)
    }

    /** Оценка завершения процесса: null — безобидно, иначе пояснение, почему это похоже на конфликт с системой. */
    fun exitConcern(reason: Int, importance: Int, description: String?): String? {
        val text = description.orEmpty()

        return when {
            reason == 10 || reason == 11 -> null
            reason == 16 || reason == 15 -> null
            reason == 1 -> null
            reason == 13 && text.contains("TOO MANY EMPTY", ignoreCase = true) -> null
            reason == 2 && importance <= 125 ->
                "процесс убит сигналом во время работы на переднем плане или службы воспроизведения: так делают оптимизаторы прошивки"
            reason == 2 ->
                "процесс убит сигналом (SIGKILL/SIGSEGV): оптимизатор прошивки, нехватка памяти или сбой нативного кода"
            reason == 14 -> "процесс заморожен системой (cached app freezer): фоновая работа остановлена"
            reason == 3 -> "система завершила процесс из-за нехватки памяти"
            reason == 9 -> "система завершила процесс за чрезмерное потребление ресурсов"
            reason == 8 -> "процесс завершён после смены разрешений в настройках"
            reason == 12 -> "процесс завершён из-за гибели связанной службы"
            reason == 13 && importance <= 230 -> "система завершила заметный пользователю процесс: $text"
            reason == 13 -> null
            reason == 4 || reason == 5 || reason == 6 || reason == 7 -> "сбой приложения (не конфликт, но влияет на работу)"
            else -> null
        }
    }

    /** Является ли производитель эффекта частью прошивки с собственной обработкой звука. */
    fun isVendorAudioEffect(name: String, implementor: String): Boolean {
        val text = "$name $implementor".lowercase()

        return listOf("dolby", "dts", "waves", "maxxaudio", "sound alive", "soundalive", "viper", "harman", "jbl").any { text.contains(it) }
    }
}
