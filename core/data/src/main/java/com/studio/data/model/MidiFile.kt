package com.studio.data.model

internal data class ParsedMidiNote(
    val startTick: Long,
    val endTick: Long,
    val note: Int,
    val velocity: Int,
    val channel: Int,
)

internal data class ParsedMidiFile(
    val notes: List<ParsedMidiNote>,
    /** First Set Tempo event in microseconds per quarter note, or -1. */
    val tempoUs: Long,
    val ppq: Double,
)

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

/**
 * Shared Standard MIDI File reader for the beat and melody importers. Parses
 * format 0/1/2 tracks, pairs note-on/off events into notes with durations and
 * returns the first tempo event. Note-ons left open at track end are closed there.
 */
internal fun parseMidiFile(bytes: ByteArray): ParsedMidiFile {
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
    cur.skip(2) // format (0/1/2 all parsed the same way)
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

    val notes = ArrayList<ParsedMidiNote>()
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
        // channel * 128 + note -> (start tick, velocity, channel)
        val active = HashMap<Int, Triple<Long, Int, Int>>()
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
                            val note = cur.u8() and 0x7F
                            cur.skip(1)
                            val key = channel * 128 + note
                            val started = active.remove(key)
                            if (started != null) {
                                notes.add(
                                    ParsedMidiNote(
                                        startTick = started.first,
                                        endTick = maxOf(tick, started.first),
                                        note = note,
                                        velocity = started.second,
                                        channel = started.third,
                                    ),
                                )
                            }
                        }
                        0x90 -> {
                            val note = cur.u8() and 0x7F
                            val velocity = cur.u8() and 0x7F
                            val key = channel * 128 + note
                            val started = active.remove(key)
                            if (started != null) {
                                notes.add(
                                    ParsedMidiNote(
                                        startTick = started.first,
                                        endTick = maxOf(tick, started.first),
                                        note = note,
                                        velocity = started.second,
                                        channel = started.third,
                                    ),
                                )
                            }
                            if (velocity > 0) {
                                active[key] = Triple(tick, velocity, channel)
                            }
                        }
                        0xC0, 0xD0 -> cur.skip(1)
                        else -> cur.skip(2)
                    }
                }
                else -> throw MidiImportException("Unsupported MIDI event.")
            }
        }
        // Hold pedals and missing note-offs: close open notes at the track end.
        for ((key, started) in active) {
            notes.add(
                ParsedMidiNote(
                    startTick = started.first,
                    endTick = maxOf(tick, started.first),
                    note = key and 0x7F,
                    velocity = started.second,
                    channel = started.third,
                ),
            )
        }
        cur.pos = chunkEnd
    }
    return ParsedMidiFile(notes = notes, tempoUs = tempoUs, ppq = ppq)
}
