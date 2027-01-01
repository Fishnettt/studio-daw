package com.studio.daw

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.ProjectVersion
import com.studio.data.model.Bus
import com.studio.data.model.MAX_BUSES
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.TIME_SIGNATURES
import com.studio.data.model.normalizeTimeSignature
import com.studio.data.model.stepsPerBar
import com.studio.data.model.timeSignatureLabel
import com.studio.data.model.Track
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// Bottom sheets and dialogs used by the Studio editor. All are dark-theme,
// dark-scrim ModalBottomSheets with 48-56 dp rows and plain-language labels.

@Composable
private fun SheetHeader(title: String, subtitle: String? = null) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = StudioTextPrimary,
    )
    if (subtitle != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: StudioIconKind,
    title: String,
    subtitle: String,
    iconColor: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioSurface)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = if (enabled) 0.18f else 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            StudioIcon(
                kind = icon,
                tint = if (enabled) iconColor else StudioTextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) StudioTextPrimary else StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTrackSheet(
    trackCount: Int,
    onRecord: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val room = trackCount < MAX_TRACKS
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetHeader(
                title = "Add a track",
                subtitle = if (room) {
                    "Track ${trackCount + 1} of $MAX_TRACKS. Each take or imported file gets its own track."
                } else {
                    "All $MAX_TRACKS tracks are in use. Delete a track to add another."
                },
            )
            Spacer(Modifier.height(4.dp))
            SheetActionRow(
                icon = StudioIconKind.Record,
                title = "Record audio",
                subtitle = "Use the phone mic or a wired headset",
                iconColor = Accent,
                onClick = onRecord,
                enabled = room,
            )
            SheetActionRow(
                icon = StudioIconKind.Import,
                title = "Import WAV",
                subtitle = "Pick a .wav file stored on this phone",
                iconColor = StudioTextPrimary,
                onClick = onImport,
                enabled = room,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackOptionsSheet(
    index: Int,
    track: Track,
    trackCount: Int,
    onRename: (String) -> Unit,
    onColor: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    freezing: Boolean,
    onFreeze: () -> Unit,
    onUnfreeze: () -> Unit,
    onComp: () -> Unit,
    onAutomation: () -> Unit,
    buses: List<Bus> = emptyList(),
    onAssignBus: (String?) -> Unit = {},
    onNewBus: () -> Unit = {},
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(track.id) { mutableStateOf(track.name) }
    var colorIndex by remember(track.id) { mutableIntStateOf(track.colorIndex) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        ) {
            SheetHeader(title = "Track ${index + 1}", subtitle = "Rename, colour, reorder or remove this track.")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 24) name = it },
                    singleLine = true,
                    label = { Text("Track name") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onRename(name) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = StudioBorder,
                        focusedTextColor = StudioTextPrimary,
                        unfocusedTextColor = StudioTextPrimary,
                        cursorColor = Accent,
                        focusedLabelColor = Accent,
                        unfocusedLabelColor = StudioTextSecondary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                )
                Spacer(Modifier.size(8.dp))
                TextButton(
                    onClick = { onRename(name) },
                    enabled = name.trim().isNotEmpty() && name.trim() != track.name,
                ) {
                    Text("Save", color = Accent)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Track colour",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrackColors.forEachIndexed { i, color ->
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (colorIndex == i) 3.dp else 0.dp,
                                color = if (colorIndex == i) StudioTextPrimary else Color.Transparent,
                                shape = CircleShape,
                            )
                            .clickable {
                                colorIndex = i
                                onColor(i)
                            },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SheetActionRow(
                icon = StudioIconKind.Copy,
                title = "Duplicate track",
                subtitle = if (trackCount >= MAX_TRACKS) "Track limit reached" else "Copy this track and its clips below it",
                iconColor = StudioTextPrimary,
                onClick = onDuplicate,
                enabled = trackCount < MAX_TRACKS,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StudioActionChip(
                    text = "Move up",
                    icon = StudioIconKind.Up,
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.weight(1f),
                    container = StudioSurface,
                )
                StudioActionChip(
                    text = "Move down",
                    icon = StudioIconKind.Down,
                    onClick = onMoveDown,
                    enabled = index < trackCount - 1,
                    modifier = Modifier.weight(1f),
                    container = StudioSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            if (track.frozen) {
                SheetActionRow(
                    icon = StudioIconKind.Check,
                    title = "Unfreeze track",
                    subtitle = "Back to live EQ, compressor, fader and sends",
                    iconColor = StudioTextPrimary,
                    onClick = onUnfreeze,
                )
            } else {
                SheetActionRow(
                    icon = StudioIconKind.Template,
                    title = if (freezing) "Freezing…" else "Freeze track",
                    subtitle = if (track.clips.isEmpty()) {
                        "Add audio before freezing this track"
                    } else {
                        "Render for low CPU. Unfreeze anytime."
                    },
                    iconColor = StudioTextPrimary,
                    onClick = onFreeze,
                    enabled = !freezing && track.clips.isNotEmpty(),
                )
            }
            if (track.takes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                SheetActionRow(
                    icon = StudioIconKind.Copy,
                    title = "Comp takes",
                    subtitle = track.takes.size.toString() +
                        " takes · pick the best parts across them",
                    iconColor = StudioTextPrimary,
                    onClick = onComp,
                )
            }
            Spacer(Modifier.height(6.dp))
            SheetActionRow(
                icon = StudioIconKind.Mixer,
                title = "Automation",
                subtitle = run {
                    val count = track.automation.size + track.panAutomation.size +
                        track.reverbAutomation.size + track.delayAutomation.size
                    if (count == 0) {
                        "Draw volume, pan or send moves over time"
                    } else {
                        count.toString() + " points · volume, pan or sends"
                    }
                },
                iconColor = StudioTextPrimary,
                onClick = onAutomation,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Bus routing",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Routed tracks share their bus's fader, pan and EQ before Master.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BarButton(
                    text = "Master",
                    onClick = { onAssignBus(null) },
                    active = buses.none { it.id == track.busId },
                    height = 30.dp,
                    contentDescription = "Route track to Master",
                )
                buses.forEach { bus ->
                    BarButton(
                        text = bus.name,
                        onClick = { onAssignBus(bus.id) },
                        active = track.busId == bus.id,
                        height = 30.dp,
                        contentDescription = "Route track to " + bus.name,
                    )
                }
                if (buses.size < MAX_BUSES) {
                    BarButton(
                        text = "+ New bus",
                        onClick = onNewBus,
                        accent = false,
                        height = 30.dp,
                        contentDescription = "Create a new bus and route this track to it",
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SheetActionRow(
                icon = StudioIconKind.Trash,
                title = "Delete track",
                subtitle = "You can bring it back with Undo",
                iconColor = Accent,
                onClick = onDelete,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSettingsSheet(
    bpm: Int,
    timeSigNum: Int,
    timeSigDen: Int,
    tempoChangeCount: Int = 0,
    snapEnabled: Boolean,
    metronomeEnabled: Boolean,
    countInBars: Int,
    recordOffsetMs: Int,
    onBpmChange: (Int) -> Unit,
    onOpenTempoMap: () -> Unit,
    onTimeSigChange: (Int, Int) -> Unit,
    onSnapChange: (Boolean) -> Unit,
    onMetronomeChange: (Boolean) -> Unit,
    onCountInChange: (Int) -> Unit,
    onRecordOffsetChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (numNow, denNow) = normalizeTimeSignature(timeSigNum, timeSigDen)
    var localBpm by remember { mutableFloatStateOf(bpm.toFloat()) }
    var localOffset by remember { mutableFloatStateOf(recordOffsetMs.toFloat()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
        ) {
            SheetHeader(
                title = "Project settings",
                subtitle = "Tempo, grid, click and recording setup for this project.",
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tempo", style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
                    Text(
                        text = timeSignatureLabel(numNow, denNow) +
                            " time · beats guide the grid and metronome",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                    )
                }
                StudioChip(
                    text = "−",
                    onClick = {
                        val next = (localBpm.roundToInt() - 1).coerceIn(40, 240)
                        localBpm = next.toFloat()
                        onBpmChange(next)
                    },
                    modifier = Modifier.size(width = 40.dp, height = 40.dp),
                    contentDescription = "Tempo down",
                )
                Text(
                    text = "${localBpm.roundToInt()}",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioTextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                StudioChip(
                    text = "+",
                    onClick = {
                        val next = (localBpm.roundToInt() + 1).coerceIn(40, 240)
                        localBpm = next.toFloat()
                        onBpmChange(next)
                    },
                    modifier = Modifier.size(width = 40.dp, height = 40.dp),
                    contentDescription = "Tempo up",
                )
            }
            Slider(
                value = localBpm,
                onValueChange = { localBpm = it },
                onValueChangeFinished = {
                    val rounded = localBpm.roundToInt().coerceIn(40, 240)
                    localBpm = rounded.toFloat()
                    if (rounded != bpm) onBpmChange(rounded)
                },
                valueRange = 40f..240f,
                colors = SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = Accent,
                    inactiveTrackColor = StudioBorder,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioSurface)
                    .clickable { onOpenTempoMap() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tempo map", style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
                    Text(
                        text = if (tempoChangeCount <= 0) {
                            "No changes yet · bar 1 uses the tempo above"
                        } else {
                            tempoChangeCount.toString() + " later tempo" +
                                (if (tempoChangeCount == 1) " change" else " changes") +
                                " · add or edit by bar"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                    )
                }
                Text(
                    text = "EDIT",
                    style = MaterialTheme.typography.labelMedium,
                    color = Accent,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("Time signature", style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
            Text(
                text = "Grid and metronome follow the meter · " +
                    stepsPerBar(numNow, denNow) + " sixteenth steps per bar",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TIME_SIGNATURES.forEach { (num, den) ->
                    BarButton(
                        text = "$num/$den",
                        onClick = { onTimeSigChange(num, den) },
                        active = num == numNow && den == denNow,
                        accent = num == numNow && den == denNow,
                        height = 34.dp,
                        modifier = Modifier.width(54.dp),
                        contentDescription = "Time signature $num/$den" +
                            if (num == numNow && den == denNow) ", selected" else "",
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            SettingSwitchRow(
                title = "Snap to beat",
                subtitle = "Moving and trimming clips lines up with the grid",
                checked = snapEnabled,
                onChange = onSnapChange,
            )
            Spacer(Modifier.height(6.dp))
            SettingSwitchRow(
                title = "Click track",
                subtitle = "Metronome click while playing and recording",
                checked = metronomeEnabled,
                onChange = onMetronomeChange,
            )
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("Count-in", style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
                Text(
                    text = "Click lead-in bars before the take starts recording",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Off", 1 to "1 bar", 2 to "2 bars").forEach { (bars, label) ->
                        BarButton(
                            text = label,
                            onClick = { onCountInChange(bars) },
                            active = countInBars == bars,
                            height = 34.dp,
                            contentDescription = "Count-in " + label,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Record offset", style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
                        Text(
                            text = "Manual trim added to the measured latency",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    Text(
                        text = if (localOffset.roundToInt() > 0) {
                            "+" + localOffset.roundToInt() + " ms"
                        } else {
                            localOffset.roundToInt().toString() + " ms"
                        },
                        style = StudioReadoutSmall,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    StudioChip(
                        text = "AUTO",
                        onClick = {
                            localOffset = 0f
                            if (recordOffsetMs != 0) onRecordOffsetChange(0)
                        },
                        contentDescription = "Reset record offset to automatic",
                    )
                }
                Slider(
                    value = localOffset,
                    onValueChange = { localOffset = it },
                    onValueChangeFinished = {
                        val rounded = localOffset.roundToInt().coerceIn(-100, 100)
                        localOffset = rounded.toFloat()
                        if (rounded != recordOffsetMs) onRecordOffsetChange(rounded)
                    },
                    valueRange = -100f..100f,
                    steps = 39,
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = Accent,
                        inactiveTrackColor = StudioBorder,
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioSurface)
            .clickable { onChange(!checked) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = StudioTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioSurface,
                checkedTrackColor = Accent,
                uncheckedThumbColor = StudioTextSecondary,
                uncheckedTrackColor = StudioBorder,
                uncheckedBorderColor = StudioBorder,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
        ) {
            SheetHeader(
                title = "How Studio works",
                subtitle = "A quick tour. Everything is saved on this phone as you go.",
            )
            HelpSection(
                "1 · Make sound",
                listOf(
                    "Tap the red Record button to record a new track. Playback keeps running so you can record along with your other tracks.",
                    "Tap Add (under the track list) to record or import a WAV file.",
                    "Wear headphones while recording to stop the speaker leaking into the mic.",
                    "Turn on the Click track for a steady beat, and set the tempo under the BPM button.",
                ),
            )
            HelpSection(
                "2 · Arrange",
                listOf(
                    "Tap a clip to select it. Drag the clip to move it; drag the white grips on its edges to trim it.",
                    "Use the clip bar to Split at the playhead, Loop (repeat it right after itself) or Delete.",
                    "Pinch with two fingers to zoom the timeline; the − + Fit buttons also work.",
                    "Tap empty timeline to move the playhead. Use Snap to lock edits to the beat.",
                ),
            )
            HelpSection(
                "3 · Mix",
                listOf(
                    "Tap Mix for faders, pan, mute/solo, EQ and master volume. Meters show the level of each track.",
                    "Tap a track header to rename it, change its colour, reorder, duplicate or delete it.",
                    "Each track has a 3-band EQ (Low 250 Hz, Mid 1 kHz, High 4 kHz, ±12 dB). Flat is off.",
                    "Loop replays the whole project until you stop it.",
                ),
            )
            HelpSection(
                "4 · Finish",
                listOf(
                    "Tap ⋮ → Export mixdown to render a 48 kHz, 16-bit stereo WAV, then share it.",
                    "Undo and Redo (top bar) cover arranging, recording, importing and track changes.",
                    "Everything stays on your phone: no account, no upload, up to $MAX_TRACKS tracks.",
                ),
            )
        }
    }
}

@Composable
private fun HelpSection(title: String, lines: List<String>) {
    Spacer(Modifier.height(14.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = Accent,
    )
    Spacer(Modifier.height(4.dp))
    lines.forEach { line ->
        Row(modifier = Modifier.padding(vertical = 4.dp)) {
            Text("•", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            Spacer(Modifier.size(8.dp))
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextPrimary,
            )
        }
    }
}

@Composable
fun RenameDialog(
    title: String,
    initial: String,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanel,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= 32) value = it },
                singleLine = true,
                label = { Text(label) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (value.trim().isNotEmpty()) onConfirm(value)
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = StudioBorder,
                    focusedTextColor = StudioTextPrimary,
                    unfocusedTextColor = StudioTextPrimary,
                    cursorColor = Accent,
                    focusedLabelColor = Accent,
                    unfocusedLabelColor = StudioTextSecondary,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.trim().isNotEmpty()) onConfirm(value) },
                enabled = value.trim().isNotEmpty(),
            ) {
                Text("Save", color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectHistorySheet(
    versions: List<ProjectVersion>,
    onRestore: (ProjectVersion) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
            SheetHeader(
                title = "Version history",
                subtitle = "Automatic snapshots of this project. Restoring saves the current state first.",
            )
            Spacer(Modifier.height(12.dp))
            if (versions.isEmpty()) {
                Text(
                    text = "No older versions yet. Snapshots appear here automatically after your first edits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            } else {
                val format = remember { SimpleDateFormat("d MMM yyyy · HH:mm", Locale.getDefault()) }
                versions.forEachIndexed { index, version ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = format.format(Date(version.timestamp)),
                                style = MaterialTheme.typography.bodyLarge,
                                color = StudioTextPrimary,
                            )
                            Text(
                                text = version.trackCount.toString() + " tracks · " +
                                    version.clipCount.toString() + " clips",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        BarButton(
                            text = "Restore",
                            onClick = { onRestore(version) },
                            accent = false,
                            height = 34.dp,
                            contentDescription = "Restore version from " +
                                format.format(Date(version.timestamp)),
                        )
                    }
                    if (index < versions.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(StudioBorder),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StemTempoDialog(
    stemCount: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var bpmText by remember { mutableStateOf("120") }
    var taps by remember { mutableStateOf(listOf<Long>()) }
    val bpm = bpmText.toIntOrNull()
    val valid = bpm != null && bpm in 40..240
    fun tap() {
        val now = SystemClock.uptimeMillis()
        val recent = taps.filter { now - it < 3000L } + now
        taps = recent.takeLast(5)
        if (recent.size >= 2) {
            val avg = recent.zipWithNext { a, b -> b - a }.average()
            if (avg > 150.0) {
                bpmText = (60000.0 / avg).roundToInt().coerceIn(40, 240).toString()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "IMPORT",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (stemCount == 1) "1 stem selected" else "$stemCount stems selected",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "What tempo were these recorded at? The grid and click follow this. Clips land at bar 1.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bpmText,
                        onValueChange = { input ->
                            if (input.length <= 3 && input.all { it.isDigit() }) {
                                bpmText = input
                                taps = emptyList()
                            }
                        },
                        singleLine = true,
                        isError = bpmText.isNotEmpty() && !valid,
                        label = { Text("BPM") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Accent,
                            unfocusedBorderColor = StudioBorder,
                            focusedTextColor = StudioTextPrimary,
                            unfocusedTextColor = StudioTextPrimary,
                            cursorColor = Accent,
                            focusedLabelColor = Accent,
                            unfocusedLabelColor = StudioTextSecondary,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    BarButton(
                        text = "TAP",
                        onClick = { tap() },
                        accent = true,
                        height = 52.dp,
                        contentDescription = "Tap tempo: tap along with the beat",
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        !valid && bpmText.isNotEmpty() -> "Enter a tempo from 40 to 240 BPM."
                        taps.isNotEmpty() -> {
                            val n = taps.size
                            "$n tap" + (if (n == 1) "" else "s") + " — keep tapping the beat."
                        }
                        else -> "Tap the beat four times to detect the tempo, or type it."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (valid && bpm != null) onConfirm(bpm) },
                enabled = valid,
            ) {
                Text(
                    text = if (stemCount == 1) "Import 1 stem" else "Import $stemCount stems",
                    color = if (valid) Accent else StudioTextMuted,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary)
            }
        },
    )
}
