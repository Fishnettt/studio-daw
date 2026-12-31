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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.BeatPattern
import com.studio.data.model.Bus
import com.studio.data.model.SOUND_BUS_FOLLOW
import com.studio.data.model.SOUND_BUS_MASTER
import com.studio.data.model.soundBusRoute
import com.studio.data.model.soundDelaySend
import com.studio.data.model.soundLevel
import com.studio.data.model.soundMutedAt
import com.studio.data.model.soundPan
import com.studio.data.model.soundReverbSend
import com.studio.design.StudioPanelRaised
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

private fun drumRouteLabel(beat: BeatPattern, sound: Int, buses: List<Bus>): String {
    val route = beat.soundBusRoute(sound)
    if (route.isEmpty()) return "BEAT"
    if (route == SOUND_BUS_MASTER) return "MASTER"
    return buses.firstOrNull { it.id == route }?.name?.uppercase()?.take(7) ?: "MASTER"
}

private fun drumRouteDescription(beat: BeatPattern, sound: Int, buses: List<Bus>, beatBusId: String?): String {
    val route = beat.soundBusRoute(sound)
    if (route.isEmpty()) {
        val beatOut = buses.firstOrNull { it.id == beatBusId }?.name ?: "Master"
        return "follows the Beat strip and its output (" + beatOut + ")"
    }
    if (route == SOUND_BUS_MASTER) return "direct to Master, bypassing the Beat strip"
    return "direct to " + (buses.firstOrNull { it.id == route }?.name ?: "a bus") +
        ", bypassing the Beat strip"
}

@Composable
internal fun DrumMixerDialog(
    beat: BeatPattern,
    locked: Boolean,
    buses: List<Bus> = emptyList(),
    beatBusId: String? = null,
    onLevel: (Int, Float) -> Unit,
    onPan: (Int, Float) -> Unit,
    onReverb: (Int, Float) -> Unit,
    onDelay: (Int, Float) -> Unit,
    onMute: (Int) -> Unit,
    onRoute: (Int, String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
) {
    var routingSound by remember { mutableStateOf<Int?>(null) }
    val routeSound = routingSound?.takeIf { it in 0 until BEAT_SOUNDS }
    val routeDrumLabel = routeSound?.let { DRUM_MIX_LABELS.getOrElse(it) { "DRUM " + (it + 1) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = if (routeSound != null) "DRUM OUTPUT" else "DRUM MIXER",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (routeSound != null) {
                        routeDrumLabel + " · choose where this drum goes"
                    } else {
                        "8 channels · level, pan, sends, output"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (routeSound != null) {
                    val currentRoute = beat.soundBusRoute(routeSound)
                    val beatTarget = beatBusId?.let { id -> buses.firstOrNull { it.id == id } }?.name
                    Text(
                        text = "FOLLOW BEAT passes through the Beat strip EQ, pan and sends, then follows the Beat output (" +
                            (beatTarget ?: "Master") +
                            "). Choosing Master or a bus takes this drum out of the Beat strip: per-drum level, pan, reverb and delay still apply, and the destination gets its own fader, pan and EQ. The Beat strip meter and EQ now shape only the drums set to FOLLOW BEAT.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    val options = buildList {
                        add(Triple(SOUND_BUS_FOLLOW, "FOLLOW BEAT", "Through the Beat strip, then its output"))
                        add(Triple(SOUND_BUS_MASTER, "MASTER", "Direct to Master, bypasses Beat strip EQ/pan/sends"))
                        buses.forEach { bus ->
                            add(Triple(bus.id, bus.name.uppercase(), "Direct to bus: fader, pan, EQ and mute/solo"))
                        }
                    }
                    options.forEach { (route, title, detail) ->
                        val active = currentRoute == route
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BarButton(
                                text = title,
                                onClick = {
                                    onRoute(routeSound, route)
                                    routingSound = null
                                },
                                enabled = !locked,
                                active = active,
                                accent = active,
                                height = 32.dp,
                                modifier = Modifier.fillMaxWidth(),
                                contentDescription = routeDrumLabel + " output " + title + ". " + detail,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) StudioTextPrimary else StudioTextSecondary,
                            )
                        }
                        Spacer(Modifier.height(9.dp))
                    }
                    if (locked) {
                        Text(
                            text = "Stop recording or exporting to change drum routing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextMuted,
                        )
                    }
                } else {
                    Text(
                        text = "Each drum has its own level, pan and post-fader sends into the shared reverb and delay returns. The Beat strip EQ and pan shape drums set to FOLLOW BEAT; route a drum to Master or a bus to send it there directly.",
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
                        val routed = beat.soundBusRoute(snd) != SOUND_BUS_FOLLOW
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                                text = drumRouteLabel(beat, snd, buses),
                                onClick = { routingSound = snd },
                                enabled = !locked,
                                active = routed,
                                accent = false,
                                height = 28.dp,
                                contentDescription = label + " output: " +
                                    drumRouteDescription(beat, snd, buses, beatBusId) +
                                    ". Tap to change",
                            )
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
            }
        },
        confirmButton = {
            if (routeSound != null) {
                TextButton(onClick = { routingSound = null }) {
                    Text("BACK", color = StudioTextPrimary)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("DONE", color = StudioTextPrimary)
                }
            }
        },
    )
}
