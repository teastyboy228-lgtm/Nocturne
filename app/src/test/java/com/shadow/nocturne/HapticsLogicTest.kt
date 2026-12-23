package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Test

class HapticsLogicTest {
    @Test
    fun mediumStrengthKeepsKinds() {
        assertEquals(HapticLevel.TICK, hapticLevelFor(HapticKind.TICK, 1))
        assertEquals(HapticLevel.CLICK, hapticLevelFor(HapticKind.CLICK, 1))
        assertEquals(HapticLevel.HEAVY, hapticLevelFor(HapticKind.HEAVY, 1))
    }

    @Test
    fun weakStrengthShiftsDown() {
        assertEquals(HapticLevel.TICK, hapticLevelFor(HapticKind.TICK, 0))
        assertEquals(HapticLevel.TICK, hapticLevelFor(HapticKind.CLICK, 0))
        assertEquals(HapticLevel.CLICK, hapticLevelFor(HapticKind.HEAVY, 0))
    }

    @Test
    fun strongStrengthShiftsUp() {
        assertEquals(HapticLevel.CLICK, hapticLevelFor(HapticKind.TICK, 2))
        assertEquals(HapticLevel.HEAVY, hapticLevelFor(HapticKind.CLICK, 2))
        assertEquals(HapticLevel.HEAVY, hapticLevelFor(HapticKind.HEAVY, 2))
    }

    @Test
    fun outOfRangeStrengthIsClamped() {
        assertEquals(HapticLevel.TICK, hapticLevelFor(HapticKind.CLICK, -5))
        assertEquals(HapticLevel.HEAVY, hapticLevelFor(HapticKind.CLICK, 9))
    }
}
