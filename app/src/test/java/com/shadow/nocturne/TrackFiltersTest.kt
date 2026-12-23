package com.shadow.nocturne

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFiltersTest {
    @Test
    fun whatsappVoiceNotesFolderIsExcluded() {
        // Раньше из-за кириллической «а» в слове media этот путь не отфильтровывался.
        assertTrue(TrackFilters.isExcludedFolder("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/"))
        assertTrue(TrackFilters.isExcludedFolder("whatsapp/media/whatsapp voice notes/"))
    }

    @Test
    fun typicalRecordingFoldersAreExcluded() {
        assertTrue(TrackFilters.isExcludedFolder("Recordings/"))
        assertTrue(TrackFilters.isExcludedFolder("Music/Call Recordings/"))
        assertTrue(TrackFilters.isExcludedFolder("Recordings/Voice Recorder/"))
    }

    @Test
    fun regularMusicFoldersAreKept() {
        assertFalse(TrackFilters.isExcludedFolder("Music/"))
        assertFalse(TrackFilters.isExcludedFolder("Music/Live Recordings/"))
        assertFalse(TrackFilters.isExcludedFolder("Music/Studio Recorders Club/"))
        assertFalse(TrackFilters.isExcludedFolder(""))
        assertFalse(TrackFilters.isExcludedFolder(null))
    }

    @Test
    fun shortFilesAreFiltered() {
        assertTrue(TrackFilters.isTooShort(29_999L))
        assertFalse(TrackFilters.isTooShort(30_000L))
    }

    @Test
    fun onlyKnownMusicMimeTypesAreAllowed() {
        assertTrue(TrackFilters.isAllowedMimeType("audio/mpeg"))
        assertTrue(TrackFilters.isAllowedMimeType("AUDIO/FLAC"))
        assertTrue(TrackFilters.isAllowedMimeType("application/ogg"))
        assertTrue(TrackFilters.isAllowedMimeType("audio/x-m4a"))
        assertFalse(TrackFilters.isAllowedMimeType("audio/amr"))
        assertFalse(TrackFilters.isAllowedMimeType(null))
    }
}
