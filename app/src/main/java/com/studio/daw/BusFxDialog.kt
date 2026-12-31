package com.studio.daw

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studio.data.model.Bus
import com.studio.data.model.COMP_ATTACK_DEFAULT_MS
import com.studio.data.model.COMP_ATTACK_MAX_MS
import com.studio.data.model.COMP_ATTACK_MIN_MS
import com.studio.data.model.COMP_KNEE_DEFAULT_DB
import com.studio.data.model.COMP_KNEE_MAX_DB
import com.studio.data.model.COMP_MAKEUP_DEFAULT_DB
import com.studio.data.model.COMP_MAKEUP_MAX_DB
import com.studio.data.model.COMP_RELEASE_DEFAULT_MS
import com.studio.data.model.COMP_RELEASE_MAX_MS
import com.studio.data.model.COMP_RELEASE_MIN_MS
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun BusFxDialog(
    index: Int,
    bus: Bus,
    locked: Boolean,
    onChange: (Bus) -> Unit,
    onOpenAutomation: () -> Unit,
    onDismiss: () -> Unit,
) {
    val color = trackColor((3 + index) % TrackColors.size)
    val name = bus.name.ifBlank { "Bus " + (index + 1) }
    val cleanSends = Bus(
        id = bus.id,
        name = bus.name,
        reverbSend = 0f,
        delaySend = 0f,
        compEnabled = false,
        compThresholdDb = -18f,
        compRatio = 4f,
        compAttackMs = COMP_ATTACK_DEFAULT_MS,
        compReleaseMs = COMP_RELEASE_DEFAULT_MS,
        compKneeDb = COMP_KNEE_DEFAULT_DB,
        compMakeupDb = COMP_MAKEUP_DEFAULT_DB,
    )
    val dirty = bus.reverbSend != 0f || bus.delaySend != 0f || bus.compEnabled ||
        bus.compThresholdDb != -18f || bus.compRatio != 4f ||
        bus.compAttackMs != COMP_ATTACK_DEFAULT_MS ||
        bus.compReleaseMs != COMP_RELEASE_DEFAULT_MS ||
        bus.compKneeDb != COMP_KNEE_DEFAULT_DB ||
        bus.compMakeupDb != COMP_MAKEUP_DEFAULT_DB
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "BUS FX",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Bus " + (index + 1) + " · " + name,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Bus compressor runs after bus EQ and before the fader, on every track, the beat and every drum routed to this bus. Sends feed the shared reverb and delay returns after the bus fader.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "COMPRESSOR",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioTextPrimary,
                        )
                        Text(
                            text = if (bus.compEnabled) "Active on this bus" else "Off · settings kept",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    BarButton(
                        text = if (bus.compEnabled) "ON" else "OFF",
                        onClick = { onChange(bus.copy(compEnabled = !bus.compEnabled)) },
                        enabled = !locked,
                        active = bus.compEnabled,
                        accent = bus.compEnabled,
                        height = 30.dp,
                        contentDescription = if (bus.compEnabled) {
                            "Bus compressor on. Tap to turn off"
                        } else {
                            "Bus compressor off. Tap to turn on"
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Threshold",
                    valueText = bus.compThresholdDb.roundToInt().toString() + " dB",
                    value = bus.compThresholdDb.coerceIn(-60f, 0f),
                    range = -60f..0f,
                    steps = 59,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor threshold " + bus.compThresholdDb.roundToInt() + " decibels",
                    onChange = { onChange(bus.copy(compThresholdDb = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Ratio",
                    valueText = String.format(Locale.US, "%.1f:1", bus.compRatio),
                    value = bus.compRatio.coerceIn(1f, 20f),
                    range = 1f..20f,
                    steps = 37,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor ratio " + String.format(Locale.US, "%.1f", bus.compRatio) + " to one",
                    onChange = { onChange(bus.copy(compRatio = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Attack",
                    valueText = if (bus.compAttackMs < 10f) String.format(Locale.US, "%.1f ms", bus.compAttackMs) else bus.compAttackMs.roundToInt().toString() + " ms",
                    value = bus.compAttackMs.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS),
                    range = COMP_ATTACK_MIN_MS..COMP_ATTACK_MAX_MS,
                    steps = 198,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor attack " + bus.compAttackMs.roundToInt() + " milliseconds",
                    onChange = { onChange(bus.copy(compAttackMs = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Release",
                    valueText = bus.compReleaseMs.roundToInt().toString() + " ms",
                    value = bus.compReleaseMs.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS),
                    range = COMP_RELEASE_MIN_MS..COMP_RELEASE_MAX_MS,
                    steps = 97,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor release " + bus.compReleaseMs.roundToInt() + " milliseconds",
                    onChange = { onChange(bus.copy(compReleaseMs = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Knee",
                    valueText = bus.compKneeDb.roundToInt().toString() + " dB",
                    value = bus.compKneeDb.coerceIn(0f, COMP_KNEE_MAX_DB),
                    range = 0f..COMP_KNEE_MAX_DB,
                    steps = 23,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor knee " + bus.compKneeDb.roundToInt() + " decibels",
                    onChange = { onChange(bus.copy(compKneeDb = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Makeup",
                    valueText = String.format(Locale.US, "%.1f dB", bus.compMakeupDb),
                    value = bus.compMakeupDb.coerceIn(0f, COMP_MAKEUP_MAX_DB),
                    range = 0f..COMP_MAKEUP_MAX_DB,
                    steps = 47,
                    color = color,
                    enabled = !locked && bus.compEnabled,
                    desc = "Bus compressor makeup " + String.format(Locale.US, "%.1f", bus.compMakeupDb) + " decibels",
                    onChange = { onChange(bus.copy(compMakeupDb = it)) },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "SENDS",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                BusFxSlider(
                    label = "Reverb send",
                    valueText = (bus.reverbSend * 100f).roundToInt().toString() + "%",
                    value = bus.reverbSend.coerceIn(0f, 1f),
                    range = 0f..1f,
                    steps = 99,
                    color = color,
                    enabled = !locked,
                    desc = "Bus reverb send " + (bus.reverbSend * 100f).roundToInt() + " percent",
                    onChange = { onChange(bus.copy(reverbSend = it)) },
                )
                Spacer(Modifier.height(8.dp))
                BusFxSlider(
                    label = "Delay send",
                    valueText = (bus.delaySend * 100f).roundToInt().toString() + "%",
                    value = bus.delaySend.coerceIn(0f, 1f),
                    range = 0f..1f,
                    steps = 99,
                    color = color,
                    enabled = !locked,
                    desc = "Bus delay send " + (bus.delaySend * 100f).roundToInt() + " percent",
                    onChange = { onChange(bus.copy(delaySend = it)) },
                )
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpenAutomation) {
                    Text("AUTO", color = StudioTextPrimary)
                }
                TextButton(
                    onClick = { onChange(cleanSends) },
                    enabled = !locked && dirty,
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

@Composable
private fun BusFxSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    color: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    desc: String,
    onChange: (Float) -> Unit,
) {
    CompSlider(
        label = label,
        valueText = valueText,
        value = value,
        range = range,
        steps = steps,
        color = color,
        enabled = enabled,
        desc = desc,
        onChange = onChange,
    )
}
