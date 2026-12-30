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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studio.data.model.MASTER_LIMITER_CEILING_MAX_DB
import com.studio.data.model.MASTER_LIMITER_CEILING_MIN_DB
import com.studio.data.model.MASTER_LIMITER_DEFAULT_CEILING_DB
import com.studio.data.model.MASTER_LIMITER_DEFAULT_RELEASE_MS
import com.studio.data.model.MASTER_LIMITER_RELEASE_MAX_MS
import com.studio.data.model.MASTER_LIMITER_RELEASE_MIN_MS
import com.studio.design.Accent
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun LimiterDialog(
    enabled: Boolean,
    ceilingDb: Float,
    releaseMs: Float,
    locked: Boolean,
    onEnabledChange: () -> Unit,
    onCeilingChange: (Float) -> Unit,
    onReleaseChange: (Float) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ceiling = ceilingDb.coerceIn(MASTER_LIMITER_CEILING_MIN_DB, MASTER_LIMITER_CEILING_MAX_DB)
    val release = releaseMs.coerceIn(MASTER_LIMITER_RELEASE_MIN_MS, MASTER_LIMITER_RELEASE_MAX_MS)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "MASTER LIMITER",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Brickwall ceiling · release",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column {
                Text(
                    text = "Catches peaks on the master output after the fader, trim and master EQ. The ceiling sets the highest level that can reach a file or speaker; release sets how quickly gain recovers after a loud hit. The master strip shows live gain reduction.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "LIMITER",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    BarButton(
                        text = if (enabled) "ON" else "OFF",
                        onClick = onEnabledChange,
                        enabled = !locked,
                        active = enabled,
                        accent = enabled,
                        height = 30.dp,
                        contentDescription = if (enabled) {
                            "Master limiter on. Tap to turn off"
                        } else {
                            "Master limiter off. Tap to turn on"
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LabeledKnob(
                        label = "Ceiling",
                        valueText = String.format(Locale.US, "%.1f dB", ceiling),
                        value = ((ceiling - MASTER_LIMITER_CEILING_MIN_DB) /
                            (MASTER_LIMITER_CEILING_MAX_DB - MASTER_LIMITER_CEILING_MIN_DB))
                            .coerceIn(0f, 1f),
                        onChange = {
                            onCeilingChange(
                                MASTER_LIMITER_CEILING_MIN_DB +
                                    it * (MASTER_LIMITER_CEILING_MAX_DB -
                                        MASTER_LIMITER_CEILING_MIN_DB),
                            )
                        },
                        contentDescription = "Limiter ceiling " +
                            String.format(Locale.US, "%.1f dB", ceiling),
                        modifier = Modifier.weight(1f),
                        color = Accent,
                        enabled = !locked && enabled,
                        size = 48.dp,
                    )
                    LabeledKnob(
                        label = "Release",
                        valueText = release.roundToInt().toString() + " ms",
                        value = ((release - MASTER_LIMITER_RELEASE_MIN_MS) /
                            (MASTER_LIMITER_RELEASE_MAX_MS - MASTER_LIMITER_RELEASE_MIN_MS))
                            .coerceIn(0f, 1f),
                        onChange = {
                            onReleaseChange(
                                MASTER_LIMITER_RELEASE_MIN_MS +
                                    it * (MASTER_LIMITER_RELEASE_MAX_MS -
                                        MASTER_LIMITER_RELEASE_MIN_MS),
                            )
                        },
                        contentDescription = "Limiter release " + release.roundToInt() + " ms",
                        modifier = Modifier.weight(1f),
                        color = Accent,
                        enabled = !locked && enabled,
                        size = 48.dp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Default: " +
                        String.format(Locale.US, "%.1f", MASTER_LIMITER_DEFAULT_CEILING_DB) +
                        " dB ceiling, " + MASTER_LIMITER_DEFAULT_RELEASE_MS.roundToInt() +
                        " ms release. Lower ceilings leave more headroom for streaming; shorter releases keep transients punchier.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                if (locked) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Stop recording or exporting to change the limiter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onReset,
                    enabled = !locked && (ceiling != MASTER_LIMITER_DEFAULT_CEILING_DB ||
                        release != MASTER_LIMITER_DEFAULT_RELEASE_MS),
                ) {
                    Text("RESET", color = StudioTextSecondary)
                }
                TextButton(onClick = onDismiss) {
                    Text("DONE", color = StudioTextPrimary)
                }
            }
        },
    )
}
