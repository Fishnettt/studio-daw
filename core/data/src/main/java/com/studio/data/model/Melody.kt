package com.studio.data.model

import com.squareup.moshi.JsonClass

/** Selectable built-in melody synths; indices match the audio engine. */
const val MELODY_SYNTH_COUNT = 3
val MELODY_SYNTH_LABELS = listOf("SUB", "PLUCK", "KEYS")
const val MELODY_SYNTH_SUB = 0
const val MELODY_SYNTH_PLUCK = 1
const val MELODY_SYNTH_KEYS = 2

/** Piano-roll range: C3 (48) to C5 (72), two octaves. */
const val MELODY_MIN_PITCH = 48
const val MELODY_MAX_PITCH = 72
const val MELODY_PITCH_COUNT = MELODY_MAX_PITCH - MELODY_MIN_PITCH + 1
const val MELODY_MAX_NOTES = 64
const val MELODY_MIN_LENGTH = 1
const val MELODY_MAX_LENGTH = 16
const val MELODY_DEFAULT_LENGTH = 2
const val MELODY_MIN_VELOCITY = 0.05f
const val MELODY_DEFAULT_VELOCITY = 0.8f
const val MELODY_MAX_SWING = 0.5f
/** Largest per-note timing nudge, as a fraction of one sixteenth step. */
const val MELODY_MAX_NUDGE = 0.5f

private val MELODY_NOTE_NAMES =
    listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

/** One melody note on the 16th-step piano-roll grid. */
@JsonClass(generateAdapter = false)
data class MelodyNote(
    /** Pattern step, 0-based sixteenth note. */
    val step: Int = 0,
    /** Gate length in sixteenth steps (1..16). */
    val length: Int = MELODY_DEFAULT_LENGTH,
    /** MIDI note number, C3 (48) .. C5 (72). SUB plays one octave lower. */
    val pitch: Int = 48,
    /** Note velocity 0.05..1. */
    val velocity: Float = MELODY_DEFAULT_VELOCITY,
    /** Timing offset in sixteenth steps (-0.5..0.5) for micro-timing/groove. */
    val nudge: Float = 0f,
)

/** Nudge clamped to -0.5..0.5 of a sixteenth step. */
fun MelodyNote.nudgeValue(): Float = nudge.coerceIn(-MELODY_MAX_NUDGE, MELODY_MAX_NUDGE)

fun MelodyNote.withNudge(value: Float): MelodyNote =
    copy(nudge = value.coerceIn(-MELODY_MAX_NUDGE, MELODY_MAX_NUDGE))

/** Melody synth pattern for the Beat tab piano roll. */
@JsonClass(generateAdapter = false)
data class MelodyPattern(
    val enabled: Boolean = false,
    /** 0 = SUB bass, 1 = PLUCK, 2 = KEYS. */
    val synth: Int = MELODY_SYNTH_SUB,
    /** Pattern length in bars (1 or 2). */
    val bars: Int = 1,
    /** Synth level into the beat strip (0..1.2). */
    val gain: Float = 0.7f,
    val notes: List<MelodyNote> = emptyList(),
    /** Delays odd 16th-step note starts by this fraction of a step (0..0.5). */
    val swing: Float = 0f,
)

/** A playable starting point in the melody piano roll. */
data class MelodyPreset(
    val name: String,
    val synth: Int,
    val bars: Int,
    val gain: Float,
    val notes: List<MelodyNote>,
)

/** MIDI note name such as "C3" or "F#4". */
fun melodyNoteName(pitch: Int): String {
    val safe = pitch.coerceIn(0, 127)
    return MELODY_NOTE_NAMES[safe % 12] + (safe / 12 - 1)
}

/** True for the five black keys within each octave. */
fun melodyIsBlackKey(pitch: Int): Boolean =
    (pitch % 12) in setOf(1, 3, 6, 8, 10)

/** Steps in this melody pattern for the project meter. */
fun MelodyPattern.patternSteps(numerator: Int, denominator: Int): Int =
    beatStepsFor(bars, numerator, denominator)

/** Synth index clamped to the built-in voices. */
fun MelodyPattern.synthIndex(): Int = synth.coerceIn(0, MELODY_SYNTH_COUNT - 1)

/** Gain clamped to 0..1.2. */
fun MelodyPattern.gainValue(): Float = gain.coerceIn(0f, 1.2f)

/** Swing clamped to 0..0.5 of a 16th step. */
fun MelodyPattern.swingValue(): Float = swing.coerceIn(0f, MELODY_MAX_SWING)

fun MelodyPattern.withSwing(value: Float): MelodyPattern =
    copy(swing = value.coerceIn(0f, MELODY_MAX_SWING))

