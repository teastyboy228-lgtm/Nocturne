package com.shadow.nocturne.baselineprofile

import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess

/*
 * Известные исходы запуска сценария на TECNO KL6 (по наблюдениям):
 *  А. Приложение не запускается совсем (нет процесса или нет первого кадра).
 *  Б. Приложение открывается и встаёт на главном экране (вкладка «Библиотека» не срабатывает).
 *  В. Лучшие запуски: доходит до очереди и одной прокрутки в ней.
 * Исход определяется в отчёте автоматически, см. diagnose().
 */

const val TARGET_PACKAGE = "com.shadow.nocturne"

private const val LOG_TAG = "NocturneJourney"
private const val WAIT_MS = 15_000L

/** Через сколько секунд без единого события сторож пишет предупреждение со стеком. */
private const val STALL_REPORT_SEC = 20L

/** Нет событий столько секунд: отчёт, остановка приложения, завершение процесса теста. */
private const val IDLE_KILL_SEC = 90L

/** То же после последнего шага сценария: сбор профиля бывает долгим, поэтому предел больше. */
private const val POST_SCENARIO_KILL_SEC = 240L

// Теги совпадают с UiTags в приложении (TestTags.kt).
private const val TAG_LIBRARY_SONGS = "library_songs"
private const val TAG_TRACK_ROW = "track_row"
private const val TAG_MINI_PLAYER = "mini_player"
private const val TAG_QUEUE_LIST = "queue_list"

private val KNOWN_OUTCOMES = listOf(
    "А: приложение не запускается совсем",
    "Б: приложение открывается и встаёт на главном экране",
    "В: лучшие запуски доходят до очереди и одной прокрутки в ней"
)

private fun uiDevice(): UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

private fun clock(pattern: String = "HH:mm:ss"): String = SimpleDateFormat(pattern, Locale.US).format(Date())

/** Выполняет блок в отдельном потоке и ждёт не дольше timeoutMs: UiAutomator при зависании не отвечает вообще. */
private fun <T> callWithTimeout(timeoutMs: Long, fallback: T, block: () -> T): T {
    val ref = AtomicReference<T>(fallback)
    val t = Thread {
        try {
            ref.set(block())
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "callWithTimeout: ${e::class.simpleName}: ${e.message}")
        }
    }
    t.isDaemon = true
    t.start()
    t.join(timeoutMs)
    return ref.get()
}

private fun shell(cmd: String, timeoutMs: Long = 6_000L): String =
    callWithTimeout(timeoutMs, "(нет ответа за $timeoutMs мс)") { uiDevice().executeShellCommand(cmd) }

private fun stackOf(t: Thread?, depth: Int = 25): String {
    val frames = t?.stackTrace?.take(depth) ?: return "    (нет потока)"
    return frames.joinToString("\n") { "    at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" }
}

/** Состояние сценария и сторож: предупреждает о простое, при долгом простое пишет отчёт и завершает процесс. */
private object JourneyTrace {
    @Volatile var iteration = 0
    @Volatile var stage = "до начала сценария"
    @Volatile var stageSince = SystemClock.elapsedRealtime()
    @Volatile var lastProgress = SystemClock.elapsedRealtime()
    @Volatile var lastEvent = "—"
    @Volatile var reached = "ничего"
    @Volatile var postScenario = false
    @Volatile var aborting = false
    @Volatile var worker: Thread? = null
    @Volatile var lastReported: Throwable? = null
    private var watchdog: Thread? = null
    private val events = ArrayDeque<String>()

    @Synchronized
    fun note(msg: String) {
        lastProgress = SystemClock.elapsedRealtime()
        lastEvent = msg
        events.addLast("${clock()} $msg")
        while (events.size > 60) events.removeFirst()
    }

    @Synchronized
    fun recentEvents(): List<String> = events.toList()

    fun idleSec(): Long = (SystemClock.elapsedRealtime() - lastProgress) / 1000

    fun enter(newStage: String) {
        stage = newStage
        stageSince = SystemClock.elapsedRealtime()
        lastProgress = stageSince
    }

