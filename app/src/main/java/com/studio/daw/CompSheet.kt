package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.CompSegment
import com.studio.data.model.Take
import com.studio.data.model.Track
import com.studio.data.model.applyComp
import com.studio.data.model.assignCompTake
import com.studio.data.model.compRangeMs
import com.studio.data.model.initialCompSegments
import com.studio.data.model.splitCompAt
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import java.util.Locale

internal fun formatCompTime(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val totalSec = clamped / 1000L
    val tenths = (clamped % 1000L) / 100L
    return (totalSec / 60L).toString() + ":" +
        (totalSec % 60L).toString().padStart(2, '0') + "." + tenths.toString()
}

internal fun formatCompSeconds(ms: Long): String =
    String.format(Locale.US, "%.1f s", ms / 1000f)

private fun activeSegmentIndex(segments: List<CompSegment>, playheadMs: Long): Int {
    val containing = segments.indexOfFirst { playheadMs >= it.startMs && playheadMs < it.endMs }
    if (containing >= 0) return containing
    val last = segments.lastOrNull() ?: return -1
    return if (playheadMs >= last.endMs) segments.lastIndex else -1
}

/**
 * Take comping editor: split the take range at the playhead, pick which take
 * plays in each part, then apply. The comp is written as normal clips that
 * reference the take WAVs; the takes themselves are kept for re-editing.
 */
@Composable
internal fun CompDialog(
    trackName: String,
    track: Track,
    locked: Boolean,
    onApply: (List<CompSegment>) -> Unit,
    onDismiss: () -> Unit,
) {
    val takes = track.takes
    val range = compRangeMs(takes) ?: return
    val rangeStart = range.first
    val rangeEnd = range.second
    val initial = remember(track.id, takes) { initialCompSegments(track, takes) }
    var segments by remember(track.id, takes) { mutableStateOf(initial) }
    var playheadMs by remember(track.id, takes) {
        mutableStateOf((rangeStart + rangeEnd) / 2L)
    }
    val takeIndexById = remember(takes) {
        takes.mapIndexed { index, take -> take.id to index }.toMap()
    }
    val activeIdx = activeSegmentIndex(segments, playheadMs)
    val activeTakeId = segments.getOrNull(activeIdx)?.takeId
    val canSplit = !locked && splitCompAt(segments, playheadMs) != segments
    val stripShape = RoundedCornerShape(4.dp)
    fun snap(ms: Long): Long =
        ((ms.coerceIn(rangeStart, rangeEnd) + 25L) / 50L * 50L).coerceIn(rangeStart, rangeEnd)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "COMP TAKES",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = trackName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Tap the strip to move the playhead, split there, then pick the take that plays in that part. APPLY writes normal clips and keeps the original takes; Undo works.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "RANGE " + formatCompTime(rangeStart) + " – " + formatCompTime(rangeEnd),
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = takes.size.toString() + " TAKES",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                        color = StudioTextSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(stripShape)
                        .background(StudioPanelSunken)
                        .border(1.dp, StudioBorder, stripShape)
                        .pointerInput(locked, rangeStart, rangeEnd) {
                            detectTapGestures { pos ->
                                if (!locked && size.width > 0) {
                                    val frac = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val raw = rangeStart +
                                        (frac * (rangeEnd - rangeStart).toFloat()).toLong()
                                    playheadMs = snap(raw)
                                }
                            }
                        }
                        .semantics {
                            contentDescription =
                                "Comp map from " + formatCompTime(rangeStart) + " to " +
                                formatCompTime(rangeEnd) + ". Playhead " +
                                formatCompTime(playheadMs) + "."
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val span = (rangeEnd - rangeStart).toFloat().coerceAtLeast(1f)
                    fun xOf(ms: Long): Float =
                        ((ms - rangeStart).toFloat() / span * w).coerceIn(0f, w)
                    segments.forEach { seg ->
                        val left = xOf(seg.startMs)
                        val right = xOf(seg.endMs)
                        val colorIndex = takeIndexById[seg.takeId] ?: 0
                        val color = TrackColors[colorIndex % TrackColors.size]
                        drawRect(
                            color = color.copy(alpha = 0.85f),
                            topLeft = Offset(left, 0f),
                            size = Size((right - left).coerceAtLeast(1f), h),
                        )
                        drawLine(
                            color = StudioPanelRaised,
                            start = Offset(left, 0f),
                            end = Offset(left, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val px = xOf(playheadMs)
                    drawLine(
                        color = Accent,
                        start = Offset(px, 0f),
                        end = Offset(px, h),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "PLAYHEAD " + formatCompTime(playheadMs),
                        style = StudioReadoutSmall.copy(fontSize = 9.sp),
                        color = StudioTextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    val activeLabel = activeTakeId?.let { id ->
                        val i = takeIndexById[id] ?: return@let null
                        "PART USES TAKE " + (i + 1).toString()
                    } ?: "NO PART SELECTED"
                    Text(
                        text = activeLabel,
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
                        color = StudioTextSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(
                        text = "SPLIT",
                        onClick = { segments = splitCompAt(segments, playheadMs) },
                        enabled = canSplit,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Split the comp part at the playhead",
                    )
                    BarButton(
                        text = "RESET",
                        onClick = {
                            segments = initial
                            playheadMs = (rangeStart + rangeEnd) / 2L
                        },
                        enabled = !locked && segments != initial,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Reset comp edits",
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    takes.forEachIndexed { index, take ->
                        val color = TrackColors[index % TrackColors.size]
                        val isActive = take.id == activeTakeId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(stripShape)
                                .background(if (isActive) StudioPanelSunken else StudioPanel)
                                .border(
                                    1.dp,
                                    if (isActive) color else StudioHairline,
                                    stripShape,
                                )
                                .clickable(
                                    enabled = !locked,
                                    onClickLabel = "Use take under playhead",
                                    role = Role.Button,
                                ) {
                                    segments = assignCompTake(segments, playheadMs, take.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .semantics {
                                    contentDescription =
                                        "Take " + (index + 1) + " from " +
                                        formatCompTime(take.startMs) + " to " +
                                        formatCompTime(take.startMs + take.durationMs) +
                                        (if (isActive) ", used under playhead" else "") +
                                        ". Tap to use in the part under the playhead."
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(28.dp)
                                    .background(color),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "TAKE " + (index + 1) + if (isActive) " · ACTIVE" else "",
                                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                                    color = if (isActive) color else StudioTextPrimary,
                                )
                                Text(
                                    text = formatCompTime(take.startMs) + " – " +
                                        formatCompTime(take.startMs + take.durationMs) + " · " +
                                        formatCompSeconds(take.durationMs),
                                    style = StudioReadoutSmall.copy(fontSize = 9.sp),
                                    color = StudioTextSecondary,
                                )
                            }
                        }
                    }
                }
                if (locked) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Stop recording or exporting before comping.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(
                        text = "CANCEL",
                        onClick = onDismiss,
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Cancel comping",
                    )
                    BarButton(
                        text = "APPLY COMP",
                        onClick = { onApply(segments) },
                        enabled = !locked,
                        active = true,
                        height = 34.dp,
                        modifier = Modifier.weight(1.4f),
                        contentDescription = "Apply comp to the track",
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}
