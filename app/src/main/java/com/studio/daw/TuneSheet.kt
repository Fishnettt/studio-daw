package com.studio.daw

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.design.Accent
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlin.math.roundToInt

private val TUNE_ROOTS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
private val TUNE_SCALES = listOf("CHROMATIC", "MAJOR", "MINOR")

internal fun formatTuneScale(scaleId: Int): String = TUNE_SCALES.getOrElse(scaleId) { "CHROMATIC" }

/**
 * Offline auto-tune dialog: pick key, scale and strength, then render a tuned
 * copy of the clip's audio. Non-destructive: the clip keeps its position,
 * fades, gain, speed and trim; Undo brings the original audio back.
 */
@Composable
internal fun TuneDialog(
    trackName: String,
    busy: Boolean,
    onApply: (key: Int, scaleId: Int, strength: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var key by remember { mutableStateOf(0) }
    var scaleId by remember { mutableStateOf(0) }
    var strength by remember { mutableStateOf(1f) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "AUTO-TUNE",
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
                    text = "Snaps a monophonic vocal or solo line toward the nearest note. Renders a tuned copy of this clip's audio; Undo restores the original.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "KEY",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    BarButton(
                        text = "−",
                        onClick = { key = (key + 11) % 12 },
                        enabled = !busy,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "Previous key",
                    )
                    Text(
                        text = TUNE_ROOTS[key],
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioTextPrimary,
                        modifier = Modifier.weight(1.1f),
                    )
                    BarButton(
                        text = "+",
                        onClick = { key = (key + 1) % 12 },
                        enabled = !busy,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "Next key",
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TUNE_SCALES.forEachIndexed { index, label ->
                        BarButton(
                            text = label,
                            onClick = { scaleId = index },
                            active = scaleId == index,
                            enabled = !busy,
                            height = 30.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = label.lowercase() + " scale",
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "STRENGTH",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    BarButton(
                        text = "−",
                        onClick = { strength = (strength - 0.1f).coerceIn(0.1f, 1f) },
                        enabled = !busy && strength > 0.1f,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "Less tuning strength",
                    )
                    Text(
                        text = (strength * 100f).roundToInt().toString() + "%",
                        style = StudioReadoutSmall,
                        color = StudioTextPrimary,
                        modifier = Modifier.weight(1.1f),
                    )
                    BarButton(
                        text = "+",
                        onClick = { strength = (strength + 0.1f).coerceIn(0.1f, 1f) },
                        enabled = !busy && strength < 1f,
                        accent = false,
                        height = 32.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "More tuning strength",
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when (scaleId) {
                        0 -> "Chromatic: snaps to the nearest semitone (at most ±50 cents)."
                        1 -> "Major: snaps to notes of " + TUNE_ROOTS[key] + " major."
                        else -> "Minor: snaps to notes of " + TUNE_ROOTS[key] + " natural minor."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted,
                )
                if (busy) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tuning this clip… keep the app open until it finishes.",
                        style = StudioReadoutSmall.copy(fontSize = 9.sp),
                        color = StudioTextSecondary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(
                        text = "CANCEL",
                        onClick = onDismiss,
                        enabled = !busy,
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Cancel auto-tune",
                    )
                    BarButton(
                        text = if (busy) "TUNING…" else "APPLY",
                        onClick = { onApply(key, scaleId, strength) },
                        enabled = !busy,
                        active = true,
                        height = 34.dp,
                        modifier = Modifier.weight(1.3f),
                        contentDescription = "Apply auto-tune to this clip",
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}
