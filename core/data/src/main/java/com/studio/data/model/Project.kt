package com.studio.data.model

import com.squareup.moshi.JsonClass

// Local JSON schema for a project. Moshi reflection adapter is used
// (generateAdapter = false) to keep the build free of annotation processors;
// the files are tiny, so the reflection cost is irrelevant.
// Per-track volume/pan/mute/solo and clip startMs are persisted from P1/P2 so
// the on-disk schema does not have to change between phases.
const val MAX_TRACKS = 16
const val BEAT_SOUNDS = 8
const val BEAT_MAX_STEPS = 64
const val BEAT_KITS = 3
/** Supported global meters as numerator/denominator pairs (first is the default). */
val TIME_SIGNATURES: List<Pair<Int, Int>> = listOf(
    4 to 4, 3 to 4, 2 to 4, 5 to 4, 7 to 4, 6 to 8, 7 to 8, 9 to 8, 12 to 8,
)

@JsonClass(generateAdapter = false)
data class Project(
    val id: String,
    val name: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val bpm: Int = 120,
    /** Global time signature numerator (beats per bar); see TIME_SIGNATURES. */
    val timeSignatureNumerator: Int = 4,
    /** Global time signature denominator (beat unit: 4 = quarter, 8 = eighth). */
    val timeSignatureDenominator: Int = 4,
    /** Tempo changes after bar 1 (bar >= 2), sorted by bar; empty = constant BPM. */
    val tempoChanges: List<TempoChange> = emptyList(),
    /** Linear master gain, 0..1 on the mixer master fader. */
    val masterVolume: Float = 1.0f,
    /** Master bus 3-band EQ (low 250 Hz, mid 1 kHz, high 4 kHz), -12..12 dB. */
    val masterEqLowDb: Float = 0f,
    val masterEqMidDb: Float = 0f,
    val masterEqHighDb: Float = 0f,
    /** Master fader automation (0..1); empty = the masterVolume fader value. */
    val masterAutomation: List<AutomationPoint> = emptyList(),
    /** Mastering trim in dB (-12..+12), applied before the limiter and independent of fader automation. */
    val masteringGainDb: Float = 0f,
    /** Submix buses (up to MAX_BUSES); tracks route into them via Track.busId. */
    val buses: List<Bus> = emptyList(),
    /** Song section markers on the arrangement timeline. */
    val markers: List<Marker> = emptyList(),
    /** UI workspace preferences kept with the project (grid snap, click track). */
    val snapEnabled: Boolean = true,
    val metronomeEnabled: Boolean = false,
    /** Master brickwall limiter on the output bus (default on). */
    val limiterEnabled: Boolean = true,
    /** Master limiter output ceiling in dBFS (-6..0). */
    val limiterCeilingDb: Float = MASTER_LIMITER_DEFAULT_CEILING_DB,
    /** Master limiter release time in ms (20..500). */
    val limiterReleaseMs: Float = MASTER_LIMITER_DEFAULT_RELEASE_MS,
    val limiterLookaheadMs: Float = MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS,
    val limiterTruePeak: Boolean = MASTER_LIMITER_DEFAULT_TRUE_PEAK,
    /** Count-in bars before recording starts (0 = off). */
    val countInBars: Int = 0,
    /** Manual record calibration added to the measured latency, in ms (-100..100). */
    val recordOffsetMs: Int = 0,
    val tracks: List<Track> = emptyList(),
    /** Built-in step sequencer pattern (synthesized drums, no samples shipped). */
    val beat: BeatPattern = BeatPattern(),
    /** Built-in piano-roll melody synth pattern; loops with the beat. */
    val melody: MelodyPattern = MelodyPattern(),
)

