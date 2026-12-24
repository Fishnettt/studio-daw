package com.studio.data.model

import com.squareup.moshi.JsonClass

// Local JSON schema for a project. Moshi reflection adapter is used
// (generateAdapter = false) to keep the build free of annotation processors;
// the files are tiny, so the reflection cost is irrelevant.
// Per-track volume/pan/mute/solo and clip startMs are persisted from P1/P2 so
// the on-disk schema does not have to change between phases.
const val MAX_TRACKS = 8

@JsonClass(generateAdapter = false)
data class Project(
    val id: String,
    val name: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val bpm: Int = 120,
    /** Linear master gain, 0..1 on the mixer master fader. */
    val masterVolume: Float = 1.0f,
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
)

/** End of the last clip on the timeline; 0 for an empty project. */
fun Project.totalDurationMs(): Long =
    tracks.flatMap { it.clips }.maxOfOrNull { it.startMs + it.durationMs } ?: 0L
