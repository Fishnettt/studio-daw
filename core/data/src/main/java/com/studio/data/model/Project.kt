package com.studio.data.model

import com.squareup.moshi.JsonClass

// Local JSON schema for a project. Moshi reflection adapter is used
// (generateAdapter = false) to keep the build free of annotation processors;
// the files are tiny, so the reflection cost is irrelevant.
// Per-track volume/pan/mute/solo and clip startMs are persisted from P1/P2 so
// the on-disk schema does not have to change between phases.
const val MAX_TRACKS = 16

@JsonClass(generateAdapter = false)
data class Project(
    val id: String,
    val name: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val bpm: Int = 120,
    /** Linear master gain, 0..1 on the mixer master fader. */
    val masterVolume: Float = 1.0f,
    /** UI workspace preferences kept with the project (grid snap, click track). */
    val snapEnabled: Boolean = true,
    val metronomeEnabled: Boolean = false,
    /** Master brickwall limiter on the output bus (default on). */
    val limiterEnabled: Boolean = true,
    /** Count-in bars before recording starts (0 = off). */
    val countInBars: Int = 0,
    /** Manual record calibration added to the measured latency, in ms (-100..100). */
    val recordOffsetMs: Int = 0,
    val tracks: List<Track> = emptyList(),
)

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
    /** When frozen, playback/export uses the rendered mixdown instead of the live chain. */
    val frozen: Boolean = false,
    /** Project-relative path of the frozen mixdown WAV, when frozen. */
    val frozenFile: String? = null,
    val clips: List<Clip> = emptyList(),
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
)

/** Longest fade a clip can carry on each side: half its duration, capped at 2 s. */
fun Clip.maxFadeMs(): Long = (durationMs / 2L).coerceIn(0L, 2000L)

/** Fade-in clamped to what the clip can actually render. */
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
