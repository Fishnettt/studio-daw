package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.AutomationPoint
import com.studio.data.model.Track
import com.studio.data.model.automationValueAt
import com.studio.data.model.normalizedAutomation
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Automation lanes available on every track. */
internal enum class AutoLane(val title: String, val short: String) {
    Volume("Volume", "VOL"),
    Pan("Pan", "PAN"),
    Reverb("Reverb", "REV"),
    Delay("Delay", "DLY"),
}

private class AutoSpec(
    val min: Float,
    val max: Float,
    val step: Float,
    val empty: Float,
    val lines: List<Float>,
    val axisLabel: String,
    val hint: String,
    val readout: (Float) -> String,
) {
    fun quantize(value: Float): Float {
        val clamped = value.coerceIn(min, max)
        val steps = (clamped - min) / step
        return (min + steps.roundToInt() * step).coerceIn(min, max)
    }
}

private class AutoDrag(
    val index: Int,
    val origMs: Long,
    val origValue: Float,
    val accX: Float,
    val accY: Float,
    val current: List<AutomationPoint>,
)

private fun autoSpec(lane: AutoLane, track: Track): AutoSpec = when (lane) {
    AutoLane.Volume -> AutoSpec(
        min = 0f,
        max = 1.5f,
        step = 0.01f,
        empty = 1f,
        lines = listOf(0f, 0.5f, 1f, 1.5f),
        axisLabel = "1.5x top · 1.0x line · 0 bottom",
        hint = "Rides the track fader post-FX, including its sends. Holds the first and last point; empty lane = unity.",
        readout = { percentOf(it).toString() + "% of fader" },
    )
    AutoLane.Pan -> AutoSpec(
        min = -1f,
        max = 1f,
        step = 0.02f,
        empty = track.pan.coerceIn(-1f, 1f),
        lines = listOf(-1f, 0f, 1f),
        axisLabel = "R top · C middle · L bottom",
        hint = "Moves the track left/right with constant-power panning. Empty lane = the Pan knob value.",
        readout = { panLabel(it) + " pan" },
    )
    AutoLane.Reverb -> AutoSpec(
        min = 0f,
        max = 1f,
        step = 0.01f,
        empty = track.reverbSend.coerceIn(0f, 1f),
        lines = listOf(0f, 0.5f, 1f),
        axisLabel = "100% top · 50% line · 0 bottom",
        hint = "Rides the post-fader reverb send. Empty lane = the Send knob value.",
        readout = { percentOf(it).toString() + "% reverb send" },
    )
    AutoLane.Delay -> AutoSpec(
        min = 0f,
        max = 1f,
        step = 0.01f,
        empty = track.delaySend.coerceIn(0f, 1f),
        lines = listOf(0f, 0.5f, 1f),
        axisLabel = "100% top · 50% line · 0 bottom",
        hint = "Rides the post-fader delay send. Empty lane = the Send knob value.",
        readout = { percentOf(it).toString() + "% delay send" },
    )
}

private fun percentOf(value: Float): Int = (value * 100f).roundToInt()

private fun panLabel(value: Float): String {
    val pct = (abs(value) * 100f).roundToInt()
    return when {
        pct == 0 -> "C"
        value < 0f -> "L $pct"
        else -> "R $pct"
    }
}

private fun lanePoints(track: Track, lane: AutoLane): List<AutomationPoint> = when (lane) {
    AutoLane.Volume -> track.automation
    AutoLane.Pan -> track.panAutomation
    AutoLane.Reverb -> track.reverbAutomation
    AutoLane.Delay -> track.delayAutomation
}

private fun autoX(timeMs: Long, width: Float, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (timeMs.toFloat() / durationMs.toFloat()) * width

private fun autoY(value: Float, height: Float, spec: AutoSpec): Float {
    val span = spec.max - spec.min
    return height * (1f - (value.coerceIn(spec.min, spec.max) - spec.min) / span)
}

private fun autoValueAtY(y: Float, height: Float, spec: AutoSpec): Float {
    val span = spec.max - spec.min
    return (spec.min + (1f - y / height) * span).coerceIn(spec.min, spec.max)
}

private fun autoHitIndex(
    offset: Offset,
    points: List<AutomationPoint>,
    width: Float,
    height: Float,
    durationMs: Long,
    spec: AutoSpec,
    radius: Float,
): Int? {
    var best: Int? = null
    var bestDist = radius
    points.forEachIndexed { index, point ->
        val dx = offset.x - autoX(point.timeMs, width, durationMs)
        val dy = offset.y - autoY(point.gain, height, spec)
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist <= bestDist) {
            bestDist = dist
            best = index
        }
    }
    return best
}

