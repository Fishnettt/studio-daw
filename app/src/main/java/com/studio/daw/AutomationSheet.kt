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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.AutomationPoint
import com.studio.data.model.automationGainAt
import com.studio.data.model.normalizedAutomation
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurface
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val AUTO_MAX_GAIN = 1.5f

private class AutoDrag(
    val index: Int,
    val origMs: Long,
    val origGain: Float,
    val base: List<AutomationPoint>,
    val accX: Float,
    val accY: Float,
    val current: List<AutomationPoint>,
)

private fun autoX(timeMs: Long, width: Float, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (timeMs.toFloat() / durationMs.toFloat()) * width

private fun autoY(gain: Float, height: Float): Float =
    height * (1f - gain.coerceIn(0f, AUTO_MAX_GAIN) / AUTO_MAX_GAIN)

private fun autoHitIndex(
    offset: Offset,
    points: List<AutomationPoint>,
    width: Float,
    height: Float,
    durationMs: Long,
    radius: Float,
): Int? {
    var best: Int? = null
    var bestDist = radius
    points.forEachIndexed { index, point ->
        val dx = offset.x - autoX(point.timeMs, width, durationMs)
        val dy = offset.y - autoY(point.gain, height)
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist <= bestDist) {
            bestDist = dist
            best = index
        }
    }
    return best
}

/**
 * Volume automation lane editor: tap empty space to add a breakpoint, drag a
 * breakpoint to move it in time and gain, delete or clear. The curve is the
 * fader ride applied post-FX to the track (before master).
 */
@Composable
internal fun AutomationDialog(
    trackName: String,
    trackColor: Color,
    points: List<AutomationPoint>,
    durationMs: Long,
    playheadMs: Long,
    locked: Boolean,
    onChange: (List<AutomationPoint>) -> Unit,
    onDismiss: () -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    var selected by remember { mutableStateOf<Int?>(null) }
    var drag by remember { mutableStateOf<AutoDrag?>(null) }
    val shown = drag?.current ?: points
    val selectedPoint = selected?.let { shown.getOrNull(it) }
    val selectedGainPercent = selectedPoint?.let { (it.gain * 100f).roundToInt() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "VOLUME AUTOMATION",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = trackName,
                    style = MaterialTheme.typography.titleMedium,
                    color = trackColor,
                    maxLines = 1,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .background(StudioPanelSunken)
                        .border(1.dp, StudioBorder)
                        .pointerInput(points, safeDuration, locked) {
                            if (locked) return@pointerInput
                            detectTapGestures { offset ->
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val hitRadius = 20.dp.toPx()
                                val hit = autoHitIndex(offset, points, w, h, safeDuration, hitRadius)
                                if (hit != null) {
                                    selected = hit
                                } else if (w > 0f && h > 0f) {
                                    val rawMs = (offset.x / w * safeDuration).roundToLong()
                                    val timeMs = ((rawMs + 25L) / 50L * 50L).coerceIn(0L, safeDuration)
                                    val gain = ((1f - offset.y / h) * AUTO_MAX_GAIN)
                                        .coerceIn(0f, AUTO_MAX_GAIN)
                                    val rounded = (gain * 100f).roundToInt() / 100f
                                    val updated = (points + AutomationPoint(timeMs, rounded))
                                        .normalizedAutomation()
                                    selected = updated.indexOfFirst { it.timeMs == timeMs }
                                    onChange(updated)
                                }
                            }
                        }
                        .pointerInput(points, safeDuration, locked) {
                            if (locked) return@pointerInput
                            val hitRadius = 20.dp.toPx()
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    val hit = autoHitIndex(offset, points, w, h, safeDuration, hitRadius)
                                    if (hit != null) {
                                        selected = hit
                                        drag = AutoDrag(
                                            index = hit,
                                            origMs = points[hit].timeMs,
                                            origGain = points[hit].gain,
                                            base = points,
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
                                    val newMs = (d.origMs + (accX / w * safeDuration).roundToLong())
                                        .coerceIn(0L, safeDuration)
                                    val newGain = (d.origGain - accY / h * AUTO_MAX_GAIN)
                                        .coerceIn(0f, AUTO_MAX_GAIN)
                                    val moved = AutomationPoint(
                                        timeMs = (newMs + 5L) / 10L * 10L,
                                        gain = (newGain * 100f).roundToInt() / 100f,
                                    )
                                    val list = d.base.toMutableList()
                                    if (d.index in list.indices) list[d.index] = moved
                                    drag = AutoDrag(
                                        index = d.index,
                                        origMs = d.origMs,
                                        origGain = d.origGain,
                                        base = d.base,
                                        accX = accX,
                                        accY = accY,
                                        current = list,
                                    )
                                },
                                onDragEnd = {
                                    val current = drag
                                    drag = null
                                    if (current != null) {
                                        val moved = current.current.getOrNull(current.index)
                                        val updated = current.current.normalizedAutomation()
                                        selected = if (moved != null) {
                                            updated.indexOfFirst { it.timeMs == moved.timeMs }
                                                .takeIf { it >= 0 }
                                        } else {
                                            null
                                        }
                                        onChange(updated)
                                    }
                                },
                                onDragCancel = { drag = null },
                            )
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    for (g in listOf(0f, 0.5f, 1f, AUTO_MAX_GAIN)) {
                        val y = autoY(g, h)
                        drawLine(
                            color = if (g == 1f) StudioTextMuted.copy(alpha = 0.7f)
                            else StudioBorder.copy(alpha = 0.7f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (g == 1f) 1.5.dp.toPx() else 1.dp.toPx(),
                        )
                    }
                    for (q in 1..3) {
                        val x = w * q / 4f
                        drawLine(
                            color = StudioBorder.copy(alpha = 0.5f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    if (playheadMs in 0L..safeDuration) {
                        val px = autoX(playheadMs, w, safeDuration)
                        drawLine(
                            color = StudioTextPrimary.copy(alpha = 0.45f),
                            start = Offset(px, 0f),
                            end = Offset(px, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    val path = Path()
                    path.moveTo(0f, autoY(shown.automationGainAt(0L), h))
                    for (point in shown) {
                        path.lineTo(autoX(point.timeMs, w, safeDuration), autoY(point.gain, h))
                    }
                    path.lineTo(w, autoY(shown.automationGainAt(safeDuration), h))
                    drawPath(
                        path = path,
                        color = if (locked) trackColor.copy(alpha = 0.5f) else trackColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()),
                    )
                    shown.forEachIndexed { index, point ->
                        val center = Offset(autoX(point.timeMs, w, safeDuration), autoY(point.gain, h))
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
                        text = "1.5x top · 1.0x line · 0 bottom",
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
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        locked -> "Stop recording or exporting to edit automation."
                        selectedPoint != null -> {
                            "Point " + ((selected ?: 0) + 1) + "/" + shown.size + " · " +
                                formatSeconds(selectedPoint.timeMs) + " · " +
                                selectedGainPercent + "% of fader · drag to move"
                        }
                        shown.isEmpty() -> "No automation. Tap the lane to add a point."
                        else -> shown.size.toString() + " points · tap the lane to add · drag a point to move"
                    },
                    style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                                onChange(updated)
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
                            onChange(emptyList())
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
                    text = "Holds the first and last point; empty lane = unity. Rides the track fader post-FX, including its sends.",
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
    return String.format(java.util.Locale.US, "%.1f s", totalSec)
}