@JsonClass(generateAdapter = false)
data class BeatPattern(
    /** When on, the beat plays with the song and is included in exports. */
    val enabled: Boolean = false,
    /** 0 = SUB, 1 = PUNCH, 2 = ROOM. */
    val kit: Int = 0,
    /** Pattern length in bars (1 or 2); each bar has stepsPerBar(num, den) 16th steps. */
    val bars: Int = 1,
    /** Swing amount as a fraction of a 16th step (0..0.5). */
    val swing: Float = 0f,
    /** Beat bus level (0..1.2). */
    val gain: Float = 0.8f,
    /** Pattern A: row-major 8 sounds x 32 steps; velocities 0 (off) .. 1 (accent). */
    val steps: List<Float> = defaultBeatSteps(),
    /** Pattern B: same layout, used by the chain for variations and fills. */
    val altSteps: List<Float> = defaultAltSteps(),
    /** Chain of pattern slots, each 0 (A) or 1 (B); 1..8 slots, loops. */
    val chain: List<Int> = listOf(0),
    /** Per-drum level 0..1.5 (8 entries, one per sound). */
    val soundLevels: List<Float> = List(BEAT_SOUNDS) { 1f },
    /** Per-drum mute (8 entries, one per sound). */
    val soundMuted: List<Boolean> = List(BEAT_SOUNDS) { false },
    /** Per-drum pan -1..1 (8 entries); defaults match the built-in kit placement. */
    val soundPans: List<Float> = DEFAULT_BEAT_SOUND_PANS,
    /** Per-drum post-fader send into the shared reverb return (8 entries, 0..1). */
    val soundReverbSends: List<Float> = List(BEAT_SOUNDS) { 0f },
    /** Per-drum post-fader send into the shared delay return (8 entries, 0..1). */
    val soundDelaySends: List<Float> = List(BEAT_SOUNDS) { 0f },
    /** Per-drum output routing: "" follows the Beat strip/bus, __master__ is direct to Master, else a bus id. Empty = all follow. */
    val soundBusIds: List<String> = emptyList(),
    /** Beat bus pan on the mixer strip (-1 left .. 1 right). */
    val pan: Float = 0f,
    /** Beat bus 3-band EQ (low 250 Hz, mid 1 kHz, high 4 kHz), -12..12 dB. */
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    /** Beat bus post-fader sends into the shared reverb / delay returns (0..1). */
    val reverbSend: Float = 0f,
    val delaySend: Float = 0f,
    /** Sidechain-style pump: tracks duck on every kick (0 = off .. 1 = full mute). */
    val duckAmount: Float = 0f,
    /** Ducking recovery time in milliseconds (40..400). */
    val duckReleaseMs: Int = 160,
    /** Optional submix bus for the beat output; null routes straight to Master. */
    val busId: String? = null,
)

/** Returns a supported meter, falling back to 4/4 for unknown values. */
fun normalizeTimeSignature(numerator: Int, denominator: Int): Pair<Int, Int> =
    if (TIME_SIGNATURES.any { it.first == numerator && it.second == denominator }) {
        numerator to denominator
    } else {
        4 to 4
    }

fun timeSignatureLabel(numerator: Int, denominator: Int): String {
    val (n, d) = normalizeTimeSignature(numerator, denominator)
    return "$n/$d"
}

/** 16th-note steps in one bar (e.g. 4/4 = 16, 3/4 = 12, 6/8 = 12, 7/8 = 14, 7/4 = 28). */
fun stepsPerBar(numerator: Int, denominator: Int): Int {
    val (n, d) = normalizeTimeSignature(numerator, denominator)
    return n * (16 / d)
}

/** Steps in a pattern of [bars] bars for the given meter. */
fun beatStepsFor(bars: Int, numerator: Int = 4, denominator: Int = 4): Int =
    (if (bars >= 2) 2 else 1) * stepsPerBar(numerator, denominator)

