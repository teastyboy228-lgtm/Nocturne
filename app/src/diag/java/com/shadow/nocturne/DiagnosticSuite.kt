@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.CoverColors
import com.shadow.nocturne.ui.theme.DayPhase
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.PlayerBackground
import com.shadow.nocturne.ui.theme.UiExtras
import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.audiofx.AudioEffect
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.Display
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Набор автоматических проверок для кнопки «Запустить полную диагностику».
 * Все шаги только читают данные приложения или работают на временных копиях: очередь,
 * настройки и воспроизведение пользователя не меняются. Результат — один текстовый отчёт.
 */
internal class DiagnosticSuite(private val vm: NocturneViewModel) {
    private val context: Context = vm.context
    private val report = DiagnosticReport()
    private var memoryBefore = Triple(0, 0, 0)

    // Бюджет одного кадра при текущей частоте дисплея, мс.
    private var frameBudgetMs = 16.7

    private class Step(val title: String, val action: suspend () -> Unit)

    /** Текст отчёта на текущий момент (в том числе частичный, если проверка прервана). */
    fun partialReport(): String = report.build()

    val verdict: String get() = report.verdict()
    val okCount: Int get() = report.okCount
    val warnCount: Int get() = report.warnCount
    val failCount: Int get() = report.failCount

    suspend fun run(
        onProgress: (done: Int, total: Int, title: String) -> Unit,
        onStream: suspend (String) -> Unit = {}
    ): String {
        Diagnostics.suiteActive = true

        try {
            return runSteps(onProgress, onStream)
        } finally {
            Diagnostics.suiteActive = false
        }
    }

    private suspend fun runSteps(
        onProgress: (done: Int, total: Int, title: String) -> Unit,
        onStream: suspend (String) -> Unit
    ): String {
        report.title("Nocturne: полная диагностика")
        report.value("Начало", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date()))

        report.value("Экран в момент запуска", Diagnostics.screen)

        memoryBefore = memoryMb()
        startedAtMillis = System.currentTimeMillis()

        val steps = listOf(
            Step("Устройство и приложение") { stepEnvironment() },
            Step("Процессор, дисплей и система") { stepHardware() },
            Step("Разрешения") { stepPermissions() },
            Step("Хранилище и файлы") { stepStorage() },
            Step("Скорость накопителя") { stepStorageSpeed() },
            Step("Библиотека: чтение из MediaStore") { stepLibrary() },
            Step("Библиотека: форматы, размеры, битрейты") { stepLibraryFormats() },
            Step("Библиотека: вычисления на реальных и больших данных") { stepLibraryCompute() },
            Step("Очередь: операции плеера (1000, 5000 и 10000 треков)") { stepQueueEngine() },
            Step("Обложки") { stepCovers() },
            Step("Сохранение данных") { stepPersistence() },
            Step("Аудиотракт и декодеры") { stepAudioStack() },
            Step("Открытие файлов и подготовка трека") { stepTrackOpen() },
            Step("Текущее состояние плеера") { stepPlayerState() },
            Step("Кроссфейд и звук: настройки, плееры, история переходов") { stepCrossfade() },
            Step("Запись в реальном времени и живые проверки") { stepLiveRecording() },
            Step("Аудиоэффекты, маршрут и разгрузка декодирования") { stepEffectsAndRoute() },
            Step("Конфликты с системой: фоновая работа, питание, режимы") { stepConflictsSystem() },
            Step("Конфликты с системой: другие приложения и службы") { stepConflictsApps() },
            Step("Конфликты с системой: звук, аудиофокус и эффекты") { stepConflictsAudio() },
            Step("Декодеры: сколько можно запустить одновременно") { stepDecoderInstances() },
            Step("Длительности треков очереди и пропуск тишины") { stepQueueDurations() },
            Step("Объёмы данных приложения") { stepAppState() },
            Step("Процесс: память, потоки, сборщик мусора") { stepProcess() },
            Step("Отзывчивость главного потока (3 с, не трогайте экран)") { stepResponsiveness() },
            Step("Самопроверка логики") { stepPureLogic() },
            Step("История завершений процесса и сбоев") { stepExitReasons() },
            Step("Хронология запуска и событий плеера") { stepTimeline() },
            Step("Журнал приложения") { stepLogs() },
            Step("Память") { stepMonitoringAndMemory() }
        )

        steps.forEachIndexed { index, step ->
            currentCoroutineContext().ensureActive()
            onProgress(index, steps.size, step.title)

            val started = SystemClock.elapsedRealtime()

            try {
                step.action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                report.check(
                    CheckStatus.FAIL,
                    "Шаг «${step.title}» завершился исключением: ${error::class.java.simpleName}: ${error.message}"
                )
            }

            report.line("(шаг занял ${SystemClock.elapsedRealtime() - started} мс)")

            // Отчёт пишется в файл после каждого шага, а не в конце.
            onStream(report.build() + "\n[проверка выполняется: готово шагов ${index + 1} из ${steps.size}]\n")
            LiveRecorder.line("полная диагностика: шаг «${step.title}» завершён за ${SystemClock.elapsedRealtime() - started} мс")
        }

        onProgress(steps.size, steps.size, "Сохранение отчёта")