/** Clamps a note to the piano-roll grid and returns null when it falls outside. */
fun MelodyPattern.clampedNote(note: MelodyNote, steps: Int): MelodyNote? {
    if (steps <= 0) return null
    val safeStep = note.step.coerceIn(0, steps - 1)
    val maxLength = minOf(MELODY_MAX_LENGTH, steps - safeStep).coerceAtLeast(1)
    return MelodyNote(
        step = safeStep,
        length = note.length.coerceIn(MELODY_MIN_LENGTH, maxLength),
        pitch = note.pitch.coerceIn(MELODY_MIN_PITCH, MELODY_MAX_PITCH),
        velocity = note.velocity.coerceIn(MELODY_MIN_VELOCITY, 1f),
        nudge = note.nudgeValue(),
    )
}

/** Normalized, de-duplicated notes sorted by step then pitch. */
fun MelodyPattern.orderedNotes(steps: Int): List<MelodyNote> {
    if (steps <= 0) return emptyList()
    val bySlot = LinkedHashMap<Pair<Int, Int>, MelodyNote>()
    for (note in notes.take(MELODY_MAX_NOTES)) {
        val clamped = clampedNote(note, steps) ?: continue
        bySlot[clamped.step to clamped.pitch] = clamped
    }
    return bySlot.values.sortedWith(compareBy({ it.step }, { it.pitch })).take(MELODY_MAX_NOTES)
}

/** Replaces (or adds) a note at the same step and pitch. */
fun MelodyPattern.withNote(note: MelodyNote, steps: Int): MelodyPattern {
    if (steps <= 0) return this
    val clamped = clampedNote(note, steps) ?: return this
    val rest = orderedNotes(steps).filterNot {
        it.step == clamped.step && it.pitch == clamped.pitch
    }
    return copy(
        notes = (rest + clamped)
            .sortedWith(compareBy({ it.step }, { it.pitch }))
            .take(MELODY_MAX_NOTES),
    )
}

/** Removes the note at this step and pitch, if any. */
fun MelodyPattern.withoutNote(note: MelodyNote, steps: Int): MelodyPattern =
    copy(notes = orderedNotes(steps).filterNot {
        it.step == note.step && it.pitch == note.pitch
    })

/** Notes at this pitch whose gate covers [step]. */
fun MelodyPattern.notesAt(step: Int, pitch: Int, steps: Int): List<MelodyNote> =
    orderedNotes(steps).filter {
        it.pitch == pitch && step >= it.step && step < it.step + it.length
    }

/** Result of duplicating a note into the next free slot at the same pitch. */
data class MelodyDuplicate(val pattern: MelodyPattern, val note: MelodyNote)

/**
 * Copies [note] into the first free step at the same pitch starting after its
 * gate. Returns null when the pattern is full or there is no room left.
 */
fun MelodyPattern.duplicateNote(note: MelodyNote, steps: Int): MelodyDuplicate? {
    if (steps <= 0 || notes.size >= MELODY_MAX_NOTES) return null
    val ordered = orderedNotes(steps)
    val base = clampedNote(note, steps) ?: return null
    var target = base.step + base.length
    while (target < steps && ordered.any { it.step == target && it.pitch == base.pitch }) {
        target++
    }
    if (target >= steps) return null
    val copy = clampedNote(base.copy(step = target), steps) ?: return null
    val next = withNote(copy, steps)
    if (next.notes.size <= ordered.size) return null
    return MelodyDuplicate(next, copy)
}

/**
 * Moves every note by [octaves] (usually -1 or +1). Returns null when there
 * are no notes or any note would leave the C3..C5 piano-roll range.
 */
fun MelodyPattern.transposedByOctaves(octaves: Int, steps: Int): MelodyPattern? {
    val base = orderedNotes(steps)
    if (base.isEmpty()) return null
    if (octaves == 0) return this
    val shift = octaves * 12
    val moved = base.map { it.copy(pitch = it.pitch + shift) }
    if (moved.any { it.pitch !in MELODY_MIN_PITCH..MELODY_MAX_PITCH }) return null
    return copy(notes = moved.sortedWith(compareBy({ it.step }, { it.pitch })))
}

/**
 * Rotates the whole pattern by [delta] steps around the loop. Notes that
 * cross the pattern end wrap to step 0 and are split into two notes so their
 * total gate length is preserved. Returns null when empty or over the limit.
 */
fun MelodyPattern.shiftedSteps(delta: Int, steps: Int): MelodyPattern? {
    val base = orderedNotes(steps)
    if (steps <= 0 || base.isEmpty()) return null
    val shift = ((delta % steps) + steps) % steps
    if (shift == 0) return this
    val out = ArrayList<MelodyNote>(base.size + 2)
    for (note in base) {
        val clamped = clampedNote(note, steps) ?: continue
        var start = (clamped.step + shift) % steps
        var remaining = clamped.length
        while (remaining > 0) {
            val part = minOf(remaining, steps - start)
            out.add(clamped.copy(step = start, length = part))
            remaining -= part
            start = 0
            if (out.size > MELODY_MAX_NOTES) return null
        }
    }
    return copy(notes = out.sortedWith(compareBy({ it.step }, { it.pitch })))
}

/**
 * Adds subtle deterministic groove to every note: timing jitter up to
 * [timingSteps] (fraction of a step) and velocity jitter up to
 * [velocityAmount] (0..1), both bounded by the model limits. Same [seed] and
 * pattern always produce the same result; count, pitch, step and length stay.
 */