    fun beginIteration() {
        iteration += 1
        reached = "ничего"
        postScenario = false
        worker = Thread.currentThread()
        note("итерация #$iteration начата")
        startWatchdog()
    }

    @Synchronized
    fun startWatchdog() {
        if (watchdog != null) return
        val t = Thread {
            while (true) {
                try {
                    Thread.sleep(10_000L)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                val idle = idleSec()
                // Пульс: если эти строки пропали, процесс теста заморожен или убит.
                Log.i(LOG_TAG, "пульс: простой $idle с, этап '$stage', последнее: $lastEvent")
                val limit = when {
                    postScenario -> POST_SCENARIO_KILL_SEC
                    stage.startsWith("подготовка") -> 150L
                    else -> IDLE_KILL_SEC
                }
                if (idle >= limit) {
                    abortRun(idle, limit)
                    return@Thread
                }
            }
        }
        t.name = "NocturneWatchdog"
        t.isDaemon = true
        t.start()
        watchdog = t
    }

    private fun abortRun(idle: Long, limit: Long) {
        if (aborting) return
        aborting = true
        val why = "нет событий $idle с при пределе $limit с, этап '$stage'"
        Log.e(LOG_TAG, "WATCHDOG: $why. Пишу отчёт и завершаю процесс")
        val path = writeReport("watchdog", why, null)
        Log.e(LOG_TAG, "WATCHDOG: отчёт: $path")
        shell("am force-stop $TARGET_PACKAGE", 5_000L)
        worker?.interrupt()
        try {
            Thread.sleep(8_000L)
        } catch (_: InterruptedException) {
        }
        Log.e(LOG_TAG, "WATCHDOG: тест не завершился сам, завершаю процесс теста")
        Process.killProcess(Process.myPid())
        exitProcess(1)
    }
}

private fun step(name: String) {
    Log.i(LOG_TAG, "[#${JourneyTrace.iteration}]   $name")
    JourneyTrace.note(name)
}

// Фиксированная пауза вместо waitForIdle(): в приложении постоянно что-то анимируется.
private fun settle(ms: Long = 600L) {
    Thread.sleep(ms)
}

// Compose перерисовывает список, и найденный элемент может «устареть» до клика: ищем заново.
private fun <T> retryStale(attempts: Int = 6, block: () -> T): T {
    var last: StaleObjectException? = null
    repeat(attempts) {
        try {
            return block()
        } catch (e: StaleObjectException) {
            last = e
            settle(300L)
        }
    }
    throw last ?: IllegalStateException("retryStale: нет попыток")
}

/** Короткий снимок экрана для лога: пакет на переднем плане и какие теги видны. */
private fun snapshot(): String =
    runCatching {
        val d = uiDevice()
        val flags = listOf(TAG_LIBRARY_SONGS, TAG_TRACK_ROW, TAG_MINI_PLAYER, TAG_QUEUE_LIST)
            .joinToString(" ") { "$it=${d.hasObject(By.res(it))}" }
        "pkg=${d.currentPackageName} $flags"
    }.getOrElse { "снимок недоступен: ${it.message}" }

/** Скриншот и дамп иерархии в /sdcard/Download, чтобы файлы пережили удаление тестового APK. */
private fun saveEvidence(name: String) {
    val base = "nocturne_fail_it${JourneyTrace.iteration}_${name.replace(Regex("[^A-Za-z0-9]+"), "_")}"
    runCatching {
        shell("screencap -p /sdcard/Download/$base.png")
        Log.i(LOG_TAG, "скриншот: /sdcard/Download/$base.png")
    }.onFailure { Log.w(LOG_TAG, "скриншот не сохранён: ${it.message}") }
    runCatching {
        val dir = InstrumentationRegistry.getInstrumentation().context.getExternalFilesDir(null)
            ?: error("нет externalFilesDir")
        val xml = File(dir, "$base.xml")
        uiDevice().dumpWindowHierarchy(xml)
        shell("cp ${xml.absolutePath} /sdcard/Download/$base.xml")
        Log.i(LOG_TAG, "иерархия: /sdcard/Download/$base.xml")
    }.onFailure { Log.w(LOG_TAG, "иерархия не сохранена: ${it.message}") }
}

/** Вывод о вероятной причине по этапу, процессу и окну на переднем плане. */
private fun diagnose(pid: String, pkg: String): List<String> {
    val out = mutableListOf<String>()
    val stage = JourneyTrace.stage
    val pidEmpty = pid.isBlank()
    val wrongPkg = !pidEmpty && pkg.isNotBlank() && !pkg.startsWith("pkg=$TARGET_PACKAGE")
    when {
        JourneyTrace.postScenario -> {
            out += "Исход В+: сценарий пройден целиком, ждёт сбор профиля Macrobenchmark."
            out += "Это не сбой сценария: смотрите стек потока теста ниже (shell-команды и выгрузка файла на Transsion бывают долгими)."
        }
        stage.contains("openPlayerQueue") -> {
            out += "Исход В: дошло до экрана плеера/очереди, дальше нет событий."
            out += "Проверьте иерархию: виден ли queue_list, не открыт ли поверх другой экран или диалог."
        }
        stage.contains("playFirstVisibleTrack") || stage.contains("scrollLibrary") -> {
            out += "Промежуточный исход: застряло в Библиотеке (прокрутка или тап по треку)."
            out += "Возможные причины: список перерисовывается из-за сканирования медиатеки, мини-плеер не появился."
        }
        stage.contains("openLibrary") || stage.contains("после шага 'launchApp'") -> {
            out += "Исход Б: приложение открыто, но вкладка «Библиотека» не открывается."
            out += "Проверьте иерархию: есть ли текст «Библиотека», не перекрыто ли окно (например «Что нового»)."
        }
        pidEmpty -> {
            out += "Исход А: процесса приложения нет. Не стартовало или упало при старте."
            out += "Смотрите exit-info и строки crash/ANR ниже."
        }
        wrongPkg -> {
            out += "Исход А/Б: на переднем плане другой пакет ($pkg): системное окно, оболочка или блокировка экрана."
        }
        else -> {
            out += "Исход Б/А: этап '$stage': приложение живо, но launchApp не завершился (нет первого кадра или не видна вкладка «Библиотека»)."
        }
    }
    if (pidEmpty && JourneyTrace.reached != "ничего") {
        out += "Процесс приложения исчез посреди сценария: крэш или остановка системой (см. exit-info)."
    }
    if (wrongPkg) out += "Фокус у другого пакета: $pkg."
    return out
}

/** Собирает отчёт и пишет его в logcat и в /sdcard/Download. Возвращает путь на телефоне. */
private fun writeReport(kind: String, why: String, error: Throwable?): String? {
    val sb = StringBuilder()
    fun line(s: String = "") {
        sb.append(s).append('\n')
    }

    val pid = shell("pidof $TARGET_PACKAGE").trim()
    val snap = callWithTimeout(6_000L, "снимок недоступен (UiAutomator не отвечает)") { snapshot() }
    val focus = shell("dumpsys window", 8_000L).lines()
        .filter { it.contains("mCurrentFocus") || it.contains("mFocusedApp") }
        .joinToString("\n") { "    ${it.trim()}" }
    val exitInfo = shell("dumpsys activity exit-info $TARGET_PACKAGE", 8_000L).lines().take(40)
        .joinToString("\n") { "    $it" }
    val crashLines = shell("logcat -d -t 1500 -v time", 8_000L).lines()
        .filter { it.contains(TARGET_PACKAGE) || it.contains("ANR in") || it.contains("FATAL EXCEPTION") }
        .takeLast(50).joinToString("\n") { "    $it" }
    val idle = JourneyTrace.idleSec()

    line("ОТЧЁТ Nocturne Baseline Profile")
    line("время: ${clock("yyyy-MM-dd HH:mm:ss")}")
    line("тип: $kind")
    line("причина: $why")
    line()
    line("итерация: #${JourneyTrace.iteration}")
    line("этап: ${JourneyTrace.stage}")
    line("последний успешный шаг: ${JourneyTrace.reached}")
    line("после сценария: ${JourneyTrace.postScenario}")
    line("нет событий: $idle с, последнее событие: ${JourneyTrace.lastEvent}")
    line()
    line("ИЗВЕСТНЫЕ ИСХОДЫ")
    KNOWN_OUTCOMES.forEach { line("  $it") }
    line()
    line("ВЕРОЯТНАЯ ПРИЧИНА")
    diagnose(pid, snap).forEach { line("  $it") }
    line()
    line("УСТРОЙСТВО")
    line("  pid приложения: ${if (pid.isBlank()) "нет процесса" else pid}")
    line("  экран: $snap")
    line("  фокус окна:")
    line(focus.ifBlank { "    (не определён)" })
    line("  exit-info приложения:")
    line(exitInfo)
    line("  crash/ANR в logcat:")
    line(crashLines.ifBlank { "    (нет)" })
    line()
    line("ПОСЛЕДНИЕ СОБЫТИЯ")
    JourneyTrace.recentEvents().forEach { line("  $it") }
    line()
    if (error != null) {
        line("ОШИБКА")
        line("  ${error::class.simpleName}: ${error.message}")
        line(stackOf(Thread.currentThread(), 0).let { error.stackTrace.take(20).joinToString("\n") { f -> "    at $f" } })
        line()
    }
    line("СТЕК ПОТОКА ТЕСТА")
    line(stackOf(JourneyTrace.worker))
    line()
    line("СТЕК ГЛАВНОГО ПОТОКА ТЕСТА")
    line(stackOf(Looper.getMainLooper().thread, 15))

    val text = sb.toString()
    text.lines().forEach { Log.i(LOG_TAG, "REPORT $it") }

    val name = "nocturne_report_it${JourneyTrace.iteration}_${clock("yyyyMMdd_HHmmss")}.txt"
    val ctx = InstrumentationRegistry.getInstrumentation().context
    val dirs = linkedSetOf<File>()
    InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { dirs += File(it) }
    ctx.getExternalFilesDir(null)?.let { dirs += it }
    val saved = mutableListOf<String>()
    for (dir in dirs) {
        try {
            dir.mkdirs()
            val f = File(dir, name)
            f.writeText(text)
            saved += f.absolutePath
        } catch (e: Throwable) {
            Log.w(LOG_TAG, "отчёт не записан в $dir: ${e.message}")
        }
    }
    saved.firstOrNull()?.let { src ->
        shell("cp $src /sdcard/Download/$name")
        Log.i(LOG_TAG, "REPORT Download: ${shell("ls -l /sdcard/Download/$name").trim()}")
    }
    Log.i(LOG_TAG, "REPORT файлы: $saved")
    return saved.firstOrNull()
}

/** Обёртка шага: лог входа и выхода, время, снимок экрана, при падении ещё и файлы и отчёт. */
private fun <T> journeyStep(name: String, block: () -> T): T {
    val started = SystemClock.elapsedRealtime()
    JourneyTrace.enter(name)
    Log.i(LOG_TAG, "[#${JourneyTrace.iteration}] ▶ $name")
    JourneyTrace.note("▶ $name")
    try {
        val result = block()
        val ms = SystemClock.elapsedRealtime() - started
        Log.i(LOG_TAG, "[#${JourneyTrace.iteration}] ✔ $name, $ms мс | ${snapshot()}")
        JourneyTrace.reached = name
        JourneyTrace.note("✔ $name, $ms мс")
        JourneyTrace.enter("пауза после шага '$name'")
        return result
    } catch (t: Throwable) {
        val ms = SystemClock.elapsedRealtime() - started
        Log.e(
            LOG_TAG,
            "[#${JourneyTrace.iteration}] ✘ $name после $ms мс: ${t::class.simpleName}: ${t.message} | ${snapshot()}",
            t
        )
        JourneyTrace.note("✘ $name: ${t::class.simpleName}: ${t.message}")
        if (!JourneyTrace.aborting) {
            saveEvidence(name)
            JourneyTrace.lastReported = t
            writeReport("step-failed", "шаг '$name' упал: ${t.message}", t)
        }
        throw t
    }
}

// Разрешения выдаются заранее, чтобы системные окна не мешали сценарию.
private fun MacrobenchmarkScope.grantPermissions() {
    device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.READ_MEDIA_AUDIO")
    device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS")
}

// Если элемент не найден, сценарий падает с понятной ошибкой: молчаливый пропуск дал бы пустой профиль.
private fun MacrobenchmarkScope.requireRes(tag: String): UiObject2 =
    device.wait(Until.findObject(By.res(tag)), WAIT_MS)
        ?: error("Не найден элемент с тегом '$tag' за $WAIT_MS мс")

private fun MacrobenchmarkScope.requireText(text: String): UiObject2 =
    device.wait(Until.findObject(By.text(text)), WAIT_MS)
        ?: error("Не найден элемент с текстом '$text' за $WAIT_MS мс")

// Тап по центру элемента с повтором, если элемент устарел.
private fun MacrobenchmarkScope.tapRes(tag: String) = retryStale {
    val c = requireRes(tag).visibleCenter
    device.click(c.x, c.y)
}

private fun MacrobenchmarkScope.tapText(text: String) = retryStale {
    val c = requireText(text).visibleCenter
    device.click(c.x, c.y)
}

// Свайп по границам списка: к концу (палец снизу вверх) или к началу.
private fun MacrobenchmarkScope.swipeList(tag: String, towardsEnd: Boolean) {
    retryStale {
        val bounds = requireRes(tag).visibleBounds
        val x = bounds.centerX()
        val upper = bounds.top + bounds.height() / 5
        val lower = bounds.bottom - bounds.height() / 5

        if (towardsEnd) device.swipe(x, lower, x, upper, 12) else device.swipe(x, upper, x, lower, 12)
    }
    settle()
}

/** Запуск: экран просыпается, главный экран, при необходимости закрывается окно «Что нового». */
fun MacrobenchmarkScope.launchApp() {
    JourneyTrace.beginIteration()
    journeyStep("launchApp") {
        step("launch 1: пробуждение экрана")
        runCatching {
            device.wakeUp()
            device.executeShellCommand("wm dismiss-keyguard")
            device.executeShellCommand("svc power stayon true")
        }
        step("launch 2: pressHome")
        pressHome()
        step("launch 3: разрешения")
        grantPermissions()
        step("launch 4: startActivityAndWait")
        startActivityAndWait()
        step("launch 5: поиск «Понятно»")
        dismissWhatsNew(3_000L)
        settle(1_000L)
        step("launch 6: пакет на переднем плане")
        val pkg = device.currentPackageName
        if (pkg != TARGET_PACKAGE) error("Проверка: после запуска на переднем плане '$pkg', а не $TARGET_PACKAGE")
        step("launch 7: поиск вкладки «Библиотека»")
        requireText("Библиотека")
    }
}

/** Вкладка «Библиотека»: тап повторяется, пока не появится список песен. */
fun MacrobenchmarkScope.openLibrary() {
    journeyStep("openLibrary") {
        var opened = false
        repeat(4) { attempt ->
            if (!opened) {
                // Окно может появиться с задержкой, уже после launchApp.
                dismissWhatsNew()
                step("тап по «Библиотека», попытка ${attempt + 1}")
                tapText("Библиотека")
                opened = device.wait(Until.hasObject(By.res(TAG_LIBRARY_SONGS)), 4_000L) == true
            }
        }
        if (!opened) error("Проверка: вкладка «Библиотека» не открылась после 4 тапов")
        if (device.wait(Until.hasObject(By.res(TAG_TRACK_ROW)), WAIT_MS) != true) {
            error("Проверка: в списке песен нет строк треков, на устройстве должна быть музыка")
        }
    }
}

/** Прокрутка списка песен вниз и обратно вверх. */
fun MacrobenchmarkScope.scrollLibrary() {
    journeyStep("scrollLibrary") {
        repeat(3) { i ->
            step("свайп вниз ${i + 1}")
            swipeList(TAG_LIBRARY_SONGS, towardsEnd = true)
        }
        step("свайп вверх")
        swipeList(TAG_LIBRARY_SONGS, towardsEnd = false)
        requireRes(TAG_LIBRARY_SONGS)
    }
}

/** Тап по треку запускает воспроизведение и очередь, после этого появляется мини-плеер. */
fun MacrobenchmarkScope.playFirstVisibleTrack() {
    journeyStep("playFirstVisibleTrack") {
        step("тап по строке трека")
        tapRes(TAG_TRACK_ROW)
        settle(1_500L)
        step("жду мини-плеер")
        if (device.wait(Until.hasObject(By.res(TAG_MINI_PLAYER)), WAIT_MS) != true) {
            error("Проверка: мини-плеер не появился после тапа по треку")
        }
    }
}

/** Мини-плеер → экран плеера → вкладка «Очередь». Прокрутка очереди убрана: возможен конфликт с drag-and-drop. */
fun MacrobenchmarkScope.openPlayerQueue() {
    journeyStep("openPlayerQueue") {
        step("тап по мини-плееру")
        tapRes(TAG_MINI_PLAYER)
        settle(1_000L)
        step("тап по вкладке «Очередь»")
        tapText("Очередь")
        step("жду список очереди")
        requireRes(TAG_QUEUE_LIST)
        settle(2_000L)
    }
}

/** Последний шаг: дальше работает Macrobenchmark, у сторожа в этот период увеличенный предел. */
fun finishJourney() {
    JourneyTrace.postScenario = true
    JourneyTrace.enter("после сценария: остановка приложения и сбор профиля")
    JourneyTrace.note("сценарий завершён, дальше сбор профиля Macrobenchmark")
    Log.i(LOG_TAG, "[#${JourneyTrace.iteration}] сценарий завершён, дальше сбор профиля Macrobenchmark")
}
/** Начало теста: сторож следит ещё до launchApp (подготовка Macrobenchmark). */
fun armJourney() {
    JourneyTrace.worker = Thread.currentThread()
    JourneyTrace.enter("подготовка Macrobenchmark до launchApp")
    JourneyTrace.note("тест начат")
    JourneyTrace.startWatchdog()
}

/** Исключение вне шагов сценария (например, внутри Macrobenchmark). */
fun reportFailure(t: Throwable) {
    if (JourneyTrace.aborting || t === JourneyTrace.lastReported) return
    JourneyTrace.note("✘ исключение вне шагов: ${t::class.simpleName}: ${t.message}")
    writeReport("test-failed", "исключение вне шагов сценария: ${t.message}", t)
}

/** Закрывает окно «Что нового», если оно появилось (на чистой установке оно бывает с задержкой). */
private fun MacrobenchmarkScope.dismissWhatsNew(waitMs: Long = 0L) {
    val btn = if (waitMs > 0) {
        device.wait(Until.findObject(By.text("Понятно")), waitMs)
    } else {
        device.findObject(By.text("Понятно"))
    }
    if (btn == null) {
        step("окна «Понятно» нет, иду дальше")
        return
    }
    runCatching { btn.click() }
    step("закрыто окно «Понятно»")
    settle(500L)
}
/** Ждёт, пока пройдут лого и «Что нового» и главный экран станет доступен. */
private fun MacrobenchmarkScope.awaitHomeReady(timeoutMs: Long = 45_000L) {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < deadline) {
        dismissWhatsNew()
        val tab = device.findObject(By.text("Библиотека"))
        val dialog = device.hasObject(By.text("Понятно"))
        if (tab != null && !dialog) {
            step("главный экран готов")
            settle(800L)
            return
        }
        settle(500L)
    }
    error("Проверка: главный экран не стал доступен за $timeoutMs мс | ${snapshot()}")
}
