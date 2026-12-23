package com.shadow.nocturne.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val ITERATIONS = 5
private const val TIMEOUT_MS = 15_000L

/**
 * Холодный старт и прокрутка библиотеки: без профиля (None) и с Baseline Profile (Require).
 * Сторож и шаги из Journeys.kt здесь не используются, чтобы не влиять на замеры.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {

    @get:Rule
    val rule = MacrobenchmarkRule()

    private val noProfile = CompilationMode.None()
    private val withProfile = CompilationMode.Partial(BaselineProfileMode.Require)

    @Test
    fun startupNoProfile() = startup(noProfile)

    @Test
    fun startupWithProfile() = startup(withProfile)

    @Test
    fun scrollNoProfile() = scroll(noProfile)

    @Test
    fun scrollWithProfile() = scroll(withProfile)

    private fun startup(mode: CompilationMode) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            grant()
            pressHome()
        }
    ) {
        startActivityAndWait()
    }

    private fun scroll(mode: CompilationMode) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = mode,
        iterations = ITERATIONS,
        setupBlock = {
            grant()
            killProcess()
            startActivityAndWait()
            openSongs()
        }
    ) {
        val list = device.findObject(By.res("library_songs")) ?: error("Нет списка песен")
        val bounds = list.visibleBounds
        val x = bounds.centerX()
        val upper = bounds.top + bounds.height() / 5
        val lower = bounds.bottom - bounds.height() / 5
        repeat(4) {
            device.swipe(x, lower, x, upper, 12)
            Thread.sleep(600L)
        }
    }

    private fun MacrobenchmarkScope.grant() {
        device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.READ_MEDIA_AUDIO")
        device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS")
    }

    private fun MacrobenchmarkScope.openSongs() {
        device.wait(Until.findObject(By.text("Понятно")), 3_000L)?.click()
        val tab = device.wait(Until.findObject(By.text("Библиотека")), TIMEOUT_MS)
            ?: error("Нет вкладки «Библиотека»")
        tab.click()
        check(device.wait(Until.hasObject(By.res("track_row")), TIMEOUT_MS) == true) {
            "Список песен не открылся"
        }
    }
}
