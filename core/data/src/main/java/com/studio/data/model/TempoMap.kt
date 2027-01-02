package com.studio.data.model

import com.squareup.moshi.JsonClass

import kotlin.math.floor
import kotlin.math.roundToLong

const val MIN_BPM = 40
const val MAX_BPM = 240
const val MAX_TEMPO_CHANGES = 64

/** A tempo change that takes effect at the start of [bar] (1-based, >= 2). */
@JsonClass(generateAdapter = false)
data class TempoChange(
    val bar: Int = 2,
    val bpm: Int = 120,
)

/** Musical position resolved through the tempo map. */
data class BarBeat(
    val bar: Long,
    /** Denominator beat within the bar, 1-based. */
    val beat: Int,
    val bpm: Int,
)

private data class TempoSegment(
    val change: TempoChange,
    val startBar: Int,
    val startMs: Double,
    /** Absolute denominator-beat index at the start of this segment. */
    val startBeat: Long,
)

/**
 * Effective tempo map for the project: bar 1 always uses [Project.bpm] and
 * [Project.timeSignature], then each stored change (sorted, bar >= 2) starts a
 * new BPM segment. Consecutive changes at the same bar keep the last one, and
 * redundant changes repeating the previous BPM are dropped.
 */
fun Project.tempoMap(): List<TempoChange> = buildTempoMap(bpm, tempoChanges)

/** Builds the effective map from a base BPM at bar 1 and later changes. */
fun buildTempoMap(baseBpm: Int, changes: List<TempoChange>): List<TempoChange> {
    val result = ArrayList<TempoChange>()
    val first = TempoChange(bar = 1, bpm = baseBpm.coerceIn(MIN_BPM, MAX_BPM))
    result.add(first)
    val sorted = changes
        .filter { it.bar >= 2 }
        .map { it.copy(bar = it.bar.coerceAtMost(9999), bpm = it.bpm.coerceIn(MIN_BPM, MAX_BPM)) }
        .sortedBy { it.bar }
    for (change in sorted) {
        if (result.isNotEmpty() && result.last().bar == change.bar) {
            result[result.lastIndex] = change
        } else {
            result.add(change)
        }
    }
    val compact = ArrayList<TempoChange>(result.size)
    for (change in result) {
        if (compact.isNotEmpty() && compact.last().bpm == change.bpm && change.bar != 1) continue
        if (compact.isNotEmpty() && compact.last().bar == change.bar) {
            compact[compact.lastIndex] = change
        } else {
            compact.add(change)
        }
    }
    return compact
}

/** Duration of a [bars]-bar beat pattern starting at bar 1, following the tempo map. */
fun List<TempoChange>.beatPatternMs(
    bars: Int,
    numerator: Int = 4,
    denominator: Int = 4,
): Long {
    val safeBars = bars.coerceAtLeast(1)
    return barStartMs(1 + safeBars, numerator, denominator)
}

/** Effective stored changes (bar >= 2) after sorting, clamping and removing no-ops. */
fun normalizeTempoChanges(baseBpm: Int, changes: List<TempoChange>): List<TempoChange> =
    buildTempoMap(baseBpm, changes).drop(1)

/** Absolute 16th-step position at [ms] (fractional), following tempo segments. */
fun List<TempoChange>.stepAtMs(
    ms: Long,
    numerator: Int = 4,
    denominator: Int = 4,
): Double {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val safeMs = ms.coerceAtLeast(0L).toDouble()
    val segs = segments(num, den)
    var seg = segs.first()
    for (candidate in segs) {
        if (candidate.startMs <= safeMs + 1e-6) seg = candidate else break
    }
    val startStep = seg.startBeat.toDouble() * 16.0 / den
    val stepMs = 60_000.0 / seg.change.bpm.coerceIn(MIN_BPM, MAX_BPM) / 4.0
    return (startStep + (safeMs - seg.startMs).coerceAtLeast(0.0) / stepMs).coerceAtLeast(0.0)
}