fun MelodyPattern.humanized(
    seed: Int,
    steps: Int,
    timingSteps: Float = 0.15f,
    velocityAmount: Float = 0.12f,
): MelodyPattern {
    val base = orderedNotes(steps)
    if (base.isEmpty()) return this
    val timing = timingSteps.coerceIn(0f, 0.5f)
    val amount = velocityAmount.coerceIn(0f, 1f)
    val rng = java.util.Random(seed.toLong())
    val moved = base.map { note ->
        val nudgeJitter = (rng.nextFloat() * 2f - 1f) * timing
        val velocityJitter = (rng.nextFloat() * 2f - 1f) * amount
        note.withNudge(note.nudgeValue() + nudgeJitter)
            .copy(velocity = (note.velocity + velocityJitter).coerceIn(0.05f, 1f))
    }
    return copy(notes = moved)
}

fun MelodyPattern.withSynth(index: Int): MelodyPattern =
    copy(synth = index.coerceIn(0, MELODY_SYNTH_COUNT - 1))

fun MelodyPattern.withEnabled(enabled: Boolean): MelodyPattern = copy(enabled = enabled)

fun MelodyPattern.withGain(value: Float): MelodyPattern =
    copy(gain = value.coerceIn(0f, 1.2f))

fun MelodyPattern.withBars(bars: Int, numerator: Int, denominator: Int): MelodyPattern {
    val safeBars = if (bars >= 2) 2 else 1
    val steps = beatStepsFor(safeBars, numerator, denominator)
    if (steps <= 0) return copy(bars = safeBars, notes = emptyList())
    val bySlot = LinkedHashMap<Pair<Int, Int>, MelodyNote>()
    for (note in notes.take(MELODY_MAX_NOTES)) {
        if (note.step < 0 || note.step >= steps) continue
        val clamped = clampedNote(note, steps) ?: continue
        bySlot[clamped.step to clamped.pitch] = clamped
    }
    return copy(
        bars = safeBars,
        notes = bySlot.values.sortedWith(compareBy({ it.step }, { it.pitch })).take(MELODY_MAX_NOTES),
    )
}

/** Four playable presets covering the three synth voices. */
fun melodyPresets(): List<MelodyPreset> = listOf(
    MelodyPreset(
        name = "BASS",
        synth = MELODY_SYNTH_SUB,
        bars = 1,
        gain = 0.8f,
        notes = listOf(
            MelodyNote(0, 3, 48, 0.9f),
            MelodyNote(3, 1, 48, 0.7f),
            MelodyNote(6, 2, 51, 0.85f),
            MelodyNote(8, 3, 48, 0.9f),
            MelodyNote(11, 1, 48, 0.7f),
            MelodyNote(12, 2, 53, 0.85f),
            MelodyNote(14, 2, 51, 0.8f),
        ),
    ),
    MelodyPreset(
        name = "808",
        synth = MELODY_SYNTH_SUB,
        bars = 1,
        gain = 0.85f,
        notes = listOf(
            MelodyNote(0, 5, 48, 0.95f),
            MelodyNote(5, 1, 48, 0.7f),
            MelodyNote(6, 2, 51, 0.85f),
            MelodyNote(8, 4, 48, 0.9f),
            MelodyNote(12, 2, 55, 0.85f),
            MelodyNote(14, 2, 53, 0.8f),
        ),
    ),
    MelodyPreset(
        name = "ARP",
        synth = MELODY_SYNTH_PLUCK,
        bars = 1,
        gain = 0.65f,
        notes = listOf(
            MelodyNote(0, 2, 60, 0.8f),
            MelodyNote(2, 2, 63, 0.7f),
            MelodyNote(4, 2, 67, 0.8f),
            MelodyNote(6, 2, 72, 0.85f),
            MelodyNote(8, 2, 67, 0.75f),
            MelodyNote(10, 2, 63, 0.7f),
            MelodyNote(12, 2, 67, 0.8f),
            MelodyNote(14, 2, 63, 0.7f),
        ),
    ),
    MelodyPreset(
        name = "KEYS",
        synth = MELODY_SYNTH_KEYS,
        bars = 2,
        gain = 0.6f,
        notes = listOf(
            MelodyNote(0, 8, 48, 0.7f),
            MelodyNote(0, 8, 51, 0.65f),
            MelodyNote(0, 8, 55, 0.65f),
            MelodyNote(8, 8, 53, 0.7f),
            MelodyNote(8, 8, 56, 0.65f),
            MelodyNote(8, 8, 60, 0.65f),
            MelodyNote(16, 8, 55, 0.7f),
            MelodyNote(16, 8, 58, 0.65f),
            MelodyNote(16, 8, 62, 0.65f),
            MelodyNote(24, 8, 48, 0.7f),
            MelodyNote(24, 8, 51, 0.65f),
            MelodyNote(24, 8, 55, 0.65f),
        ),
    ),
)