private fun buildSteps(block: (hit: (sound: Int, step: Int, velocity: Float) -> Unit) -> Unit): List<Float> {
    val s = FloatArray(BEAT_SOUNDS * BEAT_MAX_STEPS)
    block { sound, step, velocity ->
        if (sound in 0 until BEAT_SOUNDS && step in 0 until BEAT_MAX_STEPS) {
            s[sound * BEAT_MAX_STEPS + step] = velocity
        }
    }
    return s.toList()
}

/** A playable starter groove: kick, snare, closed hats and a light open hat. */
fun defaultBeatSteps(): List<Float> = buildSteps { hit ->
    for (step in listOf(0, 8, 10)) hit(0, step, 0.92f)
    for (step in listOf(4, 12)) hit(1, step, 0.85f)
    for (step in 0 until 16 step 2) hit(3, step, if (step == 4 || step == 12) 0.5f else 0.62f)
    hit(4, 14, 0.55f)
}

/** Pattern B starter: a variation with a tom fill and an open hat. */
fun defaultAltSteps(): List<Float> = buildSteps { hit ->
    for (step in listOf(0, 6, 8, 14)) hit(0, step, 0.92f)
    for (step in listOf(4, 12)) hit(1, step, 0.85f)
    hit(2, 12, 0.5f)
    for (step in 0 until 16 step 2) {
        hit(3, step, if (step == 4 || step == 12) 0.5f else 0.62f)
    }
    hit(4, 10, 0.55f)
    hit(5, 13, 0.65f)
    hit(6, 15, 0.7f)
}

/** Steps list for pattern 0 (A) or 1 (B). */
fun BeatPattern.stepsFor(pattern: Int): List<Float> =
    if (pattern == 1) altSteps else steps

/** A named groove preset; [swing] is the suggested swing for the pattern. */
data class BeatPreset(
    val name: String,
    val swing: Float,
    val steps: List<Float>,
)

/** Built-in grooves covering the usual styles; always 16 steps (one bar). */
fun beatPresets(): List<BeatPreset> = listOf(
    BeatPreset("STARTER", 0f, defaultBeatSteps()),
    BeatPreset("BOOM BAP", 0.15f, buildSteps { hit ->
        for (step in listOf(0, 7, 10)) hit(0, step, 0.95f)
        for (step in listOf(4, 12)) hit(1, step, 0.9f)
        for (step in listOf(0, 2, 4, 6, 8, 10, 12, 14)) {
            hit(3, step, if (step == 4 || step == 12) 0.55f else 0.68f)
        }
        hit(2, 11, 0.45f)
    }),
    BeatPreset("TRAP", 0f, buildSteps { hit ->
        for (step in listOf(0, 3, 7, 10)) hit(0, step, 0.95f)
        hit(1, 8, 0.9f)
        hit(2, 8, 0.7f)
        for (step in 0 until 16) {
            hit(3, step, if (step % 4 == 0) 0.8f else 0.5f)
        }
        hit(3, 15, 0.72f)
        for (step in listOf(0, 4, 12)) hit(6, step, 0.6f)
        hit(4, 14, 0.6f)
    }),
    BeatPreset("HOUSE", 0.05f, buildSteps { hit ->
        for (step in listOf(0, 4, 8, 12)) hit(0, step, 0.95f)
        for (step in listOf(4, 12)) hit(2, step, 0.8f)
        for (step in listOf(2, 6, 10, 14)) hit(4, step, 0.62f)
        for (step in listOf(0, 4, 8, 12)) hit(3, step, 0.45f)
    }),
    BeatPreset("BREAKS", 0.1f, buildSteps { hit ->
        for (step in listOf(0, 6, 10)) hit(0, step, 0.95f)
        for (step in listOf(4, 12, 15)) hit(1, step, 0.88f)
        for (step in listOf(0, 2, 4, 6, 8, 10, 12, 14)) hit(3, step, 0.62f)
        hit(5, 13, 0.55f)
        hit(7, 5, 0.5f)
        hit(7, 11, 0.5f)
    }),
    BeatPreset("LATIN", 0.08f, buildSteps { hit ->
        for (step in listOf(0, 3, 8, 11)) hit(0, step, 0.9f)
        for (step in listOf(4, 12)) hit(7, step, 0.75f)
        for (step in listOf(2, 6, 10, 14)) hit(3, step, 0.5f)
        for (step in listOf(5, 13)) hit(5, step, 0.62f)
        hit(6, 7, 0.62f)
        hit(6, 15, 0.62f)
        hit(2, 4, 0.4f)
        hit(2, 12, 0.4f)
    }),
)