/** Tempo change active at the start of [bar] (1-based). */
fun List<TempoChange>.tempoAtBar(bar: Int): TempoChange {
    var active = firstOrNull() ?: TempoChange(1, 120)
    for (change in this) {
        if (change.bar <= bar) active = change else break
    }
    return active
}

private fun quarterMsPerBar(bpm: Int, numerator: Int, denominator: Int): Double {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val quarterBeatsPerBar = num * 4.0 / den
    return (60_000.0 / bpm.coerceIn(MIN_BPM, MAX_BPM)) * quarterBeatsPerBar
}

private fun beatMs(bpm: Int, denominator: Int): Double =
    (60_000.0 / bpm.coerceIn(MIN_BPM, MAX_BPM)) * (if (denominator == 8) 0.5 else 1.0)

private fun List<TempoChange>.segments(numerator: Int, denominator: Int): List<TempoSegment> {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val map = normalizedTempoMapOrSelf()
    val result = ArrayList<TempoSegment>(map.size)
    var currentBar = 1
    var currentMs = 0.0
    var currentBeat = 0L
    var currentBpm = map.first().bpm
    for ((index, change) in map.withIndex()) {
        if (index > 0) {
            val bars = (change.bar - currentBar).coerceAtLeast(0)
            currentMs += bars * quarterMsPerBar(currentBpm, num, den)
            currentBeat += bars.toLong() * num
            currentBar = change.bar
            currentBpm = change.bpm
        }
        result.add(TempoSegment(change, currentBar, currentMs, currentBeat))
    }
    return result
}

private fun List<TempoChange>.normalizedTempoMapOrSelf(): List<TempoChange> {
    if (isEmpty()) return listOf(TempoChange(1, 120))
    val baseBpm = first().bpm
    val changes = if (first().bar == 1) drop(1) else this
    return buildTempoMap(baseBpm, changes)
}

/** Start time in ms of [bar] (1-based; bar <= 1 returns 0). */
fun List<TempoChange>.barStartMs(bar: Int, numerator: Int = 4, denominator: Int = 4): Long {
    if (bar <= 1) return 0L
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val segs = segments(num, den)
    var idx = 0
    for (i in segs.indices) {
        val nextBar = segs.getOrNull(i + 1)?.startBar ?: Int.MAX_VALUE
        if (bar < nextBar) {
            idx = i
            break
        }
        idx = i
    }
    val seg = segs[idx]
    return (seg.startMs + (bar - seg.startBar) * quarterMsPerBar(seg.change.bpm, num, den)).roundToLong()
}

/** Time in ms of a denominator beat inside [bar] (1-based bar and beat). */
fun List<TempoChange>.beatToMs(
    bar: Int,
    beat: Int = 1,
    numerator: Int = 4,
    denominator: Int = 4,
): Long {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val safeBar = bar.coerceAtLeast(1)
    val segs = segments(num, den)
    var idx = 0
    for (i in segs.indices) {
        if (segs[i].startBar <= safeBar) idx = i else break
    }
    val seg = segs[idx]
    val barsInto = (safeBar - seg.startBar).coerceAtLeast(0)
    return (seg.startMs +
        barsInto * quarterMsPerBar(seg.change.bpm, num, den) +
        (beat - 1) * beatMs(seg.change.bpm, den)).roundToLong()
}

/** Bar/beat and active BPM at an absolute timeline time in ms. */
fun List<TempoChange>.msToBarBeat(ms: Long, numerator: Int = 4, denominator: Int = 4): BarBeat {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val segs = segments(num, den)
    if (ms <= 0L) {
        val first = segs.first()
        return BarBeat(1, 1, first.change.bpm)
    }
    var seg = segs.first()
    for (candidate in segs) {
        if (candidate.startMs <= ms.toDouble() + 1e-6) seg = candidate else break
    }
    val elapsed = (ms - seg.startMs).coerceAtLeast(0.0)
    val beatsRaw = elapsed / beatMs(seg.change.bpm, den)
    val barsElapsed = floor(beatsRaw / num).toLong()
    val beatIndex = floor(beatsRaw - barsElapsed * num).toInt().coerceIn(0, num - 1)
    return BarBeat(seg.startBar + barsElapsed, beatIndex + 1, seg.change.bpm)
}

