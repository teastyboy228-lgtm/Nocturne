package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SortingAndQueryTest {

    @Test
    fun sortsByKey() {
        assertEquals(listOf("a", "b", "c"), sortByKey(listOf("b", "a", "c")) { it })
        assertEquals(emptyList<String>(), sortByKey(emptyList<String>()) { it })
    }

    @Test
    fun sortIsStableForEqualKeys() {
        val sorted = sortByKey(listOf("b1", "a1", "b2", "a2")) { it.first() }

        assertEquals(listOf("a1", "a2", "b1", "b2"), sorted)
    }

    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(matchesQuery("", "Title"))
        assertTrue(matchesQuery("   ", null))
    }

    @Test
    fun queryIsCaseInsensitiveAndTrimmed() {
        assertTrue(matchesQuery("  nocTURNe ", "Nocturne in E-flat"))
        assertTrue(matchesQuery("шопен", "Артист", "Ноктюрны Шопена"))
    }

    @Test
    fun searchesAnyFieldAndIgnoresNulls() {
        assertTrue(matchesQuery("rock", "Song", "Band", null, "Rock"))
        assertFalse(matchesQuery("jazz", "Song", "Band", null, "Rock"))
    }
}
