package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupRemapTest {
    private val resolve: (Long) -> Long? = { if (it == 1L) 100L else null }

    @Test
    fun idWithSignatureFollowsTheMatchedTrack() {
        assertEquals(100L, remapKeyedId(1L, setOf(1L, 2L), setOf(1L, 100L), resolve))
    }

    @Test
    fun unmatchedIdWithSignatureIsDropped() {
        assertNull(remapKeyedId(2L, setOf(1L, 2L), setOf(2L), resolve))
    }

    @Test
    fun legacyIdStaysOnlyIfTheLibraryHasIt() {
        assertEquals(7L, remapKeyedId(7L, emptySet(), setOf(7L), resolve))
        assertNull(remapKeyedId(8L, emptySet(), setOf(7L), resolve))
    }
}

class OnlineCoversKeyTest {
    @Test
    fun albumKeyIgnoresCaseAndPunctuation() {
        assertEquals(OnlineCovers.albumKey("Starset", "Vessels"), OnlineCovers.albumKey("STARSET", "vessels!"))
    }

    @Test
    fun albumKeyDiffersForDifferentAlbums() {
        assert(OnlineCovers.albumKey("Starset", "Vessels") != OnlineCovers.albumKey("Starset", "Divisions"))
    }
}