/** Default stereo placement for the 8 drum sounds (matches the synth kit). */
val DEFAULT_BEAT_SOUND_PANS: List<Float> = listOf(0f, 0f, 0.06f, 0.22f, 0.22f, -0.18f, 0.18f, -0.12f)

/** User level 0..1.5 for one drum sound. */
fun BeatPattern.soundLevel(sound: Int): Float =
    soundLevels.getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1)) { 1f }.coerceIn(0f, 1.5f)

/** Whether one drum sound is muted. */
fun BeatPattern.soundMutedAt(sound: Int): Boolean =
    soundMuted.getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1)) { false }

/** Returns a copy with one drum's level changed (clamped to 0..1.5). */
fun BeatPattern.withSoundLevel(sound: Int, level: Float): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    return copy(
        soundLevels = List(BEAT_SOUNDS) { i ->
            if (i == sound) level.coerceIn(0f, 1.5f) else soundLevel(i)
        },
    )
}

/** Returns a copy with one drum muted or unmuted. */
fun BeatPattern.withSoundMuted(sound: Int, muted: Boolean): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    return copy(
        soundMuted = List(BEAT_SOUNDS) { i ->
            if (i == sound) muted else soundMutedAt(i)
        },
    )
}

/** User pan -1..1 for one drum sound. */
fun BeatPattern.soundPan(sound: Int): Float =
    soundPans.getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1)) {
        DEFAULT_BEAT_SOUND_PANS[sound.coerceIn(0, BEAT_SOUNDS - 1)]
    }.coerceIn(-1f, 1f)

/** Per-drum reverb send 0..1. */
fun BeatPattern.soundReverbSend(sound: Int): Float =
    soundReverbSends.getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1)) { 0f }.coerceIn(0f, 1f)

/** Per-drum delay send 0..1. */
fun BeatPattern.soundDelaySend(sound: Int): Float =
    soundDelaySends.getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1)) { 0f }.coerceIn(0f, 1f)

/** Returns a copy with one drum's pan changed (-1..1). */
fun BeatPattern.withSoundPan(sound: Int, pan: Float): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    return copy(
        soundPans = List(BEAT_SOUNDS) { i ->
            if (i == sound) pan.coerceIn(-1f, 1f) else soundPan(i)
        },
    )
}

/** Returns a copy with one drum's reverb send changed (0..1). */
fun BeatPattern.withSoundReverbSend(sound: Int, send: Float): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    return copy(
        soundReverbSends = List(BEAT_SOUNDS) { i ->
            if (i == sound) send.coerceIn(0f, 1f) else soundReverbSend(i)
        },
    )
}

/** Returns a copy with one drum's delay send changed (0..1). */
fun BeatPattern.withSoundDelaySend(sound: Int, send: Float): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    return copy(
        soundDelaySends = List(BEAT_SOUNDS) { i ->
            if (i == sound) send.coerceIn(0f, 1f) else soundDelaySend(i)
        },
    )
}

const val SOUND_BUS_FOLLOW = ""
const val SOUND_BUS_MASTER = "__master__"

/** Raw per-drum output route: "" follows the Beat strip, __master__ = direct Master, else a bus id. */
fun BeatPattern.soundBusRoute(sound: Int): String =
    soundBusIds.getOrNull(sound).orEmpty()

