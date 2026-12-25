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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.studio.data.model.Track
import com.studio.data.model.safeSourceOffsetMs
import com.studio.data.model.sourceLengthMs
import com.studio.design.Accent
import com.studio.design.CardSurface
import com.studio.design.PillButton
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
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
)

internal val RulerHeight = 26.dp
internal val LaneHeight = 72.dp
private val HeaderWidth = 72.dp
internal const val MIN_DP_PER_SECOND = 12f
internal const val MAX_DP_PER_SECOND = 240f
private const val MIN_CLIP_MS = 200L
private const val BEATS_PER_BAR = 4

internal fun snapToBeat(ms: Long, bpm: Int): Long {
    val beat = 60000.0 / bpm.coerceIn(40, 240)
    return ((ms / beat).roundToLong() * beat).toLong()
}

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
    durationMs: Long,
    playheadMs: Long,
    dpPerSecond: Float,
    selectedClip: ClipRef?,
    recording: Boolean,
    recordStartMs: Long,
    snapEnabled: Boolean,
    following: Boolean,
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
    simpleMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scrollX = rememberScrollState()
    val scrollY = rememberScrollState()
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
        if (snapEnabled) start = snapToBeat(start, bpm)
        preview = EditPreview(
            ref = ref,
            startMs = start.coerceAtLeast(0L),
            durationMs = clip.durationMs,
            sourceOffsetMs = clip.safeSourceOffsetMs(),
        )
    }

    fun applyTrimLeftDelta(ref: ClipRef, deltaMs: Long) {
        val clip = baseClip(ref) ?: return
        val offset = clip.safeSourceOffsetMs()
        val minDelta = maxOf(-offset, -clip.startMs)
        val maxDelta = clip.durationMs - MIN_CLIP_MS
        if (maxDelta < minDelta) return
        var delta = deltaMs.coerceIn(minDelta, maxDelta)
        if (snapEnabled) {
            val snappedStart = snapToBeat(clip.startMs + delta, bpm)
            delta = (snappedStart - clip.startMs).coerceIn(minDelta, maxDelta)
        }
        preview = EditPreview(
            ref = ref,
            startMs = clip.startMs + delta,
            durationMs = clip.durationMs - delta,
            sourceOffsetMs = offset + delta,
        )
    }

    fun applyTrimRightDelta(ref: ClipRef, deltaMs: Long) {
        val clip = baseClip(ref) ?: return
        val offset = clip.safeSourceOffsetMs()
        val maxDuration = (clip.sourceLengthMs() - offset).coerceAtLeast(1L)
        val minDuration = minOf(MIN_CLIP_MS, maxDuration)
        var newDuration = (clip.durationMs + deltaMs).coerceIn(minDuration, maxDuration)
        if (snapEnabled) {
            val snappedEnd = snapToBeat(clip.startMs + newDuration, bpm)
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
                    .background(StudioSurfaceElevated),
            )
            tracks.forEachIndexed { index, track ->
                TrackHeader(
                    track = track,
                    index = index,
                    selected = selectedClip?.trackIndex == index,
                    simpleMode = simpleMode,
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
                val playheadOffset by rememberUpdatedState(IntOffset(playheadX, 0))
                val latestZoom by rememberUpdatedState(dpPerSecond)
                val latestOnZoom by rememberUpdatedState(onZoom)
                val latestOnSeek by rememberUpdatedState(onSeek)
                val latestOnSelect by rememberUpdatedState(onSelectClip)
                val contentWidth = maxOf(maxWidth, (lengthSeconds * dpPerSecond).dp)
                val laneCount = tracks.size + (if (recording) 1 else 0)
                val contentHeight = RulerHeight + LaneHeight * laneCount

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
                                Ruler(bpm = bpm, dpPerSecond = dpPerSecond)
                                tracks.forEachIndexed { index, track ->
                                    TrackLane(
                                        track = track,
                                        trackIndex = index,
                                        bpm = bpm,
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
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Accent),
                            )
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

private fun DrawScope.drawBeatGrid(bpm: Int, dpPerSecond: Float) {
    val pxPerSec = dpPerSecond.dp.toPx()
    if (pxPerSec <= 0f) return
    val beatMs = 60000.0 / bpm.coerceIn(40, 240)
    val beatPx = (beatMs / 1000.0) * pxPerSec
    val barPx = beatPx * BEATS_PER_BAR
    if (beatPx <= 0f) return
    val hair = 1.dp.toPx()
    if (beatPx >= 8.dp.toPx()) {
        var beat = 0
        while (true) {
            val x = (beat * beatPx).toFloat()
            if (x > size.width) break
            if (beat % BEATS_PER_BAR != 0) {
                drawLine(
                    color = StudioBorder.copy(alpha = 0.35f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = hair,
                )
            }
            beat++
        }
    }
    var bar = 0
    while (true) {
        val x = (bar * barPx).toFloat()
        if (x > size.width) break
        drawLine(
            color = StudioBorder.copy(alpha = 0.85f),
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = hair,
        )
        bar++
    }
}

@Composable
private fun Ruler(bpm: Int, dpPerSecond: Float) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = StudioTextSecondary,
        letterSpacing = 0.sp,
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RulerHeight)
            .background(StudioSurfaceElevated),
    ) {
        val pxPerSec = dpPerSecond.dp.toPx()
        if (pxPerSec <= 0f) return@Canvas
        val beatMs = 60000.0 / bpm.coerceIn(40, 240)
        val beatPx = (beatMs / 1000.0) * pxPerSec
        val barPx = beatPx * BEATS_PER_BAR
        if (barPx <= 0f) return@Canvas
        val labelEvery = maxOf(1, ceil(44.dp.toPx() / barPx).toInt())
        val tickEvery = maxOf(1, ceil(8.dp.toPx() / barPx).toInt())
        val hair = 1.dp.toPx()
        if (beatPx >= 10.dp.toPx()) {
            var beat = 0
            while (true) {
                val x = (beat * beatPx).toFloat()
                if (x > size.width) break
                if (beat % BEATS_PER_BAR != 0) {
                    drawLine(
                        color = StudioBorder.copy(alpha = 0.7f),
                        start = Offset(x, size.height * 0.72f),
                        end = Offset(x, size.height),
                        strokeWidth = hair,
                    )
                }
                beat++
            }
        }
        var bar = 0
        while (true) {
            val x = (bar * barPx).toFloat()
            if (x > size.width) break
            if (bar % tickEvery == 0) {
                drawLine(
                    color = StudioBorder,
                    start = Offset(x, size.height * 0.4f),
                    end = Offset(x, size.height),
                    strokeWidth = hair,
                )
            }
            if (bar % labelEvery == 0) {
                val layout = textMeasurer.measure(
                    text = "${bar + 1}",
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
    bpm: Int,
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
            .background(StudioSurface)
            .drawBehind {
                drawBeatGrid(bpm = bpm, dpPerSecond = dpPerSecond)
                drawLine(
                    color = StudioBorder,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            },
    ) {
        track.clips.forEach { clip ->
            val ref = ClipRef(trackIndex, clip.id)
            val active = preview?.ref == ref
            val shownStart = if (active) preview!!.startMs else clip.startMs
            val shownDuration = if (active) preview!!.durationMs else clip.durationMs
            val shownOffset = if (active) preview!!.sourceOffsetMs else clip.safeSourceOffsetMs()
            val leftDp = (shownStart.coerceAtLeast(0L) / 1000f * dpPerSecond).dp
            val widthDp = maxOf(20f, shownDuration.coerceAtLeast(100L) / 1000f * dpPerSecond).dp
            ClipBlock(
                clip = clip,
                ref = ref,
                color = color,
                muted = track.muted,
                file = clipFile(clip),
                selected = selectedClip == ref,
                dragging = active,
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
    val shape = RoundedCornerShape(6.dp)
    val alpha = when {
        muted -> 0.3f
        selected || dragging -> 0.95f
        else -> 0.8f
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = alpha))
            .border(
                width = if (selected || dragging) 2.dp else 1.dp,
                color = if (selected || dragging) {
                    StudioTextPrimary
                } else {
                    StudioTextPrimary.copy(alpha = 0.18f)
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
        ClipWaveform(
            clip = clip,
            file = file,
            offsetMs = shownOffsetMs,
            durationMs = shownDurationMs,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 11.dp),
        )
        Text(
            text = formatDuration(shownDurationMs),
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 8.dp, top = 3.dp),
        )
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
                        .width(4.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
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
                        .width(4.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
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
    modifier: Modifier = Modifier,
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
                color = StudioTextPrimary.copy(alpha = 0.25f),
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
        val waveColor = StudioTextPrimary.copy(alpha = 0.65f)
        for (i in 0 until bars) {
            val pos = from + span * (i + 0.5f) / bars
            val idx = (pos * data.size).toInt().coerceIn(0, data.size - 1)
            val h = data[idx].coerceIn(0f, 1f) * (size.height * 0.46f)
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

@Composable
private fun TrackHeader(
    track: Track,
    index: Int,
    selected: Boolean,
    simpleMode: Boolean,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onOpen: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(if (selected) StudioSurfaceElevated else StudioSurfaceElevated.copy(alpha = 0.92f))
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
            .clickable(onClick = onOpen)
            .padding(horizontal = 5.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = track.name.ifBlank { "Track ${index + 1}" },
                style = MaterialTheme.typography.labelSmall,
                color = if (track.muted) StudioTextSecondary else StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StudioIcon(
                kind = StudioIconKind.More,
                tint = StudioTextSecondary,
                modifier = Modifier.size(13.dp),
                stroke = 2.dp,
            )
        }
        if (!simpleMode) {
            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TrackToggle(
                    label = "M",
                    active = track.muted,
                    activeColor = color,
                    onClick = onToggleMute,
                    modifier = Modifier.weight(1f),
                )
                TrackToggle(
                    label = "S",
                    active = track.solo,
                    activeColor = color,
                    onClick = onToggleSolo,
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
            .background(StudioSurfaceElevated)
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
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Accent),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "REC",
            style = MaterialTheme.typography.labelSmall,
            color = Accent,
            maxLines = 1,
        )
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
                .clip(RoundedCornerShape(6.dp))
                .background(Accent.copy(alpha = 0.35f))
                .border(1.dp, Accent, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Recording",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextPrimary,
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
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        StudioIcon(
            kind = StudioIconKind.Plus,
            tint = Accent,
            modifier = Modifier.size(15.dp),
            stroke = 2.5.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "Add",
            style = MaterialTheme.typography.labelMedium,
            color = Accent,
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
    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceElevated)
            .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Start your song",
            style = MaterialTheme.typography.titleMedium,
            color = StudioTextPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Record with your mic or import a WAV file. Up to $MAX_TRACKS tracks, right on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        PillButton(
            text = "Record first track",
            onClick = onRecord,
            modifier = Modifier.fillMaxWidth(),
            containerColor = Accent,
            contentColor = CardSurface,
        )
        Spacer(Modifier.height(8.dp))
        PillButton(
            text = "Import WAV file",
            onClick = onImport,
            modifier = Modifier.fillMaxWidth(),
            containerColor = StudioBorder,
            contentColor = StudioTextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "No account needed · Everything stays on this phone",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

// Compact mute/solo toggle shared by lane headers and mixer strips. The 40 dp
// height keeps the row inside the 72 dp lane while staying comfortably tappable.
@Composable
internal fun TrackToggle(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) activeColor else StudioBorder.copy(alpha = 0.7f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) StudioSurface else StudioTextSecondary,
            maxLines = 1,
        )
    }
}

internal fun trackColor(colorIndex: Int): Color =
    TrackColors[colorIndex.coerceIn(0, TrackColors.lastIndex)]
