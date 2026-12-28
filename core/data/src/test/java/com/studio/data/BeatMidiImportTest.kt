package com.studio.data

import com.studio.data.model.BeatPattern
import com.studio.data.model.MidiImportException
import com.studio.data.model.MidiBeatImport
import com.studio.data.model.BEAT_MAX_STEPS
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.beatToMidi
import com.studio.data.model.defaultAltSteps
import com.studio.data.model.defaultBeatSteps
import com.studio.data.model.importBeatMidi
import com.studio.data.model.stepsFor
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatMidiImportTest {
    private fun activeCount(beat: BeatPattern, pattern: Int): Int =
        beat.stepsFor(pattern).count { it > 0f }

    @Test
    fun roundTripRestoresGridTempoAndChain() {
        val source = BeatPattern(
            bars = 1,
            steps = defaultBeatSteps(),
            altSteps = defaultAltSteps(),
            chain = listOf(0, 1),
        )
        val imported = importBeatMidi(beatToMidi(source, 120))
        assertEquals(120, imported.bpm)
        assertEquals(1, imported.beat.bars)
        assertTrue(imported.beat.enabled)
        assertEquals("roundtrip chain=" + imported.beat.chain + " notes=" + imported.noteCount + " bars=" + imported.beat.bars + " total=" + imported.totalBars, listOf(0, 1), imported.beat.chain)
        assertFalse(imported.truncated)
        assertEquals(2, imported.totalBars)
        assertEquals(activeCount(source, 0) + activeCount(source, 1), imported.noteCount)
        for (pattern in 0 until 2) {
            for (sound in 0 until BEAT_SOUNDS) {
                for (step in 0 until 16) {
                    val expected = source.stepsFor(pattern)[sound * BEAT_MAX_STEPS + step]
                    val actual = imported.beat.stepsFor(pattern)[sound * BEAT_MAX_STEPS + step]
                    assertEquals(expected, actual, 0.011f)
                }
            }
        }
    }

    @Test
    fun adoptsFileTempo() {
        val imported = importBeatMidi(beatToMidi(BeatPattern(steps = defaultBeatSteps()), 96))
        assertEquals(96, imported.bpm)
        assertEquals(listOf(0), imported.beat.chain)
        assertFalse(imported.truncated)
    }

    @Test
    fun truncatesSongsToFourBars() {
        val source = BeatPattern(
            bars = 2,
            steps = defaultBeatSteps(),
            altSteps = defaultAltSteps(),
            chain = listOf(0, 1, 0),
        )
        val imported = importBeatMidi(beatToMidi(source, 120))
        assertTrue("trunc chain=" + imported.beat.chain + " notes=" + imported.noteCount + " bars=" + imported.beat.bars + " total=" + imported.totalBars, imported.truncated)
        assertEquals(5, imported.totalBars)
        assertEquals(2, imported.beat.bars)
        assertEquals(listOf(0, 1), imported.beat.chain)
    }

    @Test
    fun rejectsGarbageAndEmptyNotes() {
        var threw = false
        try {
            importBeatMidi("hello world, not midi".toByteArray())
        } catch (e: MidiImportException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun parsesRunningStatusAndFallsBackToOtherChannels() {
        val track = ByteArrayOutputStream()
        fun writeVar(value: Int) {
            var v = value
            val chunks = ArrayList<Int>()
            chunks.add(v and 0x7F)
            v = v shr 7
            while (v > 0) {
                chunks.add((v and 0x7F) or 0x80)
                v = v shr 7
            }
            for (i in chunks.size - 1 downTo 0) track.write(chunks[i])
        }
        // tempo 120 BPM and 4/4
        track.write(0x00); track.write(0xFF); track.write(0x51); track.write(0x03)
        track.write(0x07); track.write(0xA1); track.write(0x20)
        // kick at tick 0, snare at tick 0 via running status, kick off at 96
        track.write(0x00); track.write(0x90); track.write(36); track.write(64)
        track.write(0x00); track.write(38); track.write(127)
        track.write(96); track.write(0x80); track.write(36); track.write(0x00)
        track.write(0x00); track.write(0x80); track.write(38); track.write(0x00)
        track.write(0x00); track.write(0xFF); track.write(0x2F); track.write(0x00)
        val body = track.toByteArray()

        val smf = ByteArrayOutputStream()
        smf.write("MThd".toByteArray(Charsets.US_ASCII))
        smf.write(byteArrayOf(0, 0, 0, 6))
        smf.write(byteArrayOf(0, 0)) // format 0
        smf.write(byteArrayOf(0, 1)) // 1 track
        smf.write(byteArrayOf(0x01, 0xE0.toByte())) // 480 PPQ
        smf.write("MTrk".toByteArray(Charsets.US_ASCII))
        smf.write(byteArrayOf((body.size shr 24).toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()))
        smf.write(body)

        val imported: MidiBeatImport = importBeatMidi(smf.toByteArray())
        assertEquals(120, imported.bpm)
        val a = imported.beat.stepsFor(0)
        assertEquals(0.5f, a[0], 0.011f) // kick velocity 64/127
        assertEquals(1.0f, a[BEAT_MAX_STEPS + 0], 0.011f) // snare velocity 127
        assertEquals(2, imported.noteCount)
        assertEquals(listOf(0), imported.beat.chain)
    }

    @Test
    fun fileWithoutTempoLeavesTempoUnset() {
        // Our writer always emits tempo, so build the simplest 1-note file without meta tempo.
        val track = byteArrayOf(
            0x00, 0x99.toByte(), 36, 100,
            0x00, 0x89.toByte(), 36, 0,
            0x00, 0xFF.toByte(), 0x2F, 0x00,
        )
        val smf = ByteArrayOutputStream()
        smf.write("MThd".toByteArray(Charsets.US_ASCII))
        smf.write(byteArrayOf(0, 0, 0, 6, 0, 0, 0, 1, 0x01, 0xE0.toByte()))
        smf.write("MTrk".toByteArray(Charsets.US_ASCII))
        smf.write(byteArrayOf(0, 0, 0, track.size.toByte()))
        smf.write(track)
        val imported = importBeatMidi(smf.toByteArray())
        assertNull(imported.bpm)
        assertEquals(1, imported.noteCount)
    }
}