        return report.build()
    }

    // ---------- вспомогательное ----------

    private fun ms(startNs: Long): Double = (System.nanoTime() - startNs) / 1_000_000.0

    private fun f1(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

    private fun bytes(value: Long): String = when {
        value >= 1_048_576L -> String.format(Locale.ROOT, "%.1f МБ", value / 1_048_576.0)
        value >= 1024L -> String.format(Locale.ROOT, "%.1f КБ", value / 1024.0)
        else -> "$value Б"
    }

    private fun limit(label: String, valueMs: Double, limitMs: Double) {
        report.check(
            if (valueMs > limitMs) CheckStatus.WARN else CheckStatus.OK,
            "$label: ${f1(valueMs)} мс (порог ${f1(limitMs)} мс)"
        )
    }

    // Очередь в 10000 треков — стресс-тест, а не реальный сценарий: превышение порога там только справочное.
    private fun queueLimit(size: Int, label: String, valueMs: Double, limitMs: Double) {
        if (size >= 10_000) {
            report.check(CheckStatus.INFO, "$label: ${f1(valueMs)} мс (справочно, порог ${f1(limitMs)} мс)")
        } else {
            limit(label, valueMs, limitMs)
        }
    }

    private fun benchMs(runs: Int = 3, block: () -> Unit): Double {
        block()

        val times = List(runs) {
            val start = System.nanoTime()
            block()
            ms(start)
        }

        return times.sorted()[times.size / 2]
    }

    private fun memoryMb(): Triple<Int, Int, Int> {
        val runtime = Runtime.getRuntime()
        val heap = ((runtime.totalMemory() - runtime.freeMemory()) / 1_048_576L).toInt()
        val native = (Debug.getNativeHeapAllocatedSize() / 1_048_576L).toInt()
        val info = Debug.MemoryInfo()

        Debug.getMemoryInfo(info)

        return Triple(heap, native, info.totalPss / 1024)
    }

    private fun dirSize(file: File, depth: Int = 6): Long {
        return when {
            file.isFile -> file.length()
            depth <= 0 -> 0L
            else -> file.listFiles()?.sumOf { dirSize(it, depth - 1) } ?: 0L
        }
    }

    @Suppress("DEPRECATION")
    private fun packageInfo() = if (Build.VERSION.SDK_INT >= 33) {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }

    private fun syntheticTracks(size: Int): List<AudioTrack> = List(size) { i ->
        // Названия перемешаны, чтобы сортировке было что делать.
        val scrambled = (i.toLong() * 7919L) % size

        AudioTrack(
            id = i.toLong(),
            title = "Песня номер $scrambled",
            artist = "Исполнитель ${i % 300}",
            album = "Альбом ${i % 700}",
            uri = Uri.EMPTY,
            duration = 120_000L + (i % 180) * 1000L,
            folderPath = "Music/Папка ${i % 60}/"
        )
    }

    // ---------- шаги ----------

    private suspend fun stepEnvironment() {
        report.section("Устройство и приложение")
        report.value("Устройство", "${Build.MANUFACTURER} ${Build.MODEL}")
        report.value("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        report.value("Архитектура", Build.SUPPORTED_ABIS.joinToString())

        val info = packageInfo()
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

        report.value("Версия приложения", "${info.versionName} (${info.longVersionCode})")
        report.value("Сборка", if (debuggable) "отладочная (debug)" else "релизная")

        if (debuggable) {
            report.check(
                CheckStatus.INFO,
                "Отладочная сборка заметно медленнее релизной: для оценки производительности проверьте release"
            )
        }

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }

        report.value("Лимит кучи приложения", "${activityManager.memoryClass} МБ (large: ${activityManager.largeMemoryClass} МБ)")
        report.value("ОЗУ устройства", "${bytes(memoryInfo.totalMem)}, свободно ${bytes(memoryInfo.availMem)}")

        report.check(
            if (activityManager.isLowRamDevice) CheckStatus.WARN else CheckStatus.OK,
            if (activityManager.isLowRamDevice) "Устройство с малым объёмом памяти (low-RAM)" else "Объём памяти устройства достаточный"
        )

        if (memoryInfo.lowMemory) {
            report.check(CheckStatus.WARN, "Система сообщает о нехватке памяти прямо сейчас")
        }

        val display = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
            .getDisplay(Display.DEFAULT_DISPLAY)

        report.value("Частота дисплея", "${display?.refreshRate?.toInt() ?: "?"} Гц")
        frameBudgetMs = 1000.0 / (display?.refreshRate ?: 60f)
        report.value("Запуск до первого кадра (≈)", if (Diagnostics.startupMs >= 0) "${Diagnostics.startupMs} мс" else "не измерен")
        report.value("Тема / панель / градиенты", "${NocturneThemeState.theme.title} / ${if (NocturneThemeState.navigationOnTop) "сверху" else "снизу"} / ${if (NocturneThemeState.gradients) "вкл" else "выкл"}")
        report.value("Выбор темы", if (NocturneThemeState.followTime) "по времени (день с ${DayPhase.label(UiExtras.dayStart)}, ночь с ${DayPhase.label(UiExtras.nightStart)}, сейчас ${if (NocturneThemeState.darkNow) "ночь" else "день"})" else if (NocturneThemeState.followSystem) "как в системе" else "вручную")
        report.value("Цвета и фон из обложки", "акцент ${if (UiExtras.coverAccent) "вкл (${UiExtras.coverScope.title})" else "выкл"} / фон ${UiExtras.playerBackground.title}${if (UiExtras.playerBackground == PlayerBackground.Blur) ", размытие ${UiExtras.coverBlur.toInt()}, затемнение ${(UiExtras.coverDim * 100).toInt()}%" else ""} / цвет обложки ${if (CoverColors.swatch != null) "найден" else "нет"}")
        report.value("Скругление / мини-плеер", "${UiExtras.cornerStyle.title} / ${UiExtras.miniStyle.title}, прогресс: ${UiExtras.miniProgress.title}, жесты ${if (UiExtras.miniGestures) "вкл" else "выкл"}")
        report.value("Профили оформления", "${StyleProfiles.profiles.size} шт., активный: ${StyleProfiles.profiles.firstOrNull { it.id == StyleProfiles.activeId }?.name ?: "нет"}")

        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val thermal = power.currentThermalStatus
        val thermalName = when (thermal) {
            PowerManager.THERMAL_STATUS_NONE -> "нет"
            PowerManager.THERMAL_STATUS_LIGHT -> "лёгкий"
            PowerManager.THERMAL_STATUS_MODERATE -> "умеренный"
            PowerManager.THERMAL_STATUS_SEVERE -> "сильный"
            else -> "критический ($thermal)"
        }

        report.value("Батарея", "${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (battery.isCharging) ", заряжается" else ""}")
        report.value("Нагрев", thermalName)

        report.check(
            if (power.isPowerSaveMode) CheckStatus.WARN else CheckStatus.OK,
            if (power.isPowerSaveMode) "Включён режим экономии заряда: система ограничивает фоновую работу и частоту процессора" else "Режим экономии заряда выключен"
        )

        if (thermal >= PowerManager.THERMAL_STATUS_MODERATE) {
            report.check(CheckStatus.WARN, "Устройство нагрето ($thermalName): замеры могут быть хуже обычных")
        }
    }

    private suspend fun stepPermissions() {
        report.section("Разрешения")

        val music = MusicPermission.isGranted(context)

        report.check(
            if (music) CheckStatus.OK else CheckStatus.FAIL,
            if (music) "Доступ к музыке выдан" else "Нет доступа к музыке: библиотека будет пустой"
        )

        val notificationsEnabled = (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
            .areNotificationsEnabled()

        report.check(
            if (notificationsEnabled) CheckStatus.OK else CheckStatus.WARN,
            if (notificationsEnabled) "Уведомления разрешены" else "Уведомления выключены: уведомление плеера может не показываться"
        )

        if (Build.VERSION.SDK_INT >= 33) {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

            report.value("POST_NOTIFICATIONS", if (granted) "выдано" else "не выдано")
        }

        val ignoring = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .isIgnoringBatteryOptimizations(context.packageName)

        report.check(
            CheckStatus.INFO,
            if (ignoring) "Приложение исключено из оптимизации батареи" else "Оптимизация батареи включена: на некоторых прошивках фоновое воспроизведение может прерываться"
        )
    }

    private suspend fun stepStorage() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Хранилище и файлы")

            val free = context.filesDir.usableSpace

            report.value("Свободно на разделе данных", bytes(free))
            report.check(
                if (free < 200L * 1_048_576L) CheckStatus.WARN else CheckStatus.OK,
                if (free < 200L * 1_048_576L) "Мало свободного места (меньше 200 МБ)" else "Свободного места достаточно"
            )

            report.value("Данные приложения (files)", bytes(dirSize(context.filesDir)))
            report.value("Кэш", bytes(dirSize(context.cacheDir)))
            val coversDirectory = File(context.cacheDir, "covers")
            report.value("Кэш обложек", "${coversDirectory.listFiles()?.size ?: 0} файлов, ${bytes(dirSize(coversDirectory))}")
            context.getExternalFilesDir(null)?.let { report.value("Внешняя папка приложения", bytes(dirSize(it))) }

            File(context.applicationInfo.dataDir, "shared_prefs").listFiles()
                ?.sortedByDescending { it.length() }
                ?.take(8)
                ?.forEach { report.value("  настройки ${it.name}", bytes(it.length())) }

            val queueFile = File(context.filesDir, PlaybackService.QUEUE_FILE_NAME)

            if (queueFile.exists()) {
                val ageSeconds = (System.currentTimeMillis() - queueFile.lastModified()) / 1000

                report.value("Файл сохранённой очереди", "${bytes(queueFile.length())}, обновлён $ageSeconds с назад")
            } else {
                report.value("Файл сохранённой очереди", "ещё не создан")
            }
        }
    }

    private suspend fun stepLibrary() {
        report.section("Библиотека: чтение из MediaStore")

        var start = System.nanoTime()
        val fresh = withContext(Dispatchers.IO) { MusicRepository(context).getAudioTracks() }
        val loadMs = ms(start)

        start = System.nanoTime()
        val genres = withContext(Dispatchers.IO) { loadNocturneGenreMap(context) }
        val genreMs = ms(start)

        report.value("Найдено треков", fresh.size)
        report.value("С указанным жанром", genres.size)

        limit("Чтение треков", loadMs, 1500.0)
        limit("Чтение жанров", genreMs, 1000.0)

        if (fresh.isEmpty()) {
            report.check(CheckStatus.WARN, "Библиотека пуста: проверьте разрешение и наличие музыки")
            return
        }

        val totalHours = fresh.sumOf { it.duration } / 3_600_000.0
        val blankTitles = fresh.count { it.title.isBlank() }
        val unknownArtists = fresh.count { it.artist.isBlank() || it.artist.contains("unknown", ignoreCase = true) }
        val zeroDuration = fresh.count { it.duration <= 0L }
        val duplicates = fresh.groupBy { Triple(it.title.lowercase(), it.artist.lowercase(), it.duration / 1000) }
            .count { it.value.size > 1 }

        report.value("Общая длительность", "${f1(totalHours)} ч")
        report.value("Исполнителей / альбомов / папок", "${fresh.map { it.artist }.distinct().size} / ${fresh.map { it.album }.distinct().size} / ${fresh.map { it.folderPath }.distinct().size}")
        report.value("Треков без названия", blankTitles)
        report.value("Неизвестный исполнитель", unknownArtists)
        report.value("Группы возможных дублей", duplicates)

        report.check(
            if (zeroDuration > 0) CheckStatus.WARN else CheckStatus.OK,
            if (zeroDuration > 0) "Треков с нулевой длительностью: $zeroDuration (могут быть повреждены)" else "Длительность всех треков определена"
        )

        report.check(
            if (blankTitles * 100 > fresh.size * 5) CheckStatus.WARN else CheckStatus.OK,
            "Треков без названия: $blankTitles из ${fresh.size}"
        )

        val inApp = vm.audioTracks.size

        report.check(
            if (inApp == fresh.size) CheckStatus.OK else CheckStatus.WARN,
            if (inApp == fresh.size) "Библиотека в приложении совпадает с MediaStore ($inApp)" else "Библиотека в приложении ($inApp) отличается от MediaStore (${fresh.size}): возможно, она устарела"
        )
    }

    private suspend fun stepLibraryCompute() {
        withContext<Unit>(Dispatchers.Default) {
            report.section("Библиотека: вычисления (медиана из 3 запусков)")

            val datasets = buildList<Pair<String, List<AudioTrack>>> {
                if (vm.audioTracks.isNotEmpty()) add("реальная библиотека (${vm.audioTracks.size})" to vm.audioTracks)
                listOf(1_000, 5_000, 20_000).forEach { add("синтетическая, $it треков" to syntheticTracks(it)) }
            }

            for ((label, tracks) in datasets) {
                currentCoroutineContext().ensureActive()

                val size = tracks.size
                val sortTitle = benchMs { sortByKey(tracks) { it.title.trim().lowercase(Locale.ROOT) } }
                val sortArtist = benchMs { sortByKey(tracks) { it.artist.trim().lowercase(Locale.ROOT) } }
                val searchKeys = tracks.map { buildSearchKey(it.title, it.artist, it.album) }
                val indexBuild = benchMs { tracks.map { buildSearchKey(it.title, it.artist, it.album) } }
                val filter = benchMs {
                    val search = SearchQuery("a")
                    searchKeys.count { search.matches(it) }
                }
                val group = benchMs { tracks.groupBy { it.artist } }
                val index = benchMs { tracks.associateBy { it.id } }

                report.line("$label: сортировка по названию ${f1(sortTitle)} мс, по исполнителю ${f1(sortArtist)} мс, поиск по индексу ${f1(filter)} мс (индекс строится один раз: ${f1(indexBuild)} мс), группировка ${f1(group)} мс, индекс ${f1(index)} мс")

                limit("  сортировка по названию, $size", sortTitle, size * 0.03 + 20)
                limit("  поиск по индексу, $size", filter, size * 0.01 + 15)
                limit("  группировка, $size", group, size * 0.02 + 20)
            }
        }
    }

    private suspend fun queueBenchmark(size: Int) {
        val items = List(size) { i ->
            MediaItem.Builder()
                .setMediaId(i.toString())
                .setUri(Uri.parse("content://nocturne.diagnostics/$i"))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Трек $i")
                        .setArtist("Исполнитель ${i % 300}")
                        .build()
                )
                .build()
        }

        // Отдельный плеер: он не подготавливается и не воспроизводит, очередь пользователя не затрагивается.
        val player = ExoPlayer.Builder(context).build()

        try {
            var start = System.nanoTime()
            player.setMediaItems(items)
            val setMs = ms(start)

            start = System.nanoTime()
            for (i in 0 until player.mediaItemCount) player.getMediaItemAt(i)
            val snapshotMs = ms(start)

            start = System.nanoTime()
            player.addMediaItems(items.take(200))
            val addMs = ms(start)

            // Каждая операция замеряется отдельно: для плавности важны худшие случаи, а не среднее.
            val moveTimes = ArrayList<Double>()

            repeat(50) {
                val one = System.nanoTime()
                player.moveMediaItem(0, player.mediaItemCount - 1)
                moveTimes.add(ms(one))
            }

            val removeTimes = ArrayList<Double>()

            repeat(50) {
                val one = System.nanoTime()
                player.removeMediaItem(player.mediaItemCount / 2)
                removeTimes.add(ms(one))
            }

            fun p95(values: List<Double>) = values.sorted()[(values.size * 95 / 100).coerceAtMost(values.size - 1)]

            val moveMs = p95(moveTimes)
            val removeMs = p95(removeTimes)

            start = System.nanoTime()
            player.setShuffleOrder(DefaultShuffleOrder(player.mediaItemCount, 42L))
            player.shuffleModeEnabled = true
            val shuffleMs = ms(start)

            start = System.nanoTime()
            player.clearMediaItems()
            val clearMs = ms(start)

            report.line("$size треков: загрузка очереди ${f1(setMs)} мс, снимок для сохранения ${f1(snapshotMs)} мс, добавление 200 — ${f1(addMs)} мс, перенос одного: среднее ${f1(moveTimes.average())} / p95 ${f1(moveMs)} / максимум ${f1(moveTimes.max())} мс, удаление одного: среднее ${f1(removeTimes.average())} / p95 ${f1(removeMs)} / максимум ${f1(removeTimes.max())} мс, перемешивание ${f1(shuffleMs)} мс, очистка ${f1(clearMs)} мс")

            // Загрузка одним вызовом приведена для сравнения: приложение грузит очередь поэтапно.
            report.check(
                CheckStatus.INFO,
                "Загрузка очереди из $size треков одним вызовом (для сравнения): ${f1(setMs)} мс на главном потоке"
            )
            queueLimit(size, "  снимок очереди для сохранения, $size", snapshotMs, size * 0.02 + 10)
            queueLimit(size, "  перенос одного трека (перетаскивание, p95), $size", moveMs, frameBudgetMs)
            queueLimit(size, "  удаление одного трека (p95), $size", removeMs, frameBudgetMs)

            // Поэтапная загрузка, как в приложении: окно вокруг трека и порции по QueuePlanner.CHUNK.
            val plan = QueuePlanner.plan(size, size / 2)

            start = System.nanoTime()
            player.setMediaItems(items.subList(plan.windowStart, plan.windowEnd), size / 2 - plan.windowStart, 0L)
            val windowMs = ms(start)
            var worstStepMs = 0.0

            for (part in plan.steps) {
                val chunk = items.subList(part.from, part.to)

                start = System.nanoTime()

                when (part) {
                    is QueuePlanner.Step.Append -> player.addMediaItems(chunk)
                    is QueuePlanner.Step.Prepend -> player.addMediaItems(0, chunk)
                }

                worstStepMs = maxOf(worstStepMs, ms(start))
            }

            report.line("  поэтапная загрузка $size треков: первое окно ${f1(windowMs)} мс, самая долгая порция ${f1(worstStepMs)} мс, порций ${plan.steps.size}")
            limit("  самая долгая пауза при поэтапной загрузке, $size", maxOf(windowMs, worstStepMs), frameBudgetMs * 5)

            // Даём фоновому потоку плеера закончить инициализацию: при быстром release() Media3
            // пишет в журнал безвредные, но шумные предупреждения.
            delay(250L)
        } finally {
            player.release()
        }
    }

    private suspend fun stepQueueEngine() {
        report.section("Очередь: операции плеера на временном экземпляре")

        // ExoPlayer работает на главном потоке: так измеряется реальная блокировка интерфейса.
        withContext<Unit>(Dispatchers.Main) {
            // Пока играет музыка, очередь в 10000 треков раздувает кучу до 160 МБ и тормозит звук и кроссфейд
            // (в v52 опрос кроссфейда запаздывал до 2175 мс): тяжёлый размер только на паузе.
            val sizes = if (vm.nocturnePlayer.isPlaying()) listOf(1_000, 5_000) else listOf(1_000, 5_000, 10_000)

            if (sizes.size < 3) report.check(CheckStatus.INFO, "Очередь на 10000 треков пропущена: сейчас играет музыка (запустите диагностику на паузе)")

            for (size in sizes) {
                currentCoroutineContext().ensureActive()
                queueBenchmark(size)
            }
        }
    }

    private suspend fun stepCovers() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Обложки (миниатюры ${THUMBNAIL_COVER_SIZE} px)")

            val tracks = vm.audioTracks

            if (tracks.isEmpty()) {
                report.check(CheckStatus.INFO, "Библиотека пуста, шаг пропущен")
                return@withContext
            }

            val stride = maxOf(1, tracks.size / 25)
            val sample = tracks.filterIndexed { index, _ -> index % stride == 0 }.take(25)
            val times = mutableListOf<Long>()
            var withCover = 0
            var coverBytes = 0L
            var failures = 0

            for (track in sample) {
                currentCoroutineContext().ensureActive()

                val start = System.nanoTime()
                val retriever = MediaMetadataRetriever()

                try {
                    retriever.setDataSource(context, track.uri)

                    val picture = retriever.embeddedPicture

                    if (picture != null) {
                        withCover++
                        coverBytes += picture.size
                        decodeAlbumCover(picture, THUMBNAIL_COVER_SIZE)
                    }
                } catch (_: Exception) {
                    failures++
                } finally {
                    retriever.release()
                }

                times.add((System.nanoTime() - start) / 1_000_000L)
            }

            val average = times.average()

            report.value("Проверено файлов", sample.size)
            report.value("С обложкой в тегах", "$withCover из ${sample.size}")
            report.value("Средний размер встроенной обложки", if (withCover > 0) bytes(coverBytes / withCover) else "—")
            report.value("Время на файл: среднее / p95 / максимум", "${f1(average)} / ${percentile(times, 95.0)} / ${times.maxOrNull() ?: 0} мс")

            report.check(
                CheckStatus.INFO,
                "Извлечение обложки из файла (${f1(average)} мс в среднем) нужно только при первом показе трека: дальше она берётся из дискового кэша"
            )

            // Чтение тех же миниатюр из дискового кэша: так обложки показываются при повторном показе.
            var cacheHits = 0
            val cacheMicros = mutableListOf<Long>()

            for (track in sample) {
                val start = System.nanoTime()
                val entry = CoverDiskCache.read(context, track, THUMBNAIL_COVER_SIZE)

                cacheMicros.add((System.nanoTime() - start) / 1_000L)
                if (entry != null) cacheHits++
            }

            report.value("Дисковый кэш: найдено миниатюр", "$cacheHits из ${sample.size}")

            if (cacheHits > 0) {
                limit("Чтение обложки из дискового кэша", cacheMicros.average() / 1000.0, 8.0)
            } else {
                report.check(CheckStatus.INFO, "Кэш обложек для этих файлов пока пуст: пролистайте библиотеку и повторите диагностику")
            }

            report.check(
                if (failures > 0) CheckStatus.WARN else CheckStatus.OK,
                if (failures > 0) "Не удалось прочитать файлов: $failures" else "Все проверенные файлы читаются"
            )
        }
    }

    private suspend fun stepPersistence() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Сохранение данных (временные файлы, затем удаляются)")

            val count = 5_000
            var start = System.nanoTime()
            val json = JSONArray().also { array ->
                repeat(count) { i ->
                    array.put(
                        JSONObject()
                            .put("id", i.toString())
                            .put("uri", "content://media/external/audio/media/$i")
                            .put("title", "Трек $i")
                            .put("artist", "Исполнитель ${i % 300}")
                    )
                }
            }.toString()
            val buildMs = ms(start)

            val file = File(context.cacheDir, "diagnostic_queue.json")

            start = System.nanoTime()
            file.writeText(json)
            val writeMs = ms(start)

            start = System.nanoTime()
            val parsed = JSONArray(file.readText()).length()
            val readMs = ms(start)

            file.delete()

            report.line("Очередь из $count треков (${bytes(json.length.toLong())}): сборка JSON ${f1(buildMs)} мс, запись в файл ${f1(writeMs)} мс, чтение и разбор ${f1(readMs)} мс")
            report.check(
                if (parsed == count) CheckStatus.OK else CheckStatus.FAIL,
                "Круговая проверка файла очереди: записано $count, прочитано $parsed"
            )
            limit("Запись файла очереди", writeMs, 150.0)

            val prefsName = "nocturne_diag_tmp"
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            start = System.nanoTime()
            prefs.edit().putString("blob", json).commit()
            val commitMs = ms(start)

            start = System.nanoTime()
            prefs.getString("blob", "")
            val prefsReadMs = ms(start)

            prefs.edit().clear().commit()
            context.deleteSharedPreferences(prefsName)

            report.line("SharedPreferences с тем же объёмом: запись ${f1(commitMs)} мс, чтение ${f1(prefsReadMs)} мс (поэтому очередь хранится в файле)")

            start = System.nanoTime()
            val favorites = vm.favoritesRepository.favoriteTrackIds.first()
            val favoritesMs = ms(start)

            report.line("Чтение избранного из DataStore: ${f1(favoritesMs)} мс (${favorites.size} треков)")
            limit("Чтение избранного", favoritesMs, 100.0)
        }
    }

    private suspend fun stepPlayerState() {
        withContext<Unit>(Dispatchers.Main) {
            report.section("Текущее состояние плеера (только чтение)")

            val player = vm.nocturnePlayer
            val connected = player.isConnected()

            report.check(
                if (connected) CheckStatus.OK else CheckStatus.WARN,
                if (connected) "Связь с сервисом воспроизведения установлена" else "Нет связи с сервисом воспроизведения (MediaController не подключён)"
            )

            report.value("Элементов в очереди плеера", player.getQueueSize())
            report.value("Текущий индекс", player.getCurrentQueueIndex())
            report.value("Играет / перемешивание / режим повтора", "${player.isPlaying()} / ${player.isShuffleEnabled()} / ${player.getRepeatMode()}")
            report.value("Очередь в интерфейсе", vm.queueTrackIds.size)

            if (connected && vm.queueTrackIds.size != player.getQueueSize()) {
                report.check(CheckStatus.WARN, "Очередь в интерфейсе (${vm.queueTrackIds.size}) не совпадает с очередью плеера (${player.getQueueSize()})")
            }

            val queueFile = File(context.filesDir, PlaybackService.QUEUE_FILE_NAME)

            if (queueFile.exists()) {
                val saved = try {
                    JSONArray(queueFile.readText()).length()
                } catch (_: Exception) {
                    -1
                }

                report.check(
                    if (saved >= 0) CheckStatus.OK else CheckStatus.FAIL,
                    if (saved >= 0) "Сохранённая очередь читается: $saved треков (может отставать на 1,5 с от живой)" else "Файл сохранённой очереди повреждён"
                )
            }

            val state = context.getSharedPreferences(PlaybackService.PREFS_NAME, Context.MODE_PRIVATE)

            report.value("Сохранённая позиция", "индекс ${state.getInt(PlaybackService.KEY_INDEX, -1)}, ${state.getLong(PlaybackService.KEY_POSITION, 0L) / 1000} с")
            report.value("Записей в счётчике прослушиваний", vm.mostPlayedCounts.size)
            report.value("Записей в истории", vm.historyTrackIds.size)
        }
    }

    private suspend fun stepCrossfade() {
        report.section("Кроссфейд и звук: настройки, плееры, история переходов")

        withContext<Unit>(Dispatchers.Main) {
            val provider = CrossfadeTrace.statusProvider

            if (provider == null) {
                report.line("Сервис воспроизведения не запущен: состояния плееров нет")
            } else {
                try {
                    provider().forEach { report.line(it) }
                } catch (error: Throwable) {
                    report.line("Состояние сервиса прочитать не удалось: ${error::class.java.simpleName}: ${error.message}")
                }
            }

            report.line("Окружение сейчас: ${CrossfadeTrace.envLine()}")
            report.line("Активных потоков вывода звука у приложения: ${CrossfadeTrace.activePlaybackCount()}")
        }

        withContext<Unit>(Dispatchers.IO) { CrossfadeTrace.appendReport(report, context) }
    }

    private suspend fun stepResponsiveness() {
        report.section("Отзывчивость главного потока (3 секунды)")

        val lateness = ArrayList<Long>()
        val cpuBefore = android.os.Process.getElapsedCpuTime()
        // Чтение /proc с диска не должно идти в главном потоке: это искажало бы сам замер.
        val threadsBefore = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Diagnostics.readThreadCpu().associate { it.tid to it.ticks }
        }
        val gcBefore = Diagnostics.gcSnapshot()
        var mainCpuMs = 0L

        withContext<Unit>(Dispatchers.Main) {
            val mainCpuStart = Debug.threadCpuTimeNanos()

            val end = SystemClock.elapsedRealtime() + 3_000L

            while (SystemClock.elapsedRealtime() < end) {
                val start = SystemClock.elapsedRealtime()

                delay(16L)

                lateness.add((SystemClock.elapsedRealtime() - start - 16L).coerceAtLeast(0L))
            }

            mainCpuMs = (Debug.threadCpuTimeNanos() - mainCpuStart) / 1_000_000L
        }

        val cpuMs = android.os.Process.getElapsedCpuTime() - cpuBefore
        val gcAfter = Diagnostics.gcSnapshot()
        val ticks = Diagnostics.clockTicksPerSecond()

        val p50 = percentile(lateness, 50.0)
        val p95 = percentile(lateness, 95.0)
        val worst = lateness.maxOrNull() ?: 0L

        report.value("Замеров", lateness.size)
        report.value("Опоздание тика 16 мс: медиана / p95 / максимум", "$p50 / $p95 / $worst мс")

        report.check(
            if (p95 > 40L) CheckStatus.WARN else CheckStatus.OK,
            "Главный поток в простое: p95 опоздания $p95 мс (порог 40 мс)"
        )

        if (worst > 700L) {
            report.check(CheckStatus.FAIL, "Главный поток «замирал» на $worst мс")
        }

        // Пока пользователь ничего не делает, процесс должен почти не потреблять процессор.
        // Диалог диагностики сам рисует индикатор, поэтому небольшая нагрузка здесь нормальна.
        report.value("Процессор за 3 с простоя: процесс / главный поток", "$cpuMs / $mainCpuMs мс (${cpuMs * 100 / 3000}% одного ядра)")
        report.value("Сборок мусора за 3 с простоя", "${gcAfter[0] - gcBefore[0]} (${gcAfter[1] - gcBefore[1]} мс)")

        val idleLoad = cpuMs * 100 / 3000
        report.check(
            if (idleLoad <= 30) CheckStatus.OK else CheckStatus.WARN,
            "Фоновая нагрузка в простое: $idleLoad% одного ядра (порог 30%)"
        )

        val threadsAfter = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Diagnostics.readThreadCpu() }
        val busy = topThreadDeltas(threadsBefore, threadsAfter, 6)

        if (busy.isNotEmpty()) {
            report.line("Потоки, работавшие в простое:")
            busy.forEach { report.line("  ${it.name}: ${it.ticks * 1000 / ticks} мс") }
        }
    }

    private suspend fun stepPureLogic() {
        report.section("Самопроверка логики")

        val cases = listOf<Pair<String, () -> Boolean>>(
            "Склонение «трек/трека/треков»" to {
                formatRussianTrackCount(1) == "1 трек" && formatRussianTrackCount(2) == "2 трека" &&
                        formatRussianTrackCount(5) == "5 треков" && formatRussianTrackCount(11) == "11 треков" &&
                        formatRussianTrackCount(21) == "21 трек"
            },
            "Формат длительности" to { formatDuration(65_000L) == "1:05" && formatDuration(3_661_000L) == "61:01" },
            "Поиск без учёта регистра" to {
                matchesQuery("  NOCT ", "Nocturne") && matchesQuery("", null) && !matchesQuery("zzz", "Nocturne", null)
            },
            "Счётчики прослушиваний: разбор и запись" to {
                PlayCounts.increment("5:1,7:3", 7L) == "5:1,7:4" && PlayCounts.parse("x:1,2:7") == mapOf(2L to 7)
            },
            "Сортировка устойчива" to {
                sortByKey(listOf("b1", "a1", "b2", "a2")) { it.first() } == listOf("a1", "a2", "b1", "b2")
            },
            "Фильтр голосовых записей" to {
                TrackFilters.isExcludedFolder("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/") &&
                        !TrackFilters.isExcludedFolder("Music/Live Recordings/")
            },
            "Счёт полного прослушивания" to {
                val counted = mutableListOf<String>()
                val tracker = PlayCountTracker { counted.add(it) }

                tracker.startItem("1", 0L, 0L)

                var position = 0L
                var now = 0L

                while (position < 100_000L) {
                    position += 1_000L
                    now += 1_000L
                    tracker.tick("1", true, position, 100_000L, now)
                }

                tracker.finishedNaturally()
                tracker.finishedNaturally()

                counted == listOf("1")
            },
            "Пропуск трека не засчитывается" to {
                val counted = mutableListOf<String>()
                val tracker = PlayCountTracker { counted.add(it) }

                tracker.startItem("1", 0L, 0L)
                tracker.tick("1", true, 5_000L, 100_000L, 5_000L)
                tracker.startItem("2", 0L, 6_000L)

                counted.isEmpty()
            }
        )

        for ((name, case) in cases) {
            val passed = try {
                case()
            } catch (_: Throwable) {
                false
            }

            report.check(if (passed) CheckStatus.OK else CheckStatus.FAIL, name)
        }
    }

    private fun exitReasonName(reason: Int): String = when (reason) {
        1 -> "EXIT_SELF (процесс завершён самим приложением)"
        2 -> "SIGNALED"
        3 -> "LOW_MEMORY (нехватка памяти)"
        4 -> "CRASH (необработанное исключение)"
        5 -> "CRASH_NATIVE"
        6 -> "ANR (приложение не отвечало)"
        7 -> "INITIALIZATION_FAILURE"
        8 -> "PERMISSION_CHANGE"
        9 -> "EXCESSIVE_RESOURCE_USAGE (чрезмерное потребление ресурсов)"
        10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"
        12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "код $reason"
    }

    private suspend fun stepExitReasons() {
        report.section("История завершений процесса (сообщает система)")

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val exits = activityManager.getHistoricalProcessExitReasons(context.packageName, 0, 16)
        val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        val problemReasons = setOf(2, 3, 4, 5, 6, 8, 9, 12, 14)

        if (exits.isEmpty()) {
            report.check(CheckStatus.INFO, "Система пока не сохранила завершений процесса")
        }

        if (exits.isNotEmpty()) {
            val summary = exits.groupingBy { exitReasonName(it.reason).substringBefore(' ') }.eachCount()
                .entries.sortedByDescending { it.value }.joinToString { "${it.key}: ${it.value}" }

            report.value("Причины завершения (последние ${exits.size})", summary)
        }

        exits.forEachIndexed { index, info ->
            val concern = ConflictKnowledge.exitConcern(info.reason, info.importance, info.description)
            val text = "${timeFormat.format(Date(info.timestamp))}: ${exitReasonName(info.reason)}" +
                    (if (info.reason == 2) " (сигнал ${info.status})" else "") +
                    (info.description?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: "") +
                    ", PSS ${info.pss / 1024} МБ, RSS ${info.rss / 1024} МБ, важность ${ConflictKnowledge.importanceName(info.importance)}"

            report.check(
                if (concern != null && info.reason in problemReasons && index < 3) CheckStatus.WARN else CheckStatus.INFO,
                text
            )

            if (concern != null) report.line("   → $concern")
        }

        // Трассировка зависания, которую сохранила система: показывает, где стоял главный поток.
        exits.filterIndexed { index, info -> index < 2 && info.reason == ApplicationExitInfo.REASON_ANR }.forEach { info ->
            try {
                val trace = info.traceInputStream?.bufferedReader()?.use { it.readText() }

                if (!trace.isNullOrBlank()) {
                    report.line("Трассировка ANR от ${timeFormat.format(Date(info.timestamp))} (начало):")
                    report.line(trace.take(4_000))
                }
            } catch (error: Exception) {
                report.line("Трассировку ANR прочитать не удалось: ${error.message}")
            }
        }

        val crash = CrashLog.read(context)

        val crashAge = CrashLog.ageMs(context)

        if (crash == null) {
            report.check(CheckStatus.OK, "Сохранённых необработанных исключений нет")
        } else if (crashAge > 24 * 3_600_000L) {
            // Файл сбоя не удаляется сам: старый сбой из прежней сборки не должен вечно давать предупреждение.
            report.check(CheckStatus.INFO, "Есть трассировка старого сбоя (${crashAge / 3_600_000L} ч назад), показано начало:")
            report.line(crash.take(1_500))
        } else {
            report.check(CheckStatus.WARN, "Найдена трассировка недавнего сбоя (${crashAge / 60_000L} мин назад):")
            report.line(crash.take(8_000))
        }
    }

    private var startedAtMillis = 0L

    // Время строки logcat в формате threadtime («11-26 23:20:10.129 ...») в миллисекундах.
    private fun logLineMillis(line: String): Long? {
        if (line.length < 18) return null
        return try {
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val parsed = SimpleDateFormat("yyyy MM-dd HH:mm:ss.SSS", Locale.ROOT).parse("$year ${line.substring(0, 18)}")?.time
            // Журнал в конце декабря, а сейчас январь: строка относится к прошлому году.
            if (parsed != null && parsed > System.currentTimeMillis() + 86_400_000L) {
                SimpleDateFormat("yyyy MM-dd HH:mm:ss.SSS", Locale.ROOT).parse("${year - 1} ${line.substring(0, 18)}")?.time
            } else parsed
        } catch (error: Exception) {
            null
        }
    }

    private suspend fun stepLogs() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Журнал приложения (logcat процесса)")

            val lines = try {
                val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "3000")
                    .redirectErrorStream(true)
                    .start()

                val output = process.inputStream.bufferedReader().use { it.readLines() }

                process.destroy()
                output
            } catch (error: Exception) {
                report.check(CheckStatus.INFO, "Журнал недоступен: ${error.message}")
                return@withContext
            }

            val skippedRegex = Regex("Skipped (\\d+) frames")
            val skipped = lines.filter { it.contains("Choreographer") && it.contains("Skipped ") && it.contains("frames") }
            // Сама диагностика нагружает главный поток (временный плеер, большие очереди),
            // поэтому пропуски кадров за время её работы считаем отдельно и предупреждением не считаем.
            val skippedBefore = skipped.filter { (logLineMillis(it) ?: 0L) < startedAtMillis }
            val skippedDuring = skipped.filter { (logLineMillis(it) ?: 0L) >= startedAtMillis }
            fun worstOf(list: List<String>) = list.mapNotNull { skippedRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull()
            val worstBefore = worstOf(skippedBefore)
            val worstDuring = worstOf(skippedDuring)
            val strictLines = lines.count { it.contains("StrictMode") }

            // Самые долгие кадры по данным отрисовщика: «Davey! duration=…ms».
            val daveyRegex = Regex("Davey! duration=(\\d+)ms")
            val daveyLines = lines.filter { it.contains("Davey!") }
            val daveyBefore = daveyLines.filter { (logLineMillis(it) ?: 0L) < startedAtMillis }
            val worstDavey = daveyBefore.mapNotNull { daveyRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull()

            // Известный шум прошивок: дублирует пропуски кадров или не влияет на работу приложения.
            fun isKnownNoise(line: String) =
                line.contains("TranChoreographerImpl") || line.contains("Unable to match the desired swap behavior")
            val noiseCount = lines.count { it.contains(" E ") && isKnownNoise(it) }
            val errors = lines.filter { it.contains(" E ") && !isKnownNoise(it) }.takeLast(15)

            report.value("Строк в журнале", lines.size)
            report.value("Записей StrictMode (диск в главном потоке)", strictLines)

            // Сколько раз в журнале встречаются известные признаки проблем.
            val signs = listOf(
                "Long monitor contention" to "долгое ожидание блокировки (monitor contention)",
                "Slow operation" to "медленные операции (Slow operation)",
                "Slow Looper" to "медленные сообщения главного потока (Slow Looper)",
                "Slow dispatch" to "медленная обработка (Slow dispatch)",
                "underrun" to "нехватка аудиоданных (underrun)",
                "Davey!" to "долгие кадры (Davey)",
                "OutOfMemory" to "нехватка памяти (OutOfMemory)",
                "lowmemorykiller" to "завершение процессов из-за памяти (lmkd)",
                "Binder" to "упоминания Binder (возможные медленные вызовы системы)"
            )

            signs.forEach { (needle, title) ->
                val found = lines.count { it.contains(needle) }

                if (found > 0) report.value("  В журнале: $title", found)
            }

            // Сборки мусора ART по записям журнала.
            val gcEvents = lines.mapNotNull { parseGcLogLine(it) }

            if (gcEvents.isNotEmpty()) {
                val byKind = gcEvents.groupingBy { it.kind }.eachCount().entries.sortedByDescending { it.value }
                    .joinToString { "${it.key}: ${it.value}" }

                report.value("Сборок мусора в журнале", "${gcEvents.size} ($byKind)")
                report.value("Самая долгая пауза / суммарно по записям", "${f1(gcEvents.maxOf { it.worstPauseMs })} / ${f1(gcEvents.sumOf { it.totalMs })} мс")

                val blocking = gcEvents.count { it.kind.startsWith("Alloc") || it.kind.startsWith("Explicit") }

                report.check(
                    if (blocking >= 5) CheckStatus.WARN else CheckStatus.OK,
                    "Сборок, вызванных нехваткой памяти или явно: $blocking"
                )
            }

            report.check(
                if (worstBefore != null) CheckStatus.WARN else CheckStatus.OK,
                if (worstBefore != null) "До запуска диагностики система сообщала о пропуске кадров (максимум $worstBefore кадров подряд, событий: ${skippedBefore.size})" else "До запуска диагностики пропусков кадров не было"
            )

            if (worstDavey != null) {
                report.check(CheckStatus.INFO, "Самые долгие кадры до диагностики (Davey): ${daveyBefore.size} шт., максимум $worstDavey мс")
            }

            if (worstDuring != null) {
                report.check(CheckStatus.INFO, "Во время самой диагностики пропущено до $worstDuring кадров подряд: это нагрузка от тестов, не от интерфейса")
            }

            if (skippedBefore.isNotEmpty()) {
                report.line("Пропуски кадров до диагностики (последние):")
                skippedBefore.takeLast(10).forEach { report.line("  $it") }
            }

            if (daveyBefore.isNotEmpty()) {
                report.line("Долгие кадры до диагностики (последние):")
                daveyBefore.takeLast(5).forEach { report.line("  " + it.take(140)) }
            }

            if (noiseCount > 0) {
                report.line("Скрыто типовых сообщений прошивки (дубли пропуска кадров, swap behavior): $noiseCount")
            }

            if (errors.isNotEmpty()) {
                report.line("Ошибки в журнале (последние 15):")
                errors.forEach { report.line("  $it") }
            }

            report.line("Хвост журнала (последние 120 строк):")
            lines.takeLast(120).forEach { report.line("  $it") }
        }
    }

    private suspend fun stepMonitoringAndMemory() {
        report.section("Память")

        val after = memoryMb()

        report.value("Java-куча: до / после диагностики", "${memoryBefore.first} / ${after.first} МБ")
        report.value("Нативная куча: до / после", "${memoryBefore.second} / ${after.second} МБ")
        report.value("Память процесса (PSS): до / после", "${memoryBefore.third} / ${after.third} МБ")

        val growth = after.third - memoryBefore.third

        report.check(
            if (growth > 150) CheckStatus.WARN else CheckStatus.OK,
            "Рост памяти за время диагностики: $growth МБ (порог 150 МБ)"
        )
        report.check(
            if (after.third > 500) CheckStatus.WARN else CheckStatus.OK,
            "Память процесса сейчас ${after.third} МБ (порог 500 МБ)"
        )
    }

    // ---------- шаги v47 ----------

    private suspend fun stepLiveRecording() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Запись в реальном времени и живые проверки")

            LiveRecorder.flush()

            val file = LiveRecorder.currentFile()

            report.value("Запись включена", if (LiveRecorder.enabled) "да" else "нет (включается в настройках, раздел «Диагностика»)")

            if (file != null && file.exists()) {
                report.value("Файл записи", "${file.name}, ${bytes(file.length())}")
            }

            val (passed, violated, last) = LiveRecorder.summary()

            report.value("Живые проверки звука с запуска процесса: успешно / нарушений", "$passed / $violated")

            report.check(
                if (violated == 0) CheckStatus.OK else CheckStatus.WARN,
                if (violated == 0) "Живые проверки звука (позиция, громкость, очередь, второй плеер) нарушений не нашли"
                else "Живые проверки нашли нарушений: $violated (последние ниже)"
            )

            last.takeLast(15).forEach { report.line("  $it") }
        }
    }

    private suspend fun playingNow(): Boolean = withContext(Dispatchers.Main) {
        try { vm.nocturnePlayer.isPlaying() } catch (_: Throwable) { false }
    }

    private suspend fun stepConflictsSystem() {
        val playing = playingNow()

        withContext<Unit>(Dispatchers.Default) { SystemConflicts.scanSystem(context, report, playing) }
    }

    private suspend fun stepConflictsApps() {
        withContext<Unit>(Dispatchers.Default) { SystemConflicts.scanApps(context, report) }
    }

    private suspend fun stepConflictsAudio() {
        val playing = playingNow()

        withContext<Unit>(Dispatchers.Default) { SystemConflicts.scanAudio(context, report, playing) }
    }

    private suspend fun stepEffectsAndRoute() {
        withContext<Unit>(Dispatchers.Default) {
            report.section("Аудиоэффекты, маршрут и разгрузка декодирования")

            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

            // Эффекты системы живут на аудиосессии плеера и обрабатывают сумму обоих плееров при наложении.
            val effects = try {
                AudioEffect.queryEffects()?.toList().orEmpty()
            } catch (_: Throwable) {
                emptyList()
            }

            report.value("Эффектов в системе", effects.size)

            effects.take(25).forEach { report.line("  ${it.name} (${it.implementor})") }

            report.check(
                CheckStatus.INFO,
                "Сессии плееров наложения раздельные: эквалайзер и усиление настроены на обеих. Стандартные эффекты Android " +
                    "сами управляют громкостью треков сессии, поэтому в общей сессии они сломали бы кривую наложения"
            )

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_MP3)
                .setSampleRate(44_100)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val offload = try {
                AudioManager.isOffloadedPlaybackSupported(format, attributes)
            } catch (_: Throwable) {
                false
            }

            report.check(
                CheckStatus.INFO,
                "Разгрузка воспроизведения mp3 на DSP: ${if (offload) "поддерживается (позиция и эффекты могут вести себя иначе)" else "не поддерживается, звук идёт через обычный тракт"}"
            )

            report.value("Режим аудио", audio.mode)
            report.value("Громкая связь / Bluetooth A2DP / проводные наушники", "${audio.isSpeakerphoneOn} / ${audio.isBluetoothA2dpOn} / ${audio.isWiredHeadsetOn}")

            val inputs = audio.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .joinToString("; ") { "${audioDeviceTypeName(it.type)} ${it.productName}".trim() }

            report.value("Устройства ввода звука", inputs.ifBlank { "нет данных" })

            val routed = if (Build.VERSION.SDK_INT >= 33) {
                try {
                    audio.getAudioDevicesForAttributes(attributes).joinToString("; ") { "${audioDeviceTypeName(it.type)} ${it.productName}".trim() }
                } catch (_: Throwable) {
                    "нет данных"
                }
            } else {
                "нет данных (Android ниже 13)"
            }

            report.value("Куда система направляет музыку сейчас", routed.ifBlank { "нет данных" })
        }
    }

    private suspend fun stepDecoderInstances() {
        withContext<Unit>(Dispatchers.Default) {
            report.section("Декодеры: сколько можно запустить одновременно")

            val mime = "audio/mpeg"
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder && it.supportedTypes.any { type -> type.equals(mime, ignoreCase = true) } }

            infos.forEach { info ->
                val instances = try {
                    info.getCapabilitiesForType(mime).maxSupportedInstances
                } catch (_: Throwable) {
                    -1
                }

                report.line("  ${info.name}: предел одновременных экземпляров $instances")

                if (instances in 0..2) {
                    report.check(CheckStatus.WARN, "У декодера ${info.name} предел $instances: два плеера наложения плюс анализ громкости могут не поместиться")
                }
            }

            // Реальную проверку делаем только в тишине: создание декодеров при игре может отнять кодек у плеера
            // (в logcat видно «Released by resource manager»).
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

            if (audio.isMusicActive) {
                report.check(CheckStatus.INFO, "Одновременный запуск трёх декодеров пропущен: сейчас играет музыка, проверка могла бы отнять кодек у плеера. Запустите диагностику на паузе")
                return@withContext
            }

            val opened = ArrayList<MediaCodec>()
            var failure: String? = null
            val startedAt = System.nanoTime()

            try {
                repeat(3) {
                    val codec = MediaCodec.createDecoderByType(mime)

                    codec.configure(MediaFormat.createAudioFormat(mime, 44_100, 2), null, null, 0)
                    codec.start()
                    opened.add(codec)
                }
            } catch (error: Throwable) {
                failure = "${error::class.java.simpleName}: ${error.message}"
            } finally {
                opened.forEach {
                    try { it.stop() } catch (_: Throwable) { }
                    try { it.release() } catch (_: Throwable) { }
                }
            }

            report.check(
                if (failure == null) CheckStatus.OK else CheckStatus.FAIL,
                if (failure == null) "Три декодера mp3 одновременно запущены за ${f1(ms(startedAt))} мс"
                else "Не удалось запустить три декодера mp3 одновременно (открыто ${opened.size}): $failure"
            )
        }
    }

    private suspend fun stepQueueDurations() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Длительности треков очереди и пропуск тишины")

            report.check(
                CheckStatus.INFO,
                "Пропуск тишины: ${if (PlaybackOptions.skipSilence) "включён" else "выключен"}; на время наложения он отключается на обоих плеерах (v47)"
            )

            val byId = vm.audioTracks.associateBy { it.id.toString() }
            val sample = vm.queueTrackIds.mapNotNull { byId[it] }.take(10)

            if (sample.isEmpty()) {
                report.check(CheckStatus.INFO, "Очередь пуста: длительности не сверялись")
                return@withContext
            }

            var mismatches = 0
            val retriever = MediaMetadataRetriever()

            try {
                sample.forEach { track ->
                    currentCoroutineContext().ensureActive()

                    val real = try {
                        retriever.setDataSource(context, track.uri)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    } catch (_: Throwable) {
                        null
                    }

                    val tail = TrackTails.get(track.id.toString())
                    val known = TrackTails.isKnown(track.id.toString())

                    if (real == null) {
                        report.line("  «${track.title}»: длительность из файла не прочитана")
                    } else {
                        val diff = real - track.duration

                        if (kotlin.math.abs(diff) > 300L) mismatches++

                        report.line(
                            "  «${track.title}»: MediaStore ${track.duration} мс, файл $real мс (разница ${CrossfadeTrace.signed(diff)}), " +
                                "хвост ${if (known) "$tail мс" else "не измерен"}"
                        )
                    }
                }
            } finally {
                try { retriever.release() } catch (_: Throwable) { }
            }

            report.check(
                if (mismatches == 0) CheckStatus.OK else CheckStatus.WARN,
                if (mismatches == 0) "Длительности в MediaStore и в файлах совпадают (проверено ${sample.size})"
                else "У $mismatches из ${sample.size} треков длительность в MediaStore отличается от файла более чем на 0,3 с: кроссфейд на таких треках может стартовать не вовремя"
            )
        }
    }

    // ---------- новые шаги ----------

    private fun readTextOrNull(path: String): String? = try {
        File(path).readText()
    } catch (_: Exception) {
        null
    }

    private suspend fun stepHardware() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Процессор, дисплей и система")

            report.value("SoC", "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}")
            report.value("Плата / аппаратная часть", "${Build.BOARD} / ${Build.HARDWARE}")
            report.value("Прошивка", Build.DISPLAY)
            report.value("Обновление безопасности", Build.VERSION.SECURITY_PATCH)

            val cores = Runtime.getRuntime().availableProcessors()

            report.value("Ядер процессора", cores)

            val frequencies = (0 until cores).mapNotNull { index ->
                readTextOrNull("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq")?.trim()?.toLongOrNull()?.div(1000L)
            }

            if (frequencies.isNotEmpty()) {
                report.value("Максимальные частоты ядер, МГц", frequencies.joinToString())
            } else {
                report.line("Частоты ядер система не показывает (нет доступа к sysfs)")
            }

            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

            report.value("OpenGL ES", activityManager.deviceConfigurationInfo.glEsVersion)
            report.value(
                "Vulkan",
                if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)) "поддерживается" else "нет"
            )

            val metrics = context.resources.displayMetrics
            val display = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)

            report.value("Экран", "${metrics.widthPixels}×${metrics.heightPixels} px, ${metrics.densityDpi} dpi (масштаб ${f1(metrics.density.toDouble())}), шрифт ×${f1(context.resources.configuration.fontScale.toDouble())}")

            val modes = display?.supportedModes?.map { "${it.physicalWidth}×${it.physicalHeight} @ ${it.refreshRate.toInt()} Гц" }?.distinct()

            if (!modes.isNullOrEmpty()) report.value("Режимы дисплея", modes.joinToString("; "))

            // Масштабы анимации влияют на то, как выглядят и измеряются переходы.
            fun scale(name: String) = Settings.Global.getFloat(context.contentResolver, name, 1f)

            val animator = scale(Settings.Global.ANIMATOR_DURATION_SCALE)
            val transition = scale(Settings.Global.TRANSITION_ANIMATION_SCALE)
            val window = scale(Settings.Global.WINDOW_ANIMATION_SCALE)

            report.value("Масштаб анимаций (аниматоры / переходы / окна)", "${f1(animator.toDouble())} / ${f1(transition.toDouble())} / ${f1(window.toDouble())}")

            if (animator != 1f || transition != 1f || window != 1f) {
                report.check(CheckStatus.INFO, "Масштаб анимаций изменён: плавность и время переходов нельзя напрямую сравнивать с другими устройствами")
            }

            report.value(
                "Режим разработчика",
                if (Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0) "включён" else "выключен"
            )

            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

            if (battery != null) {
                val temperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10.0
                val voltage = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)

                report.value("Батарея: температура / напряжение", "${f1(temperature)} °C / $voltage мВ")

                if (temperature >= 42.0) {
                    report.check(CheckStatus.WARN, "Батарея горячая (${f1(temperature)} °C): процессор может снижать частоту")
                }
            }

            report.value("Язык / часовой пояс", "${Locale.getDefault()} / ${java.util.TimeZone.getDefault().id}")
        }
    }

    private suspend fun stepStorageSpeed() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Скорость накопителя (временный файл 16 МБ в кэше приложения)")

            val sizeMb = 16
            val file = File(context.cacheDir, "diagnostic_speed.bin")
            val chunk = ByteArray(1 shl 20) { (it * 31).toByte() }

            try {
                var start = System.nanoTime()

                file.outputStream().use { out ->
                    repeat(sizeMb) { out.write(chunk) }
                    out.fd.sync()
                }

                val writeMs = ms(start)

                start = System.nanoTime()

                var total = 0L

                file.inputStream().use { input ->
                    val buffer = ByteArray(1 shl 20)

                    while (true) {
                        val count = input.read(buffer)

                        if (count <= 0) break
                        total += count
                    }
                }

                val readMs = ms(start)
                val randomTimes = ArrayList<Double>()

                RandomAccessFile(file, "r").use { access ->
                    val buffer = ByteArray(4096)
                    val random = java.util.Random(7L)

                    repeat(200) {
                        access.seek(random.nextInt(sizeMb * 256 - 1).toLong() * 4096L)

                        val one = System.nanoTime()
                        access.readFully(buffer)
                        randomTimes.add(ms(one))
                    }
                }

                val writeSpeed = sizeMb / (writeMs / 1000.0)
                val readSpeed = total / 1_048_576.0 / (readMs / 1000.0)

                report.value("Последовательная запись с синхронизацией", "${f1(writeMs)} мс, ${f1(writeSpeed)} МБ/с")
                report.value("Последовательное чтение (из кэша ОС, реальный диск может быть медленнее)", "${f1(readMs)} мс, ${f1(readSpeed)} МБ/с")
                report.value("Случайное чтение 4 КБ: среднее / p95 / максимум", "${f1(randomTimes.average())} / ${f1(randomTimes.sorted()[randomTimes.size * 95 / 100])} / ${f1(randomTimes.max())} мс")

                report.check(
                    if (writeSpeed < 20.0) CheckStatus.WARN else CheckStatus.OK,
                    "Скорость записи ${f1(writeSpeed)} МБ/с (порог 20 МБ/с): влияет на сохранение очереди и кэша обложек"
                )
            } finally {
                file.delete()
            }
        }
    }

    // MIME-типы файлов библиотеки: нужны шагу «Аудиотракт и декодеры».
    private var libraryMimes: List<String> = emptyList()

    private suspend fun stepLibraryFormats() {
        withContext<Unit>(Dispatchers.IO) {
            report.section("Библиотека: форматы, размеры, битрейты (по данным MediaStore)")

            val stats = FormatStats()
            val start = System.nanoTime()

            val projection = arrayOf(
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.BITRATE
            )

            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { cursor ->
                val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val bitrateIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.BITRATE)

                while (cursor.moveToNext()) {
                    stats.add(cursor.getString(mimeIndex), cursor.getLong(sizeIndex), cursor.getLong(bitrateIndex))
                }
            }

            val queryMs = ms(start)

            if (stats.count == 0) {
                report.check(CheckStatus.INFO, "Данных о форматах нет: библиотека пуста")
                return@withContext
            }

            libraryMimes = stats.byMime.entries.sortedByDescending { it.value.count }.map { it.key }

            report.value("Запрос форматов", "${f1(queryMs)} мс")
            report.value("Файлов", stats.count)
            report.value("Общий размер / средний / самый большой", "${bytes(stats.totalBytes)} / ${bytes(stats.totalBytes / stats.count)} / ${bytes(stats.maxBytes)}")
            report.value("Файлов крупнее 100 МБ", stats.largeFiles)

            report.line("Форматы (MIME: файлов, объём):")
            stats.byMime.entries.sortedByDescending { it.value.count }.take(10).forEach {
                report.line("  ${it.key}: ${it.value.count}, ${bytes(it.value.bytes)}")
            }

            report.line("Битрейты (кбит/с: файлов):")
            FormatStats.BITRATE_LABELS.forEachIndexed { index, label ->
                if (stats.bitrateBuckets[index] > 0) report.line("  $label: ${stats.bitrateBuckets[index]}")
            }

            if (stats.noBitrate > 0) report.line("  без данных о битрейте: ${stats.noBitrate}")

            val lossless = stats.bitrateBuckets[FormatStats.BITRATE_LABELS.size - 1]

            if (lossless > 0) {
                report.check(CheckStatus.INFO, "Файлов без потерь (lossless): $lossless: декодирование и обложки в них тяжелее, чем у mp3/aac")
            }

            report.check(
                if (stats.largeFiles > 0) CheckStatus.INFO else CheckStatus.OK,
                if (stats.largeFiles > 0) "Есть файлы крупнее 100 МБ (${stats.largeFiles}): открытие и перемотка могут быть заметно медленнее" else "Очень больших файлов нет"
            )
        }
    }

    private fun audioDeviceTypeName(type: Int): String = when (type) {
        android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "динамик"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "разговорный динамик"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "проводные наушники"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE"
        android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        else -> "тип $type"
    }

    private suspend fun stepAudioStack() {
        withContext<Unit>(Dispatchers.Default) {
            report.section("Аудиотракт и декодеры")

            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val packageManager = context.packageManager

            report.value(
                "Нативная частота вывода / кадров в буфере",
                "${audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)} Гц / ${audio.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)}"
            )
            report.value("Низкая задержка звука (low latency / pro)", "${packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)} / ${packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)}")
            report.value("Громкость музыки", "${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} из ${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
            report.value("Сейчас играет музыка (в системе)", audio.isMusicActive)

            val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .joinToString("; ") { "${audioDeviceTypeName(it.type)} ${it.productName}".trim() }

            report.value("Устройства вывода звука", outputs.ifBlank { "нет данных" })

            if (libraryMimes.isEmpty()) {
                report.check(CheckStatus.INFO, "Форматы библиотеки неизвестны, декодеры не проверялись")
                return@withContext
            }

            val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }

            report.line("Системные декодеры для форматов библиотеки (аппаратный / программный):")

            libraryMimes.take(8).forEach { mime ->
                val codecMime = decoderMimeFor(mime)
                val found = decoders.filter { info -> info.supportedTypes.any { it.equals(codecMime, ignoreCase = true) } }

                if (found.isEmpty()) {
                    report.check(CheckStatus.INFO, "  $mime ($codecMime): системного декодера нет, ExoPlayer использует собственный или формат не воспроизводится")
                } else {
                    val names = found.joinToString { "${it.name} [${if (it.isHardwareAccelerated) "аппаратный" else if (it.isSoftwareOnly) "программный" else "?"}]" }

                    report.line("  $mime ($codecMime): $names")
                }
            }
        }
    }

    private class OpenedFile(
        val ms: Double,
        val mime: String?,
        val sampleRate: Int,
        val channels: Int,
        val bitrate: Int,
        val error: String?
    )

    private fun MediaFormat.intOrZero(key: String): Int = try {
        if (containsKey(key)) getInteger(key) else 0
    } catch (_: Exception) {
        0
    }

    private suspend fun timeToReady(player: androidx.media3.exoplayer.ExoPlayer, uri: Uri): Pair<Double, String> {
        val done = CompletableDeferred<String>()

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) done.complete("OK")
            }

            override fun onPlayerError(error: PlaybackException) {
                done.complete(error.errorCodeName)
            }
        }

        val start = System.nanoTime()

        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()

        val outcome = withTimeoutOrNull(5_000L) { done.await() } ?: "таймаут 5 с"
        val elapsed = ms(start)

        player.removeListener(listener)
        player.stop()
        player.clearMediaItems()

        return elapsed to outcome
    }

    private suspend fun stepTrackOpen() {
        report.section("Открытие файлов и подготовка трека (временные объекты, звук не воспроизводится)")

        val tracks = vm.audioTracks

        if (tracks.isEmpty()) {
            report.check(CheckStatus.INFO, "Библиотека пуста, шаг пропущен")
            return
        }

        val stride = maxOf(1, tracks.size / 12)
        val sample = tracks.filterIndexed { index, _ -> index % stride == 0 }.take(12)

        val opened = withContext(Dispatchers.IO) {
            sample.map { track ->
                currentCoroutineContext().ensureActive()

                val start = System.nanoTime()
                val extractor = MediaExtractor()

                try {
                    extractor.setDataSource(context, track.uri, null)

                    val format = if (extractor.trackCount > 0) extractor.getTrackFormat(0) else null

                    OpenedFile(
                        ms = ms(start),
                        mime = format?.getString(MediaFormat.KEY_MIME),
                        sampleRate = format?.intOrZero(MediaFormat.KEY_SAMPLE_RATE) ?: 0,
                        channels = format?.intOrZero(MediaFormat.KEY_CHANNEL_COUNT) ?: 0,
                        bitrate = format?.intOrZero(MediaFormat.KEY_BIT_RATE) ?: 0,
                        error = null
                    )
                } catch (error: Exception) {
                    OpenedFile(ms(start), null, 0, 0, 0, "${error::class.java.simpleName}: ${error.message}")
                } finally {
                    extractor.release()
                }
            }
        }

        val good = opened.filter { it.error == null }
        val failed = opened.filter { it.error != null }

        if (good.isNotEmpty()) {
            val times = good.map { (it.ms * 10).toLong() }

            report.value("Открытие файла (MediaExtractor): среднее / p95 / максимум", "${f1(good.map { it.ms }.average())} / ${f1(percentile(times, 95.0) / 10.0)} / ${f1(good.maxOf { it.ms })} мс (${good.size} файлов)")
            report.value("Кодеки", good.groupingBy { it.mime ?: "?" }.eachCount().entries.joinToString { "${it.key}: ${it.value}" })
            report.value("Частоты дискретизации, Гц", good.groupingBy { it.sampleRate }.eachCount().entries.joinToString { "${it.key}: ${it.value}" })
            report.value("Каналов", good.groupingBy { it.channels }.eachCount().entries.joinToString { "${it.key}: ${it.value}" })

            limit("Открытие файла, максимум", good.maxOf { it.ms }, 250.0)
        }

        report.check(
            if (failed.isNotEmpty()) CheckStatus.WARN else CheckStatus.OK,
            if (failed.isNotEmpty()) "Не открылись файлов: ${failed.size} из ${opened.size}, например ${failed.first().error}" else "Все проверенные файлы открываются"
        )

        if (playingNow()) {
            report.check(CheckStatus.INFO, "Подготовка трека временным плеером пропущена: сейчас играет музыка, замеры были бы искажены")
            return
        }

        val results = ArrayList<Pair<Double, String>>()

        withContext<Unit>(Dispatchers.Main) {
            // Отдельный плеер: он только готовит трек до состояния READY и не воспроизводит звук.
            val player = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()

            try {
                for (track in sample.take(6)) {
                    currentCoroutineContext().ensureActive()
                    results.add(timeToReady(player, track.uri))
                }

                delay(250L)
            } finally {
                player.release()
            }
        }

        val ready = results.filter { it.second == "OK" }.map { it.first }

        if (ready.isNotEmpty()) {
            report.value("Подготовка трека до READY: среднее / максимум", "${f1(ready.average())} / ${f1(ready.max())} мс (${ready.size} из ${results.size})")
            limit("Подготовка трека до READY, максимум", ready.max(), 800.0)
        }

        results.filter { it.second != "OK" }.forEach {
            report.check(CheckStatus.WARN, "Подготовка трека не завершилась: ${it.second} (через ${f1(it.first)} мс)")
        }
    }

    private suspend fun stepAppState() {
        withContext<Unit>(Dispatchers.Main) {
            report.section("Объёмы данных приложения")

            report.value("Экран сейчас", Diagnostics.screen)
            report.value("Треков в библиотеке", vm.audioTracks.size)
            report.value("Записей поискового индекса / жанров", "${vm.searchKeys.size} / ${vm.genreByTrackId.size}")

            val keyChars = vm.searchKeys.values.sumOf { it.length.toLong() }

            report.value("Поисковый индекс (оценка памяти)", bytes(keyChars * 2L))
            report.value("Плейлистов пользователя", vm.userPlaylists.size)

            if (vm.userPlaylists.isNotEmpty()) {
                val largest = vm.userPlaylists.maxByOrNull { it.trackIds.size }

                report.value("Самый большой плейлист", "${largest?.name}: ${largest?.trackIds?.size} треков")
                report.value("Всего записей во всех плейлистах", vm.userPlaylists.sumOf { it.trackIds.size })
            }

            report.value("Избранных треков", vm.favoriteTrackIds.size)
            report.value("Записей в истории / в счётчике прослушиваний", "${vm.historyTrackIds.size} / ${vm.mostPlayedCounts.size}")
            report.value("Очередь в интерфейсе", vm.queueTrackIds.size)

            if (vm.queueTrackIds.size >= 5_000) {
                report.check(CheckStatus.INFO, "Очередь очень большая (${vm.queueTrackIds.size}): операции с ней дороже всего, см. раздел про очередь")
            }
        }
    }

    private suspend fun stepProcess() {
        withContext<Unit>(Dispatchers.Default) {
            report.section("Процесс: память, потоки, сборщик мусора")

            val info = Debug.MemoryInfo()

            Debug.getMemoryInfo(info)

            val categories = listOf(
                "summary.java-heap" to "Java",
                "summary.native-heap" to "нативная куча",
                "summary.code" to "код",
                "summary.stack" to "стеки",
                "summary.graphics" to "графика",
                "summary.private-other" to "прочее",
                "summary.system" to "система"
            )

            val stats = info.memoryStats

            report.value("PSS всего / приватная грязная память", "${info.totalPss / 1024} / ${info.totalPrivateDirty / 1024} МБ")
            report.value(
                "PSS по категориям",
                categories.joinToString { (key, title) -> "$title ${(stats[key]?.toLongOrNull() ?: 0L) / 1024} МБ" }
            )

            val runtime = Runtime.getRuntime()

            report.value("Java-куча: занято / выделено / лимит", "${(runtime.totalMemory() - runtime.freeMemory()) / 1_048_576L} / ${runtime.totalMemory() / 1_048_576L} / ${runtime.maxMemory() / 1_048_576L} МБ")
            report.value("Нативная куча: занято / размер", "${Debug.getNativeHeapAllocatedSize() / 1_048_576L} / ${Debug.getNativeHeapSize() / 1_048_576L} МБ")

            val heapUsedPercent = (runtime.totalMemory() - runtime.freeMemory()) * 100 / runtime.maxMemory()

            report.check(
                if (heapUsedPercent >= 70) CheckStatus.WARN else CheckStatus.OK,
                "Java-куча заполнена на $heapUsedPercent% от лимита (порог 70%)"
            )

            readTextOrNull("/proc/meminfo")?.let { text ->
                val meminfo = parseMeminfo(text)

                fun mb(key: String) = (meminfo[key] ?: 0L) / 1024L

                report.value("Память системы: всего / доступно / в кэше", "${mb("MemTotal")} / ${mb("MemAvailable")} / ${mb("Cached")} МБ")
                report.value("Подкачка: всего / свободно", "${mb("SwapTotal")} / ${mb("SwapFree")} МБ")
            }

            val threads = Diagnostics.readThreadCpu()
            val groups = threads.groupingBy { threadGroupName(it.name) }.eachCount().entries.sortedByDescending { it.value }

            report.value("Потоков в процессе", threads.size)
            report.value("Крупнейшие группы потоков", groups.take(8).joinToString { "${it.key}: ${it.value}" })

            report.check(
                if (threads.size >= 120) CheckStatus.WARN else CheckStatus.OK,
                "Потоков в процессе: ${threads.size} (порог 120)"
            )

            val descriptors = try {
                File("/proc/self/fd").list()?.size
            } catch (_: Exception) {
                null
            }

            if (descriptors != null) {
                report.value("Открытых файловых дескрипторов", descriptors)
                report.check(
                    if (descriptors >= 800) CheckStatus.WARN else CheckStatus.OK,
                    "Открытых дескрипторов: $descriptors (порог 800): большое число говорит об утечке файлов или курсоров"
                )
            }

            val gc = Diagnostics.gcSnapshot()
            val uptimeMs = SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()

            report.value("Сборка мусора с запуска процесса", "${gc[0]} сборок, ${gc[1]} мс (блокирующих: ${gc[2]}, ${gc[3]} мс), процесс работает ${uptimeMs / 1000} с")

            if (uptimeMs > 0) {
                report.check(
                    if (gc[1] * 100 / uptimeMs >= 5) CheckStatus.WARN else CheckStatus.OK,
                    "Доля времени на сборку мусора: ${f1(gc[1] * 100.0 / uptimeMs)}% (порог 5%)"
                )
            }
        }
    }

    private suspend fun stepTimeline() {
        report.section("Хронология запуска и событий плеера")

        val startup = Diagnostics.startupLines()

        if (startup.isEmpty()) {
            report.line("Отметок запуска нет")
        } else {
            report.line("Запуск (время от старта процесса):")
            startup.forEach { report.line(it) }
        }

        val allEvents = Diagnostics.eventLines(1500)
        val noise = allEvents.count { it.contains("Activity: onStart") || it.contains("Activity: onStop") }

        report.line("Последние события приложения (до 250, без onStart/onStop; скрыто $noise):")
        allEvents.filterNot { it.contains("Activity: onStart") || it.contains("Activity: onStop") }
            .takeLast(250).forEach { report.line("  $it") }

        report.line("Воспроизведение с запуска процесса:")
        PlaybackStats.lines().forEach { report.line("  $it") }

        report.check(
            if (PlaybackStats.counters.errorCount > 0) CheckStatus.WARN else CheckStatus.OK,
            "Ошибок плеера с запуска процесса: ${PlaybackStats.counters.errorCount}"
        )
        report.check(
            if (PlaybackStats.counters.underrunCount > 0) CheckStatus.WARN else CheckStatus.OK,
            "Нехваток аудиоданных (underrun) с запуска процесса: ${PlaybackStats.counters.underrunCount}"
        )
    }
}
