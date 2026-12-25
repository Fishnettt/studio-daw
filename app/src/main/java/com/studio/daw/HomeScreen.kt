package com.studio.daw

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.Project
import com.studio.data.model.totalDurationMs
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors

// Dark studio shell outside a project: Home (start actions + recent projects)
// and Studio (all projects). Community and Store tabs are added with their
// phases; until then the bottom bar only shows working destinations.

internal data class StudioTemplate(
    val title: String,
    val description: String,
    val tracks: List<String>,
    val bpm: Int,
    val click: Boolean,
)

internal val StudioTemplates = listOf(
    StudioTemplate(
        title = "Song sketch",
        description = "Vocal, music bed and backing lanes, ready to record.",
        tracks = listOf("Vocals", "Music", "Backing"),
        bpm = 120,
        click = true,
    ),
    StudioTemplate(
        title = "Podcast",
        description = "Host and guest lanes plus a music lane for the intro.",
        tracks = listOf("Host", "Guest", "Music"),
        bpm = 100,
        click = false,
    ),
    StudioTemplate(
        title = "Band demo",
        description = "Five lanes for drums, bass, guitar, keys and vocals.",
        tracks = listOf("Drums", "Bass", "Guitar", "Keys", "Vocals"),
        bpm = 120,
        click = true,
    ),
)

