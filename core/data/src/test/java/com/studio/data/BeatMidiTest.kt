package com.studio.data

import com.studio.data.model.BeatPattern
import com.studio.data.model.BEAT_MAX_STEPS
import com.studio.data.model.MIDI_PPQ
import com.studio.data.model.MelodyNote
import com.studio.data.model.MelodyPattern
import com.studio.data.model.TempoChange
import com.studio.data.model.beatToMidi
import com.studio.data.model.defaultBeatSteps
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatMidiTest {
    private fun countStatus(data: ByteArray, status: Int): Int =
        data.count { (it.toInt() and 0xFF) == status }

    @Test
    fun headerIsWellFormedFormat0() {
        val data = beatToMidi(BeatPattern(), 120)
        assertEquals("MThd", String(data, 0, 4, Charsets.US_ASCII))
        val buf = ByteBuffer.wrap(data)
        assertEquals(6, buf.getInt(4))
        assertEquals(0, buf.getShort(8).toInt())
        assertEquals(1, buf.getShort(10).toInt())
        assertEquals(MIDI_PPQ, buf.getShort(12).toInt())
        assertEquals("MTrk", String(data, 14, 4, Charsets.US_ASCII))
        val trackLen = ByteBuffer.wrap(data).getInt(18)
        assertEquals(data.size - 22, trackLen)
        val tail = byteArrayOf(0xFF.toByte(), 0x2F, 0x00)
        assertTrue(data.takeLast(3).toByteArray().contentEquals(tail))
    }

    @Test
    fun tempoAndTimeSignatureMetaPresent() {
        val data = beatToMidi(BeatPattern(), 120)
        val text = data.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        // 500000 us/quarter = 07 A1 20
        assertTrue(text.contains("ff 51 3 7 a1 20"))
        assertTrue(text.contains("ff 58 4 4 2 18 8"))
        val sixEight = beatToMidi(BeatPattern(), 120, 6, 8)
        val sixText = sixEight.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        assertTrue(sixText.contains("ff 58 4 6 3 18 8"))
    }

    @Test
    fun nonFourFourPatternUsesMeterSteps() {
        val data3 = beatToMidi(BeatPattern(steps = defaultBeatSteps()), 120, 3, 4)
        val data4 = beatToMidi(BeatPattern(steps = defaultBeatSteps()), 120, 4, 4)
        // 3/4 ends at step 12, so the closed-hat hit at step 12/14 is not exported.
        val h3 = countStatus(data3, 0x99)
        val h4 = countStatus(data4, 0x99)
        assertTrue(h3 < h4)
    }

    @Test
    fun noteCountMatchesActiveStepsTimesChain() {
        val beat = BeatPattern(chain = listOf(0, 1))
        val activeA = beat.steps.count { it > 0f }
        val activeB = beat.altSteps.count { it > 0f }
        val data = beatToMidi(beat, 120)
        assertEquals(activeA + activeB, countStatus(data, 0x99))
        assertEquals(activeA + activeB, countStatus(data, 0x89))
        val single = beatToMidi(beat.copy(chain = listOf(0)), 120)
        assertEquals(activeA, countStatus(single, 0x99))
    }

    @Test
    fun emptyPatternStillProducesValidFile() {
        val silent = BeatPattern(
            steps = List(8 * BEAT_MAX_STEPS) { 0f },
            altSteps = List(8 * BEAT_MAX_STEPS) { 0f },
        )
        val data = beatToMidi(silent, 100)
        assertEquals(0, countStatus(data, 0x99))
        assertTrue(data.size > 30)
        assertEquals("MTrk", String(data, 14, 4, Charsets.US_ASCII))
    }

    @Test
    fun velocityIsScaledAndGhostIsQuieter() {
        val empty = List(8 * BEAT_MAX_STEPS) { 0f }
        val accent = empty.toMutableList().also { it[0] = 1f }
        val ghost = empty.toMutableList().also { it[0] = 0.35f }
        val a = beatToMidi(BeatPattern(steps = accent, altSteps = empty), 120)
        val g = beatToMidi(BeatPattern(steps = ghost, altSteps = empty), 120)
        val aIdx = a.indexOfFirst { (it.toInt() and 0xFF) == 0x99 }
        val gIdx = g.indexOfFirst { (it.toInt() and 0xFF) == 0x99 }
        assertEquals(127, a[aIdx + 2].toInt() and 0x7F)
        assertEquals(44, g[gIdx + 2].toInt() and 0x7F)
        // Kick maps to GM note 36.
        assertEquals(36, a[aIdx + 1].toInt() and 0x7F)
    }

    @Test
    fun tempoMapWritesTempoEventsInsideChain() {
        val beat = BeatPattern(bars = 2, chain = listOf(0, 0))
        val data = beatToMidi(
            beat,
            120,
            tempoChanges = listOf(TempoChange(2, 90), TempoChange(9, 60)),
        )
        val text = data.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        assertTrue(text.contains("ff 51 3 7 a1 20"))
        // 90 BPM = 666666 us/quarter = 0A 2C 2A at bar 2 (tick 1920).
        assertTrue(text.contains("ff 51 3 a 2c 2a"))
        // Bar 9 is outside the exported 4-bar chain, so 60 BPM must not appear.
        assertFalse(text.contains("ff 51 3 f 42 40"))
    }

    @Test fun melodyWritesChannelOneNotesOverBeatChain() {
        val beat = BeatPattern(chain = listOf(0, 0))
        val melody = MelodyPattern(
            enabled = true,
            bars = 1,
            notes = listOf(MelodyNote(step = 0, length = 2, pitch = 60, velocity = 0.8f)),
        )
        val data = beatToMidi(beat, 120, melody = melody)
        val text = data.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        // 0.8 * 127 = 101.6 -> 102 (0x66), channel 1 note-on/off; two chain bars
        // repeat the one-bar melody twice.
        assertEquals(2, Regex("90 3c 66").findAll(text).count())
        assertEquals(2, Regex("80 3c 0").findAll(text).count())
        // Disabled melody contributes nothing.
        val off = beatToMidi(beat, 120, melody = melody.copy(enabled = false))
        val offText = off.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        assertFalse(offText.contains("90 3c 66"))
    }
    @Test fun melodySwingDelaysOddStepNotes() {
        val empty = List(8 * BEAT_MAX_STEPS) { 0f }
        val beat = BeatPattern(steps = empty, altSteps = empty)
        val melody = MelodyPattern(
            enabled = true,
            swing = 0.5f,
            notes = listOf(MelodyNote(step = 1, length = 1, pitch = 60, velocity = 0.8f)),
        )
        val swung = beatToMidi(beat, 120, melody = melody)
            .joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        // Step 1 starts at tick 120; 50% swing adds 60 ticks -> 180 = 81 34.
        assertTrue(swung.contains("81 34 90 3c 66"))
        val straight = beatToMidi(beat, 120, melody = melody.copy(swing = 0f))
            .joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        assertTrue(straight.contains("78 90 3c 66"))
        assertFalse(straight.contains("81 34 90 3c 66"))
    }

    @Test fun melodyNudgeShiftsNoteTiming() {
        val empty = List(8 * BEAT_MAX_STEPS) { 0f }
        val beat = BeatPattern(steps = empty, altSteps = empty)
        val melody = MelodyPattern(
            enabled = true,
            swing = 0f,
            notes = listOf(
                MelodyNote(step = 1, length = 1, pitch = 60, velocity = 0.8f, nudge = 0.5f),
            ),
        )
        val nudged = beatToMidi(beat, 120, melody = melody)
            .joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        // Step 1 starts at tick 120; +0.5 step nudge adds 60 ticks -> 180 = 81 34.
        assertTrue(nudged.contains("81 34 90 3c 66"))
        val early = MelodyPattern(
            enabled = true,
            notes = listOf(
                MelodyNote(step = 0, length = 1, pitch = 60, velocity = 0.8f, nudge = -0.5f),
            ),
        )
        // A negative nudge at the song start clamps to tick 0, never a negative delta.
        val start = beatToMidi(beat, 120, melody = early)
            .joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        assertTrue(start.contains("00 90 3c 66"))
    }

    @Test fun longerMelodyExtendsMidiLength() {
        val beat = BeatPattern(chain = listOf(0))
        val melody = MelodyPattern(
            enabled = true,
            bars = 2,
            notes = listOf(
                MelodyNote(step = 0, length = 8, pitch = 60, velocity = 0.8f),
                MelodyNote(step = 16, length = 8, pitch = 67, velocity = 0.8f),
            ),
        )
        val data = beatToMidi(beat, 120, melody = melody)
        val text = data.joinToString(" ") { (it.toInt() and 0xFF).toString(16) }
        assertTrue(text.contains("90 3c 66"))
        assertTrue(text.contains("90 43 66"))
        assertEquals(1, Regex("90 3c 66").findAll(text).count())
        assertEquals(1, Regex("90 43 66").findAll(text).count())
    }
}
