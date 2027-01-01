package com.studio.daw

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.MAX_BPM
import com.studio.data.model.MIN_BPM
import com.studio.data.model.TempoChange
import com.studio.data.model.barStartMs
import com.studio.data.model.bpmAtMs
import com.studio.data.model.buildTempoMap
import com.studio.data.model.msToBarBeat
import com.studio.data.model.normalizeTempoChanges
import com.studio.data.model.normalizeTimeSignature
import com.studio.data.model.tempoAtBar
import com.studio.data.model.timeSignatureLabel
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary

@Composable
internal fun TempoMapDialog(
    baseBpm: Int,
    changes: List<TempoChange>,
    timeSigNum: Int,
    timeSigDen: Int,
    playheadMs: Long,
    locked: Boolean,
    onChange: (List<TempoChange>) -> Unit,
    onDismiss: () -> Unit,
) {
    val (num, den) = normalizeTimeSignature(timeSigNum, timeSigDen)
    val map = remember(baseBpm, changes) { buildTempoMap(baseBpm, changes) }
    val effective = remember(baseBpm, changes) { normalizeTempoChanges(baseBpm, changes) }
    var editingBarIndex by remember { mutableStateOf<Int?>(null) }
    val safePlayhead = playheadMs.coerceAtLeast(0L)
    val actualPlayheadBar = map.msToBarBeat(safePlayhead, num, den).bar.toInt().coerceAtLeast(1)
    val playheadBar = actualPlayheadBar.coerceIn(2, 9999)
    val playheadBpm = map.bpmAtMs(safePlayhead, num, den)
    val playheadHasChange = effective.any { it.bar == playheadBar }
    val lastBar = (effective.lastOrNull()?.bar ?: 1).coerceAtLeast(1)
    val afterLastBar = (lastBar + 1).coerceIn(2, 9999)
    val afterLastHasChange = effective.any { it.bar == afterLastBar }

    fun addChangeAt(bar: Int) {
        if (locked) return
        val safeBar = bar.coerceIn(2, 9999)
        if (effective.any { it.bar == safeBar }) return
        val previousBpm = map.tempoAtBar(safeBar).bpm
        val nextBpm = if (previousBpm < MAX_BPM) {
            (previousBpm + 10).coerceAtMost(MAX_BPM)
        } else {
            (previousBpm - 10).coerceAtLeast(MIN_BPM)
        }
        val next = (effective + TempoChange(bar = safeBar, bpm = nextBpm)).sortedBy { it.bar }
        onChange(normalizeTempoChanges(baseBpm, next))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "TEMPO MAP",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Bar 1 · $baseBpm BPM · " + timeSignatureLabel(num, den),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "Playhead bar $actualPlayheadBar · $playheadBpm BPM. Changes start on bar boundaries; audio clips keep their timeline positions while the beat, click, grid and MIDI export follow the map.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BarButton(
                        text = "At playhead",
                        onClick = { addChangeAt(playheadBar) },
                        enabled = !locked && !playheadHasChange,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = if (playheadHasChange) {
                            "Bar $playheadBar already has a tempo change"
                        } else {
                            "Add tempo change at bar $playheadBar"
                        },
                    )
                    BarButton(
                        text = "After last",
                        onClick = { addChangeAt(afterLastBar) },
                        enabled = !locked && !afterLastHasChange,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Add tempo change at bar $afterLastBar",
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "New changes start 10 BPM from the tempo in force there. Audio clips do not move when the map changes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted,
                )
                if (locked) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Stop recording or exporting to edit the tempo map.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextPrimary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (effective.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioPanelSunken, RoundedCornerShape(6.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "No later changes. The whole song stays at $baseBpm BPM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                }
                effective.forEachIndexed { index, change ->
                    val previousBpm = if (index == 0) {
                        baseBpm.coerceIn(MIN_BPM, MAX_BPM)
                    } else {
                        effective[index - 1].bpm
                    }
                    val others = effective.filterIndexed { i, _ -> i != index }.map { it.bar }.toSet()
                    val startMs = map.barStartMs(change.bar, num, den)
                    TempoChangeCard(
                        index = index,
                        change = change,
                        previousBpm = previousBpm,
                        startMs = startMs,
                        locked = locked,
                        others = others,
                        onBar = { bar ->
                            val next = effective.mapIndexed { i, item ->
                                if (i == index) item.copy(bar = bar) else item
                            }
                            onChange(normalizeTempoChanges(baseBpm, next))
                        },
                        onBpm = { bpm ->
                            val next = effective.mapIndexed { i, item ->
                                if (i == index) item.copy(bpm = bpm.coerceIn(MIN_BPM, MAX_BPM)) else item
                            }
                            onChange(normalizeTempoChanges(baseBpm, next))
                        },
                        onDelete = {
                            onChange(effective.filterIndexed { i, _ -> i != index })
                        },
                        onEditBar = { editingBarIndex = index },
                    )
                    if (index != effective.lastIndex) Spacer(Modifier.height(8.dp))
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (effective.isNotEmpty()) {
                    TextButton(
                        onClick = { onChange(emptyList()) },
                        enabled = !locked,
                    ) {
                        Text("CLEAR", color = StudioTextSecondary)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("DONE", color = StudioTextPrimary)
                }
            }
        },
    )

    val editingIndex = editingBarIndex
    val editingChange = editingIndex?.let { effective.getOrNull(it) }
    if (editingIndex != null && editingChange != null) {
        val taken = remember(effective, editingIndex) {
            effective.filterIndexed { i, _ -> i != editingIndex }.map { it.bar }.toSet()
        }
        BarEntryDialog(
            initialBar = editingChange.bar,
            takenBars = taken,
            onSet = { newBar ->
                val next = effective.mapIndexed { i, item ->
                    if (i == editingIndex) item.copy(bar = newBar) else item
                }
                onChange(normalizeTempoChanges(baseBpm, next))
                editingBarIndex = null
            },
            onDismiss = { editingBarIndex = null },
        )
    }
}

@Composable
private fun TempoChangeCard(
    index: Int,
    change: TempoChange,
    previousBpm: Int,
    startMs: Long,
    locked: Boolean,
    others: Set<Int>,
    onBar: (Int) -> Unit,
    onBpm: (Int) -> Unit,
    onDelete: () -> Unit,
    onEditBar: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPanelSunken, RoundedCornerShape(6.dp))
            .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CHANGE " + (index + 1),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                )
                Text(
                    text = "Starts at bar " + change.bar + " · " + formatTimer(startMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextPrimary,
                )
            }
            BarButton(
                text = "Delete",
                onClick = onDelete,
                enabled = !locked,
                danger = true,
                height = 28.dp,
                contentDescription = "Delete tempo change at bar " + change.bar,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Stepper(
                label = "BAR",
                valueText = change.bar.toString(),
                minusEnabled = !locked && change.bar > 2 && (change.bar - 1) !in others,
                plusEnabled = !locked && change.bar < 9999 && (change.bar + 1) !in others,
                minusDesc = "Move change one bar earlier",
                plusDesc = "Move change one bar later",
                valueDesc = "Enter bar number for this tempo change",
                onMinus = { onBar(change.bar - 1) },
                onPlus = { onBar(change.bar + 1) },
                onValueClick = if (locked) null else onEditBar,
            )
            Stepper(
                label = "BPM",
                valueText = change.bpm.toString(),
                minusEnabled = !locked && change.bpm > MIN_BPM && change.bpm - 1 != previousBpm,
                plusEnabled = !locked && change.bpm < MAX_BPM && change.bpm + 1 != previousBpm,
                minusDesc = "Tempo change down one BPM",
                plusDesc = "Tempo change up one BPM",
                valueDesc = "Tempo " + change.bpm + " BPM",
                onMinus = { onBpm(change.bpm - 1) },
                onPlus = { onBpm(change.bpm + 1) },
                onValueClick = null,
            )
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    valueText: String,
    minusEnabled: Boolean,
    plusEnabled: Boolean,
    minusDesc: String,
    plusDesc: String,
    valueDesc: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onValueClick: (() -> Unit)?,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.sp),
            color = StudioTextSecondary,
        )
        Spacer(Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BarButton(
                text = "−",
                onClick = onMinus,
                enabled = minusEnabled,
                height = 30.dp,
                modifier = Modifier.width(32.dp),
                contentDescription = minusDesc,
            )
            if (onValueClick != null) {
                Box(
                    modifier = Modifier
                        .clickable(enabled = !minusDisabledForTap(minusEnabled, plusEnabled), onClick = onValueClick)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (minusDisabledForTap(minusEnabled, plusEnabled)) StudioTextMuted else StudioTextPrimary,
                    )
                }
            } else {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                    modifier = Modifier
                        .width(38.dp)
                        .padding(horizontal = 4.dp)
                        .clickable(enabled = false) {},
                )
            }
            BarButton(
                text = "+",
                onClick = onPlus,
                enabled = plusEnabled,
                height = 30.dp,
                modifier = Modifier.width(32.dp),
                contentDescription = plusDesc,
            )
        }
    }
}

private fun minusDisabledForTap(minusEnabled: Boolean, plusEnabled: Boolean): Boolean =
    !minusEnabled && !plusEnabled

@Composable
private fun BarEntryDialog(
    initialBar: Int,
    takenBars: Set<Int>,
    onSet: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialBar) { mutableStateOf(initialBar.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        val parsed = value.trim().toIntOrNull()
        when {
            parsed == null -> error = "Enter a bar number."
            parsed !in 2..9999 -> error = "Bar must be between 2 and 9999."
            parsed in takenBars -> error = "Bar " + parsed + " already has a tempo change."
            else -> onSet(parsed)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Text(
                text = "START BAR",
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = "The tempo change takes effect at the start of this bar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { text ->
                        val digits = text.filter { it.isDigit() }.take(4)
                        value = digits
                        error = null
                    },
                    singleLine = true,
                    isError = error != null,
                    label = { Text("Bar number") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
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
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextPrimary,
                    )
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) {
                    Text("CANCEL", color = StudioTextSecondary)
                }
                TextButton(onClick = { submit() }) {
                    Text("SET", color = StudioTextPrimary)
                }
            }
        },
    )
}
