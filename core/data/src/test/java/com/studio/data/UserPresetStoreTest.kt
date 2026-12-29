package com.studio.data

import com.studio.data.model.MAX_USER_PRESETS
import com.studio.data.model.Track
import com.studio.data.model.TrackPreset
import com.studio.data.model.cleanPresetName
import com.studio.data.model.deleteUserPreset
import com.studio.data.model.toPreset
import com.studio.data.model.upsertUserPreset
import com.studio.data.model.withPreset
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPresetStoreTest {
    private fun strip(
        low: Float = -2f,
        mid: Float = 1.5f,
        high: Float = 2.5f,
        comp: Boolean = true,
        threshold: Float = -20f,
        ratio: Float = 4f,
        room: Float = 0.16f,
        echo: Float = 0.07f,
        deEss: Float = 0.65f,
    ): Track = Track(
        id = "t",
        name = "Lead",
        colorIndex = 0,
        eqLowDb = low,
        eqMidDb = mid,
        eqHighDb = high,
        compEnabled = comp,
        compThresholdDb = threshold,
        compRatio = ratio,
        reverbSend = room,
        delaySend = echo,
        deEssAmount = deEss,
    )

    @Test fun capturesStripAndClampsOutOfRangeValues() {
        val preset = strip(low = -30f, mid = 4f, high = 40f, threshold = 12f, ratio = 99f, room = 2f, echo = -1f, deEss = 3f)
            .toPreset("  My Vocal  ")
        assertEquals("My Vocal", preset.name)
        assertEquals(-18f, preset.eqLowDb, 0f)
        assertEquals(4f, preset.eqMidDb, 0f)
        assertEquals(18f, preset.eqHighDb, 0f)
        assertEquals(0f, preset.compThresholdDb, 0f)
        assertEquals(20f, preset.compRatio, 0f)
        assertEquals(1f, preset.reverbSend, 0f)
        assertEquals(0f, preset.delaySend, 0f)
        assertEquals(1f, preset.deEssAmount, 0f)
        assertTrue(preset.hint.contains("20.0:1"))
        assertTrue(preset.hint.contains("de-ess 100%"))
    }

    @Test fun hintMentionsDisabledCompAndSkipsZeroSends() {
        val preset = strip(comp = false, room = 0f, echo = 0f, deEss = 0f).toPreset("Dry")
        assertTrue(preset.hint.contains("comp off"))
        assertFalse(preset.hint.contains("de-ess"))
        assertFalse(preset.hint.contains("room"))
        assertFalse(preset.hint.contains("echo"))
    }

    @Test fun presetNameIsTrimmedAndCapped() {
        assertEquals("Lead", cleanPresetName("  Lead  "))
        assertEquals(24, cleanPresetName("x".repeat(50)).length)
        assertEquals("", cleanPresetName("   "))
    }

    @Test fun applyingUserPresetUsesSameChainAsBuiltIns() {
        val source = strip(low = 3f, mid = -2f, high = 1f, threshold = -12f, ratio = 2.5f, room = 0.3f, echo = 0.2f, deEss = 0.4f)
        val preset = source.toPreset("Saved")
        val target = Track(id = "u", name = "Other", colorIndex = 1).withPreset(preset)
        assertEquals(source.eqLowDb, target.eqLowDb, 0f)
        assertEquals(source.eqMidDb, target.eqMidDb, 0f)
        assertEquals(source.eqHighDb, target.eqHighDb, 0f)
        assertTrue(target.compEnabled)
        assertEquals(source.compThresholdDb, target.compThresholdDb, 0f)
        assertEquals(source.compRatio, target.compRatio, 0f)
        assertEquals(source.reverbSend, target.reverbSend, 0f)
        assertEquals(source.delaySend, target.delaySend, 0f)
        assertEquals(source.deEssAmount, target.deEssAmount, 0f)
    }

    @Test fun upsertReplacesCaseInsensitivelyAndKeepsOrder() {
        val a = TrackPreset(name = "Warm", hint = "old")
        val b = TrackPreset(name = "Bright", hint = "")
        val next = upsertUserPreset(listOf(a, b), TrackPreset(name = "warm", hint = "new"))
        assertEquals(2, next.size)
        assertEquals("Warm", next[0].name)
        assertEquals("new", next[0].hint)
        assertEquals("Bright", next[1].name)
        val third = upsertUserPreset(next, TrackPreset(name = "  Wide  ", hint = ""))
        assertEquals(3, third.size)
        assertEquals("Wide", third[2].name)
        assertEquals(next, upsertUserPreset(next, TrackPreset(name = "   ", hint = "")))
    }

    @Test fun deleteRemovesNamedPresetCaseInsensitively() {
        val list = listOf(TrackPreset(name = "One", hint = ""), TrackPreset(name = "Two", hint = ""))
        assertEquals(listOf("Two"), deleteUserPreset(list, "one").map { it.name })
        assertEquals(list, deleteUserPreset(list, "missing"))
        assertEquals(list, deleteUserPreset(list, "  "))
    }

    @Test fun storeRoundTripsAndSurvivesNewInstance() {
        val dir = File(System.getProperty("java.io.tmpdir"), "studio_presets_test_" + System.nanoTime())
        val file = File(dir, "user_presets.json")
        try {
            val store = UserPresetStore(file)
            assertTrue(store.list().isEmpty())
            val saved = store.save(strip().toPreset("Lead Chain"))
            assertEquals(1, saved.size)
            assertEquals("Lead Chain", saved[0].name)
            // Overwrite same name keeps one entry and updates values.
            val updated = store.save(strip(low = 5f).toPreset("lead chain"))
            assertEquals(1, updated.size)
            assertEquals(5f, updated[0].eqLowDb, 0f)
            store.save(strip().toPreset("Second"))
            val reopened = UserPresetStore(file)
            assertEquals(listOf("Lead Chain", "Second"), reopened.list().map { it.name })
            assertEquals(0.65f, reopened.list()[0].deEssAmount, 0f)

            val afterDelete = reopened.delete("SECOND")
            assertEquals(listOf("Lead Chain"), afterDelete.map { it.name })
            assertEquals(afterDelete, UserPresetStore(file).list())
        } finally {
            file.delete()
            dir.delete()
        }
    }

    @Test fun corruptFileBehavesLikeEmptyListAndCanBeOverwritten() {
        val dir = File(System.getProperty("java.io.tmpdir"), "studio_presets_bad_" + System.nanoTime())
        val file = File(dir, "user_presets.json")
        try {
            dir.mkdirs()
            file.writeText("{not json")
            val store = UserPresetStore(file)
            assertTrue(store.list().isEmpty())
            val saved = store.save(strip().toPreset("Recovered"))
            assertEquals(listOf("Recovered"), saved.map { it.name })
            assertEquals(listOf("Recovered"), UserPresetStore(file).list().map { it.name })
        } finally {
            file.delete()
            dir.delete()
        }
    }

    @Test fun limitConstantIsSane() {
        assertEquals(30, MAX_USER_PRESETS)
    }
}
