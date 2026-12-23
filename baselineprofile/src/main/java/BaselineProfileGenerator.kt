package com.shadow.nocturne.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        armJourney()
        try {
            rule.collect(
                packageName = TARGET_PACKAGE,
                maxIterations = 3,
                stableIterations = 1
            ) {
                launchApp()
                openLibrary()
                scrollLibrary()
                playFirstVisibleTrack()
                openPlayerQueue()
                finishJourney()
            }
        } catch (t: Throwable) {
            reportFailure(t)
            throw t
        }
    }
}