/** Returns a copy with one drum's output route changed ("" follow, __master__, or bus id). */
fun BeatPattern.withSoundBusRoute(sound: Int, route: String): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS) return this
    val clean = if (route == SOUND_BUS_MASTER) SOUND_BUS_MASTER else route.trim()
    return copy(
        soundBusIds = List(BEAT_SOUNDS) { i ->
            if (i == sound) clean else soundBusRoute(i)
        },
    )
}

/** Velocity of one pad in [pattern] (0 = A, 1 = B); 0 = off, >= 0.85 = accent. */
fun BeatPattern.velocityAt(sound: Int, step: Int, pattern: Int = 0): Float =
    stepsFor(pattern).getOrElse(sound.coerceIn(0, BEAT_SOUNDS - 1) * BEAT_MAX_STEPS +
        step.coerceIn(0, BEAT_MAX_STEPS - 1)) { 0f }

/** Returns a copy with one step of [pattern] changed (clamped to 0..1). */
fun BeatPattern.withStep(
    sound: Int,
    step: Int,
    velocity: Float,
    pattern: Int = 0,
): BeatPattern {
    if (sound !in 0 until BEAT_SOUNDS || step !in 0 until BEAT_MAX_STEPS) return this
    val index = sound * BEAT_MAX_STEPS + step
    val list = stepsFor(pattern).toMutableList()
    while (list.size < BEAT_SOUNDS * BEAT_MAX_STEPS) list.add(0f)
    list[index] = velocity.coerceIn(0f, 1f)
    return if (pattern == 1) copy(altSteps = list) else copy(steps = list)
}

/** Pattern index (0 = A, 1 = B) for chain [slot]. */
fun BeatPattern.chainSlot(slot: Int): Int = chain.getOrElse(slot) { 0 }.coerceIn(0, 1)

/** Returns a copy with a new chain (1..8 slots, each clamped to A/B). */
fun BeatPattern.withChain(slots: List<Int>): BeatPattern {
    val cleaned = slots.take(8).map { it.coerceIn(0, 1) }
    return copy(chain = cleaned.ifEmpty { listOf(0) })
}

/** Returns a copy with one chain slot switched to [pattern] (0 = A, 1 = B). */
fun BeatPattern.withChainSlot(slot: Int, pattern: Int): BeatPattern {
    if (slot !in 0 until 8) return this
    val slots = chain.toMutableList()
    while (slots.size <= slot) slots.add(slots.lastOrNull() ?: 0)
    slots[slot] = pattern.coerceIn(0, 1)
    return withChain(slots)
}

/** Length of one beat loop in ms at [bpm] for a pattern of [bars] bars in the given meter. */
fun beatPatternMs(bpm: Int, bars: Int, numerator: Int = 4, denominator: Int = 4): Long =
    beatStepsFor(bars, numerator, denominator) * 15_000L / bpm.coerceIn(40, 240)

/** Noise gate threshold range in dBFS (-80..0). */
const val GATE_MIN_DB = -80f
const val GATE_MAX_DB = 0f
const val GATE_DEFAULT_THRESHOLD_DB = -45f
/** Attenuation applied when the gate is closed (-80..0 dB). */
const val GATE_DEFAULT_RANGE_DB = -40f
const val GATE_ATTACK_MIN_MS = 0.5f
const val GATE_ATTACK_MAX_MS = 50f
const val GATE_DEFAULT_ATTACK_MS = 2f
const val GATE_HOLD_MIN_MS = 0f
const val GATE_HOLD_MAX_MS = 500f
const val GATE_DEFAULT_HOLD_MS = 0f
const val GATE_RELEASE_MIN_MS = 20f
const val GATE_RELEASE_MAX_MS = 1000f
const val GATE_DEFAULT_RELEASE_MS = 120f
const val COMP_ATTACK_MIN_MS = 0.5f
const val COMP_ATTACK_MAX_MS = 100f
const val COMP_ATTACK_DEFAULT_MS = 10f
const val COMP_RELEASE_MIN_MS = 20f
const val COMP_RELEASE_MAX_MS = 1000f
const val COMP_RELEASE_DEFAULT_MS = 140f
const val COMP_KNEE_MAX_DB = 24f
const val COMP_KNEE_DEFAULT_DB = 0f
const val COMP_MAKEUP_MAX_DB = 24f
const val COMP_MAKEUP_DEFAULT_DB = 0f

