package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictKnowledgeTest {
    @Test
    fun foreignPlayersCountsNonMediaAndExtraMedia() {
        assertEquals(0, ConflictKnowledge.foreignPlayers(listOf(1), 1))
        assertEquals(0, ConflictKnowledge.foreignPlayers(listOf(1, 1), 2))
        assertEquals(1, ConflictKnowledge.foreignPlayers(listOf(1, 1), 1))
        assertEquals(1, ConflictKnowledge.foreignPlayers(listOf(1, 12), 1))
        assertEquals(0, ConflictKnowledge.foreignPlayers(emptyList(), 1))
    }

    @Test
    fun exitConcernIgnoresUserActionsAndEmptyProcs() {
        assertNull(ConflictKnowledge.exitConcern(10, 300, "[FORCE STOP]"))
        assertNull(ConflictKnowledge.exitConcern(13, 400, "[TOO MANY EMPTY PROCS] too many empty"))
        assertNull(ConflictKnowledge.exitConcern(16, 100, null))
    }

    @Test
    fun exitConcernFlagsSignalsAndFreezer() {
        assertNotNull(ConflictKnowledge.exitConcern(2, 300, ""))
        assertTrue(ConflictKnowledge.exitConcern(2, 125, "")!!.contains("переднем плане"))
        assertNotNull(ConflictKnowledge.exitConcern(14, 400, null))
        assertNotNull(ConflictKnowledge.exitConcern(3, 400, null))
    }

    @Test
    fun vendorDetection() {
        assertTrue(ConflictKnowledge.isAggressiveVendor("TECNO", "TECNO"))
        assertFalse(ConflictKnowledge.isAggressiveVendor("Google", "google"))
    }

    @Test
    fun vendorEffects() {
        assertTrue(ConflictKnowledge.isVendorAudioEffect("DAP", "Dolby Laboratories"))
        assertFalse(ConflictKnowledge.isVendorAudioEffect("Equalizer", "NXP Software Ltd."))
    }

    @Test
    fun packageNamesAreUnique() {
        val names = ConflictKnowledge.packages.map { it.name }

        assertEquals(names.size, names.toSet().size)
    }
}
