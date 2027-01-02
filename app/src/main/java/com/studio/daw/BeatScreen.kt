package com.studio.daw

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.BEAT_KITS
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.BeatPattern
import com.studio.data.model.TempoChange
import com.studio.data.model.beatPresets
import com.studio.data.model.beatStepsFor
import com.studio.data.model.buildTempoMap
import com.studio.data.model.defaultAltSteps
import com.studio.data.model.defaultBeatSteps
import com.studio.data.model.humanized
import com.studio.data.model.shiftedPattern
import com.studio.data.model.soundLevel
import com.studio.data.model.soundMutedAt
import com.studio.data.model.stepAtMs
import com.studio.data.model.velocityAt
import com.studio.data.model.withChain
import com.studio.data.model.withChainSlot
import com.studio.data.model.withSoundLevel
import com.studio.data.model.withSoundMuted
import com.studio.data.model.withStep
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurface
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import kotlin.math.roundToInt

private val BEAT_SOUND_LABELS = listOf("KICK", "SNARE", "CLAP", "CHAT", "OHAT", "LTOM", "HTOM", "RIM")
private val BEAT_KIT_LABELS = listOf("SUB", "PUNCH", "ROOM")
private val BEAT_KIT_NAMES = listOf("Deep sub kit", "Punch kit", "Room kit")
private const val BEAT_NORMAL_VELOCITY = 0.7f
private const val BEAT_ACCENT_VELOCITY = 1f
private const val BEAT_GHOST_VELOCITY = 0.35f
private const val BEAT_ACCENT_THRESHOLD = 0.85f
private const val BEAT_GHOST_THRESHOLD = 0.5f

/** Stroke state for drag-painting on the pad grid (one per gesture). */
private class PaintDrag(
    val originSnd: Int,
    val originStep: Int,
    var snd: Int,
    var step: Int,
    var accX: Float = 0f,
    var accY: Float = 0f,
)

