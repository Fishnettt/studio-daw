package com.studio.daw

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studio.data.model.Bus
import com.studio.data.model.MAX_BUS_NAME
import com.studio.data.model.cleanBusName
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary

@Composable
internal fun BusOptionsDialog(
    index: Int,
    bus: Bus,
    routedNames: List<String>,
    locked: Boolean,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(bus.id) { mutableStateOf(bus.name) }
    var confirming by remember(bus.id) { mutableStateOf(false) }
    val clean = cleanBusName(draft)
    val name = bus.name.ifBlank { "Bus " + (index + 1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "BUS OPTIONS",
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
                    text = "A bus sums every routed track through one EQ, fader and pan before Master. Solo isolates it from other buses; mute silences its tracks.",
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
                    onValueChange = { if (it.length <= MAX_BUS_NAME) draft = it },
                    singleLine = true,
                    label = { Text("Bus name") },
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
                        .fillMaxWidth()
                        .height(56.dp),
                )
                Spacer(Modifier.height(6.dp))
                BarButton(
                    text = "RENAME",
                    onClick = {
                        onRename(clean)
                        onDismiss()
                    },
                    enabled = !locked && clean.isNotEmpty() && clean != bus.name,
                    height = 34.dp,
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = "Rename bus to " + clean,
                )
                if (locked) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Stop recording or exporting to rename or delete this bus.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "ROUTED SOURCES (" + routedNames.size + ")",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                if (routedNames.isEmpty()) {
                    Text(
                        text = "Nothing routed yet. Use Track options → Bus routing for tracks, or the Beat strip output button for drums.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                } else {
                    Text(
                        text = routedNames.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextPrimary,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "DELETE",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                if (confirming) {
                    Text(
                        text = "Delete " + name + "? Its " + routedNames.size + " routed source" +
                            (if (routedNames.size == 1) "" else "s") + " go back to Master. Undo brings it back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BarButton(
                            text = "KEEP",
                            onClick = { confirming = false },
                            accent = false,
                            height = 34.dp,
                            modifier = Modifier.weight(1f),
                        )
                        BarButton(
                            text = "DELETE BUS",
                            onClick = onDelete,
                            danger = true,
                            height = 34.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = "Confirm delete bus " + name,
                        )
                    }
                } else {
                    BarButton(
                        text = "DELETE BUS",
                        onClick = { confirming = true },
                        danger = true,
                        enabled = !locked,
                        height = 34.dp,
                        modifier = Modifier.fillMaxWidth(),
                        contentDescription = "Delete bus " + name,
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

@Composable
internal fun BeatRouteDialog(
    beatBusId: String?,
    buses: List<Bus>,
    locked: Boolean,
    onAssign: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = buses.firstOrNull { it.id == beatBusId }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "BEAT OUTPUT",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Currently: " + (current?.name ?: "Master"),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Send the drum sequencer through a bus to share its fader, pan, EQ and meter with tracks. The bus carrying the beat is left out of the sidechain pump so drums never duck themselves.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                BarButton(
                    text = "MASTER (DIRECT)",
                    onClick = { onAssign(null) },
                    active = current == null,
                    enabled = !locked,
                    height = 34.dp,
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = "Route beat straight to Master",
                )
                buses.forEach { bus ->
                    Spacer(Modifier.height(6.dp))
                    BarButton(
                        text = bus.name,
                        onClick = { onAssign(bus.id) },
                        active = bus.id == beatBusId,
                        enabled = !locked,
                        height = 34.dp,
                        modifier = Modifier.fillMaxWidth(),
                        contentDescription = "Route beat to " + bus.name,
                    )
                }
                if (buses.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "No buses yet. Add one with + BUS in the mixer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }
                if (locked) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Stop recording or exporting to reroute the beat.",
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
