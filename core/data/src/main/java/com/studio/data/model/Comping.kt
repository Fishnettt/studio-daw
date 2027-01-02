package com.studio.data.model

import java.util.UUID

/** One time slice of a comp: which take plays from startMs to endMs. */
data class CompSegment(
    val startMs: Long,
    val endMs: Long,
    val takeId: String,
)

private const val MIN_TAKE_OVERLAP_MS = 50L
private const val MIN_TAIL_MS = 40L
private const val MIN_COMP_CLIP_MS = 20L
private const val MIN_SPLIT_MS = 50L

private fun overlapMs(clip: Clip, startMs: Long, endMs: Long): Long {
    val clipEnd = clip.startMs + clip.durationMs
    return minOf(clipEnd, endMs) - maxOf(clip.startMs, startMs)
}

private fun Take.sameAudio(other: Take): Boolean =
    file == other.file && startMs == other.startMs && durationMs == other.durationMs &&
        sourceOffsetMs == other.sourceOffsetMs

private fun uniqueTakeId(existing: List<Take>, base: String): String {
    if (existing.none { it.id == base }) return base
    var n = 2
    while (existing.any { it.id == base + "-" + n }) n++
    return base + "-" + n
}

/**
 * Punch-in onto a track that already has audio: records [newClip] as the
 * audible punch, moves every overlapped clip into [Track.takes] as an alternate
 * take, and keeps trimmed tails of the old audio outside the punch range
 * (for clips with tape speed/pitch effects the whole clip moves to takes).
 * With no overlap this is just a normal overdub (clip appended).
 */
fun Track.withPunchTake(newClip: Clip): Track {
    val rangeStart = newClip.startMs
    val rangeEnd = newClip.startMs + newClip.durationMs
    val overlapping = clips.filter { overlapMs(it, rangeStart, rangeEnd) >= MIN_TAKE_OVERLAP_MS }
    if (overlapping.isEmpty()) return copy(clips = clips + newClip)
    val existingTakes = takes.toMutableList()
    val remaining = clips.filterNot { c -> overlapping.any { it.id == c.id } }.toMutableList()
    for (c in overlapping) {
        val cEnd = c.startMs + c.durationMs
        val take = Take(
            id = uniqueTakeId(existingTakes, c.id),
            file = c.file,
            startMs = c.startMs,
            durationMs = c.durationMs,
            sourceOffsetMs = c.sourceOffsetMs,
            sourceDurationMs = c.sourceDurationMs,
        )
        if (existingTakes.none { it.sameAudio(take) }) existingTakes += take
        if (c.speed == 1f && c.pitchSemitones == 0f && c.stretch == 1f) {
            if (c.startMs < rangeStart) {
                val leftEnd = minOf(cEnd, rangeStart)
                val d = leftEnd - c.startMs
                if (d >= MIN_TAIL_MS) {
                    remaining += c.copy(
                        id = c.id + "-left-" + rangeStart,
                        durationMs = d,
                        fadeOutMs = 0L,
                    )
                }
            }
            if (cEnd > rangeEnd) {
                val rightStart = maxOf(c.startMs, rangeEnd)
                val d = cEnd - rightStart
                if (d >= MIN_TAIL_MS) {
                    remaining += c.copy(
                        id = c.id + "-right-" + rangeEnd,
                        startMs = rightStart,
                        durationMs = d,
                        sourceOffsetMs = c.sourceOffsetMs + (rightStart - c.startMs),
                        fadeInMs = 0L,
                    )
                }
            }
        }
    }
    val newTake = Take(
        id = uniqueTakeId(existingTakes, newClip.id),
        file = newClip.file,
        startMs = newClip.startMs,
        durationMs = newClip.durationMs,
        sourceOffsetMs = newClip.sourceOffsetMs,
        sourceDurationMs = newClip.sourceDurationMs,
    )
    if (existingTakes.none { it.sameAudio(newTake) }) existingTakes += newTake
    return copy(
        clips = (remaining + newClip).sortedWith(compareBy({ it.startMs }, { it.id })),
        takes = existingTakes,
    )
}

/** Timeline span covered by any take (start to end), or null when there are none. */
fun compRangeMs(takes: List<Take>): Pair<Long, Long>? {
    if (takes.isEmpty()) return null
    val start = takes.minOf { it.startMs }
    val end = takes.maxOf { it.startMs + it.durationMs }
    return if (end > start) start to end else null
}

private fun mergeCompSegments(input: List<CompSegment>): List<CompSegment> {
    val out = mutableListOf<CompSegment>()
    for (seg in input.sortedWith(compareBy({ it.startMs }, { it.endMs }))) {
        if (seg.endMs <= seg.startMs) continue
        val last = out.lastOrNull()
        if (last != null && seg.startMs < last.endMs) {
            if (last.takeId == seg.takeId) {
                out[out.lastIndex] = last.copy(endMs = maxOf(last.endMs, seg.endMs))
            } else if (seg.endMs > last.endMs) {
                out += seg.copy(startMs = last.endMs)
            }
            continue
        }
        if (last != null && last.takeId == seg.takeId && seg.startMs == last.endMs) {
            out[out.lastIndex] = last.copy(endMs = seg.endMs)
        } else {
            out += seg
        }
    }
    return out
}

