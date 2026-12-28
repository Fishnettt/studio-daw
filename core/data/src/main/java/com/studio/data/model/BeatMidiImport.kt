package com.studio.data.model

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Thrown when a file is not a usable Standard MIDI File with drum notes. */
class MidiImportException(message: String) : Exception(message)

/** Result of importing a MIDI file as a two-pattern beat grid. */
data class MidiBeatImport(
    val beat: BeatPattern,
    /** Tempo found in the file (first Set Tempo event), clamped to 40..240. */
    val bpm: Int?,
    /** Drum notes mapped into the imported grid. */
    val noteCount: Int,
    /** Length of the song in 4/4 bars (may exceed what the two patterns hold). */
    val totalBars: Int,
    /** True when material after the two patterns (bars 5+) was dropped. */
    val truncated: Boolean,
)

private class MidiNote(val tick: Long, val note: Int, val velocity: Int, val drumChannel: Boolean)

private class MidiCursor(val bytes: ByteArray) {
    var pos: Int = 0

    fun u8(): Int {
        if (pos >= bytes.size) throw MidiImportException("MIDI file ended unexpectedly.")
        return bytes[pos++].toInt() and 0xFF
    }

    fun u16(): Int = (u8() shl 8) or u8()

    fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()

    fun skip(count: Int) {
        if (count < 0 || pos + count > bytes.size) {
            throw MidiImportException("MIDI file ended unexpectedly.")
        }
        pos += count
    }

    fun varLen(): Long {
        var value = 0L
        for (i in 0 until 4) {
            val b = u8()
            value = (value shl 7) or (b and 0x7F).toLong()
            if (b and 0x80 == 0) return value
        }
        throw MidiImportException("Invalid MIDI variable-length value.")
    }
}

/** Maps a General MIDI percussion note to one of the 8 Studio drum sounds. */
internal fun drumSoundForNote(note: Int): Int = when (note) {
    35, 36 -> 0 // kick
    38, 40 -> 1 // snare
    39, 56 -> 2 // clap / cowbell
    42, 44, 54 -> 3 // closed hat / tambourine
    46, 49, 51, 52, 53, 55, 57, 59 -> 4 // open hat / cymbals
    41, 43, 45, 47 -> 5 // low toms
    48, 50, 58 -> 6 // high toms / congas
    37 -> 7 // rim
    else -> (((note - 36) % 8) + 8) % 8
}

/**
 * Parses a Standard MIDI File (format 0 or 1) into a beat grid. Notes on
 * channel 10 are used; if the file has none, all channels are mapped by pitch.
 * The first [BeatPattern.bars] bars become pattern A and the next block becomes
 * pattern B, chained A then B. Notes are quantised to 16th steps, velocities
 * are scaled to 0..1 and the first Set Tempo event sets the returned BPM.
 */
