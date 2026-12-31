package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.studio.audio.AudioEngine
import com.studio.data.model.MasterAnalysis
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import java.util.Locale
import kotlinx.coroutines.delay

private const val ANALYZER_SCOPE_FRAMES = 4096

@Composable
internal fun AnalyzerDialog(onDismiss: () -> Unit) {
    val buffer = remember { FloatArray(ANALYZER_SCOPE_FRAMES * 2) }
    val liveBands = remember { FloatArray(MasterAnalysis.BAND_COUNT) }
    val livePeaks = remember { FloatArray(MasterAnalysis.BAND_COUNT) }
    var bands by remember { mutableStateOf(FloatArray(MasterAnalysis.BAND_COUNT)) }
    var peaks by remember { mutableStateOf(FloatArray(MasterAnalysis.BAND_COUNT)) }
    var correlation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            val filled = AudioEngine.getMasterScope(buffer)
            if (filled > 0) {
                MasterAnalysis.spectrumBands(buffer, filled, out = liveBands)
                correlation = MasterAnalysis.correlation(buffer, filled)
                for (i in 0 until MasterAnalysis.BAND_COUNT) {
                    val target = liveBands[i]
                    livePeaks[i] = if (target >= livePeaks[i]) {
                        target
                    } else {
                        (livePeaks[i] - 0.025f).coerceAtLeast(target)
                    }
                }
                bands = liveBands.copyOf()
                peaks = livePeaks.copyOf()
            }
            delay(50L)
        }
    }
    val corrLabel = String.format(Locale.US, "%+.2f", correlation)
    val phaseLabel = when {
        correlation > 0.5f -> "IN PHASE"
        correlation >= -0.2f -> "WIDE"
        else -> "OUT OF PHASE"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "MASTER ANALYZER",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Live stereo output · 43 ms window",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "SPECTRUM",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                    )
                    Text(
                        text = "40 Hz – 16 kHz · dB scale",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp),
                ) {
                    drawRect(color = StudioPanelSunken)
                    for (line in listOf(0.25f, 0.5f, 0.75f)) {
                        val y = size.height * line
                        drawLine(
                            color = StudioBorder.copy(alpha = 0.55f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f,
                        )
                    }
                    val n = MasterAnalysis.BAND_COUNT
                    val gap = 2.dp.toPx()
                    val barWidth = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
                    for (i in 0 until n) {
                        val value = bands.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                        val x = i * (barWidth + gap)
                        val h = (value * size.height).coerceAtLeast(1f)
                        drawRect(
                            color = Accent.copy(alpha = 0.35f + 0.65f * value),
                            topLeft = Offset(x, size.height - h),
                            size = Size(barWidth, h),
                        )
                        val peak = peaks.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                        if (peak > 0.01f) {
                            val y = size.height - peak * size.height
                            drawLine(
                                color = StudioTextPrimary.copy(alpha = 0.85f),
                                start = Offset(x, y.coerceIn(0f, size.height - 1f)),
                                end = Offset(x + barWidth, y.coerceIn(0f, size.height - 1f)),
                                strokeWidth = 1.5.dp.toPx(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (label in listOf("40", "160", "630", "2.5k", "16k")) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextMuted,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "STEREO CORRELATION",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                    )
                    Text(
                        text = corrLabel + " · " + phaseLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (correlation < -0.2f) StudioTextPrimary else StudioTextSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp),
                ) {
                    drawRect(color = StudioPanelSunken)
                    val center = size.width * 0.5f
                    drawLine(
                        color = StudioBorder,
                        start = Offset(center, 0f),
                        end = Offset(center, size.height),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                    val marker = ((correlation + 1f) * 0.5f).coerceIn(0f, 1f) * size.width
                    val left = minOf(center, marker)
                    val right = maxOf(center, marker)
                    drawRect(
                        color = Accent.copy(alpha = 0.55f),
                        topLeft = Offset(left, size.height * 0.18f),
                        size = Size((right - left).coerceAtLeast(0f), size.height * 0.64f),
                    )
                    drawLine(
                        color = Accent,
                        start = Offset(marker.coerceIn(0f, size.width), 0f),
                        end = Offset(marker.coerceIn(0f, size.width), size.height),
                        strokeWidth = 3.dp.toPx(),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (label in listOf("-1 OUT", "0 WIDE", "+1 MONO")) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextMuted,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Bars show level per band; thin lines hold recent peaks. Correlation near +1 is centred mono, near 0 is wide, negative means L/R partially cancel in mono.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("DONE", color = StudioTextPrimary)
            }
        },
    )
}
