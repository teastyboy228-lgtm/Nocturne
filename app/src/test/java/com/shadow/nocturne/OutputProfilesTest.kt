package com.shadow.nocturne

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputProfilesTest {
    @Test
    fun speakerIsDefaultWhenNothingElse() {
        assertEquals(OutputKind.Speaker, OutputRouting.pick(emptyList()).kind)
        assertEquals(OutputKind.Speaker, OutputRouting.pick(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "")).kind)
    }

    @Test
    fun bluetoothBeatsWiredAndSpeaker() {
        val route = OutputRouting.pick(
            listOf(
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "",
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "",
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to " WH-1000XM4 "
            )
        )

        assertEquals(OutputKind.Bluetooth, route.kind)
        assertEquals("WH-1000XM4", route.name)
        assertEquals("bt:wh-1000xm4", route.key)
    }

    @Test
    fun a2dpBeatsCallModeBluetooth() {
        val route = OutputRouting.pick(
            listOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO to "Call",
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "Music"
            )
        )

        assertEquals("Music", route.name)
    }

    @Test
    fun microphonesAreIgnored() {
        assertNull(OutputRouting.kindOf(AudioDeviceInfo.TYPE_BUILTIN_MIC))
    }

    @Test
    fun bluetoothWithoutNameUsesKindKey() {
        assertEquals("bluetooth", OutputRoute(OutputKind.Bluetooth, "").key)
        assertEquals("speaker", OutputRoute(OutputKind.Speaker, "Phone").key)
    }

    @Test
    fun snapshotRoundTrip() {
        val snapshot = SoundSnapshot(
            eqEnabled = true, eqPreset = 2, eqCustom = listOf(0.5f, 0f, -0.25f, 0f, 1f),
            bassBoost = 300, virtualizer = 100, loudness = 200,
            rgMode = 2, rgPreampDb = 1.5f, rgFallbackDb = -3f, rgPreventClip = false,
            crossfadeEnabled = true, crossfadeSeconds = 7f, crossfadeSkipSameAlbum = false
        )

        val decoded = SoundSnapshot.decode(snapshot.encode())

        assertNotNull(decoded)
        assertEquals(snapshot, decoded)
    }

    @Test
    fun brokenSnapshotIsRejectedOrClamped() {
        assertNull(SoundSnapshot.decode(""))
        assertNull(SoundSnapshot.decode("garbage"))

        val clamped = SoundSnapshot.decode("eq=1;pr=999;bb=99999;rm=9;cs=100")!!

        assertEquals(EQ_PRESETS.lastIndex, clamped.eqPreset)
        assertEquals(1000, clamped.bassBoost)
        assertEquals(2, clamped.rgMode)
        assertEquals(12f, clamped.crossfadeSeconds)
    }

    @Test
    fun summaryMentionsKeyParts() {
        val text = SoundSnapshot.decode("eq=0;pr=0;rm=1;cf=1;cs=5")!!.summary { "Плоский" }

        assertTrue(text.contains("Эквалайзер выкл."))
        assertTrue(text.contains("по трекам"))
        assertTrue(text.contains("кроссфейд 5 с"))
    }
}
