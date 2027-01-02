package com.studio.daw

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.MELODY_DEFAULT_LENGTH
import com.studio.data.model.MELODY_DEFAULT_VELOCITY
import com.studio.data.model.MELODY_MAX_LENGTH
import com.studio.data.model.MELODY_MAX_NUDGE
import com.studio.data.model.MELODY_MAX_NOTES
import com.studio.data.model.MELODY_MAX_PITCH
import com.studio.data.model.MELODY_MIN_LENGTH
import com.studio.data.model.MELODY_MIN_PITCH
import com.studio.data.model.MELODY_PITCH_COUNT
import com.studio.data.model.MELODY_SYNTH_LABELS
import com.studio.data.model.MELODY_SYNTH_PLUCK
import com.studio.data.model.MELODY_SYNTH_SUB
import com.studio.data.model.MelodyNote
import com.studio.data.model.MelodyPattern
import com.studio.data.model.TempoChange
import com.studio.data.model.beatStepsFor
import com.studio.data.model.buildTempoMap
import com.studio.data.model.duplicateNote
import com.studio.data.model.humanized
import com.studio.data.model.gainValue
import com.studio.data.model.melodyIsBlackKey
import com.studio.data.model.melodyNoteName
import com.studio.data.model.melodyPresets
import com.studio.data.model.nudgeValue
import com.studio.data.model.orderedNotes
import com.studio.data.model.stepAtMs
import com.studio.data.model.shiftedSteps
import com.studio.data.model.swingValue
import com.studio.data.model.transposedByOctaves
import com.studio.data.model.synthIndex
import com.studio.data.model.withBars
import com.studio.data.model.withEnabled
import com.studio.data.model.withGain
import com.studio.data.model.withNote
import com.studio.data.model.withSwing
import com.studio.data.model.withSynth
import com.studio.data.model.withoutNote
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
import kotlin.math.abs
import kotlin.math.roundToInt

private val MELODY_KEY_WIDTH = 44.dp
private val MELODY_ROLL_HEIGHT = 360.dp

private data class MelodyDrag(val original: MelodyNote, val preview: MelodyNote)

