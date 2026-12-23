package com.shadow.nocturne

import android.os.SystemClock

/**
 * Одна попытка наложения: от подготовки второго плеера до итога и наблюдения за звуком после смены ролей.
 * Всё, что может объяснить «звук задвоился», «пропал» или «зависло», записывается сюда.
 */
internal class FadeAttempt(val seq: Int) {
    val wallStartMs = System.currentTimeMillis()
    val t0 = SystemClock.elapsedRealtime()

    // Треки и состояние очереди.
    var outTitle = ""
    var outId = ""
    var outDurationMs = 0L
    var outIndex = -1
    var inTitle = ""
    var inId = ""
    var inDurationMs = 0L
    var queueSize = 0
    var shuffle = false
    var repeat = 0
    var speed = 1f

    // Расчёт.
    var settings = ""
    var tailMs = 0L
    var tailKnown = false
    var plannedFadeMs = 0L
    var triggerMs = 0L
    var remainingAtShadow = 0L
    var remainingAtTrigger = -1L
    var remainingAtFade = -1L
    var windowMs = 0L

    // Моменты времени (elapsedRealtime, 0 — не наступил).
    var tReady = 0L
    var tCopied = 0L
    var tTrigger = 0L
    var tFadeStart = 0L
    var tFadeEnd = 0L
    var tSwapStart = 0L
    var tSwapEnd = 0L
    var copyCount = 0
    var shadowResets = 0
    var ghostDecoder = ""
    var ghostDecoderInitMs = -1L

    // Итог.
    var outcome = "в процессе"
    var finished = false
    var earlyEnd = false
    var hardCut = false
    var queueDirty = false
    var reconcileNote = ""
    var lastFadeProgress = 0f

    // Опрос контроллера: на сколько позже плана выполнялись шаги.
    var ticks = 0
    var tickMaxLate = 0L
    var tickLate100 = 0
    var tickLate250 = 0

    // Отклик главного потока (замеряется отдельным потоком).
    var lagSamples = 0
    var lagMax = 0L
    var lag50 = 0
    var lag100 = 0
    var lag250 = 0
    val stalls = ArrayList<String>()

    // Звук.
    var underrunMain = 0
    var underrunGhost = 0
    var sinkErrors = 0
    var codecErrors = 0
    var playerErrors = 0
    var trackInit = 0
    var trackReleased = 0
    var cfgBefore = -1
    var cfgPeak = -1
    var cfgAfter = -1
    var cfgAfterLate = -1
    // Пользователь поставил паузу уже после смены ролей: тишина в потоках вывода тогда ожидаема.
    var userPausedAfterSwap = false
    // Задержки и зависания, случившиеся, пока работала полная диагностика (её нагрузка, а не дефект приложения).
    var diagLagMax = 0L
    val diagStalls = ArrayList<String>()
    var positionDiffMs = Long.MIN_VALUE
    var swapPosMs = 0L
    var swapAt = 0L
    var swapSpeed = 1f

    // Ресурсы.
    var cpuStartMs = 0L
    var cpuStartWall = 0L
    var cpuFadeMs = -1L
    var cpuFadeWall = 0L
    var gcStart = LongArray(4)
    var gcEnd = LongArray(4)
    var heapStartMb = 0
    var heapEndMb = 0
    var env = ""
    var envAtSwap = ""
    var counters = ""

    val events = ArrayList<String>()
    val samples = ArrayList<String>()
    val swapSteps = LinkedHashMap<String, Long>()
    val probes = ArrayList<String>()
    val flags = ArrayList<String>()
    private var lastSampleAt = 0L

    @Synchronized
    fun lag(ms: Long) {
        if (Diagnostics.suiteActive) {
            if (ms > diagLagMax) diagLagMax = ms
            return
        }

        lagSamples++
        if (ms > lagMax) lagMax = ms
        if (ms >= 50) lag50++
        if (ms >= 100) lag100++
        if (ms >= 250) lag250++
    }

    @Synchronized
    fun addStall(text: String) {
        if (Diagnostics.suiteActive || text.contains("DiagnosticSuite") || text.contains("DiagnosticRun")) {
            if (diagStalls.size < 3) diagStalls.add(text)
            return
        }

        if (stalls.size < 6) stalls.add(text)
    }

    @Synchronized
    fun note(text: String) {
        if (events.size < 120) events.add("+${SystemClock.elapsedRealtime() - t0} мс $text")
    }

    @Synchronized
    fun sampleDue(now: Long, everyMs: Long): Boolean {
        if (now - lastSampleAt < everyMs) return false
        lastSampleAt = now
        return true
    }
}
