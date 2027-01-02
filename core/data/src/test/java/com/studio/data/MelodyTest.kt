package com.studio.data

import com.studio.data.model.MELODY_MAX_NOTES
import com.studio.data.model.MelodyNote
import com.studio.data.model.MelodyPattern
import com.studio.data.model.MELODY_MAX_PITCH
import com.studio.data.model.MELODY_MIN_PITCH
import com.studio.data.model.melodyIsBlackKey
import com.studio.data.model.melodyNoteName
import com.studio.data.model.duplicateNote
import com.studio.data.model.humanized
import com.studio.data.model.melodyPresets
import com.studio.data.model.nudgeValue
import com.studio.data.model.shiftedSteps
import com.studio.data.model.swingValue
import com.studio.data.model.transposedByOctaves
import com.studio.data.model.withSwing
import com.studio.data.model.orderedNotes
import com.studio.data.model.patternSteps
import com.studio.data.model.withBars
import com.studio.data.model.withNote
import com.studio.data.model.withoutNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MelodyTest {
    @Test fun legacyMelodyDefaultsOffAndEmpty() {
        val melody = MelodyPattern()
        assertFalse(melody.enabled)
        assertEquals(0, melody.synth)
        assertEquals(1, melody.bars)
        assertTrue(melody.notes.isEmpty())
        assertEquals(16, melody.patternSteps(4, 4))
    }

    @Test fun presetsAreInRangeAndPlayable() {
        val presets = melodyPresets()
        assertTrue(presets.size >= 4)
        assertEquals(setOf(0, 1, 2), presets.map { it.synth }.toSet())
        for (preset in presets) {
            val steps = com.studio.data.model.beatStepsFor(preset.bars, 4, 4)
            assertTrue(preset.name + " should have notes", preset.notes.isNotEmpty())
            for (note in preset.notes) {
                assertTrue(preset.name + " pitch", note.pitch in MELODY_MIN_PITCH..MELODY_MAX_PITCH)
                assertTrue(preset.name + " step", note.step in 0 until steps)
                assertTrue(preset.name + " length", note.length in 1..(steps - note.step))
                assertTrue(preset.name + " velocity", note.velocity > 0f && note.velocity <= 1f)
            }
            val unique = preset.notes.map { it.step to it.pitch }.toSet()
            assertEquals(preset.name + " duplicate notes", preset.notes.size, unique.size)
        }
    }

    @Test fun addReplaceRemoveNotesAndClamp() {
        val base = MelodyPattern()
        val added = base.withNote(MelodyNote(20, 99, 90, 2f), 16)
        val note = added.notes.single()
        assertEquals(15, note.step)
        assertEquals(1, note.length)
        assertEquals(MELODY_MAX_PITCH, note.pitch)
        assertEquals(1f, note.velocity, 0f)

        val replaced = added.withNote(MelodyNote(15, 1, MELODY_MAX_PITCH, 0.5f), 16)
        assertEquals(1, replaced.notes.size)
        assertEquals(0.5f, replaced.notes.single().velocity, 0f)

        val two = replaced
            .withNote(MelodyNote(0, 2, 48, 0.8f), 16)
            .withNote(MelodyNote(0, 2, 55, 0.8f), 16)
        assertEquals(listOf(48, 55, MELODY_MAX_PITCH), two.notes.map { it.pitch })
        assertTrue(two.notes.single { it.pitch == 48 }.step == 0)
        val removed = two.withoutNote(MelodyNote(0, 9, 48, 0.1f), 16)
        assertEquals(2, removed.notes.size)
    }

    @Test fun notesStayBoundedAndSorted() {
        var melody = MelodyPattern()
        for (i in 0 until MELODY_MAX_NOTES + 10) {
            melody = melody.withNote(
                MelodyNote(step = i % 16, pitch = MELODY_MIN_PITCH + (i / 16), velocity = 0.8f),
                16,
            )
        }
        val ordered = melody.orderedNotes(16)
        assertTrue(ordered.size <= MELODY_MAX_NOTES)
        assertEquals(ordered.sortedWith(compareBy({ it.step }, { it.pitch })), ordered)
        assertTrue(ordered.all { it.pitch in MELODY_MIN_PITCH..MELODY_MAX_PITCH })
    }

    @Test fun shorteningBarsDropsOutOfRangeNotes() {
        val twoBars = MelodyPattern(
            bars = 2,
            notes = listOf(
                MelodyNote(0, 8, 48, 0.8f),
                MelodyNote(24, 8, 60, 0.8f),
            ),
        )
        val oneBar = twoBars.withBars(1, 4, 4)
        assertEquals(1, oneBar.bars)
        assertEquals(1, oneBar.notes.size)
        assertEquals(0, oneBar.notes.single().step)
        // Switching back to two bars keeps the remaining note.
        assertEquals(1, oneBar.withBars(2, 4, 4).notes.size)
    }

    @Test fun swingClampsToRange() {
        assertEquals(0f, MelodyPattern().swingValue(), 0f)
        assertEquals(0.3f, MelodyPattern().withSwing(0.3f).swingValue(), 0f)
        assertEquals(0f, MelodyPattern().withSwing(-1f).swingValue(), 0f)
        assertEquals(0.5f, MelodyPattern().withSwing(1.5f).swingValue(), 0f)
    }

    @Test fun duplicateMovesAfterGateToFreeSlot() {
        val melody = MelodyPattern(
            notes = listOf(
                MelodyNote(step = 0, length = 2, pitch = 48, velocity = 0.8f),
                MelodyNote(step = 2, length = 2, pitch = 48, velocity = 0.7f),
            ),
        )
        val dup = melody.duplicateNote(melody.notes.first(), 16)!!
        assertEquals(3, dup.note.step)
        assertEquals(2, dup.note.length)
        assertEquals(48, dup.note.pitch)
        assertEquals(3, dup.pattern.notes.size)
        assertNull(
            MelodyPattern(notes = listOf(MelodyNote(step = 15, length = 1, pitch = 60)))
                .duplicateNote(MelodyNote(step = 15, length = 1, pitch = 60), 16),
        )
        val full = MelodyPattern(
            notes = (0 until 16).flatMap { step ->
                (48..51).map { pitch -> MelodyNote(step = step, pitch = pitch) }
            },
        )
        assertNull(full.duplicateNote(full.notes.first(), 16))
    }

    @Test fun transposeMovesWholePatternOrRefusesOutOfRange() {
        val low = MelodyPattern(
            notes = listOf(
                MelodyNote(step = 0, length = 2, pitch = 48, velocity = 0.8f),
                MelodyNote(step = 4, length = 2, pitch = 60, velocity = 0.7f),
            ),
        )
        assertNull(low.transposedByOctaves(-1, 16))
        assertNull(low.transposedByOctaves(2, 16))
        val up = low.transposedByOctaves(1, 16)!!
        assertEquals(listOf(60, 72), up.notes.map { it.pitch })
        assertEquals(listOf(0, 4), up.notes.map { it.step })
        assertNull(MelodyPattern().transposedByOctaves(1, 16))
        val high = MelodyPattern(notes = listOf(MelodyNote(step = 0, pitch = 72)))
        assertNull(high.transposedByOctaves(1, 16))
        assertEquals(60, high.transposedByOctaves(-1, 16)!!.notes.single().pitch)
    }

    @Test fun shiftStepsRotatesAndSplitsWrappedGates() {
        val melody = MelodyPattern(
            notes = listOf(
                MelodyNote(step = 12, length = 4, pitch = 48, velocity = 0.8f),
                MelodyNote(step = 4, length = 2, pitch = 60, velocity = 0.7f),
            ),
        )
        val forward = melody.shiftedSteps(1, 16)!!
        val wrapped = forward.notes.filter { it.pitch == 48 }
        assertEquals(listOf(0, 13), wrapped.map { it.step })
        assertEquals(listOf(1, 3), wrapped.map { it.length })
        assertEquals(listOf(5), forward.notes.filter { it.pitch == 60 }.map { it.step })
        val back = melody.shiftedSteps(-1, 16)!!
        assertEquals(listOf(3, 11), back.notes.map { it.step })
        assertEquals(listOf(2, 4), back.notes.map { it.length })
        assertNull(MelodyPattern().shiftedSteps(1, 16))
        assertEquals(melody, melody.shiftedSteps(16, 16))
    }

    @Test fun nudgeClampsAndSurvivesPatternNormalization() {
        assertEquals(0f, MelodyNote().nudgeValue(), 0f)
        assertEquals(0.5f, MelodyNote(nudge = 2f).nudgeValue(), 0f)
        assertEquals(-0.5f, MelodyNote(nudge = -2f).nudgeValue(), 0f)
        val pattern = MelodyPattern(
            notes = listOf(MelodyNote(step = 0, length = 2, pitch = 48, nudge = 0.25f)),
        )
        assertEquals(0.25f, pattern.orderedNotes(16).single().nudgeValue(), 0f)
        val moved = pattern.withNote(pattern.orderedNotes(16).single().copy(nudge = -0.2f), 16)
        assertEquals(-0.2f, moved.orderedNotes(16).single().nudgeValue(), 0f)
    }

    @Test fun humanizeIsDeterministicAndPreservesStructure() {
        val melody = MelodyPattern(
            swing = 0.2f,
            notes = listOf(
                MelodyNote(step = 0, length = 2, pitch = 48, velocity = 0.8f),
                MelodyNote(step = 4, length = 1, pitch = 60, velocity = 0.5f, nudge = 0.1f),
            ),
        )
        val a = melody.humanized(seed = 42, steps = 16)
        val b = melody.humanized(seed = 42, steps = 16)
        val c = melody.humanized(seed = 43, steps = 16)
        assertEquals(a, b)
        assertTrue(a != c)
        assertEquals(0.2f, a.swing)
        assertEquals(listOf(0, 4), a.notes.map { it.step })
        assertEquals(listOf(2, 1), a.notes.map { it.length })
        assertEquals(listOf(48, 60), a.notes.map { it.pitch })
        a.notes.forEach {
            assertTrue(it.nudgeValue() >= -0.5f && it.nudgeValue() <= 0.5f)
            assertTrue(it.velocity >= 0.05f && it.velocity <= 1f)
        }
        assertTrue(a.notes.any { it.nudgeValue() != 0f })
        assertTrue(a.notes.any { it.velocity != 0.8f })
        assertEquals(0.8f, melody.notes.first().velocity, 0f)
        val extreme = MelodyPattern(
            notes = listOf(MelodyNote(step = 0, pitch = 48, velocity = 1f, nudge = 0.5f)),
        ).humanized(seed = 7, steps = 16, timingSteps = 5f, velocityAmount = 5f)
        val note = extreme.notes.single()
        assertTrue(note.nudgeValue() in -0.5f..0.5f)
        assertTrue(note.velocity in 0.05f..1f)
        assertEquals(melody, melody.humanized(seed = 1, steps = 0))
        assertEquals(MelodyPattern(), MelodyPattern().humanized(seed = 1, steps = 16))
    }

    @Test fun noteNamesAndBlackKeys() {
        assertEquals("C3", melodyNoteName(48))
        assertEquals("C#3", melodyNoteName(49))
        assertEquals("C5", melodyNoteName(72))
        assertFalse(melodyIsBlackKey(48))
        assertTrue(melodyIsBlackKey(49))
        assertFalse(melodyIsBlackKey(52))
        assertTrue(melodyIsBlackKey(70))
    }
}
