package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.WavFiles
import com.studio.data.model.Clip
import com.studio.data.model.Track
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

internal val RulerHeight = 24.dp
internal val LaneHeight = 72.dp
private val HeaderWidth = 64.dp

internal const val MIN_DP_PER_SECOND = 16f
internal const val MAX_DP_PER_SECOND = 160f

// BandLab-style timeline: fixed track headers on the left, horizontally
// scrolling ruler + lanes on the right, pinch-to-zoom, drag to pan, tap to
// seek. Clips are coloured blocks with a real waveform extracted from the WAV.
@Composable
fun TimelineView(
    tracks: List<Track>,
    durationMs: Long,
    playheadMs: Long,
    dpPerSecond: Float,
    onZoom: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    clipFile: (Clip) -> File,
    modifier: Modifier = Modifier,
) {
    val scrollX = rememberScrollState()
    val scrollY = rememberScrollState()
    val playbackMs = playheadMs.coerceAtLeast(0L)
    val lengthSeconds = maxOf(30f, durationMs / 1000f + 6f)
    val latestOnSeek by rememberUpdatedState(onSeek)

    Row(modifier = modifier) {
        Column(
            modifier = Modifier
                .width(HeaderWidth)
                .fillMaxHeight()
                .verticalScroll(scrollY),
        ) {
            Spacer(Modifier.height(RulerHeight).background(StudioSurface))
            tracks.forEachIndexed { index, track ->
                TrackHeader(
                    track = track,
                    index = index,
                    onToggleMute = { onToggleMute(index) },
                    onToggleSolo = { onToggleSolo(index) },
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val viewportWidthPx = constraints.maxWidth.toFloat()
                val contentWidth = maxOf(maxWidth, (lengthSeconds * dpPerSecond).dp)
                val contentHeight = RulerHeight + LaneHeight * tracks.size
                val density = LocalDensity.current
                val pxPerSecond = with(density) { dpPerSecond.dp.toPx() }
                val playheadX = ((playbackMs / 1000f) * pxPerSecond).roundToInt()
                val playheadOffset by rememberUpdatedState(IntOffset(playheadX, 0))
                val latestZoom by rememberUpdatedState(dpPerSecond)
                val latestOnZoom by rememberUpdatedState(onZoom)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollY)
                        .pointerInput(viewportWidthPx) {
                            detectTapGestures { offset ->
                                val ms = ((offset.x / pxPerSecond) * 1000f).toLong()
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
                        Box(Modifier.width(contentWidth).height(contentHeight)) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Ruler(dpPerSecond = dpPerSecond)
                                tracks.forEach { track ->
                                    TrackLane(
                                        track = track,
                                        dpPerSecond = dpPerSecond,
                                        clipFile = clipFile,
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
            }

            if (tracks.isEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Timeline is empty",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Record a take or add a WAV file to build your first track.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun Ruler(dpPerSecond: Float) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = StudioTextSecondary,
        letterSpacing = 0.sp,
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RulerHeight)
            .background(StudioSurface),
    ) {
        val pxPerSec = dpPerSecond.dp.toPx()
        if (pxPerSec <= 0f) return@Canvas
        val stepSec = when {
            dpPerSecond >= 90f -> 1
            dpPerSecond >= 40f -> 2
            dpPerSecond >= 20f -> 5
            else -> 10
        }
        val minorTicks = if (dpPerSecond >= 40f) 2 else 4
        val hair = 1.dp.toPx()
        var sec = 0
        while (sec * pxPerSec <= size.width + pxPerSec) {
            val x = sec * pxPerSec
            if (x <= size.width) {
                drawLine(
                    color = StudioBorder,
                    start = Offset(x, size.height * 0.45f),
                    end = Offset(x, size.height),
                    strokeWidth = hair,
                )
                val layout = textMeasurer.measure(
                    text = formatRulerTime(sec),
                    style = labelStyle,
                )
                drawText(layout, topLeft = Offset(x + 4.dp.toPx(), 2.dp.toPx()))
            }
            for (m in 1 until minorTicks) {
                val mx = x + (stepSec * pxPerSec) * m / minorTicks
                if (mx <= size.width) {
                    drawLine(
                        color = StudioBorder.copy(alpha = 0.55f),
                        start = Offset(mx, size.height * 0.72f),
                        end = Offset(mx, size.height),
                        strokeWidth = hair,
                    )
                }
            }
            sec += stepSec
        }
    }
}

@Composable
private fun TrackLane(
    track: Track,
    dpPerSecond: Float,
    clipFile: (Clip) -> File,
) {
    val color = trackColor(track.colorIndex)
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
        track.clips.forEach { clip ->
            val leftDp = (clip.startMs.coerceAtLeast(0L) / 1000f * dpPerSecond).dp
            val widthDp = maxOf(16f, clip.durationMs.coerceAtLeast(100L) / 1000f * dpPerSecond).dp
            ClipBlock(
                clip = clip,
                color = color,
                muted = track.muted,
                file = clipFile(clip),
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
    color: Color,
    muted: Boolean,
    file: File,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    val alpha = if (muted) 0.3f else 0.8f
    Box(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = alpha))
            .border(1.dp, StudioTextPrimary.copy(alpha = 0.18f), shape),
    ) {
        ClipWaveform(
            clip = clip,
            file = file,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 10.dp),
        )
        Text(
            text = formatDuration(clip.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 3.dp),
        )
    }
}

@Composable
private fun ClipWaveform(
    clip: Clip,
    file: File,
    modifier: Modifier = Modifier,
) {
    val peaks by produceState<FloatArray?>(null, clip.id, clip.file) {
        value = withContext(Dispatchers.IO) {
            WavFiles.readPeaks(file, 72)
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
        val barWidth = size.width / data.size
        val stroke = maxOf(1f, barWidth * 0.55f)
        val color = StudioTextPrimary.copy(alpha = 0.6f)
        for (i in data.indices) {
            val h = data[i].coerceIn(0f, 1f) * (size.height * 0.46f)
            val x = i * barWidth + barWidth / 2f
            drawLine(
                color = color,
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
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(LaneHeight)
            .background(StudioSurfaceElevated)
            .drawBehind {
                drawLine(
                    color = StudioBorder,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "T${index + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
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

private fun formatRulerTime(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}
