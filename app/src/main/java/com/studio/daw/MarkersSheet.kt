package com.studio.daw

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.MAX_MARKER_NAME
import com.studio.data.model.Marker
import com.studio.data.model.cleanMarkerName
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors
import kotlin.math.abs

/** Compact strip above the arrangement: add at playhead, tap a marker to jump, hold to edit. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MarkerStrip(
    markers: List<Marker>,
    playheadMs: Long,
    locked: Boolean,
    onAdd: () -> Unit,
    onSeek: (Marker) -> Unit,
    onEdit: (Marker) -> Unit,
) {
    val sorted = markers.sortedWith(compareBy<Marker> { it.positionMs }.thenBy { it.name.lowercase() })
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPanel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BarButton(
            text = "+ MARK",
            onClick = onAdd,
            enabled = !locked,
            accent = false,
            height = 28.dp,
            contentDescription = "Add a section marker at the playhead",
        )
        if (sorted.isEmpty()) {
            Text(
                text = "SECTIONS · ADD AT PLAYHEAD · TAP TO JUMP · HOLD TO EDIT",
                style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
        } else {
            sorted.forEachIndexed { index, marker ->
                val color = TrackColors[index % TrackColors.size]
                val near = abs(marker.positionMs - playheadMs) <= 200L
                Row(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(color.copy(alpha = if (near) 0.28f else 0.13f))
                        .border(
                            1.dp,
                            if (near) color else StudioBorder,
                            RoundedCornerShape(4.dp),
                        )
                        .combinedClickable(
                            onClick = { onSeek(marker) },
                            onLongClick = { onEdit(marker) },
                        )
                        .semantics {
                            contentDescription = "Marker " + marker.name + " at " +
                                formatTimer(marker.positionMs) +
                                ". Tap to jump, hold to edit"
                        }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(14.dp)
                            .background(color),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = formatTimer(marker.positionMs),
                        style = StudioReadoutSmall.copy(fontSize = 9.sp),
                        color = StudioTextSecondary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = marker.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Rename, move to the current playhead, or delete a marker (delete asks for confirmation). */
@Composable
internal fun MarkerDialog(
    marker: Marker,
    playheadMs: Long,
    locked: Boolean,
    onRename: (String) -> Unit,
    onMoveHere: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(marker.id) { mutableStateOf(marker.name) }
    var confirming by remember(marker.id) { mutableStateOf(false) }
    val cleaned = cleanMarkerName(draft, marker.name)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "MARKER",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatTimer(marker.positionMs) + " · song section",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column {
                Text(
                    text = "Markers label song sections on the arrangement. They stay with the project and never change the audio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "NAME",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= MAX_MARKER_NAME) draft = it },
                    singleLine = true,
                    enabled = !locked,
                    label = { Text("Section name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = StudioBorder,
                        focusedTextColor = StudioTextPrimary,
                        unfocusedTextColor = StudioTextPrimary,
                        focusedLabelColor = Accent,
                        unfocusedLabelColor = StudioTextSecondary,
                        disabledTextColor = StudioTextMuted,
                        disabledBorderColor = StudioBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BarButton(
                        text = "MOVE HERE",
                        onClick = { onMoveHere(draft) },
                        enabled = !locked,
                        accent = false,
                        height = 30.dp,
                        contentDescription = "Move marker to the playhead at " +
                            formatTimer(playheadMs),
                    )
                    Spacer(Modifier.weight(1f))
                    if (!confirming) {
                        BarButton(
                            text = "DELETE",
                            onClick = { confirming = true },
                            enabled = !locked,
                            accent = false,
                            danger = true,
                            height = 30.dp,
                            contentDescription = "Delete marker " + marker.name,
                        )
                    }
                }
                if (confirming) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Delete \"" + marker.name + "\"? This removes the marker only; clips and audio stay untouched. Undo brings it back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BarButton(
                            text = "KEEP",
                            onClick = { confirming = false },
                            accent = false,
                            height = 30.dp,
                            contentDescription = "Keep marker",
                        )
                        BarButton(
                            text = "CONFIRM DELETE",
                            onClick = onDelete,
                            danger = true,
                            height = 30.dp,
                            contentDescription = "Confirm delete marker " + marker.name,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Playhead now: " + formatTimer(playheadMs) +
                        " · MOVE HERE puts this section at the playhead.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                if (locked) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Stop recording or exporting to edit markers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (cleaned != marker.name) onRename(cleaned)
                    onDismiss()
                },
                enabled = !locked,
            ) {
                Text("DONE", color = if (locked) StudioTextMuted else StudioTextPrimary)
            }
        },
    )
}
