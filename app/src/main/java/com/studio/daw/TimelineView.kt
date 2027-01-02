package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.WavFiles
import com.studio.data.model.Clip
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.TempoChange
import com.studio.data.model.Track
import com.studio.data.model.barStartMs
import com.studio.data.model.beatToMs
import com.studio.data.model.bpmAtMs
import com.studio.data.model.buildTempoMap
import com.studio.data.model.normalizeTimeSignature
import com.studio.data.model.safeFadeInMs
import com.studio.data.model.safeFadeOutMs
import com.studio.data.model.safeSourceOffsetMs
import com.studio.data.model.safeStretch
import com.studio.data.model.snapToBeatMs
import com.studio.data.model.sourceLengthMs
import com.studio.design.Accent
import com.studio.design.CardSurface
import com.studio.design.PillButton
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.data.model.Marker
import com.studio.design.TrackColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Points at one clip: which track lane and which clip id. */
data class ClipRef(val trackIndex: Int, val clipId: String)

/** Live drag preview for a clip being moved or trimmed (not yet persisted). */
private data class EditPreview(
    val ref: ClipRef,
    val startMs: Long,
    val durationMs: Long,
    val sourceOffsetMs: Long,
    val deltaMs: Long = 0L,
    val groupId: String? = null,
    val isMove: Boolean = false,
)

internal val RulerHeight = 28.dp
internal val LaneHeight = 78.dp
private val MarkerLaneHeight = 22.dp
internal val HeaderWidth = 134.dp
internal const val MIN_DP_PER_SECOND = 12f
internal const val MAX_DP_PER_SECOND = 240f
private const val MIN_CLIP_MS = 200L
internal fun snapToBeat(
    ms: Long,
    bpm: Int,
    numerator: Int = 4,
    denominator: Int = 4,
): Long = buildTempoMap(bpm, emptyList()).snapToBeatMs(ms, numerator, denominator)