@Composable
fun HomeScreen(
    projects: List<Project>,
    totalProjects: Int,
    notice: String?,
    onRecordVocals: () -> Unit,
    onImportStems: () -> Unit,
    onOpenTemplates: () -> Unit,
    onNewProject: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onShowAllProjects: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "STUDIO",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "Offline · no account",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Start something",
                style = MaterialTheme.typography.titleLarge,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(12.dp))
        }

        item(key = "start") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurfaceElevated),
            ) {
                StartRow(
                    icon = StudioIconKind.Record,
                    iconTint = Accent,
                    title = "Record vocals",
                    subtitle = "New take with lane ready — press Record",
                    onClick = onRecordVocals,
                )
                PanelDivider()
                StartRow(
                    icon = StudioIconKind.Import,
                    iconTint = StudioTextPrimary,
                    title = "Import song or stems",
                    subtitle = "Pick WAV files — each lands on its own track at bar 1",
                    onClick = onImportStems,
                )
                PanelDivider()
                StartRow(
                    icon = StudioIconKind.Template,
                    iconTint = StudioTextPrimary,
                    title = "Open a template",
                    subtitle = "Song sketch, podcast or band lanes ready to fill",
                    onClick = onOpenTemplates,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onNewProject)
                    .semantics {
                        role = Role.Button
                        contentDescription = "New empty project"
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioIcon(
                    kind = StudioIconKind.Plus,
                    tint = StudioTextSecondary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "New empty project",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTextSecondary,
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        if (notice != null) {
            item(key = "notice") {
                NoticeBanner(text = notice)
                Spacer(Modifier.height(14.dp))
            }
        }

        item(key = "recent-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent projects",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.weight(1f))
                if (totalProjects > projects.size) {
                    Text(
                        text = "All projects",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onShowAllProjects)
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (projects.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = "Nothing recorded yet. Pick a start above — projects stay on this phone and never need an account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        } else {
            item(key = "recent-list") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSurfaceElevated),
                ) {
                    projects.forEachIndexed { index, project ->
                        if (index > 0) PanelDivider(startInset = 36.dp)
                        ProjectRow(
                            project = project,
                            onClick = { onOpenProject(project) },
                            onDelete = { onDeleteProject(project) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioLibraryScreen(
    projects: List<Project>,
    notice: String?,
    onNewProject: () -> Unit,
    onOpenTemplates: () -> Unit,
    onGoHome: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
    ) {
        item(key = "header") {
            Text(
                text = "Studio",
                style = MaterialTheme.typography.titleLarge,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Open a project to record, arrange and mix. Everything is saved on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioActionChip(
                    text = "New project",
                    icon = StudioIconKind.Plus,
                    tint = Accent,
                    container = Accent.copy(alpha = 0.14f),
                    onClick = onNewProject,
                )
                StudioActionChip(
                    text = "Templates",
                    icon = StudioIconKind.Template,
                    container = StudioSurfaceElevated,
                    onClick = onOpenTemplates,
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        if (notice != null) {
            item(key = "notice") {
                NoticeBanner(text = notice)
                Spacer(Modifier.height(14.dp))
            }
        }

        item(key = "list-header") {
            Text(
                text = "All projects (${projects.size})",
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (projects.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = "No projects on this phone yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                StudioActionChip(
                    text = "Go to Home",
                    icon = StudioIconKind.Home,
                    container = StudioSurfaceElevated,
                    onClick = onGoHome,
                )
            }
        } else {
            item(key = "all-list") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSurfaceElevated),
                ) {
                    projects.forEachIndexed { index, project ->
                        if (index > 0) PanelDivider(startInset = 36.dp)
                        ProjectRow(
                            project = project,
                            onClick = { onOpenProject(project) },
                            onDelete = { onDeleteProject(project) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StudioBottomNav(
    current: String,
    onSelect: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(StudioSurfaceElevated)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(StudioBorder),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(61.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomNavItem(
                label = "Home",
                icon = StudioIconKind.Home,
                selected = current == "home",
                onClick = { onSelect("home") },
                modifier = Modifier.weight(1f),
            )
            BottomNavItem(
                label = "Studio",
                icon = StudioIconKind.Library,
                selected = current == "studio",
                onClick = { onSelect("studio") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    icon: StudioIconKind,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(62.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = if (selected) "$label, selected" else label
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        StudioIcon(
            kind = icon,
            tint = if (selected) Accent else StudioTextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) StudioTextPrimary else StudioTextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun StartRow(
    icon: StudioIconKind,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "$title. $subtitle"
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            StudioIcon(kind = icon, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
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
        Spacer(Modifier.width(6.dp))
        StudioIcon(
            kind = StudioIconKind.Chevron,
            tint = StudioTextSecondary.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    if (project.tracks.isEmpty()) {
                        StudioTextSecondary
                    } else {
                        trackColor(project.tracks.first().colorIndex)
                    },
                ),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = projectMeta(project),
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete)
                .semantics {
                    role = Role.Button
                    contentDescription = "Delete ${project.name}"
                },
            contentAlignment = Alignment.Center,
        ) {
            StudioIcon(
                kind = StudioIconKind.Trash,
                tint = StudioTextSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun projectMeta(project: Project): String {
    val parts = mutableListOf<String>()
    val count = project.tracks.size
    parts.add(if (count == 1) "1 track" else "$count tracks")
    val duration = project.totalDurationMs()
    if (duration > 0L) parts.add(formatDuration(duration))
    parts.add("Edited ${formatEditedAt(project.modifiedAt)}")
    return parts.joinToString(" · ")
}

@Composable
private fun PanelDivider(startInset: androidx.compose.ui.unit.Dp = 0.dp) {
    Box(
        modifier = Modifier
            .padding(start = startInset)
            .fillMaxWidth()
            .height(1.dp)
            .background(StudioBorder.copy(alpha = 0.6f)),
    )
}

@Composable
internal fun NoticeBanner(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Accent),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemplateSheet(
    onPick: (StudioTemplate) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurfaceElevated,
        contentColor = StudioTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
        ) {
            Text(
                text = "Templates",
                style = MaterialTheme.typography.titleMedium,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Lane names and tempo are set up for you. Rename or delete tracks later.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            StudioTemplates.forEach { template ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioSurface)
                        .clickable { onPick(template) }
                        .semantics {
                            role = Role.Button
                            contentDescription = "${template.title}. ${template.description}"
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = template.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = template.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = template.tracks.joinToString(" · ") +
                            " · ${template.bpm} BPM" +
                            if (template.click) " · Click on" else " · Click off",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
internal fun DeleteProjectDialog(
    project: Project,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceElevated,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Text(
                text = "Delete project?",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = "\"${project.name}\" and its recordings will be removed from this phone. This cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTextPrimary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = Accent, style = MaterialTheme.typography.titleSmall)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary, style = MaterialTheme.typography.titleSmall)
            }
        },
    )
}

// Silence unused-import warnings for TrackColors while keeping the palette
// reference explicit for the project colour dot above.
@Suppress("unused")
private val shellPaletteSize = TrackColors.size
