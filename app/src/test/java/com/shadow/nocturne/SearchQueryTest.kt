package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {

    @Test
    fun keyIsLowercaseWithSeparators() {
        assertEquals("a\u0001b\u0001", buildSearchKey("A", "B", null))
    }

    @Test
    fun emptyQueryMatchesEverything() {
        assertTrue(SearchQuery("   ").matches(buildSearchKey("x")))
        assertTrue(SearchQuery("").isEmpty)
    }

    @Test
    fun queryIsTrimmedAndCaseInsensitive() {
        val key = buildSearchKey("Nocturne", "Chopin", "Collection")

        assertTrue(SearchQuery("  NOCT ").matches(key))
        assertTrue(SearchQuery("chopin").matches(key))
        assertFalse(SearchQuery("mozart").matches(key))
    }

    @Test
    fun queryDoesNotMatchAcrossFields() {
        val key = buildSearchKey("Nocturne", "Chopin")

        assertFalse(SearchQuery("nocturnechopin").matches(key))
    }

    @Test
    fun worksWithCyrillic() {
        val key = buildSearchKey("Ноктюрн", "Шопен", null)

        assertTrue(SearchQuery("ШОПЕН").matches(key))
        assertTrue(SearchQuery("ноктюрн").matches(key))
    }
}