private fun DrawScope.drawMelodyNote(
    note: MelodyNote,
    keyW: Float,
    cellW: Float,
    rowH: Float,
    gap: Float,
    synthColor: Color,
    isSelected: Boolean,
    isPreview: Boolean,
) {
    val row = (MELODY_MAX_PITCH - note.pitch).coerceIn(0, MELODY_PITCH_COUNT - 1)
    val x = keyW + note.step * cellW + gap
    val width = (note.length * cellW - gap * 2f).coerceAtLeast(3.dp.toPx())
    val y = row * rowH + gap * 1.5f
    val height = (rowH - gap * 3f).coerceAtLeast(3.dp.toPx())
    val alpha = 0.45f + 0.55f * note.velocity.coerceIn(0f, 1f)
    drawRoundRect(
        color = synthColor.copy(alpha = if (isPreview) 0.85f else alpha),
        topLeft = Offset(x, y),
        size = Size(width, height),
        cornerRadius = CornerRadius(2.dp.toPx()),
    )
    if (isSelected) {
        drawRoundRect(
            color = StudioTextPrimary,
            topLeft = Offset(x, y),
            size = Size(width, height),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}

private fun melodySlotKey(note: MelodyNote): String =
    note.step.toString() + ":" + note.pitch

/**
 * Beat tab piano roll: a 25-key C3..C5 grid driven by the built-in melody
 * synth. Notes loop in musical step time and are rendered through the Beat
 * strip (EQ, pan, sends, bus) together with the drum pattern.
 */
@Composable
internal fun MelodyPanel(
    melody: MelodyPattern,
    bpm: Int,
    timeSigNum: Int = 4,
    timeSigDen: Int = 4,
    tempoChanges: List<TempoChange> = emptyList(),
    playing: Boolean,
    playheadMs: Long,
    locked: Boolean,
    onMelodyChange: (MelodyPattern, String?) -> Unit,
    onPreview: (Int, Float, Int) -> Unit,
    onImportMidi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bars = if (melody.bars >= 2) 2 else 1
    val steps = beatStepsFor(bars, timeSigNum, timeSigDen)
    val barSteps = beatStepsFor(1, timeSigNum, timeSigDen).coerceAtLeast(1)
    val synth = melody.synthIndex()
    val synthColor = when (synth) {
        MELODY_SYNTH_SUB -> TrackColors[1]
        MELODY_SYNTH_PLUCK -> TrackColors[4]
        else -> TrackColors[7]
    }
    val presets = remember { melodyPresets() }
    val ordered = remember(melody.notes, steps) { melody.orderedNotes(steps) }
    val tempoMap = remember(bpm, tempoChanges) { buildTempoMap(bpm, tempoChanges) }
    val currentStep = if (playing && steps > 0) {
        (tempoMap.stepAtMs(playheadMs.coerceAtLeast(0L), timeSigNum, timeSigDen).toLong() %
            steps.toLong()).toInt()
    } else {
        -1
    }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var armedAction by remember { mutableStateOf<String?>(null) }
    var dragState by remember { mutableStateOf<MelodyDrag?>(null) }
    val selected = selectedKey?.let { key -> ordered.firstOrNull { melodySlotKey(it) == key } }
    val currentMelody by rememberUpdatedState(melody)
    val currentOrdered by rememberUpdatedState(ordered)
    val currentSelected by rememberUpdatedState(selected)
    val currentLocked by rememberUpdatedState(locked)
    val currentOnChange by rememberUpdatedState(onMelodyChange)
    val currentOnPreview by rememberUpdatedState(onPreview)
    val density = LocalDensity.current
    val labelTextSize = with(density) { 8.sp.toPx() }
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    }

    LaunchedEffect(melody, locked, steps) {
        armedAction = null
        dragState = null
    }

    fun changeSelected(updated: MelodyNote, message: String?) {
        onMelodyChange(melody.withNote(updated, steps), message)
    }

    fun tapMelodyKey(pitch: Int) {
        val velocity = currentSelected?.velocity ?: MELODY_DEFAULT_VELOCITY
        currentOnPreview(pitch, velocity, synth)
    }

    fun tapMelodyCell(step: Int, pitch: Int) {
        val existing = currentOrdered.firstOrNull { it.step == step && it.pitch == pitch }
        if (existing != null) {
            selectedKey = melodySlotKey(existing)
            currentOnPreview(existing.pitch, existing.velocity, synth)
        } else if (!currentLocked) {
            if (currentOrdered.size >= MELODY_MAX_NOTES) {
                currentOnChange(
                    currentMelody,
                    "Melody is full (" + MELODY_MAX_NOTES + " notes). Delete a note first.",
                )
            } else {
                val length = minOf(MELODY_DEFAULT_LENGTH, steps - step).coerceAtLeast(1)
                val note = MelodyNote(
                    step = step,
                    length = length,
                    pitch = pitch,
                    velocity = MELODY_DEFAULT_VELOCITY,
                )
                selectedKey = melodySlotKey(note)
                currentOnChange(
                    currentMelody.withNote(note, steps),
                    "Note " + melodyNoteName(pitch) + " · step " + (step + 1) + ".",
                )
                currentOnPreview(pitch, note.velocity, synth)
            }
        } else {
            currentOnPreview(pitch, MELODY_DEFAULT_VELOCITY, synth)
        }
    }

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
                text = if (melody.enabled) "ON" else "OFF",
                onClick = {
                    val next = !melody.enabled
                    onMelodyChange(
                        melody.withEnabled(next),
                        if (next) "Melody on — tap Play to hear it with the song." else "Melody off.",
                    )
                },
                active = melody.enabled,
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.width(54.dp),
                contentDescription = if (melody.enabled) {
                    "Melody on. Tap to turn off"
                } else {
                    "Melody off. Tap to turn on"
                },
            )
            Text(
                text = "SYNTH",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            StudioTabs(
                labels = MELODY_SYNTH_LABELS,
                selected = synth,
                onSelect = { index ->
                    onMelodyChange(
                        melody.withSynth(index),
                        "Melody synth: " + MELODY_SYNTH_LABELS[index] + ".",
                    )
                },
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presets.forEach { preset ->
                val armed = armedAction == preset.name
                BarButton(
                    text = if (armed) preset.name + "?" else preset.name,
                    onClick = {
                        if (melody.notes.isNotEmpty() && !armed) {
                            armedAction = preset.name
                        } else {
                            val targetBars = if (preset.bars >= 2) 2 else 1
                            val targetSteps = beatStepsFor(targetBars, timeSigNum, timeSigDen)
                            val next = MelodyPattern(
                                enabled = true,
                                synth = preset.synth,
                                bars = targetBars,
                                gain = preset.gain,
                                notes = preset.notes,
                                swing = melody.swingValue(),
                            ).let { it.copy(notes = it.orderedNotes(targetSteps)) }
                            selectedKey = null
                            armedAction = null
                            onMelodyChange(next, "Melody preset: " + preset.name + ".")
                        }
                    },
                    active = armed,
                    accent = true,
                    enabled = !locked,
                    height = 34.dp,
                    contentDescription = if (armed) {
                        "Confirm replacing the melody with preset " + preset.name
                    } else {
                        "Load melody preset " + preset.name
                    },
                )
            }
            BarButton(
                text = if (armedAction == "clear") "SURE?" else "CLEAR",
                onClick = {
                    if (armedAction == "clear") {
                        selectedKey = null
                        onMelodyChange(melody.copy(notes = emptyList()), "Melody cleared.")
                        armedAction = null
                    } else {
                        armedAction = "clear"
                    }
                },
                active = armedAction == "clear",
                danger = true,
                enabled = !locked && melody.notes.isNotEmpty(),
                height = 34.dp,
                contentDescription = if (armedAction == "clear") {
                    "Confirm deleting all melody notes"
                } else {
                    "Clear all melody notes"
                },
            )
            BarButton(
                text = if (armedAction == "import") "IMPORT?" else "IMPORT MIDI",
                onClick = {
                    if (melody.notes.isNotEmpty() && armedAction != "import") {
                        armedAction = "import"
                    } else {
                        armedAction = null
                        onImportMidi()
                    }
                },
                active = armedAction == "import",
                accent = false,
                enabled = !locked,
                height = 34.dp,
                contentDescription = if (armedAction == "import") {
                    "Confirm replacing the melody with a MIDI file"
                } else {
                    "Import a MIDI file as the melody"
                },
            )
        }
        if (armedAction != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = when (armedAction) {
                    "clear" -> "Tap SURE? again to delete all melody notes."
                    "import" -> "Tap IMPORT? again to replace the current melody with a MIDI file."
                    else -> "Tap " + armedAction + " again to replace the current melody."
                },
                style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
                color = StudioTextSecondary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "BARS",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            StudioTabs(
                labels = listOf("1", "2"),
                selected = if (bars == 1) 0 else 1,
                onSelect = { index ->
                    val nextBars = if (index == 0) 1 else 2
                    selectedKey = null
                    onMelodyChange(
                        melody.withBars(nextBars, timeSigNum, timeSigDen),
                        if (nextBars == 1) "Melody length: 1 bar." else "Melody length: 2 bars.",
                    )
                },
                enabled = !locked,
                height = 34.dp,
                modifier = Modifier.width(64.dp),
            )
            Spacer(Modifier.weight(1f))
            BarButton(
                text = "−",
                onClick = {
                    val value = ((melody.gainValue() - 0.1f) * 10f).roundToInt()
                        .coerceAtLeast(0) / 10f
                    onMelodyChange(melody.withGain(value), null)
                },
                enabled = !locked && melody.gainValue() > 0f,
                accent = false,
                height = 34.dp,
                modifier = Modifier.width(34.dp),
                contentDescription = "Lower melody gain",
            )
            Text(
                text = "GAIN " + (melody.gainValue() * 100f).roundToInt(),
                style = StudioReadoutSmall,
                color = StudioTextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(70.dp),
            )
            BarButton(
                text = "+",
                onClick = {
                    val value = ((melody.gainValue() + 0.1f) * 10f).roundToInt()
                        .coerceAtMost(12) / 10f
                    onMelodyChange(melody.withGain(value), null)
                },
                enabled = !locked && melody.gainValue() < 1.2f,
                accent = false,
                height = 34.dp,
                modifier = Modifier.width(34.dp),
                contentDescription = "Raise melody gain",
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "SWING",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
                modifier = Modifier.width(44.dp),
            )
            BarButton(
                text = "−",
                onClick = {
                    val value = ((melody.swingValue() * 20f).roundToInt() - 1)
                        .coerceAtLeast(0) / 20f
                    onMelodyChange(
                        melody.withSwing(value),
                        if (value <= 0f) "Melody swing off." else
                            "Melody swing " + (value * 100f).roundToInt() + "%.",
                    )
                },
                enabled = !locked && melody.swingValue() > 0f,
                accent = false,
                height = 34.dp,
                modifier = Modifier.width(34.dp),
                contentDescription = "Lower melody swing",
            )
            Text(
                text = (melody.swingValue() * 100f).roundToInt().toString() + "%",
                style = StudioReadoutSmall,
                color = StudioTextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            BarButton(
                text = "+",
                onClick = {
                    val value = ((melody.swingValue() * 20f).roundToInt() + 1)
                        .coerceAtMost(10) / 20f
                    onMelodyChange(
                        melody.withSwing(value),
                        "Melody swing " + (value * 100f).roundToInt() + "%.",
                    )
                },
                enabled = !locked && melody.swingValue() < 0.5f,
                accent = false,
                height = 34.dp,
                modifier = Modifier.width(34.dp),
                contentDescription = "Raise melody swing",
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "OCTAVE",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
                modifier = Modifier.width(48.dp),
            )
            BarButton(
                text = "− OCT",
                onClick = {
                    val next = melody.transposedByOctaves(-1, steps)
                    if (next != null) {
                        selectedKey = null
                        armedAction = null
                        onMelodyChange(next, "Melody moved down one octave.")
                    }
                },
                enabled = !locked && melody.transposedByOctaves(-1, steps) != null,
                accent = false,
                height = 34.dp,
                modifier = Modifier.weight(1f),
                contentDescription = "Move all melody notes down one octave",
            )
            BarButton(
                text = "+ OCT",
                onClick = {
                    val next = melody.transposedByOctaves(1, steps)
                    if (next != null) {
                        selectedKey = null
                        armedAction = null
                        onMelodyChange(next, "Melody moved up one octave.")
                    }
                },
                enabled = !locked && melody.transposedByOctaves(1, steps) != null,
                accent = false,
                height = 34.dp,
                modifier = Modifier.weight(1f),
                contentDescription = "Move all melody notes up one octave",
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "SHIFT",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
                modifier = Modifier.width(44.dp),
            )
            BarButton(
                text = "← 1 STEP",
                onClick = {
                    val next = melody.shiftedSteps(-1, steps)
                    if (next != null) {
                        selectedKey = null
                        armedAction = null
                        onMelodyChange(next, "Melody shifted one step earlier.")
                    }
                },
                enabled = !locked && melody.shiftedSteps(-1, steps) != null,
                accent = false,
                height = 34.dp,
                modifier = Modifier.weight(1f),
                contentDescription = "Shift all melody notes one step earlier",
            )
            BarButton(
                text = "1 STEP →",
                onClick = {
                    val next = melody.shiftedSteps(1, steps)
                    if (next != null) {
                        selectedKey = null
                        armedAction = null
                        onMelodyChange(next, "Melody shifted one step later.")
                    }
                },
                enabled = !locked && melody.shiftedSteps(1, steps) != null,
                accent = false,
                height = 34.dp,
                modifier = Modifier.weight(1f),
                contentDescription = "Shift all melody notes one step later",
            )
            BarButton(
                text = "HUMANIZE",
                onClick = {
                    armedAction = null
                    onMelodyChange(
                        melody.humanized(
                            seed = System.currentTimeMillis().toInt(),
                            steps = steps,
                        ),
                        "Humanized " + melody.notes.size +
                            " notes — subtle timing & velocity.",
                    )
                },
                enabled = !locked && melody.notes.isNotEmpty(),
                accent = false,
                height = 34.dp,
                modifier = Modifier.weight(1f),
                contentDescription = "Add subtle timing and velocity humanize to all melody notes",
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = when {
                locked -> "Stop recording or exporting to edit the melody."
                !melody.enabled -> "Melody is off — tap ON to hear it with the song. Tapping keys still auditions."
                else -> "Tap a cell to add or select. Drag a note to move its pitch and timing; use −/+ below to change length. Tap keys to audition."
            },
            style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
            color = if (melody.enabled) StudioTextSecondary else StudioTextMuted,
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(MELODY_ROLL_HEIGHT)
                .clip(RoundedCornerShape(4.dp))
                .border(1.dp, StudioBorder, RoundedCornerShape(4.dp))
                .semantics {
                    contentDescription =
                        "Melody piano roll, " + ordered.size +
                            " notes. Tap a cell to add or select; drag a note to move it; tap a key to audition."
                    stateDescription = if (melody.enabled) "Melody on" else "Melody off"
                }
                .pointerInput(steps, synth, locked, timeSigNum, timeSigDen) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val keyPx = MELODY_KEY_WIDTH.toPx()
                        val rowH = size.height.toFloat() / MELODY_PITCH_COUNT
                        val row = (down.position.y / rowH).toInt()
                            .coerceIn(0, MELODY_PITCH_COUNT - 1)
                        val pitch = MELODY_MAX_PITCH - row
                        if (down.position.x < keyPx) {
                            val up = waitForUpOrCancellation()
                            if (up != null) tapMelodyKey(pitch)
                            return@awaitEachGesture
                        }
                        val gridPx = (size.width - keyPx).coerceAtLeast(1f)
                        val cellW = gridPx / steps
                        val step = ((down.position.x - keyPx) / cellW).toInt()
                            .coerceIn(0, steps - 1)
                        val hit = currentOrdered.firstOrNull {
                            it.step == step && it.pitch == pitch
                        }
                        if (hit == null) {
                            val up = waitForUpOrCancellation()
                            if (up != null) tapMelodyCell(step, pitch)
                            return@awaitEachGesture
                        }
                        val original: MelodyNote = hit
                        selectedKey = melodySlotKey(original)
                        currentOnPreview(original.pitch, original.velocity, synth)
                        if (currentLocked) {
                            waitForUpOrCancellation()
                            return@awaitEachGesture
                        }
                        val slop = viewConfiguration.touchSlop
                        var totalX = 0f
                        var totalY = 0f
                        var dragging = false
                        var finalNote: MelodyNote = original
                        var released = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (dragging) change.consume()
                                released = true
                                break
                            }
                            if (!dragging && change.isConsumed) {
                                cancelled = true
                                break
                            }
                            totalX += change.position.x - change.previousPosition.x
                            totalY += change.position.y - change.previousPosition.y
                            if (!dragging && (abs(totalX) > slop || abs(totalY) > slop)) {
                                dragging = true
                                dragState = MelodyDrag(original, original)
                            }
                            if (dragging) {
                                change.consume()
                                val nextStep = (original.step + (totalX / cellW).roundToInt())
                                    .coerceIn(0, steps - 1)
                                val nextPitch = (original.pitch - (totalY / rowH).roundToInt())
                                    .coerceIn(MELODY_MIN_PITCH, MELODY_MAX_PITCH)
                                finalNote = original.copy(
                                    step = nextStep,
                                    length = minOf(original.length, steps - nextStep)
                                        .coerceAtLeast(MELODY_MIN_LENGTH),
                                    pitch = nextPitch,
                                )
                                dragState = MelodyDrag(original, finalNote)
                            }
                        }
                        dragState = null
                        if (released && !cancelled && dragging && finalNote != original) {
                            val collision = currentOrdered.any {
                                it.step == finalNote.step && it.pitch == finalNote.pitch &&
                                    !(it.step == original.step && it.pitch == original.pitch)
                            }
                            val next = currentMelody.withoutNote(original, steps)
                                .withNote(finalNote, steps)
                            selectedKey = melodySlotKey(finalNote)
                            val message = "Note " + melodyNoteName(original.pitch) +
                                " · step " + (original.step + 1) + " → " +
                                melodyNoteName(finalNote.pitch) +
                                " · step " + (finalNote.step + 1) +
                                if (collision) " · replaced existing note." else "."
                            currentOnChange(next, message)
                        }
                    }
                },
        ) {
            val keyW = MELODY_KEY_WIDTH.toPx()
            val gridW = (size.width - keyW).coerceAtLeast(1f)
            val rowH = size.height / MELODY_PITCH_COUNT
            val cellW = gridW / steps
            val gap = 1.dp.toPx()
            val beatSteps = (barSteps / timeSigNum.coerceAtLeast(1)).coerceAtLeast(1)

            for (row in 0 until MELODY_PITCH_COUNT) {
                val pitch = MELODY_MAX_PITCH - row
                val y = row * rowH
                val black = melodyIsBlackKey(pitch)
                drawRect(
                    color = if (black) StudioPanelSunken else StudioPanel,
                    topLeft = Offset(keyW, y),
                    size = Size(gridW, rowH),
                )
                drawRect(
                    color = if (black) Color(0xFF111318) else StudioPanelRaised,
                    topLeft = Offset(0f, y),
                    size = Size(keyW, rowH),
                )
                if (pitch % 12 == 0 || pitch % 12 == 5) {
                    drawLine(
                        color = StudioBorder,
                        start = Offset(keyW, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
            for (s in 0..steps) {
                val x = keyW + s * cellW
                when {
                    s % barSteps == 0 -> drawLine(
                        color = StudioBorder,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                    s % beatSteps == 0 -> drawLine(
                        color = StudioHairline,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                    else -> drawLine(
                        color = StudioHairline.copy(alpha = 0.55f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 0.5.dp.toPx(),
                    )
                }
            }
            drawLine(
                color = StudioBorder,
                start = Offset(keyW, 0f),
                end = Offset(keyW, size.height),
                strokeWidth = 1.dp.toPx(),
            )

            for (note in ordered) {
                val draggingThis = dragState?.original?.let {
                    it.step == note.step && it.pitch == note.pitch
                } == true
                if (draggingThis) continue
                drawMelodyNote(
                    note = note,
                    keyW = keyW,
                    cellW = cellW,
                    rowH = rowH,
                    gap = gap,
                    synthColor = synthColor,
                    isSelected = dragState == null &&
                        selected?.step == note.step && selected?.pitch == note.pitch,
                    isPreview = false,
                )
            }
            dragState?.let { drag ->
                drawMelodyNote(
                    note = drag.preview,
                    keyW = keyW,
                    cellW = cellW,
                    rowH = rowH,
                    gap = gap,
                    synthColor = synthColor,
                    isSelected = true,
                    isPreview = true,
                )
            }
            if (playing && currentStep in 0 until steps) {
                val x = keyW + currentStep * cellW
                drawLine(
                    color = StudioTextPrimary.copy(alpha = 0.75f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 2.dp.toPx(),
                )
            }

            labelPaint.textSize = labelTextSize
            for (row in 0 until MELODY_PITCH_COUNT) {
                val pitch = MELODY_MAX_PITCH - row
                val showLabel = when (pitch % 12) {
                    0, 2, 4, 5, 7, 9, 11 -> true
                    else -> false
                }
                if (showLabel) {
                    labelPaint.color = (
                        if (pitch % 12 == 0) StudioTextPrimary else StudioTextSecondary
                        ).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        melodyNoteName(pitch),
                        4.dp.toPx(),
                        row * rowH + rowH * 0.72f,
                        labelPaint,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val sel = selected
        if (sel != null) {
            val maxLen = minOf(MELODY_MAX_LENGTH, steps - sel.step).coerceAtLeast(1)
            val duplicate = melody.duplicateNote(sel, steps)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = melodyNoteName(sel.pitch) + " · STEP " + (sel.step + 1),
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
                    color = synthColor,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                BarButton(
                    text = "DUP",
                    onClick = {
                        if (duplicate != null) {
                            selectedKey = melodySlotKey(duplicate.note)
                            onMelodyChange(
                                duplicate.pattern,
                                "Duplicated " + melodyNoteName(sel.pitch) + " at step " +
                                    (duplicate.note.step + 1) + ".",
                            )
                        }
                    },
                    enabled = !locked && duplicate != null,
                    accent = false,
                    height = 32.dp,
                    contentDescription = if (duplicate != null) {
                        "Duplicate selected note after itself"
                    } else {
                        "No room to duplicate selected note"
                    },
                )
                BarButton(
                    text = "Delete",
                    onClick = {
                        selectedKey = null
                        onMelodyChange(melody.withoutNote(sel, steps), "Note removed.")
                    },
                    enabled = !locked,
                    danger = true,
                    height = 32.dp,
                    contentDescription = "Delete selected note",
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "LEN",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                    maxLines = 1,
                    modifier = Modifier.width(34.dp),
                )
                BarButton(
                    text = "−",
                    onClick = {
                        changeSelected(sel.copy(length = (sel.length - 1).coerceAtLeast(1)), null)
                    },
                    enabled = !locked && sel.length > 1,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Shorten selected note",
                )
                Text(
                    text = sel.length.toString() + " / " + maxLen,
                    style = StudioReadoutSmall,
                    color = StudioTextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                BarButton(
                    text = "+",
                    onClick = {
                        changeSelected(
                            sel.copy(length = (sel.length + 1).coerceAtMost(maxLen)),
                            null,
                        )
                    },
                    enabled = !locked && sel.length < maxLen,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Lengthen selected note",
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "VEL",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                    maxLines = 1,
                    modifier = Modifier.width(34.dp),
                )
                BarButton(
                    text = "−",
                    onClick = {
                        val value = ((sel.velocity - 0.05f) * 20f).roundToInt()
                            .coerceIn(1, 20) / 20f
                        changeSelected(sel.copy(velocity = value), null)
                    },
                    enabled = !locked && sel.velocity > 0.05f,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Lower selected note velocity",
                )
                Text(
                    text = (sel.velocity.coerceIn(0f, 1f) * 100f).roundToInt().toString() + "%",
                    style = StudioReadoutSmall,
                    color = StudioTextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                BarButton(
                    text = "+",
                    onClick = {
                        val value = ((sel.velocity + 0.05f) * 20f).roundToInt()
                            .coerceIn(1, 20) / 20f
                        changeSelected(sel.copy(velocity = value), null)
                    },
                    enabled = !locked && sel.velocity < 1f,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Raise selected note velocity",
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "NUDGE",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                    maxLines = 1,
                    modifier = Modifier.width(44.dp),
                )
                BarButton(
                    text = "←",
                    onClick = {
                        val value = ((sel.nudgeValue() * 20f).roundToInt() - 1)
                            .coerceIn(-10, 10) / 20f
                        changeSelected(sel.copy(nudge = value), null)
                    },
                    enabled = !locked && sel.nudgeValue() > -MELODY_MAX_NUDGE,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Move selected note slightly earlier",
                )
                Text(
                    text = (sel.nudgeValue() * 100f).roundToInt().let { pct ->
                        if (pct == 0) "0%" else if (pct > 0) "+$pct%" else "$pct%"
                    },
                    style = StudioReadoutSmall,
                    color = StudioTextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                BarButton(
                    text = "→",
                    onClick = {
                        val value = ((sel.nudgeValue() * 20f).roundToInt() + 1)
                            .coerceIn(-10, 10) / 20f
                        changeSelected(sel.copy(nudge = value), null)
                    },
                    enabled = !locked && sel.nudgeValue() < MELODY_MAX_NUDGE,
                    accent = false,
                    height = 32.dp,
                    modifier = Modifier.width(34.dp),
                    contentDescription = "Move selected note slightly later",
                )
            }
        } else {
            Text(
                text = "No note selected — tap a cell in the grid to add one, then edit length, velocity and nudge here.",
                style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
                color = StudioTextMuted,
            )
        }
    }
}