@JsonClass(generateAdapter = false)
data class Track(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val volume: Float = 1.0f,
    val pan: Float = 0.0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    /** Per-track 3-band EQ gains in dB (-12..+12), default flat. */
    val eqLowDb: Float = 0.0f,
    val eqMidDb: Float = 0.0f,
    val eqHighDb: Float = 0.0f,
    /** Post-fader send into the shared reverb bus (0..1). */
    val reverbSend: Float = 0f,
    /** Post-fader send into the shared ping-pong delay bus (0..1). */
    val delaySend: Float = 0f,
    /** Per-track compressor insert (pre-fader, no makeup gain). */
    val compEnabled: Boolean = false,
    val compThresholdDb: Float = -18f,
    val compRatio: Float = 4f,
    val compAttackMs: Float = COMP_ATTACK_DEFAULT_MS,
    val compReleaseMs: Float = COMP_RELEASE_DEFAULT_MS,
    val compKneeDb: Float = COMP_KNEE_DEFAULT_DB,
    val compMakeupDb: Float = COMP_MAKEUP_DEFAULT_DB,
    /** When frozen, playback/export uses the rendered mixdown instead of the live chain. */
    val frozen: Boolean = false,
    /** Project-relative path of the frozen mixdown WAV, when frozen. */
    val frozenFile: String? = null,
    val clips: List<Clip> = emptyList(),
    /** Alternate takes kept for comping; not played directly (comp clips reference their files). */
    val takes: List<Take> = emptyList(),
    /** Fader-ride volume automation over time; empty = fixed fader. */
    val automation: List<AutomationPoint> = emptyList(),
    /** Pre-compressor de-esser amount (0 = bypass, 1 = full sibilance taming). */
    val deEssAmount: Float = 0f,
    /** Per-track noise gate insert (pre de-esser/compressor). */
    val gateEnabled: Boolean = false,
    val gateThresholdDb: Float = GATE_DEFAULT_THRESHOLD_DB,
    val gateRangeDb: Float = GATE_DEFAULT_RANGE_DB,
    val gateAttackMs: Float = GATE_DEFAULT_ATTACK_MS,
    val gateHoldMs: Float = GATE_DEFAULT_HOLD_MS,
    val gateReleaseMs: Float = GATE_DEFAULT_RELEASE_MS,
    /** Submix bus id this track feeds (null = straight to Master). */
    val busId: String? = null,
    /** Pan automation (-1..1); empty = the Pan knob value. */
    val panAutomation: List<AutomationPoint> = emptyList(),
    /** Reverb-send automation (0..1); empty = the Send knob value. */
    val reverbAutomation: List<AutomationPoint> = emptyList(),
    /** Delay-send automation (0..1); empty = the Send knob value. */
    val delayAutomation: List<AutomationPoint> = emptyList(),
)

/** One breakpoint on a track's volume automation lane. */
@JsonClass(generateAdapter = false)
data class AutomationPoint(
    /** Time from the project start in milliseconds. */
    val timeMs: Long,
    /** Linear gain multiplier at this point (0 = silence, 1 = fader level, up to 1.5). */
    val gain: Float,
)

