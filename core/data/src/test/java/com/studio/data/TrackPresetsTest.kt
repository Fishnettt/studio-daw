package com.studio.data

import com.studio.data.model.Track
import com.studio.data.model.TrackPreset
import com.studio.data.model.trackPresets
import com.studio.data.model.withPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPresetsTest {
    @Test
    fun presetsHaveUniqueNamesAndValidRanges() {
        val presets = trackPresets()
        assertTrue(presets.size >= 6)
        assertEquals(presets.size, presets.map { it.name }.toSet().size)
        for (p in presets) {
            assertTrue(p.name.isNotBlank())
            assertTrue(p.hint.isNotBlank())
            assertTrue(p.eqLowDb in -18f..18f)
            assertTrue(p.eqMidDb in -18f..18f)
            assertTrue(p.eqHighDb in -18f..18f)
            assertTrue(p.compThresholdDb in -60f..0f)
            assertTrue(p.compRatio in 1f..20f)
            assertTrue(p.reverbSend in 0f..1f)
            assertTrue(p.delaySend in 0f..1f)
            assertTrue(p.deEssAmount in 0f..1f)
        }
    }

    @Test
    fun vocalPresetAppliesFullChainAndFlatResetsIt() {
        val vocal = trackPresets().first { it.name == "VOCAL" }
        val track = Track(id = "t", name = "Vox", colorIndex = 0).withPreset(vocal)
        assertTrue(track.compEnabled)
        assertTrue(track.deEssAmount > 0.5f)
        assertTrue(track.reverbSend > 0f)
        assertTrue(track.eqHighDb > 0f)
        assertEquals(vocal.compRatio, track.compRatio, 0f)
        assertEquals(vocal.compThresholdDb, track.compThresholdDb, 0f)
        val flat = trackPresets().first { it.name == "FLAT" }
        val reset = track.withPreset(flat)
        assertFalse(reset.compEnabled)
        assertEquals(0f, reset.eqLowDb, 0f)
        assertEquals(0f, reset.eqMidDb, 0f)
        assertEquals(0f, reset.eqHighDb, 0f)
        assertEquals(0f, reset.reverbSend, 0f)
        assertEquals(0f, reset.delaySend, 0f)
        assertEquals(0f, reset.deEssAmount, 0f)
    }

    @Test
    fun presetLeavesIdentityAndClipsUntouched() {
        val preset = TrackPreset(name = "HOT", hint = "out of range", eqLowDb = 40f, compRatio = 99f)
        val track = Track(id = "t", name = "T", colorIndex = 0).withPreset(preset)
        assertEquals(18f, track.eqLowDb, 0f)
        assertEquals(20f, track.compRatio, 0f)
        assertEquals("t", track.id)
        assertEquals("T", track.name)
    }
}
