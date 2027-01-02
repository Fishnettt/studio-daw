package com.studio.data.model

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Thrown when a file is not a usable Standard MIDI File with playable notes. */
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
    val parsed = parseMidiFile(bytes)
    val notes = parsed.notes
    val drumNotes = notes.filter { it.channel == 9 }
    val used = if (drumNotes.isNotEmpty()) drumNotes else notes
    if (used.isEmpty()) {
        throw MidiImportException("The MIDI file has no notes.")
    }

    val stepTicks = parsed.ppq / 4.0
    var maxStep = 0L
    val quantised = ArrayList<LongArray>(used.size)
    for (note in used) {
        val step = (note.startTick / stepTicks).roundToLong().coerceAtLeast(0L)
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
    val bpm = if (parsed.tempoUs > 0L) {
        (60_000_000.0 / parsed.tempoUs.toDouble()).roundToInt().coerceIn(40, 240)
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
