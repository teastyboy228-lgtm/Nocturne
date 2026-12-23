package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.moveInList
import com.shadow.nocturne.ui.theme.normalizeOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutTest {
    private val defaults = listOf("a", "b", "c", "d")

    @Test
    fun emptySavedGivesDefaults() {
        assertEquals(defaults, normalizeOrder(null, defaults))
        assertEquals(defaults, normalizeOrder("", defaults))
    }

    @Test
    fun savedOrderIsKeptAndMissingAppended() {
        assertEquals(listOf("c", "a", "b", "d"), normalizeOrder("c,a", defaults))
    }

    @Test
    fun unknownAndDuplicateIdsDropped() {
        assertEquals(listOf("b", "a", "c", "d"), normalizeOrder("b,zzz,b,a", defaults))
    }

    @Test
    fun moveWorksAndClampsAtEdges() {
        assertEquals(listOf("b", "a", "c", "d"), moveInList(defaults, "a", 1))
        assertEquals(listOf("a", "b", "c", "d"), moveInList(defaults, "a", -1))
        assertEquals(defaults, moveInList(defaults, "d", 1))
        assertEquals(defaults, moveInList(defaults, "missing", 1))
    }
}