fun importBeatMidi(bytes: ByteArray): MidiBeatImport {
    if (bytes.size < 14 ||
        bytes[0] != 'M'.code.toByte() || bytes[1] != 'T'.code.toByte() ||
        bytes[2] != 'h'.code.toByte() || bytes[3] != 'd'.code.toByte()
    ) {
        throw MidiImportException("Not a Standard MIDI File.")
    }
    val cur = MidiCursor(bytes)
    cur.skip(4)
    val headerLength = cur.u32()
    if (headerLength < 6L || 8L + headerLength > bytes.size.toLong()) {
        throw MidiImportException("Invalid MIDI header.")
    }
    cur.skip(4) // format (0/1/2 all parsed the same way)
    cur.skip(2) // track count (tracks are read until the data runs out)
    val division = cur.u16()
    if (division and 0x8000 != 0) {
        throw MidiImportException("SMPTE time division is not supported.")
    }
    if (division == 0) {
        throw MidiImportException("Invalid MIDI time division.")
    }
    val ppq = division.toDouble()
    cur.pos = (8L + headerLength).toInt()

    val notes = ArrayList<MidiNote>()
    var tempoUs = -1L
    while (cur.pos + 8 <= bytes.size) {
        val id0 = bytes[cur.pos]
        val id1 = bytes[cur.pos + 1]
        val id2 = bytes[cur.pos + 2]
        val id3 = bytes[cur.pos + 3]
        cur.skip(4)
        val length = cur.u32()
        if (length < 0 || cur.pos.toLong() + length > bytes.size.toLong()) {
            throw MidiImportException("MIDI track is truncated.")
        }
        val chunkEnd = cur.pos + length.toInt()
        val isTrack = id0 == 'M'.code.toByte() && id1 == 'T'.code.toByte() &&
            id2 == 'r'.code.toByte() && id3 == 'k'.code.toByte()
        if (!isTrack) {
            cur.pos = chunkEnd
            continue
        }
        var tick = 0L
        var runningStatus = 0
        while (cur.pos < chunkEnd) {
            val delta = cur.varLen()
            tick += delta
            var status = cur.u8()
            if (status and 0x80 == 0) {
                if (runningStatus == 0) {
                    throw MidiImportException("Invalid MIDI running status.")
                }
                status = runningStatus
                cur.pos -= 1
            } else if (status in 0x80..0xEF) {
                runningStatus = status
            }
            when {
                status == 0xFF -> {
                    val type = cur.u8()
                    val len = cur.varLen().toInt()
                    if (cur.pos + len > chunkEnd) {
                        throw MidiImportException("MIDI meta event is truncated.")
                    }
                    if (type == 0x51 && len >= 3) {
                        val d0 = cur.u8()
                        val d1 = cur.u8()
                        val d2 = cur.u8()
                        if (tempoUs < 0L) {
                            tempoUs = ((d0 shl 16) or (d1 shl 8) or d2).toLong()
                        }
                        cur.skip(len - 3)
                    } else {
                        cur.skip(len)
                    }
                    if (type == 0x2F) {
                        cur.pos = chunkEnd
                    }
                }
                status == 0xF0 || status == 0xF7 -> {
                    val len = cur.varLen().toInt()
                    cur.skip(len)
                }
                status in 0x80..0xEF -> {
                    val kind = status and 0xF0
                    val channel = status and 0x0F
                    when (kind) {
                        0x80 -> {
                            cur.skip(2)
                        }
                        0x90 -> {
                            val note = cur.u8()
                            val velocity = cur.u8()
                            if (velocity > 0) {
                                notes.add(
                                    MidiNote(
                                        tick = tick,
                                        note = note and 0x7F,
                                        velocity = velocity and 0x7F,
                                        drumChannel = channel == 9,
                                    ),
                                )
                            }
                        }
                        0xC0, 0xD0 -> cur.skip(1)
                        else -> cur.skip(2)
                    }
                }
                else -> throw MidiImportException("Unsupported MIDI event.")
            }
        }
        cur.pos = chunkEnd
    }

    val drumNotes = notes.filter { it.drumChannel }
    val used = if (drumNotes.isNotEmpty()) drumNotes else notes
    if (used.isEmpty()) {
        throw MidiImportException("The MIDI file has no notes.")
    }

    val stepTicks = ppq / 4.0
    var maxStep = 0L
    val quantised = ArrayList<LongArray>(used.size)
    for (note in used) {
        val step = (note.tick / stepTicks).roundToLong().coerceAtLeast(0L)
        maxStep = maxOf(maxStep, step)
        quantised.add(longArrayOf(step, note.note.toLong(), note.velocity.toLong()))
    }
    val totalBars = ((maxStep / 16L) + 1L).toInt().coerceAtLeast(1)
    val bars = if (totalBars <= 2) 1 else 2
    val stepsPerPattern = bars * 16
    val a = FloatArray(BEAT_SOUNDS * BEAT_MAX_STEPS)
    val b = FloatArray(BEAT_SOUNDS * BEAT_MAX_STEPS)
    var mapped = 0
    var overflow = false
    for (entry in quantised) {
        val globalStep = entry[0]
        val pattern = (globalStep / stepsPerPattern).toInt()
        if (pattern > 1) {
            overflow = true
            continue
        }
        val step = (globalStep % stepsPerPattern).toInt()
        if (step !in 0 until BEAT_MAX_STEPS) continue
        val sound = drumSoundForNote(entry[1].toInt())
        val velocity = ((entry[2].toFloat() / 127f).coerceIn(0.05f, 1f) * 100f)
            .roundToInt().coerceAtLeast(5) / 100f
        val target = if (pattern == 0) a else b
        val index = sound * BEAT_MAX_STEPS + step
        if (velocity > target[index]) target[index] = velocity
        mapped++
    }
    val truncated = overflow || totalBars > bars * 2
    val hasB = b.any { it > 0f }
    if (mapped == 0 || (a.none { it > 0f } && !hasB)) {
        throw MidiImportException("No playable drum notes in the first " + (bars * 2) + " bars.")
    }
    val beat = BeatPattern(
        enabled = true,
        bars = bars,
        steps = a.toList(),
        altSteps = b.toList(),
        chain = if (hasB) listOf(0, 1) else listOf(0),
    )
    val bpm = if (tempoUs > 0L) {
        (60_000_000.0 / tempoUs.toDouble()).roundToInt().coerceIn(40, 240)
    } else {
        null
    }
    return MidiBeatImport(
        beat = beat,
        bpm = bpm,
        noteCount = mapped,
        totalBars = totalBars,
        truncated = truncated,
    )
}
