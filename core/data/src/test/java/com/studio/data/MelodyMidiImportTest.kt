package com.studio.data

import com.studio.data.model.MidiImportException
import com.studio.data.model.MidiMelodyImport
import com.studio.data.model.importMelodyMidi
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MelodyMidiImportTest {
    private class Ev(val tick: Int, val bytes: ByteArray)

    private fun vlq(value: Int): ByteArray {
        var v = value
        val out = ArrayList<Byte>()
        out.add((v and 0x7F).toByte())
        v = v shr 7
        while (v > 0) {
            out.add(0, (0x80 or (v and 0x7F)).toByte())
            v = v shr 7
        }
        return out.toByteArray()
    }

    private fun trackBytes(events: List<Ev>): ByteArray {
        val out = ByteArrayOutputStream()
        var last = 0
        for (e in events.sortedBy { it.tick }) {
            out.write(vlq(e.tick - last))
            out.write(e.bytes)
            last = e.tick
        }
        out.write(byteArrayOf(0x00, 0xFF.toByte(), 0x2F, 0x00))
        return out.toByteArray()
    }

    private fun noteOn(tick: Int, channel: Int, pitch: Int, velocity: Int) =
        Ev(tick, byteArrayOf((0x90 or channel).toByte(), pitch.toByte(), velocity.toByte()))

    private fun noteOff(tick: Int, channel: Int, pitch: Int) =
        Ev(tick, byteArrayOf((0x80 or channel).toByte(), pitch.toByte(), 0x00))

    private fun smf(tracks: List<ByteArray>, ppq: Int = 480): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0, 0, 0, 6))
        out.write(byteArrayOf(0, 1)) // format 1
        out.write(byteArrayOf((tracks.size shr 8).toByte(), tracks.size.toByte()))
        out.write(byteArrayOf((ppq shr 8).toByte(), ppq.toByte()))
        for (track in tracks) {
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            out.write(
                byteArrayOf(
                    (track.size shr 24).toByte(),
                    (track.size shr 16).toByte(),
                    (track.size shr 8).toByte(),
                    track.size.toByte(),
                ),
            )
            out.write(track)
        }
        return out.toByteArray()
    }

    private fun tempoTrack(drumNote: Boolean = false): ByteArray {
        val events = ArrayList<Ev>()
        events.add(Ev(0, byteArrayOf(0xFF.toByte(), 0x51, 0x03, 0x07, 0xA1.toByte(), 0x20)))
        if (drumNote) {
            events.add(noteOn(0, 9, 36, 100))
            events.add(noteOff(480, 9, 36))
        }
        return trackBytes(events)
    }

    @Test
    fun importsMelodicChannelWithLengthsAndTempo() {
        val melody = trackBytes(
            listOf(
                noteOn(0, 0, 60, 102),
                noteOff(1920, 0, 60),
                noteOn(1920, 0, 64, 64),
                noteOff(2400, 0, 64),
            ),
        )
        val imported: MidiMelodyImport = importMelodyMidi(smf(listOf(tempoTrack(drumNote = true), melody)))
        assertEquals(120, imported.bpm)
        assertEquals(0, imported.sourceChannel)
        assertEquals(0, imported.pitchShift)
        assertEquals(2, imported.bars)
        assertEquals(2, imported.noteCount)
        assertEquals(0, imported.droppedNotes)
        assertFalse(imported.truncated)
        assertEquals(listOf(60, 64), imported.notes.map { it.pitch })
        assertEquals(listOf(0, 16), imported.notes.map { it.step })
        assertEquals(listOf(16, 4), imported.notes.map { it.length })
        assertEquals(0.8f, imported.notes[0].velocity, 0.011f)
        assertEquals(0.5f, imported.notes[1].velocity, 0.011f)
    }

    @Test
    fun shiftsOctaveWhenTuneIsAboveTheGrid() {
        val melody = trackBytes(
            listOf(
                noteOn(0, 2, 72, 100),
                noteOff(480, 2, 72),
                noteOn(480, 2, 76, 90),
                noteOff(960, 2, 76),
            ),
        )
        val imported = importMelodyMidi(smf(listOf(melody)))
        assertEquals(2, imported.sourceChannel)
        assertEquals(-12, imported.pitchShift)
        assertEquals(1, imported.bars)
        assertEquals(listOf(60, 64), imported.notes.map { it.pitch })
        assertEquals(listOf(0, 4), imported.notes.map { it.step })
        assertEquals(listOf(4, 4), imported.notes.map { it.length })
    }

    @Test
    fun usesProjectMeterAndDropsNotesPastTwoBars() {
        val melody = trackBytes(
            listOf(
                noteOn(0, 0, 60, 100),
                noteOff(120, 0, 60),
                noteOn(14 * 120, 0, 62, 100),
                noteOff(15 * 120, 0, 62),
                noteOn(26 * 120, 0, 64, 100),
                noteOff(27 * 120, 0, 64),
            ),
        )
        val imported = importMelodyMidi(smf(listOf(melody)), numerator = 3, denominator = 4)
        assertEquals(2, imported.bars)
        assertEquals(listOf(0, 14), imported.notes.map { it.step })
        assertEquals(2, imported.noteCount)
        assertEquals(1, imported.droppedNotes)
        assertTrue(imported.truncated)
    }

    @Test
    fun drumOnlyFileIsRejected() {
        val drums = trackBytes(listOf(noteOn(0, 9, 36, 100), noteOff(120, 9, 36)))
        var threw = false
        try {
            importMelodyMidi(smf(listOf(drums)))
        } catch (e: MidiImportException) {
            threw = true
        }
        assertTrue(threw)
    }
}