/** One alternate recording kept on a track for comping. */
@JsonClass(generateAdapter = false)
data class Take(
    val id: String,
    /** Path relative to the project directory, e.g. "clips/<id>.wav". */
    val file: String,
    /** Where this take begins on the timeline in milliseconds. */
    val startMs: Long = 0L,
    val durationMs: Long,
    /** Trim: ms into the source WAV where this take starts playing. */
    val sourceOffsetMs: Long = 0L,
    /** Full length of the source WAV in ms; 0 for legacy takes. */
    val sourceDurationMs: Long = 0L,
)

@JsonClass(generateAdapter = false)
data class Clip(
    val id: String,
    /** Path relative to the project directory, e.g. "clips/<id>.wav". */
    val file: String,
    /** Position on the project timeline in milliseconds. */
    val startMs: Long = 0L,
    val durationMs: Long,
    /** Trim: ms into the source WAV where this clip starts playing. */
    val sourceOffsetMs: Long = 0L,
    /** Full length of the source WAV in ms; 0 for legacy clips (not extendable). */
    val sourceDurationMs: Long = 0L,
    /** Fade-in length at the head of the clip in milliseconds (0 = off). */
    val fadeInMs: Long = 0L,
    /** Fade-out length at the tail of the clip in milliseconds (0 = off). */
    val fadeOutMs: Long = 0L,
    /** Clips sharing a non-null group id move together when dragged. */
    val groupId: String? = null,
    /** Clip gain in dB, applied before track processing (-24..+12). */
    val gainDb: Float = 0f,
    /** Tape-style speed 0.5..2.0: changes length and pitch together. */
    val speed: Float = 1f,
    /** Independent pitch shift in semitones (-12..+12); duration stays fixed. */
    val pitchSemitones: Float = 0f,
    /** Pitch-preserved time stretch 0.5..2.0 (length multiplier, 1 = off). */
    val stretch: Float = 1f,
    /** When true the clip stays in place but is silent in playback/export. */
    val muted: Boolean = false,
    /** Fade envelope shape: 0 = linear, 1 = smooth S-curve. */
    val fadeShape: Int = CLIP_FADE_LINEAR,
)

const val CLIP_FADE_LINEAR = 0
const val CLIP_FADE_SMOOTH = 1

const val CLIP_GAIN_MIN_DB = -24f
const val CLIP_GAIN_MAX_DB = 12f

/** Peak target used by clip normalize, in dBFS. */
const val CLIP_NORMALIZE_TARGET_DB = -1f

const val CLIP_STRETCH_MIN = 0.5f
const val CLIP_STRETCH_MAX = 2f
const val CLIP_STRETCH_STEP = 0.05f

/** Time stretch clamped to what the engine can render. */
fun Clip.safeStretch(): Float = stretch.coerceIn(CLIP_STRETCH_MIN, CLIP_STRETCH_MAX)

/** Result of measuring a clip's peak and computing a normalize gain. */
data class ClipNormalize(val gainDb: Float, val peakDb: Float, val capped: Boolean)

/**
 * Computes the clip gain that brings [peakLinear] (0..1 = full scale) to
 * [CLIP_NORMALIZE_TARGET_DB], rounded to 0.1 dB and clamped to clip gain
 * limits. Returns null for silence or invalid peaks.
 */
fun normalizeClipGain(peakLinear: Float): ClipNormalize? {
    if (!peakLinear.isFinite() || peakLinear <= 0.000001f) return null
    val peakDb = (20.0 * kotlin.math.log10(peakLinear.toDouble())).toFloat()
    val raw = CLIP_NORMALIZE_TARGET_DB - peakDb
    val clamped = raw.coerceIn(CLIP_GAIN_MIN_DB, CLIP_GAIN_MAX_DB)
    val gainDb = kotlin.math.round(clamped * 10f) / 10f
    return ClipNormalize(gainDb, peakDb, raw != clamped)
}

/** Longest fade a clip can carry on each side: half its duration, capped at 2 s. */
fun Clip.maxFadeMs(): Long = (durationMs / 2L).coerceIn(0L, 2000L)

