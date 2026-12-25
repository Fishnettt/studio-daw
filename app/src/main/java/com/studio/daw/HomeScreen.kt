package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.Project
import com.studio.data.model.totalDurationMs
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioMeterLow
import com.studio.design.StudioMeterMid
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutMedium
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurface
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.TrackColors

// Dark studio shell outside a project: Home (start actions, templates,
// recent projects) and Studio (all projects). Community and Store tabs are
// added with their phases; until then the bottom bar only shows real
// destinations.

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
    val recent = projects.take(5)
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioSurface),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 0.dp, bottom = 28.dp),
    ) {
        item(key = "topbar") {
            StudioHeaderBar()
        }
        item(key = "deck") {
            Spacer(Modifier.height(12.dp))
            DeckSummary(projects = projects, totalProjects = totalProjects)
        }
        item(key = "start-header") {
            Spacer(Modifier.height(20.dp))
            SectionLabel(text = "Start a session")
            Spacer(Modifier.height(8.dp))
        }
        item(key = "start") {
            StudioPanel(modifier = Modifier.fillMaxWidth()) {
                Column {
                    StartRow(
                        index = "01",
                        icon = StudioIconKind.Record,
                        iconTint = Accent,
                        title = "Record vocals",
                        subtitle = "New take with a lane ready — press Record",
                        onClick = onRecordVocals,
                    )
                    Hairline()
                    StartRow(
                        index = "02",
                        icon = StudioIconKind.Import,
                        iconTint = StudioTextPrimary,
                        title = "Import song or stems",
                        subtitle = "Pick WAV files — each lands on its own track at bar 1",
                        onClick = onImportStems,
                    )
                    Hairline()
                    StartRow(
                        index = "03",
                        icon = StudioIconKind.Plus,
                        iconTint = StudioTextPrimary,
                        title = "Blank project",
                        subtitle = "Empty arrangement — add tracks as you go",
                        onClick = onNewProject,
                    )
                }
            }
        }
        if (notice != null) {
            item(key = "notice") {
                Spacer(Modifier.height(12.dp))
                NoticeBanner(text = notice)
            }
        }
        item(key = "templates-header") {
            Spacer(Modifier.height(20.dp))
            SectionLabel(
                text = "Templates",
                trailing = "${StudioTemplates.size} LAYOUTS",
            )
            Spacer(Modifier.height(8.dp))
        }
        item(key = "templates") {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(StudioTemplates, key = { it.title }) { template ->
                    TemplateTile(
                        template = template,
                        onClick = onOpenTemplates,
                    )
                }
            }
        }
        item(key = "recent-header") {
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "RECENT PROJECTS",
                    style = StudioSectionLabel,
                    color = StudioTextSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (totalProjects > recent.size) {
                    Text(
                        text = "ALL ${totalProjects} →",
                        style = StudioSectionLabel.copy(letterSpacing = 1.sp),
                        color = StudioTextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onShowAllProjects)
                            .semantics {
                                role = Role.Button
                                contentDescription = "All projects"
                            }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (recent.isEmpty()) {
            item(key = "empty") {
                StudioPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "No projects yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Pick a start action above. Projects stay on this phone and never need an account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                }
            }
        } else {
            item(key = "recent-list") {
                StudioPanel(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        recent.forEachIndexed { index, project ->
                            if (index > 0) Hairline(Modifier.padding(start = 12.dp))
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
}

@Composable
private fun StudioHeaderBar() {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .background(Accent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "STUDIO",
                style = StudioSectionLabel.copy(
                    fontSize = 14.sp,
                    letterSpacing = 4.sp,
                ),
                color = StudioTextPrimary,
            )
            Spacer(Modifier.weight(1f))
            LedDot(StudioMeterLow)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "OFFLINE · NO ACCOUNT",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
        }
        Hairline()
    }
}

@Composable
private fun DeckSummary(
    projects: List<Project>,
    totalProjects: Int,
) {
    val totalTracks = projects.sumOf { it.tracks.size }
    val totalMs = projects.sumOf { it.totalDurationMs() }
    StudioPanel(
        modifier = Modifier.fillMaxWidth(),
        color = StudioPanelSunken,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeckCell(
                label = "Projects",
                value = totalProjects.toString().padStart(2, '0'),
                modifier = Modifier.weight(1f),
            )
            DeckDivider()
            DeckCell(
                label = "Tracks",
                value = totalTracks.toString().padStart(2, '0'),
                modifier = Modifier.weight(1f),
            )
            DeckDivider()
            DeckCell(
                label = "Runtime",
                value = formatDuration(totalMs),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DeckCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
            color = StudioTextSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = StudioReadoutMedium,
            color = StudioTextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun DeckDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(StudioHairline),
    )
}

@Composable
private fun StartRow(
    index: String,
    icon: StudioIconKind,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "$title. $subtitle"
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = index,
            style = StudioReadoutSmall,
            color = StudioTextMuted,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(StudioPanelRaised)
                .border(1.dp, StudioBorder, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            StudioIcon(
                kind = icon,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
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
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        StudioIcon(
            kind = StudioIconKind.Chevron,
            tint = StudioTextMuted,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun TemplateTile(
    template: StudioTemplate,
    onClick: () -> Unit,
) {
    StudioPanel(
        modifier = Modifier
            .width(176.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "${template.title} template. ${template.tracks.size} lanes, ${template.bpm} BPM."
            },
    ) {
        Column {
            TemplatePreview(
                lanes = template.tracks.size,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(70.dp),
            )
            Hairline()
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = template.title.uppercase(),
                    style = StudioSectionLabel.copy(letterSpacing = 1.2.sp),
                    color = StudioTextPrimary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${template.tracks.size} lanes · ${template.bpm} BPM",
                    style = StudioReadoutSmall,
                    color = StudioTextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

// Diagram of the template's empty lanes: grid, lane separators and a colour
// marker per lane. Deliberately no waveform or clip blocks (no fake content).
@Composable
private fun TemplatePreview(
    lanes: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .background(StudioPanelSunken)
            .padding(0.dp),
    ) {
        val padX = 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 6.dp.toPx()
        val gridColor = StudioBorder.copy(alpha = 0.55f)
        var x = padX
        var bar = 0
        while (x < size.width) {
            drawLine(
                color = if (bar % 2 == 0) gridColor.copy(alpha = 0.9f) else gridColor.copy(alpha = 0.4f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx(),
            )
            x += 22.dp.toPx()
            bar++
        }
        if (lanes <= 0) return@Canvas
        val laneH = (bottom - top) / lanes
        for (i in 0 until lanes) {
            val laneTop = top + laneH * i
            if (i > 0) {
                drawLine(
                    color = StudioHairline,
                    start = Offset(0f, laneTop),
                    end = Offset(size.width, laneTop),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            val color = TrackColors[i % TrackColors.size]
            val inset = laneH * 0.2f
            drawRoundRect(
                color = color.copy(alpha = 0.85f),
                topLeft = Offset(4.dp.toPx(), laneTop + inset),
                size = Size(3.dp.toPx(), laneH - inset * 2f),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            drawRoundRect(
                color = color.copy(alpha = 0.28f),
                topLeft = Offset(12.dp.toPx(), laneTop + inset),
                size = Size((size.width - 12.dp.toPx() - 6.dp.toPx()).coerceAtLeast(4f), laneH - inset * 2f),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(1.dp.toPx()),
            )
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
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 0.dp, bottom = 28.dp),
    ) {
        item(key = "header") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "STUDIO",
                            style = StudioSectionLabel.copy(
                                fontSize = 10.sp,
                                letterSpacing = 2.sp,
                            ),
                            color = StudioTextSecondary,
                        )
                        Text(
                            text = "All projects",
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioTextPrimary,
                        )
                    }
                    Text(
                        text = "${projects.size} SAVED",
                        style = StudioSectionLabel,
                        color = StudioTextSecondary,
                    )
                }
                Hairline()
            }
        }
        item(key = "deck") {
            Spacer(Modifier.height(12.dp))
            DeckSummary(projects = projects, totalProjects = projects.size)
        }
        item(key = "actions") {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BarButton(
                    text = "New project",
                    icon = StudioIconKind.Plus,
                    onClick = onNewProject,
                    height = 44.dp,
                    modifier = Modifier.weight(1f),
                )
                BarButton(
                    text = "Templates",
                    icon = StudioIconKind.Template,
                    onClick = onOpenTemplates,
                    height = 44.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (notice != null) {
            item(key = "notice") {
                Spacer(Modifier.height(12.dp))
                NoticeBanner(text = notice)
            }
        }
        item(key = "list-header") {
            Spacer(Modifier.height(20.dp))
            SectionLabel(text = "All projects", trailing = "${projects.size} ITEMS")
            Spacer(Modifier.height(8.dp))
        }
        if (projects.isEmpty()) {
            item(key = "empty") {
                StudioPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Nothing saved yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap New project or Templates above to start. Everything stays on this phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                        Spacer(Modifier.height(10.dp))
                        BarButton(
                            text = "Back to Home",
                            icon = StudioIconKind.Home,
                            onClick = onGoHome,
                        )
                    }
                }
            }
        } else {
            item(key = "list") {
                StudioPanel(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        projects.forEachIndexed { index, project ->
                            if (index > 0) Hairline(Modifier.padding(start = 12.dp))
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
}

@Composable
internal fun StudioBottomNav(
    current: String,
    onSelect: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(StudioPanel)) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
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
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = if (selected) "$label, selected" else label
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(40.dp)
                    .height(2.dp)
                    .background(Accent),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            StudioIcon(
                kind = icon,
                tint = if (selected) StudioTextPrimary else StudioTextSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label.uppercase(),
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                color = if (selected) StudioTextPrimary else StudioTextSecondary,
                maxLines = 1,
            )
        }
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
            .semantics {
                role = Role.Button
                contentDescription = "${project.name}. ${projectMeta(project)}"
            }
            .padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val barColor = project.tracks.firstOrNull()?.let { trackColor(it.colorIndex) }
            ?: StudioTextMuted
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(34.dp)
                .background(barColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = projectMeta(project),
                style = StudioReadoutSmall,
                color = StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StudioIconButton(
            kind = StudioIconKind.Trash,
            contentDescription = "Delete ${project.name}",
            onClick = onDelete,
            tint = StudioTextSecondary,
            iconSize = 17.dp,
        )
        StudioIcon(
            kind = StudioIconKind.Chevron,
            tint = StudioTextMuted,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(8.dp))
    }
}

private fun projectMeta(project: Project): String {
    val count = project.tracks.size
    val trackText = if (count == 1) "1 track" else "$count tracks"
    return "$trackText · ${formatDuration(project.totalDurationMs())} · ${formatEditedAt(project.modifiedAt)}"
}

@Composable
internal fun NoticeBanner(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(StudioPanelRaised)
            .border(1.dp, StudioBorder, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LedDot(StudioMeterMid, size = 5.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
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
        containerColor = StudioPanel,
        contentColor = StudioTextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 28.dp),
        ) {
            SectionLabel(text = "Templates", trailing = "${StudioTemplates.size} LAYOUTS")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Choose a starting layout",
                style = MaterialTheme.typography.titleMedium,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.height(12.dp))
            StudioPanel(modifier = Modifier.fillMaxWidth()) {
                Column {
                    StudioTemplates.forEachIndexed { index, template ->
                        if (index > 0) Hairline()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(template) }
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Start ${template.title}"
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = template.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StudioTextPrimary,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = template.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${template.tracks.size} lanes · ${template.bpm} BPM · Click ${if (template.click) "on" else "off"} · ${template.tracks.joinToString(" / ")}",
                                    style = StudioReadoutSmall,
                                    color = StudioTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            StudioIcon(
                                kind = StudioIconKind.Chevron,
                                tint = StudioTextSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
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
        containerColor = StudioPanelRaised,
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
                color = StudioTextSecondary,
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