/**
 * Beat tab: native 8-sound step sequencer with three synthesized kits. The
 * pattern lives in the project and is rendered by the audio engine on the
 * master bus, so it plays live with the song and exports automatically.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BeatPanel(
    beat: BeatPattern,
    bpm: Int,
    timeSigNum: Int = 4,
    timeSigDen: Int = 4,
    tempoChanges: List<TempoChange> = emptyList(),
    playing: Boolean,
    playheadMs: Long,
    locked: Boolean,
    onBeatChange: (BeatPattern, String?) -> Unit,
    onPreview: (Int, Float) -> Unit,
    onImportMidi: () -> Unit,
    onOpenDrumMixer: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedSound by rememberSaveable { mutableStateOf(0) }
    var editPattern by rememberSaveable { mutableStateOf(0) }
    var paintMode by rememberSaveable { mutableStateOf(false) }
    val dragBeatState = remember { mutableStateOf<BeatPattern?>(null) }
    val patternLetter = if (editPattern == 1) "B" else "A"
    val presets = remember { beatPresets() }
    val bars = if (beat.bars >= 2) 2 else 1
    val patternSteps = beatStepsFor(bars, timeSigNum, timeSigDen)
    val stepsPerBeat = if (timeSigDen == 8) 2 else 4
    val tempoMap = remember(bpm, tempoChanges) { buildTempoMap(bpm, tempoChanges) }
    val currentStep = if (playing) {
        (tempoMap.stepAtMs(playheadMs.coerceAtLeast(0L), timeSigNum, timeSigDen).toLong() %
            patternSteps.toLong()).toInt()
    } else {
        -1
    }
    val cellWidth = if (bars == 1) 16.5.dp else 20.dp
    val cellGap = if (bars == 1) 1.dp else 2.dp
    val groupGap = if (bars == 1) 4.dp else 5.dp
    val rowHeight = 34.dp
    val rowGap = 3.dp
    val headerHeight = 16.dp
    val gridScroll = rememberScrollState()
    val soundColors = remember { List(BEAT_SOUNDS) { TrackColors[it % TrackColors.size] } }
    val density = LocalDensity.current
    val stepPx = with(density) { (cellWidth + cellGap).toPx() }
    val rowPx = with(density) { (rowHeight + rowGap).toPx() }

    Column(
        modifier = modifier
            .background(StudioSurface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BarButton(
                text = if (beat.enabled) "ON" else "OFF",
                onClick = {
                    val next = !beat.enabled
                    onBeatChange(
                        beat.copy(enabled = next),
                        if (next) "Beat on — tap Play to hear it with the song." else "Beat off.",
                    )
                },
                active = beat.enabled,
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.width(54.dp),
                contentDescription = if (beat.enabled) "Beat on. Tap to turn off" else "Beat off. Tap to turn on",
            )
            Text(
                text = "KIT",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            StudioTabs(
                labels = BEAT_KIT_LABELS,
                selected = beat.kit.coerceIn(0, BEAT_KITS - 1),
                onSelect = { kit ->
                    onBeatChange(beat.copy(kit = kit), "Kit: " + BEAT_KIT_NAMES[kit] + ".")
                },
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.weight(1f),
            )
            StudioTabs(
                labels = listOf("1", "2"),
                selected = if (bars == 1) 0 else 1,
                onSelect = { index ->
                    val nextBars = if (index == 0) 1 else 2
                    onBeatChange(
                        beat.copy(bars = nextBars),
                        if (nextBars == 1) "Pattern length: 1 bar." else "Pattern length: 2 bars.",
                    )
                },
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.width(64.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BeatStepper(
                label = "SWING",
                value = (beat.swing.coerceIn(0f, 0.5f) * 200f).roundToInt().toString() + "%",
                onMinus = {
                    onBeatChange(
                        beat.copy(swing = ((beat.swing - 0.05f) * 100f).roundToInt().coerceAtLeast(0) / 100f),
                        null,
                    )
                },
                onPlus = {
                    onBeatChange(
                        beat.copy(swing = ((beat.swing + 0.05f) * 100f).roundToInt().coerceAtMost(50) / 100f),
                        null,
                    )
                },
                minusEnabled = !locked && beat.swing > 0.001f,
                plusEnabled = !locked && beat.swing < 0.499f,
                contentLabel = "swing",
            )
            BeatStepper(
                label = "LEVEL",
                value = (beat.gain.coerceIn(0f, 1.2f) * 100f).roundToInt().toString(),
                onMinus = {
                    onBeatChange(
                        beat.copy(gain = ((beat.gain - 0.05f) * 100f).roundToInt().coerceAtLeast(0) / 100f),
                        null,
                    )
                },
                onPlus = {
                    onBeatChange(
                        beat.copy(gain = ((beat.gain + 0.05f) * 100f).roundToInt().coerceAtMost(120) / 100f),
                        null,
                    )
                },
                minusEnabled = !locked && beat.gain > 0.001f,
                plusEnabled = !locked && beat.gain < 1.199f,
                contentLabel = "beat level",
            )
            Spacer(Modifier.weight(1f))
            BarButton(
                text = "Default",
                onClick = {
                    val reset = if (editPattern == 1) {
                        beat.copy(altSteps = defaultAltSteps())
                    } else {
                        beat.copy(steps = defaultBeatSteps())
                    }
                    onBeatChange(reset, "Pattern " + patternLetter + " reset to its starter groove.")
                },
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Reset pattern " + patternLetter + " to its starter groove",
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "PRESETS",
                style = StudioSectionLabel.copy(fontSize = 8.sp, letterSpacing = 1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            presets.forEach { preset ->
                BarButton(
                    text = preset.name,
                    onClick = {
                        val next = if (editPattern == 1) {
                            beat.copy(altSteps = preset.steps, swing = preset.swing)
                        } else {
                            beat.copy(steps = preset.steps, swing = preset.swing)
                        }
                        onBeatChange(next, "Preset " + preset.name + " loaded into pattern " + patternLetter + ".")
                    },
                    enabled = !locked,
                    accent = false,
                    height = 30.dp,
                    contentDescription = "Load " + preset.name + " into pattern " + patternLetter,
                )
            }
            BarButton(
                text = "IMPORT .MID",
                onClick = onImportMidi,
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Import a drum MIDI file into the beat grid",
            )
            BarButton(
                text = "DRUM MIXER",
                onClick = onOpenDrumMixer,
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Open the 8-channel drum mixer for pan, level and sends",
            )
            BarButton(
                text = "← SHIFT",
                onClick = {
                    val next = beat.shiftedPattern(-1, patternSteps, editPattern)
                    onBeatChange(next, "Pattern " + patternLetter + " shifted one step earlier.")
                },
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Shift pattern " + patternLetter + " one step earlier",
            )
            BarButton(
                text = "SHIFT →",
                onClick = {
                    val next = beat.shiftedPattern(1, patternSteps, editPattern)
                    onBeatChange(next, "Pattern " + patternLetter + " shifted one step later.")
                },
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Shift pattern " + patternLetter + " one step later",
            )
            BarButton(
                text = "HUMANIZE",
                onClick = {
                    val next = beat.humanized(
                        seed = System.currentTimeMillis().toInt(),
                        activeSteps = patternSteps,
                        patternIndex = editPattern,
                    )
                    onBeatChange(next, "Humanized pattern " + patternLetter + " velocities.")
                },
                enabled = !locked,
                accent = false,
                height = 30.dp,
                contentDescription = "Add subtle velocity humanize to pattern " + patternLetter,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "EDIT",
                style = StudioSectionLabel.copy(fontSize = 8.sp, letterSpacing = 1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            StudioTabs(
                labels = listOf("A", "B"),
                selected = editPattern,
                onSelect = { editPattern = it },
                height = 30.dp,
                modifier = Modifier.width(58.dp),
            )
            Text(
                text = "CHAIN",
                style = StudioSectionLabel.copy(fontSize = 8.sp, letterSpacing = 1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            BarButton(
                text = "−",
                onClick = {
                    val next = beat.chain.dropLast(1)
                    onBeatChange(
                        beat.withChain(next),
                        "Chain: " + chainLabel(beat.withChain(next).chain),
                    )
                },
                enabled = !locked && beat.chain.size > 1,
                accent = false,
                height = 28.dp,
                modifier = Modifier.width(26.dp),
                contentDescription = "Remove last chain slot",
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                beat.chain.forEachIndexed { slot, pat ->
                    val letter = if (pat == 1) "B" else "A"
                    BarButton(
                        text = letter,
                        onClick = {
                            val next = beat.withChainSlot(slot, 1 - pat)
                            onBeatChange(next, "Chain: " + chainLabel(next.chain))
                        },
                        enabled = !locked,
                        active = true,
                        accent = false,
                        height = 28.dp,
                        modifier = Modifier.width(26.dp),
                        contentDescription = "Chain slot " + (slot + 1) + ", pattern " + letter +
                            ". Tap to switch",
                    )
                }
            }
            BarButton(
                text = "+",
                onClick = {
                    val nextSlot = if ((beat.chain.lastOrNull() ?: 0) == 0) 1 else 0
                    val next = beat.withChain(beat.chain + nextSlot)
                    onBeatChange(next, "Chain: " + chainLabel(next.chain))
                },
                enabled = !locked && beat.chain.size < 8,
                accent = false,
                height = 28.dp,
                modifier = Modifier.width(26.dp),
                contentDescription = "Add a chain slot",
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (locked) {
                "Stop recording or exporting to edit the beat."
            } else if (paintMode) {
                "PAINT on — drag across pads to draw steps. Tap PAINT again for normal editing."
            } else if (beat.enabled) {
                "Editing pattern " + patternLetter + " · tap toggles · hold cycles accent / ghost / normal · PAINT lets you drag to draw."
            } else {
                "Beat is off — pads still preview. Turn it ON to hear it with the song and include it in exports."
            },
            style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
            color = if (beat.enabled) StudioTextSecondary else StudioTextMuted,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(StudioPanelRaised)
                    .padding(vertical = 3.dp, horizontal = 4.dp),
            ) {
                Text(
                    text = BEAT_SOUND_LABELS[selectedSound],
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                    color = soundColors[selectedSound],
                    maxLines = 1,
                )
            }
            BeatStepper(
                label = "DRUM LEVEL",
                value = (beat.soundLevel(selectedSound) * 100f).roundToInt().toString(),
                onMinus = {
                    onBeatChange(
                        beat.withSoundLevel(
                            selectedSound,
                            ((beat.soundLevel(selectedSound) - 0.1f) * 10f).roundToInt()
                                .coerceAtLeast(0) / 10f,
                        ),
                        null,
                    )
                },
                onPlus = {
                    onBeatChange(
                        beat.withSoundLevel(
                            selectedSound,
                            ((beat.soundLevel(selectedSound) + 0.1f) * 10f).roundToInt()
                                .coerceAtMost(15) / 10f,
                        ),
                        null,
                    )
                },
                minusEnabled = !locked && beat.soundLevel(selectedSound) > 0.001f,
                plusEnabled = !locked && beat.soundLevel(selectedSound) < 1.499f,
                contentLabel = BEAT_SOUND_LABELS[selectedSound] + " level",
            )
            Spacer(Modifier.weight(1f))
            BarButton(
                text = "PAINT",
                onClick = {
                    paintMode = !paintMode
                    dragBeatState.value = null
                },
                enabled = !locked,
                active = paintMode,
                accent = true,
                height = 30.dp,
                modifier = Modifier.width(52.dp),
                contentDescription = if (paintMode) {
                    "Paint mode on. Tap to turn off"
                } else {
                    "Paint mode off. Tap to draw steps by dragging"
                },
            )
            BarButton(
                text = if (beat.soundMutedAt(selectedSound)) "MUTED" else "MUTE",
                onClick = {
                    val next = !beat.soundMutedAt(selectedSound)
                    onBeatChange(
                        beat.withSoundMuted(selectedSound, next),
                        BEAT_SOUND_LABELS[selectedSound] + if (next) " muted." else " unmuted.",
                    )
                },
                enabled = !locked,
                active = beat.soundMutedAt(selectedSound),
                danger = beat.soundMutedAt(selectedSound),
                height = 30.dp,
                modifier = Modifier.width(62.dp),
                contentDescription = if (beat.soundMutedAt(selectedSound)) {
                    "Unmute " + BEAT_SOUND_LABELS[selectedSound]
                } else {
                    "Mute " + BEAT_SOUND_LABELS[selectedSound]
                },
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "SIDECHAIN",
                style = StudioSectionLabel.copy(fontSize = 8.sp, letterSpacing = 0.8.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            val duckPct = (beat.duckAmount.coerceIn(0f, 1f) * 100f).roundToInt()
            BeatStepper(
                label = "DUCK %",
                value = duckPct.toString(),
                onMinus = {
                    val next = (duckPct - 10).coerceAtLeast(0)
                    onBeatChange(
                        beat.copy(duckAmount = next / 100f),
                        "Sidechain pump " + next + "%, release " + beat.duckReleaseMs + " ms.",
                    )
                },
                onPlus = {
                    val next = (duckPct + 10).coerceAtMost(100)
                    onBeatChange(
                        beat.copy(duckAmount = next / 100f),
                        "Sidechain pump " + next + "%, release " + beat.duckReleaseMs + " ms.",
                    )
                },
                minusEnabled = !locked && duckPct > 0,
                plusEnabled = !locked && duckPct < 100,
                contentLabel = "sidechain ducking amount",
            )
            BeatStepper(
                label = "REL MS",
                value = beat.duckReleaseMs.toString(),
                onMinus = {
                    val next = (beat.duckReleaseMs - 20).coerceAtLeast(40)
                    onBeatChange(
                        beat.copy(duckReleaseMs = next),
                        "Sidechain release " + next + " ms.",
                    )
                },
                onPlus = {
                    val next = (beat.duckReleaseMs + 20).coerceAtMost(400)
                    onBeatChange(
                        beat.copy(duckReleaseMs = next),
                        "Sidechain release " + next + " ms.",
                    )
                },
                minusEnabled = !locked && beat.duckReleaseMs > 40,
                plusEnabled = !locked && beat.duckReleaseMs < 400,
                contentLabel = "sidechain release time",
            )
        }
        Spacer(Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.width(44.dp),
                verticalArrangement = Arrangement.spacedBy(rowGap),
            ) {
                Spacer(Modifier.height(headerHeight))
                for (snd in 0 until BEAT_SOUNDS) {
                    val selected = selectedSound == snd
                    val muted = beat.soundMutedAt(snd)
                    Row(
                        modifier = Modifier
                            .height(rowHeight)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) StudioPanelRaised else Color.Transparent)
                            .clickable {
                                selectedSound = snd
                                if (!locked) onPreview(snd, 0.85f)
                            }
                            .semantics {
                                role = Role.Button
                                contentDescription = "Edit " + BEAT_SOUND_LABELS[snd] +
                                    (if (muted) ", muted" else "") +
                                    (if (selected) ", selected" else "")
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .background(soundColors[snd], RoundedCornerShape(1.dp)),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = BEAT_SOUND_LABELS[snd],
                            style = StudioSectionLabel.copy(fontSize = 7.5.sp, letterSpacing = 0.3.sp),
                            color = if (muted) StudioTextMuted else StudioTextPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
            Column(modifier = Modifier.horizontalScroll(gridScroll)) {
                Row(
                    modifier = Modifier.height(headerHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (step in 0 until patternSteps) {
                        if (step > 0 && step % stepsPerBeat == 0) Spacer(Modifier.width(groupGap))
                        val activeBeat = currentStep >= 0 && currentStep / stepsPerBeat == step / stepsPerBeat
                        Box(
                            modifier = Modifier
                                .width(cellWidth),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (step % stepsPerBeat == 0) {
                                Text(
                                    text = (step / stepsPerBeat + 1).toString(),
                                    style = StudioReadoutSmall.copy(fontSize = 8.sp),
                                    color = if (activeBeat) StudioTextPrimary else StudioTextMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                for (snd in 0 until BEAT_SOUNDS) {
                    Row(
                        modifier = Modifier.height(rowHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (step in 0 until patternSteps) {
                            if (step > 0 && step % stepsPerBeat == 0) Spacer(Modifier.width(groupGap))
                            else if (step > 0) Spacer(Modifier.width(cellGap))
                            val shownBeat = dragBeatState.value ?: beat
                            val velocity = shownBeat.velocityAt(snd, step, editPattern)
                            val base = soundColors[snd]
                            val on = velocity > 0f
                            val accent = velocity >= BEAT_ACCENT_THRESHOLD
                            val ghost = on && !accent && velocity < BEAT_GHOST_THRESHOLD
                            val isCurrent = step == currentStep
                            val bg = when {
                                accent -> base
                                on && !ghost -> base.copy(alpha = 0.6f)
                                ghost -> base.copy(alpha = 0.26f)
                                step == currentStep && playing -> StudioPanel
                                else -> StudioPanelSunken
                            }
                            val borderColor = when {
                                isCurrent -> StudioTextPrimary
                                accent -> StudioTextPrimary.copy(alpha = 0.75f)
                                on && !ghost -> base.copy(alpha = 0.9f)
                                ghost -> base.copy(alpha = 0.5f)
                                else -> StudioHairline
                            }
                            val stateText = when {
                                accent -> "accent"
                                ghost -> "ghost"
                                on -> "on"
                                else -> "off"
                            }
                            Box(
                                modifier = Modifier
                                    .width(cellWidth)
                                    .height(rowHeight)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(bg)
                                    .border(if (isCurrent) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(2.dp))
                                    .pointerInput(
                                        paintMode, locked, editPattern, beat, patternSteps,
                                        stepPx, rowPx,
                                    ) {
                                        if (!paintMode) return@pointerInput
                                        val state = PaintDrag(snd, step, snd, step)
                                        detectDragGestures(
                                            onDragStart = {
                                                if (locked) return@detectDragGestures
                                                val cur = dragBeatState.value ?: beat
                                                if (cur.velocityAt(snd, step, editPattern) <= 0f) {
                                                    dragBeatState.value = cur.withStep(
                                                        snd, step, BEAT_NORMAL_VELOCITY, editPattern,
                                                    )
                                                    onPreview(snd, BEAT_NORMAL_VELOCITY)
                                                } else {
                                                    dragBeatState.value = cur
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                if (locked) return@detectDragGestures
                                                change.consume()
                                                state.accX += dragAmount.x
                                                state.accY += dragAmount.y
                                                var moved = false
                                                while (state.accX >= stepPx) {
                                                    state.accX -= stepPx
                                                    if (state.step < patternSteps - 1) {
                                                        state.step++
                                                        moved = true
                                                    }
                                                }
                                                while (state.accX <= -stepPx) {
                                                    state.accX += stepPx
                                                    if (state.step > 0) {
                                                        state.step--
                                                        moved = true
                                                    }
                                                }
                                                while (state.accY >= rowPx) {
                                                    state.accY -= rowPx
                                                    if (state.snd < BEAT_SOUNDS - 1) {
                                                        state.snd++
                                                        moved = true
                                                    }
                                                }
                                                while (state.accY <= -rowPx) {
                                                    state.accY += rowPx
                                                    if (state.snd > 0) {
                                                        state.snd--
                                                        moved = true
                                                    }
                                                }
                                                if (!moved) return@detectDragGestures
                                                val cur = dragBeatState.value ?: beat
                                                val target = cur.velocityAt(
                                                    state.snd, state.step, editPattern,
                                                )
                                                if (target <= 0f || target < BEAT_GHOST_THRESHOLD) {
                                                    dragBeatState.value = cur.withStep(
                                                        state.snd, state.step,
                                                        BEAT_NORMAL_VELOCITY, editPattern,
                                                    )
                                                    onPreview(state.snd, BEAT_NORMAL_VELOCITY)
                                                }
                                            },
                                            onDragEnd = {
                                                val finished = dragBeatState.value
                                                dragBeatState.value = null
                                                if (!locked && finished != null) {
                                                    onBeatChange(
                                                        finished,
                                                        "Painted steps in pattern " + patternLetter + ".",
                                                    )
                                                }
                                            },
                                            onDragCancel = { dragBeatState.value = null },
                                        )
                                    }
                                    .combinedClickable(
                                        enabled = !locked,
                                        onClickLabel = if (paintMode) {
                                            "Paint step"
                                        } else {
                                            if (on) "Turn off" else "Turn on"
                                        },
                                        onLongClickLabel = "Cycle velocity: accent, ghost, normal",
                                        onClick = {
                                            if (paintMode) {
                                                if (velocity <= 0f) {
                                                    onBeatChange(
                                                        beat.withStep(
                                                            snd, step, BEAT_NORMAL_VELOCITY,
                                                            editPattern,
                                                        ),
                                                        null,
                                                    )
                                                    onPreview(snd, BEAT_NORMAL_VELOCITY)
                                                }
                                            } else {
                                                val nextVelocity =
                                                    if (on) 0f else BEAT_NORMAL_VELOCITY
                                                onBeatChange(
                                                    beat.withStep(
                                                        snd, step, nextVelocity, editPattern,
                                                    ),
                                                    null,
                                                )
                                                if (nextVelocity > 0f) {
                                                    onPreview(snd, nextVelocity)
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            val nextVelocity = when {
                                                !on -> BEAT_ACCENT_VELOCITY
                                                accent -> BEAT_GHOST_VELOCITY
                                                ghost -> BEAT_NORMAL_VELOCITY
                                                else -> BEAT_ACCENT_VELOCITY
                                            }
                                            onBeatChange(
                                                beat.withStep(
                                                    snd, step, nextVelocity, editPattern,
                                                ),
                                                null,
                                            )
                                            onPreview(snd, nextVelocity)
                                        },
                                    )
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Pattern " + patternLetter + " " +
                                            BEAT_SOUND_LABELS[snd] + " step " +
                                            (step + 1) + ", " + stateText +
                                            (if (isCurrent) ", playing" else "")
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (accent) {
                                    Box(
                                        modifier = Modifier
                                            .width(cellWidth * 0.45f)
                                            .height(2.dp)
                                            .background(Color.White.copy(alpha = 0.9f)),
                                    )
                                } else if (ghost) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(3.dp)
                                            .background(base.copy(alpha = 0.85f), RoundedCornerShape(1.dp)),
                                    )
                                } else if (on) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(4.dp)
                                            .background(Color.White.copy(alpha = 0.75f), RoundedCornerShape(1.dp)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun chainLabel(chain: List<Int>): String =
    chain.take(8).joinToString(" ") { if (it == 1) "B" else "A" }

@Composable
private fun BeatStepper(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusEnabled: Boolean,
    plusEnabled: Boolean,
    contentLabel: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        BarButton(
            text = "−",
            onClick = onMinus,
            enabled = minusEnabled,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(28.dp),
            contentDescription = "Lower $contentLabel",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = StudioSectionLabel.copy(fontSize = 7.sp, letterSpacing = 0.6.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Text(
                text = value,
                style = StudioReadoutSmall,
                color = StudioTextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(34.dp),
            )
        }
        BarButton(
            text = "+",
            onClick = onPlus,
            enabled = plusEnabled,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(28.dp),
            contentDescription = "Raise $contentLabel",
        )
    }
}