/** Fade-in clamped to what the clip can actually render. */
fun Clip.safeFadeShape(): Int = fadeShape.coerceIn(CLIP_FADE_LINEAR, CLIP_FADE_SMOOTH)

fun Clip.safeFadeInMs(): Long = fadeInMs.coerceIn(0L, maxFadeMs())

/** Fade-out clamped to what the clip can actually render. */
fun Clip.safeFadeOutMs(): Long = fadeOutMs.coerceIn(0L, maxFadeMs())

/** Full source length of a clip; legacy clips only know offset + current duration. */
fun Clip.sourceLengthMs(): Long =
    if (sourceDurationMs > 0L) sourceDurationMs else sourceOffsetMs + durationMs

/** Source offset actually used for playback (never negative). */
fun Clip.safeSourceOffsetMs(): Long = sourceOffsetMs.coerceIn(0L, (sourceLengthMs() - 1L).coerceAtLeast(0L))

/** End of the last clip on the timeline; 0 for an empty project. */
fun Project.totalDurationMs(): Long =
    tracks.flatMap { it.clips }.maxOfOrNull { it.startMs + it.durationMs } ?: 0L


/** Sorted, de-duplicated automation lane; at equal times the later entry wins. */
fun List<AutomationPoint>.normalizedAutomation(
    minValue: Float = 0f,
    maxValue: Float = 1.5f,
): List<AutomationPoint> {
    val out = ArrayList<AutomationPoint>(size)
    for (point in filter { it.timeMs >= 0L }.sortedBy { it.timeMs }) {
        val clamped = AutomationPoint(point.timeMs, point.gain.coerceIn(minValue, maxValue))
        if (out.isNotEmpty() && out.last().timeMs == clamped.timeMs) {
            out[out.lastIndex] = clamped
        } else {
            out.add(clamped)
        }
    }
    return out
}

/**
 * Envelope gain at [timeMs]: linear between points, held flat before the first
 * and after the last point, unity when the lane is empty. Assumes sorted input.
 */
fun List<AutomationPoint>.automationGainAt(timeMs: Long): Float =
    automationValueAt(timeMs, 1f)

/**
 * Envelope value at [timeMs] using [defaultValue] when the lane is empty.
 * Linear between points, held flat before the first and after the last point.
 */
fun List<AutomationPoint>.automationValueAt(timeMs: Long, defaultValue: Float): Float {
    if (isEmpty()) return defaultValue
    if (timeMs <= first().timeMs) return first().gain
    if (timeMs >= last().timeMs) return last().gain
    var lo = 0
    var hi = size - 1
    while (hi - lo > 1) {
        val mid = (lo + hi) / 2
        if (this[mid].timeMs <= timeMs) lo = mid else hi = mid
    }
    val a = this[lo]
    val b = this[hi]
    val span = b.timeMs - a.timeMs
    if (span <= 0L) return b.gain
    val t = (timeMs - a.timeMs).toFloat() / span.toFloat()
    return a.gain + (b.gain - a.gain) * t
}

/** Last automation point time across the master lane, tracks and all lanes, or 0 when none. */
fun Project.automationEndMs(): Long {
    val trackMax = tracks.maxOfOrNull { track ->
        listOf(
            track.automation,
            track.panAutomation,
            track.reverbAutomation,
            track.delayAutomation,
        ).maxOfOrNull { lane -> lane.maxOfOrNull { it.timeMs } ?: 0L } ?: 0L
    } ?: 0L
    val masterMax = masterAutomation.maxOfOrNull { it.timeMs } ?: 0L
    val busMax = buses.maxOfOrNull { bus ->
        listOf(
            bus.automation,
            bus.panAutomation,
            bus.reverbAutomation,
            bus.delayAutomation,
        ).maxOfOrNull { lane -> lane.maxOfOrNull { it.timeMs } ?: 0L } ?: 0L
    } ?: 0L
    return maxOf(trackMax, masterMax, busMax)
}
