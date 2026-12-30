package com.studio.daw

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.sp
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.BeatPattern
import com.studio.data.model.soundDelaySend
import com.studio.data.model.soundLevel
import com.studio.data.model.soundMutedAt
import com.studio.data.model.soundPan
import com.studio.data.model.soundReverbSend
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import kotlin.math.abs
import kotlin.math.roundToInt

private val DRUM_MIX_LABELS = listOf("KICK", "SNARE", "CLAP", "CHAT", "OHAT", "LTOM", "HTOM", "RIM")

private fun drumPanText(pan: Float): String {
    val p = pan.coerceIn(-1f, 1f)
    if (abs(p) < 0.005f) return "C"
    val pct = (abs(p) * 100f).roundToInt()
    return if (p < 0f) "L" + pct else "R" + pct
}

@Composable
internal fun DrumMixerDialog(
    beat: BeatPattern,
    locked: Boolean,
    onLevel: (Int, Float) -> Unit,
    onPan: (Int, Float) -> Unit,
    onReverb: (Int, Float) -> Unit,
    onDelay: (Int, Float) -> Unit,
    onMute: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "DRUM MIXER",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "8 channels · level, pan, reverb, delay",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Each drum has its own level, pan and post-fader sends into the shared reverb and delay returns. The Beat strip EQ and pan still shape the summed kit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                for (snd in 0 until BEAT_SOUNDS) {
                    val color = TrackColors[snd % TrackColors.size]
                    val level = beat.soundLevel(snd)
                    val pan = beat.soundPan(snd)
                    val rev = beat.soundReverbSend(snd)
                    val dly = beat.soundDelaySend(snd)
                    val muted = beat.soundMutedAt(snd)
                    val label = DRUM_MIX_LABELS.getOrElse(snd) { "DRUM " + (snd + 1) }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(20.dp)
                                .background(color),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (muted) StudioTextMuted else StudioTextPrimary,
                            maxLines = 1,
                        )
                        Spacer(Modifier.weight(1f))
                        BarButton(
                            text = if (muted) "MUTED" else "MUTE",
                            onClick = { onMute(snd) },
                            enabled = !locked,
                            active = muted,
                            danger = muted,
                            height = 28.dp,
                            contentDescription = if (muted) {
                                "Unmute " + label
                            } else {
                                "Mute " + label
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LabeledKnob(
                            label = "Level",
                            valueText = (level * 100f).roundToInt().toString() + "%",
                            value = (level / 1.5f).coerceIn(0f, 1f),
                            onChange = { onLevel(snd, it * 1.5f) },
                            contentDescription = label + " level " +
                                (level * 100f).roundToInt() + " percent",
                            modifier = Modifier.weight(1f),
                            color = color,
                            enabled = !locked,
                            size = 36.dp,
                        )
                        LabeledKnob(
                            label = "Pan",
                            valueText = drumPanText(pan),
                            value = ((pan.coerceIn(-1f, 1f) + 1f) / 2f),
                            onChange = { onPan(snd, it * 2f - 1f) },
                            contentDescription = label + " pan " + drumPanText(pan),
                            modifier = Modifier.weight(1f),
                            color = color,
                            enabled = !locked,
                            bipolar = true,
                            size = 36.dp,
                        )
                        LabeledKnob(
                            label = "Reverb",
                            valueText = (rev * 100f).roundToInt().toString() + "%",
                            value = rev.coerceIn(0f, 1f),
                            onChange = { onReverb(snd, it) },
                            contentDescription = label + " reverb send " +
                                (rev * 100f).roundToInt() + " percent",
                            modifier = Modifier.weight(1f),
                            color = color,
                            enabled = !locked,
                            size = 36.dp,
                        )
                        LabeledKnob(
                            label = "Delay",
                            valueText = (dly * 100f).roundToInt().toString() + "%",
                            value = dly.coerceIn(0f, 1f),
                            onChange = { onDelay(snd, it) },
                            contentDescription = label + " delay send " +
                                (dly * 100f).roundToInt() + " percent",
                            modifier = Modifier.weight(1f),
                            color = color,
                            enabled = !locked,
                            size = 36.dp,
                        )
                    }
                }
                if (locked) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Stop recording or exporting to change the drum mix.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("DONE", color = StudioTextPrimary)
            }
        },
    )
}