// Arrangement view:
//  - fixed track headers on the left (tap a header for track options, + below),
//  - bar/beat grid ruler + lanes on the right that scroll and pinch-zoom,
//  - clips: tap to select, drag to move, drag the white edge grips to trim,
//  - a live recording lane while a take is running,
//  - a friendly empty-state card when the project has no tracks yet.
@Composable
fun TimelineView(
    tracks: List<Track>,
    bpm: Int,
    timeSigNum: Int = 4,
    timeSigDen: Int = 4,
    tempoChanges: List<TempoChange> = emptyList(),
    durationMs: Long,
    playheadMs: Long,
    dpPerSecond: Float,
    selectedClip: ClipRef?,
    recording: Boolean,
    recordStartMs: Long,
    snapEnabled: Boolean,
    following: Boolean,
    trackPeaks: List<Float> = emptyList(),
    clipFile: (Clip) -> File,
    onZoom: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    onSelectClip: (ClipRef?) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onOpenTrack: (Int) -> Unit,
    onAddTrack: () -> Unit,
    onClipEdited: (ClipRef, Long, Long, Long) -> Unit,
    onEmptyRecord: () -> Unit,
    onEmptyImport: () -> Unit,
    markers: List<Marker> = emptyList(),
    onMarkerClick: (Marker) -> Unit = {},
    simpleMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scrollX = rememberScrollState()
    val scrollY = rememberScrollState()
    val tempoMap = remember(bpm, tempoChanges) { buildTempoMap(bpm, tempoChanges) }
    val playbackMs = playheadMs.coerceAtLeast(0L)
    val ghostEndMs = if (recording) maxOf(playbackMs, recordStartMs) else 0L
    val lengthSeconds = maxOf(20f, maxOf(durationMs, ghostEndMs) / 1000f + 4f)
    var preview by remember { mutableStateOf<EditPreview?>(null) }

    fun baseClip(ref: ClipRef): Clip? =
        tracks.getOrNull(ref.trackIndex)?.clips?.firstOrNull { it.id == ref.clipId }

    fun beginEdit(ref: ClipRef) {
        if (preview?.ref != ref) {
            val clip = baseClip(ref) ?: return
            preview = EditPreview(ref, clip.startMs, clip.durationMs, clip.safeSourceOffsetMs())
        }
    }

    fun applyMoveDelta(ref: ClipRef, deltaMs: Long) {
        val clip = baseClip(ref) ?: return
        var start = clip.startMs + deltaMs
        if (snapEnabled) start = tempoMap.snapToBeatMs(start, timeSigNum, timeSigDen)
        var delta = start - clip.startMs
        if (clip.groupId != null) {
            // Linked clips move together; never let one of them cross zero.
            var minStart = Long.MAX_VALUE
            tracks.forEach { track ->
                track.clips.forEach { c ->
                    if (c.groupId == clip.groupId) minStart = minOf(minStart, c.startMs)
                }
            }
            if (minStart != Long.MAX_VALUE && delta < -minStart) delta = -minStart
        }
        start = clip.startMs + delta
        preview = EditPreview(
            ref = ref,
            startMs = start.coerceAtLeast(0L),
            durationMs = clip.durationMs,
            sourceOffsetMs = clip.safeSourceOffsetMs(),
            deltaMs = delta,
            groupId = clip.groupId,
            isMove = true,
        )
    }

    fun applyTrimLeftDelta(ref: ClipRef, deltaMs: Long) {
        val clip = baseClip(ref) ?: return
        val offset = clip.safeSourceOffsetMs()
        // Source frames consumed per timeline frame (speed and stretch both
        // change how much source a timeline millisecond covers).
        val rate = clip.speed.coerceIn(0.5f, 2f) / clip.safeStretch()
        val minDelta = maxOf(-(offset / rate).toLong(), -clip.startMs)
        val maxDelta = clip.durationMs - MIN_CLIP_MS
        if (maxDelta < minDelta) return
        var delta = deltaMs.coerceIn(minDelta, maxDelta)
        if (snapEnabled) {
            val snappedStart = tempoMap.snapToBeatMs(clip.startMs + delta, timeSigNum, timeSigDen)
            delta = (snappedStart - clip.startMs).coerceIn(minDelta, maxDelta)
        }
        preview = EditPreview(
            ref = ref,
            startMs = clip.startMs + delta,
            durationMs = clip.durationMs - delta,
            sourceOffsetMs = (offset + (delta * rate).roundToLong()).coerceAtLeast(0L),
        )
    }

    fun applyTrimRightDelta(ref: ClipRef, deltaMs: Long) {
        val clip = baseClip(ref) ?: return
        val offset = clip.safeSourceOffsetMs()
        val rate = clip.speed.coerceIn(0.5f, 2f) / clip.safeStretch()
        val available = (clip.sourceLengthMs() - offset).coerceAtLeast(1L)
        val maxDuration = (available / rate).toLong().coerceAtLeast(1L)
        val minDuration = minOf(MIN_CLIP_MS, maxDuration)
        var newDuration = (clip.durationMs + deltaMs).coerceIn(minDuration, maxDuration)
        if (snapEnabled) {
            val snappedEnd = tempoMap.snapToBeatMs(clip.startMs + newDuration, timeSigNum, timeSigDen)
            newDuration = (snappedEnd - clip.startMs).coerceIn(minDuration, maxDuration)
        }
        preview = EditPreview(ref, clip.startMs, newDuration, offset)
    }

    fun finishEdit(commit: Boolean) {
        val edited = preview
        preview = null
        if (!commit || edited == null) return
        val clip = baseClip(edited.ref) ?: return
        if (edited.startMs != clip.startMs ||
            edited.durationMs != clip.durationMs ||
            edited.sourceOffsetMs != clip.safeSourceOffsetMs()
        ) {
            onClipEdited(edited.ref, edited.startMs, edited.durationMs, edited.sourceOffsetMs)
        }
    }

    Row(modifier = modifier) {
        Column(
            modifier = Modifier
                .width(HeaderWidth)
                .fillMaxHeight()
                .verticalScroll(scrollY),
        ) {
            Spacer(
                Modifier
                    .height(RulerHeight)
                    .background(StudioPanelSunken),
            )
            tracks.forEachIndexed { index, track ->
                TrackHeader(
                    track = track,
                    index = index,
                    selected = selectedClip?.trackIndex == index,
                    simpleMode = simpleMode,
                    peak = trackPeaks.getOrElse(index) { 0f },
                    onToggleMute = { onToggleMute(index) },
                    onToggleSolo = { onToggleSolo(index) },
                    onOpen = { onOpenTrack(index) },
                )
            }
            if (recording) {
                RecordingHeader()
            }
            if (tracks.size < MAX_TRACKS) {
                AddTrackRow(onClick = onAddTrack)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$MAX_TRACKS-track limit",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val viewportWidthPx = constraints.maxWidth.toFloat()
                val density = LocalDensity.current
                val pxPerSecond = with(density) { dpPerSecond.dp.toPx() }
                val playheadX = ((playbackMs / 1000f) * pxPerSecond).roundToInt()
                val capHalfPx = with(density) { 8.dp.roundToPx() }
                val playheadOffset by rememberUpdatedState(IntOffset(playheadX - capHalfPx, 0))
                val latestZoom by rememberUpdatedState(dpPerSecond)
                val latestOnZoom by rememberUpdatedState(onZoom)
                val latestOnSeek by rememberUpdatedState(onSeek)
                val latestOnSelect by rememberUpdatedState(onSelectClip)
                val contentWidth = maxOf(maxWidth, (lengthSeconds * dpPerSecond).dp)
                val laneCount = tracks.size + (if (recording) 1 else 0)
                val markerLaneHeight = if (markers.isNotEmpty()) MarkerLaneHeight else 0.dp
                val contentHeight = RulerHeight + markerLaneHeight + LaneHeight * laneCount

                // Keep the playhead on screen while the transport is running.
                LaunchedEffect(following, playheadX) {
                    if (following && scrollX.maxValue > 0) {
                        val x = playheadX.toFloat()
                        val scroll = scrollX.value.toFloat()
                        if (x < scroll + viewportWidthPx * 0.1f ||
                            x > scroll + viewportWidthPx * 0.8f
                        ) {
                            val target = (x - viewportWidthPx * 0.25f).roundToInt()
                                .coerceIn(0, scrollX.maxValue)
                            scrollX.scrollTo(target)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollY)
                        .pointerInput(viewportWidthPx) {
                            detectTapGestures { offset ->
                                val ms = ((offset.x / pxPerSecond) * 1000f).toLong()
                                latestOnSelect(null)
                                latestOnSeek(ms.coerceAtLeast(0L))
                            }
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                if (pan.x != 0f) scrollX.dispatchRawDelta(-pan.x)
                                if (pan.y != 0f) scrollY.dispatchRawDelta(-pan.y)
                                if (zoom != 1f) {
                                    val old = latestZoom
                                    val next = (old * zoom).coerceIn(
                                        MIN_DP_PER_SECOND,
                                        MAX_DP_PER_SECOND,
                                    )
                                    val factor = next / old
                                    if (factor != 1f) {
                                        scrollX.dispatchRawDelta(
                                            (scrollX.value + centroid.x) * (factor - 1f),
                                        )
                                        latestOnZoom(next)
                                    }
                                }
                            }
                        },
                ) {
                    Box(Modifier.horizontalScroll(scrollX)) {
                        Box(
                            Modifier
                                .width(contentWidth)
                                .height(contentHeight),
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Ruler(
                                    tempoMap = tempoMap,
                                    timeSigNum = timeSigNum,
                                    timeSigDen = timeSigDen,
                                    dpPerSecond = dpPerSecond,
                                )
                                if (markers.isNotEmpty()) {
                                    MarkerLane(
                                        markers = markers,
                                        dpPerSecond = dpPerSecond,
                                        onMarkerClick = onMarkerClick,
                                    )
                                }
                                tracks.forEachIndexed { index, track ->
                                    TrackLane(
                                        track = track,
                                        trackIndex = index,
                                        tempoMap = tempoMap,
                                        timeSigNum = timeSigNum,
                                        timeSigDen = timeSigDen,
                                        dpPerSecond = dpPerSecond,
                                        selectedClip = selectedClip,
                                        preview = preview,
                                        clipFile = clipFile,
                                        onSelectClip = { ref -> onSelectClip(ref) },
                                        onEditStart = { ref -> beginEdit(ref) },
                                        onMovePreview = { ref, delta -> applyMoveDelta(ref, delta) },
                                        onTrimLeftPreview = { ref, delta ->
                                            applyTrimLeftDelta(ref, delta)
                                        },
                                        onTrimRightPreview = { ref, delta ->
                                            applyTrimRightDelta(ref, delta)
                                        },
                                        onEditEnd = { commit -> finishEdit(commit) },
                                    )
                                }
                                if (recording) {
                                    RecordingLane(
                                        startMs = recordStartMs,
                                        nowMs = maxOf(playbackMs, recordStartMs),
                                        dpPerSecond = dpPerSecond,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .offset { playheadOffset }
                                    .width(16.dp)
                                    .fillMaxHeight(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(Accent),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .width(10.dp)
                                        .height(8.dp)
                                        .background(Accent),
                                )
                            }
                        }
                    }
                }

                if (tracks.isEmpty() && !recording) {
                    EmptyTimelineCard(
                        onRecord = onEmptyRecord,
                        onImport = onEmptyImport,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawBeatGrid(
    tempoMap: List<TempoChange>,
    timeSigNum: Int,
    timeSigDen: Int,
    dpPerSecond: Float,
) {
    val pxPerSec = dpPerSecond.dp.toPx()
    if (pxPerSec <= 0f) return
    val (num, den) = normalizeTimeSignature(timeSigNum, timeSigDen)
    val hair = 1.dp.toPx()
    val maxMs = (size.width / pxPerSec) * 1000.0
    var bar = 1
    while (bar <= 5000) {
        val barMs = tempoMap.barStartMs(bar, num, den)
        if (barMs > maxMs) break
        val x = (barMs / 1000.0 * pxPerSec).toFloat().coerceAtLeast(0f)
        val bpm = tempoMap.bpmAtMs(barMs, num, den)
        val beatPx = (60_000.0 / bpm.coerceIn(40, 240)) * (if (den == 8) 0.5 else 1.0) / 1000.0 * pxPerSec
        if (beatPx >= 8.dp.toPx()) {
            for (beat in 2..num) {
                val beatMs = tempoMap.beatToMs(bar, beat, num, den)
                val bx = (beatMs / 1000.0 * pxPerSec).toFloat()
                drawLine(
                    color = StudioHairline,
                    start = Offset(bx, 0f),
                    end = Offset(bx, size.height),
                    strokeWidth = hair,
                )
            }
        }
        drawLine(
            color = StudioBorder,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = hair,
        )
        bar++
    }
}

@Composable
private fun MarkerLane(
    markers: List<Marker>,
    dpPerSecond: Float,
    onMarkerClick: (Marker) -> Unit,
) {
    val sorted = remember(markers) { markers.sortedBy { it.positionMs } }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(MarkerLaneHeight)
            .background(StudioPanelSunken),
    ) {
        sorted.forEachIndexed { index, marker ->
            val color = TrackColors[index % TrackColors.size]
            val leftDp = (marker.positionMs.coerceAtLeast(0L) / 1000f * dpPerSecond).dp
            Row(
                modifier = Modifier
                    .offset(x = leftDp)
                    .height(MarkerLaneHeight)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(color.copy(alpha = 0.24f))
                    .clickable { onMarkerClick(marker) }
                    .semantics {
                        contentDescription = "Marker " + marker.name + " at " +
                            formatTimer(marker.positionMs) + ". Tap to edit"
                    }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(color),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = marker.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = StudioTextPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Ruler(
    tempoMap: List<TempoChange>,
    timeSigNum: Int,
    timeSigDen: Int,
    dpPerSecond: Float,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = StudioReadoutSmall.copy(
        fontSize = 9.sp,
        color = StudioTextSecondary,
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RulerHeight)
            .background(StudioPanelSunken),
    ) {
        val pxPerSec = dpPerSecond.dp.toPx()
        if (pxPerSec <= 0f) return@Canvas
        val (num, den) = normalizeTimeSignature(timeSigNum, timeSigDen)
        val hair = 1.dp.toPx()
        val maxMs = (size.width / pxPerSec) * 1000.0
        // Worst-case (fastest) bar width keeps labels from colliding at any tempo.
        val fastest = tempoMap.maxOfOrNull { it.bpm } ?: 120
        val minBarPx = (60_000.0 / fastest.coerceIn(40, 240)) *
            (num * 4.0 / den) / 1000.0 * pxPerSec
        val labelEvery = maxOf(1, ceil(44.dp.toPx() / minBarPx.coerceAtLeast(1.0)).toInt())
        val tickEvery = maxOf(1, ceil(8.dp.toPx() / minBarPx.coerceAtLeast(1.0)).toInt())
        var bar = 1
        while (bar <= 5000) {
            val barMs = tempoMap.barStartMs(bar, num, den)
            if (barMs > maxMs) break
            val x = (barMs / 1000.0 * pxPerSec).toFloat().coerceAtLeast(0f)
            val bpm = tempoMap.bpmAtMs(barMs, num, den)
            val beatPx = (60_000.0 / bpm.coerceIn(40, 240)) *
                (if (den == 8) 0.5 else 1.0) / 1000.0 * pxPerSec
            if (beatPx >= 10.dp.toPx()) {
                for (beat in 2..num) {
                    val beatMs = tempoMap.beatToMs(bar, beat, num, den)
                    val bx = (beatMs / 1000.0 * pxPerSec).toFloat()
                    drawLine(
                        color = StudioBorder.copy(alpha = 0.7f),
                        start = Offset(bx, size.height * 0.72f),
                        end = Offset(bx, size.height),
                        strokeWidth = hair,
                    )
                }
            }
            val barIndex = bar - 1
            if (barIndex % tickEvery == 0) {
                drawLine(
                    color = StudioBorder,
                    start = Offset(x, size.height * 0.4f),
                    end = Offset(x, size.height),
                    strokeWidth = hair,
                )
            }
            if (barIndex % labelEvery == 0) {
                val layout = textMeasurer.measure(
                    text = "$bar",
                    style = labelStyle,
                )
                drawText(layout, topLeft = Offset(x + 3.dp.toPx(), 2.dp.toPx()))
            }
            bar++
        }
    }
}

@Composable
private fun TrackLane(
    track: Track,
    trackIndex: Int,
    tempoMap: List<TempoChange>,
    timeSigNum: Int,
    timeSigDen: Int,
    dpPerSecond: Float,
    selectedClip: ClipRef?,
    preview: EditPreview?,
    clipFile: (Clip) -> File,
    onSelectClip: (ClipRef) -> Unit,
    onEditStart: (ClipRef) -> Unit,
    onMovePreview: (ClipRef, Long) -> Unit,
    onTrimLeftPreview: (ClipRef, Long) -> Unit,
    onTrimRightPreview: (ClipRef, Long) -> Unit,
    onEditEnd: (Boolean) -> Unit,
) {
    val color = trackColor(track.colorIndex)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(if (trackIndex % 2 == 0) StudioSurface else lerp(StudioSurface, StudioPanelRaised, 0.25f))
            .drawBehind {
                drawBeatGrid(
                    tempoMap = tempoMap,
                    timeSigNum = timeSigNum,
                    timeSigDen = timeSigDen,
                    dpPerSecond = dpPerSecond,
                )
                drawLine(
                    color = StudioBorder,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            },
    ) {
        val movePreview = preview
        track.clips.forEach { clip ->
            val ref = ClipRef(trackIndex, clip.id)
            val active = movePreview?.ref == ref
            val groupedMove = !active && movePreview != null && movePreview.isMove &&
                clip.groupId != null && clip.groupId == movePreview.groupId
            val shownStart = when {
                active -> movePreview!!.startMs
                groupedMove -> (clip.startMs + movePreview!!.deltaMs).coerceAtLeast(0L)
                else -> clip.startMs
            }
            val shownDuration = if (active) movePreview!!.durationMs else clip.durationMs
            val shownOffset = if (active) movePreview!!.sourceOffsetMs else clip.safeSourceOffsetMs()
            val leftDp = (shownStart.coerceAtLeast(0L) / 1000f * dpPerSecond).dp
            val widthDp = maxOf(20f, shownDuration.coerceAtLeast(100L) / 1000f * dpPerSecond).dp
            ClipBlock(
                clip = clip,
                ref = ref,
                color = color,
                muted = track.muted || clip.muted,
                file = clipFile(clip),
                selected = selectedClip == ref,
                dragging = active || groupedMove,
                shownDurationMs = shownDuration,
                shownOffsetMs = shownOffset,
                dpPerSecond = dpPerSecond,
                onSelect = { onSelectClip(ref) },
                onEditStart = { onEditStart(ref) },
                onMovePreview = { delta -> onMovePreview(ref, delta) },
                onTrimLeftPreview = { delta -> onTrimLeftPreview(ref, delta) },
                onTrimRightPreview = { delta -> onTrimRightPreview(ref, delta) },
                onEditEnd = onEditEnd,
                modifier = Modifier
                    .offset(x = leftDp, y = 6.dp)
                    .width(widthDp)
                    .height(LaneHeight - 12.dp),
            )
        }
    }
}

@Composable
private fun ClipBlock(
    clip: Clip,
    ref: ClipRef,
    color: Color,
    muted: Boolean,
    file: File,
    selected: Boolean,
    dragging: Boolean,
    shownDurationMs: Long,
    shownOffsetMs: Long,
    dpPerSecond: Float,
    onSelect: () -> Unit,
    onEditStart: () -> Unit,
    onMovePreview: (Long) -> Unit,
    onTrimLeftPreview: (Long) -> Unit,
    onTrimRightPreview: (Long) -> Unit,
    onEditEnd: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestSelected by rememberUpdatedState(selected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnEditStart by rememberUpdatedState(onEditStart)
    val latestOnMovePreview by rememberUpdatedState(onMovePreview)
    val latestOnTrimLeftPreview by rememberUpdatedState(onTrimLeftPreview)
    val latestOnTrimRightPreview by rememberUpdatedState(onTrimRightPreview)
    val latestOnEditEnd by rememberUpdatedState(onEditEnd)
    val shape = RoundedCornerShape(4.dp)
    val tint = if (muted) 0.07f else 0.22f
    val bg = lerp(StudioPanelRaised, color, tint)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(
                width = if (selected || dragging) 1.5.dp else 1.dp,
                color = when {
                    selected || dragging -> StudioTextPrimary
                    muted -> color.copy(alpha = 0.2f)
                    else -> color.copy(alpha = 0.55f)
                },
                shape = shape,
            )
            .pointerInput(ref, dpPerSecond) {
                val pxPerSec = dpPerSecond.dp.toPx()
                val gripPx = 24.dp.toPx()
                var accumMs = 0f
                var mode = 1
                detectDragGestures(
                    onDragStart = { start ->
                        accumMs = 0f
                        val widthPx = size.width.toFloat()
                        mode = when {
                            latestSelected && start.x <= gripPx -> 2
                            latestSelected && start.x >= widthPx - gripPx -> 3
                            else -> 1
                        }
                        latestOnSelect()
                        latestOnEditStart()
                    },
                    onDragEnd = {
                        latestOnEditEnd(true)
                        mode = 1
                    },
                    onDragCancel = {
                        latestOnEditEnd(false)
                        mode = 1
                    },
                ) { change, dragAmount ->
                    change.consume()
                    accumMs += dragAmount.x / pxPerSec * 1000f
                    when (mode) {
                        2 -> latestOnTrimLeftPreview(accumMs.toLong())
                        3 -> latestOnTrimRightPreview(accumMs.toLong())
                        else -> latestOnMovePreview(accumMs.toLong())
                    }
                }
            }
            .pointerInput(ref) {
                detectTapGestures(onTap = { latestOnSelect() })
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(2.dp)
                .background(color.copy(alpha = if (muted) 0.4f else 1f)),
        )
        ClipWaveform(
            clip = clip,
            file = file,
            offsetMs = shownOffsetMs,
            durationMs = (shownDurationMs * clip.speed.coerceIn(0.5f, 2f) / clip.safeStretch()).roundToLong(),
            gain = 10f.pow(clip.gainDb.coerceIn(-24f, 12f) / 20f),
            color = lerp(color, Color.White, 0.35f),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 15.dp),
        )
        val fadeInMs = clip.safeFadeInMs().coerceAtMost(shownDurationMs)
        val fadeOutMs = clip.safeFadeOutMs().coerceAtMost(shownDurationMs)
        if (fadeInMs > 0L || fadeOutMs > 0L) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val total = shownDurationMs.coerceAtLeast(1L).toFloat()
                val inW = (fadeInMs.toFloat() / total) * size.width
                val outW = (fadeOutMs.toFloat() / total) * size.width
                val shade = Color.Black.copy(alpha = 0.38f)
                val line = StudioTextPrimary.copy(alpha = 0.65f)
                val stroke = 1.dp.toPx()
                if (inW > 0f) {
                    drawPath(
                        Path().apply {
                            moveTo(0f, 0f)
                            lineTo(inW, 0f)
                            lineTo(0f, size.height)
                            close()
                        },
                        shade,
                    )
                    drawLine(line, Offset(0f, size.height), Offset(inW, 0f), strokeWidth = stroke)
                }
                if (outW > 0f) {
                    drawPath(
                        Path().apply {
                            moveTo(size.width, 0f)
                            lineTo(size.width - outW, 0f)
                            lineTo(size.width, size.height)
                            close()
                        },
                        shade,
                    )
                    drawLine(
                        line,
                        Offset(size.width - outW, 0f),
                        Offset(size.width, size.height),
                        strokeWidth = stroke,
                    )
                }
            }
        }
        Text(
            text = formatDuration(shownDurationMs),
            style = StudioReadoutSmall.copy(fontSize = 9.sp),
            color = StudioTextPrimary.copy(alpha = if (muted) 0.5f else 0.92f),
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 8.dp, top = 5.dp),
        )
        if (clip.groupId != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp, top = 5.dp)
                    .background(StudioPanelSunken.copy(alpha = 0.78f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "LINK",
                    style = StudioReadoutSmall.copy(fontSize = 7.sp),
                    color = StudioTextPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
        }
        if (clip.muted || clip.gainDb != 0f || clip.speed != 1f ||
            clip.pitchSemitones != 0f || clip.safeStretch() != 1f
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 4.dp)
                    .background(StudioPanelSunken.copy(alpha = 0.78f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            ) {
                Text(
                    text = buildString {
                        if (clip.muted) {
                            append("muted")
                        }
                        if (clip.gainDb != 0f) {
                            if (isNotEmpty()) append(" · ")
                            append(formatClipGainTag(clip.gainDb)).append(" dB")
                        }
                        if (clip.speed != 1f) {
                            if (isNotEmpty()) append(" · ")
                            append((clip.speed * 100f).roundToInt()).append("%")
                        }
                        if (clip.pitchSemitones != 0f) {
                            if (isNotEmpty()) append(" · ")
                            append(formatClipPitchSt(clip.pitchSemitones))
                        }
                        if (clip.safeStretch() != 1f) {
                            if (isNotEmpty()) append(" · ")
                            append("warp ").append((clip.safeStretch() * 100f).roundToInt()).append("%")
                        }
                    },
                    style = StudioReadoutSmall.copy(fontSize = 7.sp),
                    color = StudioTextPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
        }
        if (selected || dragging) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(24.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .background(StudioTextPrimary),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(24.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .background(StudioTextPrimary),
                )
            }
        }
    }
}

@Composable
private fun ClipWaveform(
    clip: Clip,
    file: File,
    offsetMs: Long,
    durationMs: Long,
    color: Color = StudioTextPrimary,
    modifier: Modifier = Modifier,
    gain: Float = 1f,
) {
    val peaks by produceState<FloatArray?>(null, clip.file) {
        value = withContext(Dispatchers.IO) {
            WavFiles.readPeaks(file, 256)
        }
    }
    Canvas(modifier = modifier) {
        val mid = size.height / 2f
        val data = peaks
        if (data == null || data.isEmpty()) {
            drawLine(
                color = color.copy(alpha = 0.35f),
                start = Offset(0f, mid),
                end = Offset(size.width, mid),
                strokeWidth = 1.5.dp.toPx(),
            )
            return@Canvas
        }
        val total = clip.sourceLengthMs().coerceAtLeast(1L).toFloat()
        val from = (offsetMs.toFloat() / total).coerceIn(0f, 1f)
        val to = ((offsetMs + durationMs).toFloat() / total).coerceIn(0f, 1f)
        val span = (to - from).coerceAtLeast(0.0001f)
        val bars = maxOf(8, minOf(160, (size.width / 3.dp.toPx()).toInt()))
        val barWidth = size.width / bars
        val stroke = maxOf(1f, barWidth * 0.55f)
        val waveColor = color.copy(alpha = 0.85f)
        for (i in 0 until bars) {
            val pos = from + span * (i + 0.5f) / bars
            val idx = (pos * data.size).toInt().coerceIn(0, data.size - 1)
            val h = (data[idx].coerceIn(0f, 1f) * gain)
                .coerceIn(0f, 1f) * (size.height * 0.46f)
            val x = (i + 0.5f) * barWidth
            drawLine(
                color = waveColor,
                start = Offset(x, mid - h),
                end = Offset(x, mid + h),
                strokeWidth = stroke,
            )
        }
    }
}

private fun formatClipPitchSt(semitones: Float): String {
    val rounded = semitones.roundToInt()
    return if (rounded == 0) "0 st" else String.format(java.util.Locale.US, "%+d st", rounded)
}

private fun formatClipGainTag(db: Float): String {
    val rounded = (db * 10f).roundToInt() / 10f
    return if (rounded == 0f) "0.0" else if (rounded > 0f) "+$rounded" else "$rounded"
}

@Composable
private fun TrackHeader(
    track: Track,
    index: Int,
    selected: Boolean,
    simpleMode: Boolean,
    peak: Float,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onOpen: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(if (selected) StudioPanelRaised else StudioPanel)
            .drawBehind {
                drawRect(
                    color = color.copy(alpha = if (track.muted) 0.35f else 1f),
                    topLeft = Offset(0f, 0f),
                    size = Size(3.dp.toPx(), size.height),
                )
                drawLine(
                    color = StudioBorder,
                    start = Offset(size.width - 1f, 0f),
                    end = Offset(size.width - 1f, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = StudioHairline,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .clickable(onClick = onOpen)
            .semantics {
                val trackName = track.name.ifBlank { "Track " + (index + 1) }
                role = Role.Button
                contentDescription = "Track ${index + 1}: " + trackName +
                    (if (track.frozen) ", frozen. " else ". ") + "Open track options"
            },
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 9.dp, end = 3.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = (index + 1).toString().padStart(2, '0'),
                        style = StudioReadoutSmall.copy(fontSize = 9.sp),
                        color = StudioTextMuted,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = track.name.ifBlank { "Track ${index + 1}" },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (track.muted) StudioTextSecondary else StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HorizontalMeter(
                        peak = peak,
                        color = color,
                        modifier = Modifier.weight(1f),
                    )
                    if (track.frozen) {
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "FRZ",
                            style = StudioReadoutSmall.copy(fontSize = 7.sp),
                            color = StudioTextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
            StudioIcon(
                kind = StudioIconKind.More,
                tint = StudioTextSecondary,
                modifier = Modifier.size(14.dp),
                stroke = 2.dp,
            )
        }
        if (!simpleMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 7.dp, end = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TrackToggle(
                    label = "M",
                    active = track.muted,
                    activeColor = color,
                    onClick = onToggleMute,
                    height = 24.dp,
                    modifier = Modifier.weight(1f),
                )
                TrackToggle(
                    label = "S",
                    active = track.solo,
                    activeColor = color,
                    onClick = onToggleSolo,
                    height = 24.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RecordingHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(StudioPanel)
            .drawBehind {
                drawLine(
                    color = StudioBorder,
                    start = Offset(size.width - 1f, 0f),
                    end = Offset(size.width - 1f, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = StudioBorder,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LedDot(color = Accent, size = 7.dp)
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = "REC",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.2.sp),
                color = Accent,
                maxLines = 1,
            )
            Text(
                text = "NEW TAKE",
                style = StudioReadoutSmall.copy(fontSize = 8.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecordingLane(startMs: Long, nowMs: Long, dpPerSecond: Float) {
    val leftDp = (startMs.coerceAtLeast(0L) / 1000f * dpPerSecond).dp
    val durationMs = (nowMs - startMs).coerceAtLeast(0L)
    val widthDp = maxOf(24f, durationMs / 1000f * dpPerSecond).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(StudioSurface)
            .drawBehind {
                drawLine(
                    color = StudioBorder,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            },
    ) {
        Box(
            modifier = Modifier
                .offset(x = leftDp, y = 6.dp)
                .width(widthDp)
                .height(LaneHeight - 12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Accent.copy(alpha = 0.16f))
                .border(1.dp, Accent, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "RECORDING",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.2.sp),
                color = Accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AddTrackRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(StudioPanel.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "Add track"
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(StudioPanelRaised)
                .border(1.dp, StudioBorder, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            StudioIcon(
                kind = StudioIconKind.Plus,
                tint = Accent,
                modifier = Modifier.size(12.dp),
                stroke = 2.5.dp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "ADD TRACK",
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyTimelineCard(
    onRecord: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StudioPanel(
        modifier = modifier.widthIn(max = 300.dp),
        color = StudioPanel,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "EMPTY ARRANGEMENT",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.4.sp),
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Nothing on the timeline yet",
                style = MaterialTheme.typography.titleMedium,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Record with your mic or import a WAV file. Up to $MAX_TRACKS tracks, right on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(14.dp))
            BarButton(
                text = "Record first track",
                icon = StudioIconKind.Record,
                onClick = onRecord,
                active = true,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            BarButton(
                text = "Import WAV file",
                icon = StudioIconKind.Import,
                onClick = onImport,
                accent = false,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LedDot(color = StudioTextMuted, size = 4.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "NO ACCOUNT · STAYS ON THIS PHONE",
                    style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 1.sp),
                    color = StudioTextSecondary,
                )
            }
        }
    }
}

// Compact mute/solo toggle shared by lane headers and mixer strips.
@Composable
internal fun TrackToggle(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 26.dp,
) {
    val shape = RoundedCornerShape(3.dp)
    val toggleName = if (label == "M") "Mute" else "Solo"
    val toggleState = if (active) "on" else "off"
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(if (active) activeColor else StudioPanelRaised)
            .border(1.dp, if (active) activeColor else StudioBorder, shape)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = toggleName + " " + toggleState
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 0.6.sp),
            color = if (active) StudioSurface else StudioTextSecondary,
            maxLines = 1,
        )
    }
}

internal fun trackColor(colorIndex: Int): Color =
    TrackColors[colorIndex.coerceIn(0, TrackColors.lastIndex)]