/** BPM active at [ms]. */
fun List<TempoChange>.bpmAtMs(ms: Long, numerator: Int = 4, denominator: Int = 4): Int =
    msToBarBeat(ms, numerator, denominator).bpm

/**
 * Snaps [ms] to the nearest denominator-beat boundary on the tempo map
 * (quarter notes for x/4, eighth notes for x/8).
 */
fun List<TempoChange>.snapToBeatMs(ms: Long, numerator: Int = 4, denominator: Int = 4): Long {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val segs = segments(num, den)
    val safeMs = ms.coerceAtLeast(0L)
    var seg = segs.first()
    for (candidate in segs) {
        if (candidate.startMs <= safeMs.toDouble() + 1e-6) seg = candidate else break
    }
    val indexRaw = seg.startBeat.toDouble() +
        (safeMs - seg.startMs).coerceAtLeast(0.0) / beatMs(seg.change.bpm, den)
    val targetBeat = indexRaw.roundToLong().coerceAtLeast(0L)
    for (i in segs.indices) {
        val s = segs[i]
        val nextBeat = segs.getOrNull(i + 1)?.startBeat ?: Long.MAX_VALUE
        if (targetBeat < nextBeat) {
            return (s.startMs + (targetBeat - s.startBeat) * beatMs(s.change.bpm, den)).roundToLong()
        }
    }
    val last = segs.last()
    return (last.startMs + (targetBeat - last.startBeat) * beatMs(last.change.bpm, den)).roundToLong()
}

/** Grid resolutions for aligning clips to the musical timeline. */
enum class QuantizeGrid(
    val label: String,
    val description: String,
    val isBar: Boolean,
    val beatFraction: Double,
) {
    BAR("BAR", "bar", true, 1.0),
    BEAT("BEAT", "beat", false, 1.0),
    HALF("1/2", "half beat", false, 0.5),
    QUARTER("1/4", "quarter beat", false, 0.25),
}

/**
 * Snaps [ms] to the nearest grid line on the tempo map. BAR uses whole bars;
 * BEAT/HALF/QUARTER divide the denominator beat (quarter notes in x/4,
 * eighth notes in x/8). Grid lines are anchored at the project start.
 */
fun List<TempoChange>.snapToGridMs(
    ms: Long,
    grid: QuantizeGrid,
    numerator: Int = 4,
    denominator: Int = 4,
): Long {
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val unit = if (grid.isBar) num.toDouble() else grid.beatFraction
    val segs = segments(num, den)
    val safeMs = ms.coerceAtLeast(0L)
    var seg = segs.first()
    for (candidate in segs) {
        if (candidate.startMs <= safeMs.toDouble() + 1e-6) seg = candidate else break
    }
    val beatPos = seg.startBeat.toDouble() +
        (safeMs - seg.startMs).coerceAtLeast(0.0) / beatMs(seg.change.bpm, den)
    val targetBeat = (beatPos / unit).roundToLong().coerceAtLeast(0L) * unit
    for (i in segs.indices) {
        val s = segs[i]
        val nextBeat = segs.getOrNull(i + 1)?.startBeat ?: Long.MAX_VALUE
        if (targetBeat < nextBeat.toDouble()) {
            return (s.startMs + (targetBeat - s.startBeat.toDouble()) * beatMs(s.change.bpm, den))
                .roundToLong()
        }
    }
    val last = segs.last()
    return (last.startMs + (targetBeat - last.startBeat.toDouble()) * beatMs(last.change.bpm, den))
        .roundToLong()
}

/** Formats a musical position as "bar.beat" (beat 1-based). */
fun List<TempoChange>.formatBarBeat(ms: Long, numerator: Int = 4, denominator: Int = 4): String {
    val pos = msToBarBeat(ms, numerator, denominator)
    return pos.bar.toString() + "." + pos.beat
}
