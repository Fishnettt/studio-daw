package com.studio.data.model

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Standard MIDI File ticks per quarter note. */
const val MIDI_PPQ = 480

/** General MIDI percussion note for each Studio drum sound (KICK..RIM). */
private val GM_DRUM_NOTES = intArrayOf(36, 38, 39, 42, 46, 45, 48, 37)

private class MidiEvent(val tick: Long, val order: Int, val status: Int, val note: Int, val velocity: Int)

/**
 * Renders the beat's chained patterns (A/B slots) as a Standard MIDI File:
 * format 0, 480 PPQ, tempo from [bpm], drums on channel 10, velocities from
 * the step grid, swing applied to odd 16ths. Pure Kotlin, no Android deps.
 */
fun beatToMidi(
    beat: BeatPattern,
    bpm: Int,
    timeSigNumerator: Int = 4,
    timeSigDenominator: Int = 4,
): ByteArray {
    val bars = if (beat.bars >= 2) 2 else 1
    val (num, den) = normalizeTimeSignature(timeSigNumerator, timeSigDenominator)
    val patternSteps = beatStepsFor(bars, num, den)
    val patternTicks = patternSteps * (MIDI_PPQ / 4)
    val chainLen = beat.chain.size.coerceIn(1, 8)
    val stepTicks = MIDI_PPQ / 4
    val swingTicks = (beat.swing.coerceIn(0f, 0.5f) * stepTicks).roundToInt()
    val events = ArrayList<MidiEvent>()
    for (slot in 0 until chainLen) {
        val pattern = beat.chainSlot(slot)
        val slotStartTick = slot.toLong() * patternTicks
        for (snd in 0 until BEAT_SOUNDS) {
            val note = GM_DRUM_NOTES[snd]
            for (step in 0 until patternSteps) {
                val velocity = beat.velocityAt(snd, step, pattern)
                if (velocity <= 0f) continue
                var tick = slotStartTick + step.toLong() * stepTicks
                if (step % 2 == 1) tick += swingTicks
                val vel = (velocity.coerceIn(0f, 1f) * 127f).roundToInt().coerceIn(1, 127)
                val gate = if (velocity < 0.5f) stepTicks / 2 else stepTicks * 3 / 4
                events.add(MidiEvent(tick, 1, 0x99, note, vel))
                events.add(MidiEvent(tick + gate, 0, 0x89, note, 0))
            }
        }
    }
    events.sortWith(compareBy<MidiEvent> { it.tick }.thenBy { it.order })

    val track = ByteArrayOutputStream()
    writeMeta(track, 0x51, 3) { out ->
        val mpqn = (60_000_000L / bpm.coerceIn(40, 240)).toInt()
        out.write((mpqn shr 16) and 0xFF)
        out.write((mpqn shr 8) and 0xFF)
        out.write(mpqn and 0xFF)
    }
    writeMeta(track, 0x58, 4) { out ->
        out.write(num)
        out.write(if (den == 8) 3 else 2)
        out.write(24)
        out.write(8)
    }
    var currentTick = 0L
    for (event in events) {
        writeVarLen(track, event.tick - currentTick)
        track.write(event.status)
        track.write(event.note and 0x7F)
        track.write(event.velocity and 0x7F)
        currentTick = event.tick
    }
    val endTick = chainLen.toLong() * patternTicks
    writeVarLen(track, (endTick - currentTick).coerceAtLeast(0L))
    track.write(0xFF)
    track.write(0x2F)
    track.write(0x00)

    val out = ByteArrayOutputStream()
    out.write("MThd".toByteArray(Charsets.US_ASCII))
    writeInt32(out, 6)
    writeInt16(out, 0)
    writeInt16(out, 1)
    writeInt16(out, MIDI_PPQ)
    out.write("MTrk".toByteArray(Charsets.US_ASCII))
    val body = track.toByteArray()
    writeInt32(out, body.size)
    out.write(body)
    return out.toByteArray()
}

private inline fun writeMeta(out: ByteArrayOutputStream, type: Int, length: Int, body: (ByteArrayOutputStream) -> Unit) {
    writeVarLen(out, 0L)
    out.write(0xFF)
    out.write(type)
    out.write(length)
    body(out)
}

private fun writeVarLen(out: ByteArrayOutputStream, value: Long) {
    var v = value.coerceAtLeast(0L)
    val chunks = IntArray(5)
    var count = 0
    chunks[count++] = (v and 0x7F).toInt()
    v = v shr 7
    while (v > 0L) {
        chunks[count++] = ((v and 0x7F).toInt() or 0x80)
        v = v shr 7
    }
    for (i in count - 1 downTo 0) out.write(chunks[i])
}

private fun writeInt16(out: ByteArrayOutputStream, value: Int) {
    out.write((value shr 8) and 0xFF)
    out.write(value and 0xFF)
}

private fun writeInt32(out: ByteArrayOutputStream, value: Int) {
    out.write((value shr 24) and 0xFF)
    out.write((value shr 16) and 0xFF)
    out.write((value shr 8) and 0xFF)
    out.write(value and 0xFF)
}
