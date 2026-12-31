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
import com.studio.data.model.MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS
import com.studio.data.model.MASTER_LIMITER_DEFAULT_RELEASE_MS
import com.studio.data.model.MASTER_LIMITER_DEFAULT_TRUE_PEAK
import com.studio.data.model.MASTER_LIMITER_LOOKAHEAD_MAX_MS
import com.studio.data.model.MASTER_LIMITER_LOOKAHEAD_MIN_MS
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
    lookaheadMs: Float,
    truePeak: Boolean,
    locked: Boolean,
    onEnabledChange: () -> Unit,
    onCeilingChange: (Float) -> Unit,
    onReleaseChange: (Float) -> Unit,
    onLookaheadChange: (Float) -> Unit,
    onTruePeakChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ceiling = ceilingDb.coerceIn(MASTER_LIMITER_CEILING_MIN_DB, MASTER_LIMITER_CEILING_MAX_DB)
    val release = releaseMs.coerceIn(MASTER_LIMITER_RELEASE_MIN_MS, MASTER_LIMITER_RELEASE_MAX_MS)
    val lookahead = lookaheadMs.coerceIn(MASTER_LIMITER_LOOKAHEAD_MIN_MS, MASTER_LIMITER_LOOKAHEAD_MAX_MS)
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
                    text = "Brickwall ceiling · true peak · lookahead",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column {
                Text(
                    text = "Catches peaks on the master output after the fader, trim and master EQ. Ceiling sets the highest level that can reach a file or speaker; release sets how quickly gain recovers after a loud hit. True peak catches peaks between samples, and lookahead starts turning gain down early so transients stay clean. The master strip shows live gain reduction.",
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
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TRUE PEAK",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioTextPrimary,
                        )
                        Text(
                            text = "4× inter-sample peak detection",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    BarButton(
                        text = if (truePeak) "ON" else "OFF",
                        onClick = { onTruePeakChange(!truePeak) },
                        enabled = !locked && enabled,
                        active = truePeak,
                        accent = truePeak,
                        height = 30.dp,
                        contentDescription = if (truePeak) {
                            "True peak detection on. Tap to turn off"
                        } else {
                            "True peak detection off. Tap to turn on"
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LabeledKnob(
                        label = "Lookahead",
                        valueText = String.format(Locale.US, "%.1f ms", lookahead),
                        value = ((lookahead - MASTER_LIMITER_LOOKAHEAD_MIN_MS) /
                            (MASTER_LIMITER_LOOKAHEAD_MAX_MS - MASTER_LIMITER_LOOKAHEAD_MIN_MS))
                            .coerceIn(0f, 1f),
                        onChange = {
                            onLookaheadChange(
                                MASTER_LIMITER_LOOKAHEAD_MIN_MS +
                                    it * (MASTER_LIMITER_LOOKAHEAD_MAX_MS -
                                        MASTER_LIMITER_LOOKAHEAD_MIN_MS),
                            )
                        },
                        contentDescription = "Limiter lookahead " +
                            String.format(Locale.US, "%.1f ms", lookahead),
                        modifier = Modifier.weight(1f),
                        color = Accent,
                        enabled = !locked && enabled,
                        size = 48.dp,
                    )
                    Text(
                        text = "Gain reduction starts up to " +
                            String.format(Locale.US, "%.1f", lookahead) +
                            " ms before a peak. Longer is cleaner on drums; shorter is more transparent on sustained material.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1.6f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Default: " +
                        String.format(Locale.US, "%.1f", MASTER_LIMITER_DEFAULT_CEILING_DB) +
                        " dB ceiling, " + MASTER_LIMITER_DEFAULT_RELEASE_MS.roundToInt() +
                        " ms release, " + MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS.roundToInt() +
                        " ms lookahead, true peak on. Lower ceilings leave more headroom for streaming; shorter releases keep transients punchier.",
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
                        release != MASTER_LIMITER_DEFAULT_RELEASE_MS ||
                        lookahead != MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS ||
                        truePeak != MASTER_LIMITER_DEFAULT_TRUE_PEAK),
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
