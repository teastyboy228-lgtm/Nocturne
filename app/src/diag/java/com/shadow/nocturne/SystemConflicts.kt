package com.shadow.nocturne

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibratorManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat

/**
 * Поиск конфликтов приложения с телефоном: ограничения фоновой работы и энергосбережение, прошивочные «убийцы»
 * приложений, сторонние обработчики звука и автоматизация, другие плееры и перехватчики кнопок, перехват
 * аудиофокуса, режимы звонка и «Не беспокоить», состояние системных эффектов. Только чтение: ничего не меняет.
 * Что именно делать с найденным, написано строкой «→» под каждым замечанием.
 */
internal object SystemConflicts {
    private fun DiagnosticReport.advice(text: String) = line("   → $text")

    @Suppress("DEPRECATION")
    private fun installed(context: Context, name: String): Boolean = try {
        context.packageManager.getPackageInfo(name, 0)
        true
    } catch (_: Throwable) {
        false
    }

    private fun label(context: Context, name: String): String = try {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getApplicationInfo(name, 0)

        "${context.packageManager.getApplicationLabel(info)} ($name)"
    } catch (_: Throwable) {
        name
    }

    // ---------- 1. система: фоновая работа, питание, режимы ----------

    fun scanSystem(context: Context, report: DiagnosticReport, playing: Boolean) {
        report.section("Конфликты с системой: фоновая работа, питание, режимы")

        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val aggressive = ConflictKnowledge.isAggressiveVendor(Build.MANUFACTURER, Build.BRAND)

        report.value("Производитель / бренд / прошивка", "${Build.MANUFACTURER} / ${Build.BRAND} / ${Build.DISPLAY}")

        if (aggressive) {
            report.check(
                CheckStatus.INFO,
                "Прошивка производителя «${Build.MANUFACTURER}» известна агрессивным завершением фоновых приложений: проверки ниже важнее обычного"
            )
        }

        // Оптимизация батареи.
        val ignoring = power.isIgnoringBatteryOptimizations(context.packageName)

        if (ignoring) {
            report.check(CheckStatus.OK, "Приложение исключено из оптимизации батареи")
        } else {
            report.check(
                if (aggressive) CheckStatus.WARN else CheckStatus.INFO,
                "Оптимизация батареи включена для приложения: система может усыпить или завершить плеер при погашенном экране"
            )
            report.advice("Настройки → Приложения → Nocturne → Батарея → «Без ограничений» (на TECNO/Infinix также «Автозапуск» и «Фоновая активность» в Phone Master)")
        }

        // Ограничение фоновой активности (включается пользователем или системой).
        if (activityManager.isBackgroundRestricted) {
            report.check(CheckStatus.FAIL, "Фоновая активность приложения ОГРАНИЧЕНА системой: воспроизведение с погашенным экраном будет обрываться")
            report.advice("Настройки → Приложения → Nocturne → Батарея → снять ограничение фоновой активности")
        } else {
            report.check(CheckStatus.OK, "Ограничения фоновой активности нет")
        }

        // Корзина режима ожидания приложений.
        try {
            val bucket = (context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager).appStandbyBucket

            report.value("Корзина режима ожидания (App Standby)", ConflictKnowledge.standbyBucketName(bucket))

            if (bucket >= 40) {
                report.check(CheckStatus.WARN, "Приложение в корзине «${ConflictKnowledge.standbyBucketName(bucket)}»: задачи и уведомления в фоне откладываются")
                report.advice("Пользуйтесь приложением чаще либо отключите оптимизацию батареи для него")
            }
        } catch (_: Throwable) {
            report.value("Корзина режима ожидания (App Standby)", "не определена")
        }

        // Текущее состояние питания.
        report.value(
            "Экономия заряда / Doze / нагрев (уровень)",
            "${power.isPowerSaveMode} / ${power.isDeviceIdleMode} / ${power.currentThermalStatus}"
        )

        if (power.isPowerSaveMode) {
            report.check(CheckStatus.WARN, "Включена экономия заряда: система ограничивает фон, анимации и частоту экрана")
            report.advice("Отключите экономию заряда или добавьте приложение в исключения")
        }

        if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) {
            report.check(CheckStatus.WARN, "Устройство нагрето (уровень ${power.currentThermalStatus}): система снижает частоты процессора, возможны подвисания")
        }

        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (power.isLowPowerStandbyEnabled) {
                    report.check(CheckStatus.INFO, "Включён режим низкого энергопотребления в ожидании: ночью сеть и фон для не исключённых приложений отключаются")
                }
            } catch (_: Throwable) {
            }
        }

        val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }

        if (memory.lowMemory || activityManager.isLowRamDevice) {
            report.check(CheckStatus.WARN, "Системе не хватает памяти (lowMemory=${memory.lowMemory}, малоОЗУ=${activityManager.isLowRamDevice}): фоновые процессы будут завершаться")
        }

        // Важность процесса: при игре в фоне должна быть «служба переднего плана».
        val info = ActivityManager.RunningAppProcessInfo()

        ActivityManager.getMyMemoryState(info)
        report.value("Важность процесса сейчас", ConflictKnowledge.importanceName(info.importance))

        if (playing && info.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE) {
            report.check(
                CheckStatus.FAIL,
                "Плеер играет, но процесс не имеет приоритета службы переднего плана (${ConflictKnowledge.importanceName(info.importance)}): система может завершить его в любой момент"
            )
            report.advice("Проверьте, что уведомление плеера не заблокировано и служба воспроизведения запущена как служба переднего плана")
        }

        // Уведомления: без них нет управления с экрана блокировки.
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        try {
            val blocked = manager.notificationChannels.filter { it.importance == NotificationManager.IMPORTANCE_NONE }

            report.value(
                "Каналы уведомлений приложения",
                manager.notificationChannels.joinToString { "${it.id}: важность ${it.importance}" }.ifEmpty { "ещё не созданы" }
            )

            if (blocked.isNotEmpty()) {
                report.check(CheckStatus.WARN, "Канал уведомлений отключён пользователем или системой: ${blocked.joinToString { it.id }}")
                report.advice("Настройки → Приложения → Nocturne → Уведомления → включить категорию плеера (иначе нет управления на экране блокировки)")
            }

            if (playing && manager.areNotificationsEnabled() && manager.activeNotifications.isEmpty()) {
                report.check(CheckStatus.WARN, "Плеер играет, но уведомления приложения нет: система скрыла или сняла его")
            }
        } catch (_: Throwable) {
        }

        // Режимы звука.
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val filter = manager.currentInterruptionFilter

        report.value("«Не беспокоить»", ConflictKnowledge.interruptionFilterName(filter))
        report.value(
            "Громкость музыки / максимум / без звука",
            "${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} / ${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} / ${audio.isStreamMute(AudioManager.STREAM_MUSIC)}"
        )

        if (playing && (audio.isStreamMute(AudioManager.STREAM_MUSIC) || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)) {
            report.check(CheckStatus.WARN, "Плеер играет, но громкость музыки в системе равна нулю или отключена")
        }

        if (filter == NotificationManager.INTERRUPTION_FILTER_NONE) {
            report.check(CheckStatus.INFO, "Включена полная тишина («Не беспокоить»): на некоторых прошивках она глушит и музыку")
        }

        // Параметры разработчика, ломающие поведение приложения.
        val resolver = context.contentResolver
        val developer = Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        val finishActivities = Settings.Global.getInt(resolver, "always_finish_activities", 0) == 1
        val autoTime = Settings.Global.getInt(resolver, Settings.Global.AUTO_TIME, 1) == 1

        report.value("Режим разработчика / «Не сохранять действия» / время по сети", "$developer / $finishActivities / $autoTime")

        if (finishActivities) {
            report.check(CheckStatus.WARN, "Включено «Не сохранять действия»: экраны приложения пересоздаются при каждом сворачивании, состояние интерфейса теряется")
            report.advice("Настройки → Для разработчиков → выключить «Не сохранять действия»")
        }

        if (!autoTime) {
            report.check(CheckStatus.INFO, "Время задано вручную: «Плейлист дня», миксы и «Недавно добавленные» зависят от часов телефона")
        }

        // Тактильный отклик.
        val hapticSystem = Settings.System.getInt(resolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
        val vibrator = try {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator.hasVibrator()
        } catch (_: Throwable) {
            false
        }

        report.value("Вибромотор / системный тактильный отклик", "$vibrator / $hapticSystem")

        if (!hapticSystem || !vibrator) {
            report.check(CheckStatus.INFO, "Тактильный отклик приложения может не ощущаться: ${if (!vibrator) "в устройстве нет вибромотора" else "в системе выключен отклик при касании"}")
        }
    }

    // ---------- 2. другие приложения и службы ----------

    @Suppress("DEPRECATION")
    fun scanApps(context: Context, report: DiagnosticReport) {
        report.section("Конфликты с системой: другие приложения и службы")

        val pm = context.packageManager
        val aggressive = ConflictKnowledge.isAggressiveVendor(Build.MANUFACTURER, Build.BRAND)
        val found = ConflictKnowledge.packages.filter { installed(context, it.name) }

        if (found.isEmpty()) {
            report.check(CheckStatus.OK, "Известных менеджеров энергосбережения, «чистильщиков», обработчиков звука и автоматизации не найдено")
        }

        found.groupBy { it.group }.forEach { (group, list) ->
            val names = list.joinToString { "${it.title} (${it.name})" }
            val status = when (group) {
                ConflictGroup.BATTERY -> if (aggressive) CheckStatus.WARN else CheckStatus.INFO
                ConflictGroup.CLEANER, ConflictGroup.AUDIO_FX -> CheckStatus.WARN
                else -> CheckStatus.INFO
            }

            report.check(status, "Найдено: ${group.label}: $names")

            when (group) {
                ConflictGroup.BATTERY -> report.advice("Откройте это приложение и разрешите Nocturne автозапуск и работу в фоне; иначе оно может закрывать плеер при погашенном экране")
                ConflictGroup.CLEANER -> report.advice("Исключите Nocturne из «очистки памяти» и автоматического закрытия")
                ConflictGroup.AUDIO_FX -> report.advice("Эта обработка применяется ко всему музыкальному звуку и может менять громкость и работу эквалайзера Nocturne; для проверки выключите её на время теста кроссфейда")
                ConflictGroup.AUTOMATION -> report.advice("Проверьте правила автоматизации: они могут ставить музыку на паузу и закрывать приложения")
                else -> report.advice("Голосовые подсказки и распознавание речи на время забирают аудиофокус: музыка тихнет или встаёт на паузу")
            }
        }

        // Другие музыкальные приложения (все, кто публикует каталог мультимедиа).
        try {
            val players = pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
                .map { it.serviceInfo.packageName }
                .filter { it != context.packageName }
                .distinct()

            report.value("Другие приложения с каталогом мультимедиа (плееры, Android Auto)", players.joinToString { label(context, it) }.ifEmpty { "не найдены" })

            if (players.isNotEmpty()) {
                report.check(CheckStatus.INFO, "Другие плееры могут перехватывать аудиофокус и кнопки наушников: ${players.size} шт.")
            }
        } catch (_: Throwable) {
        }

        // Кто получает кнопки гарнитуры.
        try {
            val buttons = pm.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)
                .map { it.activityInfo.packageName }
                .filter { it != context.packageName }
                .distinct()

            report.value("Приложения, принимающие кнопки гарнитуры", buttons.joinToString { label(context, it) }.ifEmpty { "нет" })
        } catch (_: Throwable) {
        }

        // Открытие аудиофайлов из других приложений.
        try {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/external/audio/media/1"), "audio/mpeg")
            val handlers = pm.queryIntentActivities(view, 0).map { it.activityInfo.packageName }.distinct()
            val default = pm.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

            report.value("Кто открывает аудиофайлы (по умолчанию)", "${handlers.joinToString { label(context, it) }.ifEmpty { "никто" }} (по умолчанию: ${default?.let { label(context, it) } ?: "не выбран"})")

            if (default != null && default != context.packageName && default != "android") {
                report.check(CheckStatus.INFO, "Аудиофайлы из других приложений по умолчанию откроет ${label(context, default)}, а не Nocturne")
            }
        } catch (_: Throwable) {
        }

        // Системные эквалайзеры.
        try {
            val panels = pm.queryIntentActivities(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL), 0)
                .map { it.activityInfo.packageName }
                .distinct()

            report.value("Панели эффектов звука в системе", panels.joinToString { label(context, it) }.ifEmpty { "нет" })
        } catch (_: Throwable) {
        }

        // Службы специальных возможностей и доступ к уведомлениям: могут перехватывать клавиши и управлять сессиями.
        try {
            val accessibility = (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .map { it.resolveInfo.serviceInfo.packageName }
                .distinct()

            report.value("Включённые службы специальных возможностей", accessibility.joinToString { label(context, it) }.ifEmpty { "нет" })

            if (accessibility.isNotEmpty()) {
                report.check(CheckStatus.INFO, "Службы специальных возможностей могут перехватывать кнопки громкости и жесты, а некоторые прошивки из-за них отключают оптимизации")
            }
        } catch (_: Throwable) {
        }

        try {
            val listeners = NotificationManagerCompat.getEnabledListenerPackages(context).filter { it != context.packageName }

            report.value("Приложения с доступом к уведомлениям (видят и управляют медиасессиями)", listeners.joinToString { label(context, it) }.ifEmpty { "нет" })
        } catch (_: Throwable) {
        }

        // Рабочий стол, виджет, ярлыки.
        try {
            val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            val widgets = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, NocturneWidgetReceiver::class.java)).size
            val shortcuts = (context.getSystemService(Context.SHORTCUT_SERVICE) as ShortcutManager)

            report.value("Рабочий стол / виджетов Nocturne / динамических ярлыков", "${home?.let { label(context, it) } ?: "?"} / $widgets / ${shortcuts.dynamicShortcuts.size}")

            if (shortcuts.isRateLimitingActive) {
                report.check(CheckStatus.INFO, "Система временно ограничила обновление ярлыков приложения (лимит запросов)")
            }
        } catch (_: Throwable) {
        }

        // Доступ к статистике использования: даёт имя приложения, перехватившего звук.
        if (SystemEventWatcher.usageAccessGranted(context)) {
            report.check(CheckStatus.OK, "Доступ к статистике использования выдан: при потере звука будет видно, какое приложение было на экране")

            val recent = SystemEventWatcher.recentApps(context, 10 * 60_000L, 12)

            if (recent.isNotEmpty()) {
                report.line("Какие приложения выходили на экран за последние 10 минут:")
                recent.forEach { report.line("  $it") }
            }
        } else {
            report.check(CheckStatus.INFO, "Доступ к статистике использования не выдан: имя приложения, перехватившего звук, определить нельзя")
            report.advice("Настройки → Приложения → Специальный доступ → Статистика использования → Nocturne → разрешить (только чтение, данные не покидают телефон)")
        }
    }

    // ---------- 3. звук: фокус, чужое воспроизведение, эффекты ----------

    fun scanAudio(context: Context, report: DiagnosticReport, playing: Boolean) {
        report.section("Конфликты с системой: звук, аудиофокус и эффекты")

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        report.value("Режим аудио", "${ConflictKnowledge.audioModeName(audio.mode)} (${audio.mode})")
        report.value("Система считает, что музыка играет", audio.isMusicActive)

        try {
            val device = audio.communicationDevice

            report.value("Устройство связи (звонки)", device?.let { "тип ${it.type} ${it.productName}" } ?: "не выбрано")
        } catch (_: Throwable) {
        }

        if (audio.mode != AudioManager.MODE_NORMAL) {
            report.check(
                if (playing) CheckStatus.WARN else CheckStatus.INFO,
                "Режим аудио «${ConflictKnowledge.audioModeName(audio.mode)}»: звонок или приложение связи удерживает звук, музыка может быть заглушена"
            )
        }

        if (playing && !audio.isMusicActive) {
            report.check(CheckStatus.WARN, "Плеер играет, а система не видит активной музыки: поток заглушен, перенаправлен или не дошёл до вывода")
        }

        val (foreign, description) = SystemEventWatcher.foreignPlayback(audio)

        if (foreign > 0) {
            report.check(CheckStatus.WARN, "Сейчас звучит другое приложение ($foreign поток(ов)): $description")
            report.advice("Закройте приложение, которое играет параллельно (видео, игра, другой плеер, навигатор)")
        } else {
            report.check(CheckStatus.OK, "Чужого воспроизведения в данный момент нет ($description)")
        }

        // Как система показывает потоки: нужно, чтобы дальше доверять счётчику.
        try {
            val raw = audio.activePlaybackConfigurations.take(4).map { it.toString().take(200) }

            if (raw.isNotEmpty()) {
                report.line("Образец данных системы о потоках вывода:")
                raw.forEach { report.line("  $it") }
            }
        } catch (_: Throwable) {
        }

        // Эффекты системы и состояние эффектов приложения.
        val effects = try {
            AudioEffect.queryEffects()?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }

        val vendor = effects.filter { ConflictKnowledge.isVendorAudioEffect(it.name, it.implementor) }

        if (vendor.isNotEmpty()) {
            val names = vendor.map { it.name }.distinct().joinToString()

            report.check(
                if (PlaybackOptions.eqEnabled) CheckStatus.WARN else CheckStatus.INFO,
                "В прошивке есть фирменная обработка звука ($names)" +
                    if (PlaybackOptions.eqEnabled) ": она может действовать вместе с эквалайзером Nocturne и менять громкость и тембр" else ""
            )
            report.advice("Если звук «другой» или громкость скачет, выключите Dolby Atmos / улучшение звука в Настройки → Звук и вибрация и повторите тест")
        }

        val problems = SessionEffects.problems()

        if (PlaybackOptions.eqEnabled || PlaybackOptions.bassBoost > 0 || PlaybackOptions.virtualizer > 0) {
            if (problems.isEmpty()) {
                report.check(CheckStatus.OK, "Эффекты приложения созданы без ошибок: ${SessionEffects.statusSummary()}")
            } else {
                report.check(CheckStatus.WARN, "Эффекты приложения создать или включить не удалось: система или другое приложение удерживает эффект")
                problems.forEach { report.line("  $it") }
                report.advice("Выключите системный эквалайзер/Dolby и перезапустите плеер; если не помогает, эффект на этом устройстве недоступен")
            }
        }

        // События системы с запуска процесса.
        val counts = SystemEventWatcher.counts()

        if (counts.isEmpty()) {
            report.line("События системы: наблюдение ещё ничего не зафиксировало")
        } else {
            report.line("События системы с запуска процесса: " + counts.entries.joinToString { "${SystemEventWatcher.kindLabel(it.key)}: ${it.value}" })
        }

        val focus = counts["focus"] ?: 0

        if (focus > 0) {
            report.check(CheckStatus.WARN, "Плеер останавливался по вине системы или другого приложения: $focus раз(а) (потеря аудиофокуса, подавление звука)")
        }

        val externalCommands = counts["command"] ?: 0

        if (externalCommands > 0) {
            report.check(CheckStatus.INFO, "Другие приложения посылали плееру команды: $externalCommands раз(а) (гарнитура, часы, Android Auto, помощник)")
        }

        val recent = SystemEventWatcher.recent(40)

        if (recent.isNotEmpty()) {
            report.line("Последние события системы (⚡ также пишутся в запись в реальном времени):")
            recent.forEach { report.line("  $it") }
        }
    }
}
