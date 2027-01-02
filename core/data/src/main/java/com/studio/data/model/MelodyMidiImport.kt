package com.studio.data.model

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Result of importing one MIDI channel into the melody piano roll. */
data class MidiMelodyImport(
    val notes: List<MelodyNote>,
    /** Pattern length in bars (1 or 2) needed for the imported notes. */
    val bars: Int,
    /** Tempo found in the file, clamped to 40..240, when present. */
    val bpm: Int?,
    /** MIDI channel (0-based) whose notes were imported. */
    val sourceChannel: Int,
    /** Octave shift applied so the tune fits C3–C5, in semitones. */
    val pitchShift: Int,
    val noteCount: Int,
    /** Notes dropped because of range, song length or the 64-note cap. */
    val droppedNotes: Int,
    /** True when material past the two-bar pattern was dropped. */
    val truncated: Boolean,
)

/**
 * Imports the busiest non-drum channel of a Standard MIDI File into the
 * melody grid. Notes are quantised to 16th steps and gated to 1..16 steps.
 * The whole channel is shifted by octaves when needed so it fits C3–C5;
 * notes that still do not fit or land after two bars are dropped. The
 * project meter decides the step count of each bar.
 */
fun importMelodyMidi(
    bytes: ByteArray,
    numerator: Int = 4,
    denominator: Int = 4,
): MidiMelodyImport {
    val parsed = parseMidiFile(bytes)
    if (parsed.notes.isEmpty()) {
        throw MidiImportException("The MIDI file has no notes.")
    }
    val melodic = parsed.notes.filter { it.channel != 9 }
    if (melodic.isEmpty()) {
        throw MidiImportException("The MIDI file has only drum-channel notes.")
    }
    val selected = melodic.groupBy { it.channel }
        .maxByOrNull { it.value.size }!!
    val channel = selected.key
    val source = selected.value.sortedWith(compareBy({ it.startTick }, { it.note }))

    val stepTicks = parsed.ppq / 4.0
    val oneBarSteps = beatStepsFor(1, numerator, denominator)
    val twoBarSteps = beatStepsFor(2, numerator, denominator)
    if (oneBarSteps <= 0 || twoBarSteps <= 0) {
        throw MidiImportException("Invalid time signature for melody import.")
    }
    var maxStep = 0L
    for (note in source) {
        val step = (note.startTick / stepTicks).roundToLong().coerceAtLeast(0L)
        if (step > maxStep) maxStep = step
    }
    val bars = if (maxStep < oneBarSteps) 1 else 2
    val steps = if (bars == 1) oneBarSteps else twoBarSteps
    val truncated = maxStep >= twoBarSteps

    // Prefer no shift, then the nearest octave up or down, maximizing fits.
    val shiftOptions = listOf(0, 12, -12, 24, -24, 36, -36, 48, -48)
    var pitchShift = 0
    var bestFit = -1
    for (shift in shiftOptions) {
        var fit = 0
        for (note in source) {
            if (note.note + shift in MELODY_MIN_PITCH..MELODY_MAX_PITCH) fit++
        }
        if (fit > bestFit) {
            bestFit = fit
            pitchShift = shift
        }
    }

    val bySlot = LinkedHashMap<Pair<Int, Int>, MelodyNote>()
    for (note in source) {
        val step = (note.startTick / stepTicks).roundToLong().toInt().coerceAtLeast(0)
        if (step >= steps) continue
        val pitch = note.note + pitchShift
        if (pitch !in MELODY_MIN_PITCH..MELODY_MAX_PITCH) continue
        val rawLength = ((note.endTick - note.startTick) / stepTicks).roundToLong()
        val length = rawLength.coerceAtLeast(1L).coerceAtMost(
            minOf(MELODY_MAX_LENGTH.toLong(), (steps - step).toLong()),
        ).toInt()
        val velocity = ((note.velocity / 127f).coerceIn(MELODY_MIN_VELOCITY, 1f) * 100f)
            .roundToInt().coerceAtLeast((MELODY_MIN_VELOCITY * 100f).roundToInt()) / 100f
        val key = step to pitch
        val existing = bySlot[key]
        if (existing == null) {
            if (bySlot.size >= MELODY_MAX_NOTES) continue
            bySlot[key] = MelodyNote(step = step, length = length, pitch = pitch, velocity = velocity)
        } else if (velocity > existing.velocity) {
            bySlot[key] = existing.copy(velocity = velocity, length = maxOf(existing.length, length))
        }
    }
    if (bySlot.isEmpty()) {
        throw MidiImportException("No melody notes fit in C3–C5 within two bars.")
    }
    val notes = bySlot.values.sortedWith(compareBy({ it.step }, { it.pitch }))
    val bpm = if (parsed.tempoUs > 0L) {
        (60_000_000.0 / parsed.tempoUs.toDouble()).roundToInt().coerceIn(40, 240)
    } else {
        null
    }
    return MidiMelodyImport(
        notes = notes,
        bars = bars,
        bpm = bpm,
        sourceChannel = channel,
        pitchShift = pitchShift,
        noteCount = notes.size,
        droppedNotes = (source.size - notes.size).coerceAtLeast(0),
        truncated = truncated,
    )
}