/**
 * Track automation lane editor: pick Volume, Pan, Reverb send or Delay send,
 * tap empty space to add a breakpoint, drag a breakpoint to move it, delete or
 * clear. Curves are evaluated the same way in playback and export.
 */
@Composable
internal fun AutomationDialog(
    track: Track,
    durationMs: Long,
    playheadMs: Long,
    locked: Boolean,
    onChange: (AutoLane, List<AutomationPoint>) -> Unit,
    onDismiss: () -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    var lane by remember { mutableStateOf(AutoLane.Volume) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var drag by remember { mutableStateOf<AutoDrag?>(null) }
    val spec = autoSpec(lane, track)
    val points = lanePoints(track, lane)
    val shown = drag?.current ?: points
    val selectedPoint = selected?.let { shown.getOrNull(it) }
    val trackColor = TrackColors[track.colorIndex.coerceIn(0, TrackColors.lastIndex)]

    fun switchLane(next: AutoLane) {
        if (next == lane) return
        selected = null
        drag = null
        lane = next
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = lane.title.uppercase(Locale.US) + " AUTOMATION",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.name.ifBlank { "Track" },
                    style = MaterialTheme.typography.titleMedium,
                    color = trackColor,
                    maxLines = 1,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AutoLane.values().forEach { item ->
                        BarButton(
                            text = item.short,
                            onClick = { switchLane(item) },
                            active = item == lane,
                            accent = item == lane,
                            height = 30.dp,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = item.title + " automation lane" },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(StudioPanelSunken)
                        .border(1.dp, StudioBorder)
                        .semantics {
                            contentDescription = lane.title + " automation graph for " + track.name
                        }
                        .pointerInput(lane, points, safeDuration, locked) {
                            if (locked) return@pointerInput
                            detectTapGestures { offset ->
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val hitRadius = 20.dp.toPx()
                                val hit = autoHitIndex(offset, points, w, h, safeDuration, spec, hitRadius)
                                if (hit != null) {
                                    selected = hit
                                } else if (w > 0f && h > 0f) {
                                    val rawMs = (offset.x / w * safeDuration).roundToLong()
                                    val timeMs = ((rawMs + 25L) / 50L * 50L).coerceIn(0L, safeDuration)
                                    val value = spec.quantize(autoValueAtY(offset.y, h, spec))
                                    val updated = (points + AutomationPoint(timeMs, value))
                                        .normalizedAutomation(spec.min, spec.max)
                                    selected = updated.indexOfFirst { it.timeMs == timeMs }
                                    onChange(lane, updated)
                                }
                            }
                        }
                        .pointerInput(lane, points, safeDuration, locked) {
                            if (locked) return@pointerInput
                            val hitRadius = 20.dp.toPx()
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    val hit = autoHitIndex(offset, points, w, h, safeDuration, spec, hitRadius)
                                    if (hit != null) {
                                        selected = hit
                                        drag = AutoDrag(
                                            index = hit,
                                            origMs = points[hit].timeMs,
                                            origValue = points[hit].gain,
                                            accX = 0f,
                                            accY = 0f,
                                            current = points,
                                        )
                                    }
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val d = drag ?: return@detectDragGestures
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    if (w <= 0f || h <= 0f) return@detectDragGestures
                                    val accX = d.accX + amount.x
                                    val accY = d.accY + amount.y
                                    val orig = points.getOrNull(d.index) ?: return@detectDragGestures
                                    val rawMs = d.origMs + (accX / w * safeDuration).roundToLong()
                                    val snappedMs = ((rawMs + 5L) / 10L * 10L).coerceIn(0L, safeDuration)
                                    val rawValue = d.origValue - accY / h * (spec.max - spec.min)
                                    val snappedValue = spec.quantize(rawValue)
                                    val moved = AutomationPoint(snappedMs, snappedValue)
                                    val current = (points.filterIndexed { i, _ -> i != d.index } + moved)
                                        .normalizedAutomation(spec.min, spec.max)
                                    drag = AutoDrag(
                                        index = selected ?: d.index,
                                        origMs = d.origMs,
                                        origValue = d.origValue,
                                        accX = accX,
                                        accY = accY,
                                        current = current,
                                    )
                                    selected = current.indexOfFirst { it.timeMs == snappedMs }
                                },
                                onDragEnd = {
                                    val d = drag
                                    drag = null
                                    if (d != null) {
                                        val updated = d.current
                                        onChange(lane, updated)
                                        selected = selected?.takeIf { it in updated.indices }
                                    }
                                },
                                onDragCancel = {
                                    drag = null
                                    selected = null
                                },
                            )
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    for (line in spec.lines) {
                        val y = autoY(line, h, spec)
                        drawLine(
                            color = StudioBorder.copy(alpha = if (line == 0f) 0.9f else 0.55f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val baseY = autoY(spec.empty, h, spec)
                    drawLine(
                        color = StudioTextMuted.copy(alpha = 0.55f),
                        start = Offset(0f, baseY),
                        end = Offset(w, baseY),
                        strokeWidth = 1.dp.toPx(),
                    )
                    for (i in 1..3) {
                        val x = w * i / 4f
                        drawLine(
                            color = StudioBorder.copy(alpha = 0.4f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val px = autoX(playheadMs, w, safeDuration)
                    if (playheadMs in 0..safeDuration) {
                        drawLine(
                            color = StudioTextPrimary.copy(alpha = 0.45f),
                            start = Offset(px, 0f),
                            end = Offset(px, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val path = Path()
                    path.moveTo(0f, autoY(shown.automationValueAt(0L, spec.empty), h, spec))
                    for (point in shown) {
                        path.lineTo(autoX(point.timeMs, w, safeDuration), autoY(point.gain, h, spec))
                    }
                    path.lineTo(w, autoY(shown.automationValueAt(safeDuration, spec.empty), h, spec))
                    drawPath(
                        path = path,
                        color = if (locked) trackColor.copy(alpha = 0.5f) else trackColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()),
                    )
                    shown.forEachIndexed { index, point ->
                        val center = Offset(autoX(point.timeMs, w, safeDuration), autoY(point.gain, h, spec))
                        val isSelected = selected == index
                        drawCircle(
                            color = if (isSelected) StudioTextPrimary else StudioPanelSunken,
                            radius = (if (isSelected) 6.5.dp else 5.dp).toPx(),
                            center = center,
                        )
                        drawCircle(
                            color = trackColor,
                            radius = (if (isSelected) 4.dp else 3.dp).toPx(),
                            center = center,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "0 s",
                        style = StudioReadoutSmall.copy(fontSize = 8.sp),
                        color = StudioTextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = spec.axisLabel,
                        style = StudioReadoutSmall.copy(fontSize = 8.sp),
                        color = StudioTextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(2f),
                    )
                    Text(
                        text = formatSeconds(safeDuration),
                        style = StudioReadoutSmall.copy(fontSize = 8.sp),
                        color = StudioTextMuted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (selectedPoint != null) {
                        "Point " + ((selected ?: 0) + 1) + "/" + shown.size + " · " +
                            formatSeconds(selectedPoint.timeMs) + " · " + spec.readout(selectedPoint.gain) +
                            " · drag to move"
                    } else if (shown.isEmpty()) {
                        "No points yet · tap the graph to add one · empty lane = " + spec.readout(spec.empty)
                    } else {
                        shown.size.toString() + " points · tap a point to select, tap empty space to add"
                    },
                    style = StudioReadoutSmall.copy(fontSize = 9.sp),
                    color = if (locked) StudioTextMuted else StudioTextSecondary,
                )
                if (locked) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Automation is locked while recording or exporting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(
                        text = "DELETE",
                        onClick = {
                            val idx = selected
                            if (idx != null && idx in points.indices) {
                                val updated = points.filterIndexed { i, _ -> i != idx }
                                selected = null
                                drag = null
                                onChange(lane, updated)
                            }
                        },
                        enabled = !locked && selectedPoint != null,
                        danger = true,
                        height = 32.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Delete selected automation point",
                    )
                    BarButton(
                        text = "CLEAR ALL",
                        onClick = {
                            selected = null
                            drag = null
                            onChange(lane, emptyList())
                        },
                        enabled = !locked && points.isNotEmpty(),
                        danger = true,
                        height = 32.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Clear all automation points",
                    )
                    BarButton(
                        text = "DONE",
                        onClick = onDismiss,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Close automation editor",
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = spec.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}

private fun formatSeconds(ms: Long): String {
    val totalSec = (ms / 1000.0)
    return String.format(Locale.US, "%.1f s", totalSec)
}