private fun defaultComp(takes: List<Take>, start: Long, end: Long): List<CompSegment> =
    listOf(CompSegment(start, end, takes.last().id))

/**
 * Starting comp map for a track: follows the currently active clips that
 * reference take files (so re-opening the editor shows what plays now), and
 * falls back to one segment using the newest take.
 */
fun initialCompSegments(track: Track, takes: List<Take> = track.takes): List<CompSegment> {
    val range = compRangeMs(takes) ?: return emptyList()
    val (rangeStart, rangeEnd) = range
    val takeFiles = takes.map { it.file }.toSet()
    val sourceClips = track.clips
        .filter { it.file in takeFiles && overlapMs(it, rangeStart, rangeEnd) >= 1L }
        .sortedWith(compareBy({ it.startMs }, { it.id }))
    val candidates = mutableListOf<CompSegment>()
    for (c in sourceClips) {
        val a = maxOf(c.startMs, rangeStart)
        val b = minOf(c.startMs + c.durationMs, rangeEnd)
        if (b <= a) continue
        val take = takes.firstOrNull {
            it.file == c.file && it.startMs <= a && it.startMs + it.durationMs >= b
        } ?: return defaultComp(takes, rangeStart, rangeEnd)
        if (candidates.isNotEmpty() && candidates.last().endMs > a) {
            return defaultComp(takes, rangeStart, rangeEnd)
        }
        candidates += CompSegment(a, b, take.id)
    }
    if (candidates.isEmpty()) return defaultComp(takes, rangeStart, rangeEnd)
    var cursor = rangeStart
    for (seg in candidates) {
        if (seg.startMs > cursor) return defaultComp(takes, rangeStart, rangeEnd)
        cursor = seg.endMs
    }
    if (cursor < rangeEnd) return defaultComp(takes, rangeStart, rangeEnd)
    return mergeCompSegments(candidates)
}

/** Splits the comp segment under [atMs] in two (no-op near edges or outside). */
fun splitCompAt(segments: List<CompSegment>, atMs: Long, minLenMs: Long = MIN_SPLIT_MS): List<CompSegment> {
    val idx = segments.indexOfFirst { atMs > it.startMs && atMs < it.endMs }
    if (idx < 0) return segments
    val seg = segments[idx]
    if (atMs - seg.startMs < minLenMs || seg.endMs - atMs < minLenMs) return segments
    val out = segments.toMutableList()
    out[idx] = seg.copy(endMs = atMs)
    out.add(idx + 1, seg.copy(startMs = atMs))
    return out
}

/**
 * Assigns [takeId] to the comp segment under [atMs] (the last segment when
 * [atMs] sits at the very end). Adjacent segments of the same take merge.
 */
fun assignCompTake(segments: List<CompSegment>, atMs: Long, takeId: String): List<CompSegment> {
    if (segments.isEmpty()) return segments
    var idx = segments.indexOfFirst { atMs >= it.startMs && atMs < it.endMs }
    if (idx < 0 && atMs >= segments.last().endMs) idx = segments.lastIndex
    if (idx < 0) return segments
    val seg = segments[idx]
    if (seg.takeId == takeId) return segments
    val out = segments.toMutableList()
    out[idx] = seg.copy(takeId = takeId)
    return mergeCompSegments(out)
}

/**
 * Materialises the comp: clips inside the comp range that reference take files
 * are replaced by one clip per segment (trimmed to the chosen take's actual
 * audio), other clips are kept, and [takes] stay untouched.
 */
fun applyComp(track: Track, takes: List<Take>, segments: List<CompSegment>): Track {
    if (takes.isEmpty() || segments.isEmpty()) return track
    val rangeStart = segments.minOf { it.startMs }
    val rangeEnd = segments.maxOf { it.endMs }
    if (rangeEnd <= rangeStart) return track
    val takeFiles = takes.map { it.file }.toSet()
    val kept = track.clips.filterNot { c ->
        c.file in takeFiles && overlapMs(c, rangeStart, rangeEnd) >= 1L
    }
    val takeById = takes.associateBy { it.id }
    val compClips = mutableListOf<Clip>()
    for (seg in mergeCompSegments(segments)) {
        val take = takeById[seg.takeId] ?: continue
        val takeStart = take.startMs
        val takeEnd = take.startMs + take.durationMs
        val a = maxOf(seg.startMs, takeStart)
        val b = minOf(seg.endMs, takeEnd)
        if (b - a < MIN_COMP_CLIP_MS) continue
        val srcDur = if (take.sourceDurationMs > 0L) {
            take.sourceDurationMs
        } else {
            take.sourceOffsetMs + take.durationMs
        }
        compClips += Clip(
            id = UUID.randomUUID().toString(),
            file = take.file,
            startMs = a,
            durationMs = b - a,
            sourceOffsetMs = take.sourceOffsetMs + (a - takeStart),
            sourceDurationMs = srcDur,
        )
    }
    return track.copy(
        clips = (kept + compClips).sortedWith(compareBy({ it.startMs }, { it.id })),
    )
}
