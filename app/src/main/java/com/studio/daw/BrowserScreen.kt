package com.studio.daw

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.studio.data.ProjectStore
import com.studio.data.model.Project
import com.studio.data.model.totalDurationMs
import com.studio.design.Accent
import com.studio.design.BrowserTheme
import com.studio.design.CardSurface
import com.studio.design.PillButton
import com.studio.design.PrimaryAction
import com.studio.design.StudioBorder
import com.studio.design.StudioTextSecondary

// Project Browser: the light "interaction" surface outside the Studio editor.
// Lists local projects (newest first), creates projects and deletes them after
// confirmation. The only primary action on screen is New project / the empty
// state CTA, per the design system.
@Composable
fun BrowserScreen(
    store: ProjectStore,
    onOpen: (Project) -> Unit,
) {
    SystemBarIcons(darkIcons = true)

    var projects by remember { mutableStateOf(store.listProjects()) }
    var showCreate by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }

    BrowserTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (projects.isEmpty()) {
                EmptyBrowser(onCreate = { showCreate = true })
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Projects",
                            style = MaterialTheme.typography.headlineMedium,
                            color = PrimaryAction,
                        )
                        Spacer(Modifier.weight(1f))
                        PillButton(
                            text = "New project",
                            onClick = { showCreate = true },
                            containerColor = PrimaryAction,
                            contentColor = CardSurface,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(projects, key = { it.id }) { project ->
                            ProjectCard(
                                project = project,
                                onOpen = { onOpen(project) },
                                onDelete = { pendingDelete = project },
                            )
                        }
                    }
                }
            }
        }

        if (showCreate) {
            CreateProjectDialog(
                onDismiss = { showCreate = false },
                onCreate = { name ->
                    showCreate = false
                    onOpen(store.createProject(name))
                },
            )
        }

        pendingDelete?.let { project ->
            DeleteProjectDialog(
                project = project,
                onDismiss = { pendingDelete = null },
                onConfirm = {
                    pendingDelete = null
                    store.deleteProject(project.id)
                    projects = store.listProjects()
                },
            )
        }
    }
}

@Composable
private fun EmptyBrowser(onCreate: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(20.dp))
        Text(
            text = "STUDIO",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
        )
        Spacer(Modifier.weight(1f))
        PillButton(
            text = "Create your first project",
            onClick = onCreate,
            containerColor = PrimaryAction,
            contentColor = CardSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Everything stays on this device — no account needed.",
            style = MaterialTheme.typography.bodyMedium,
            color = StudioTextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, StudioBorder.copy(alpha = 0.16f), shape)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleMedium,
                color = PrimaryAction,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            val trackCount = project.tracks.size
            val trackLabel = if (trackCount == 1) "1 track" else "$trackCount tracks"
            Text(
                text = "$trackLabel · ${formatDuration(project.totalDurationMs())}",
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Edited ${formatEditedAt(project.modifiedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
        }
        TextButton(onClick = onDelete) {
            Text(
                text = "Delete",
                style = MaterialTheme.typography.labelLarge,
                color = StudioTextSecondary,
            )
        }
    }
}

@Composable
private fun CreateProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "New project",
                style = MaterialTheme.typography.titleLarge,
                color = PrimaryAction,
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 60) name = it },
                label = { Text("Project name") },
                placeholder = { Text("Untitled project") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }) {
                Text("Create", color = PrimaryAction, style = MaterialTheme.typography.titleSmall)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StudioTextSecondary, style = MaterialTheme.typography.titleSmall)
            }
        },
        containerColor = CardSurface,
    )
}

@Composable
private fun DeleteProjectDialog(
    project: Project,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete project?",
                style = MaterialTheme.typography.titleLarge,
                color = PrimaryAction,
            )
        },
        text = {
            Text(
                text = "\"${project.name}\" and its recordings will be removed from this device. This cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = PrimaryAction,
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
        containerColor = CardSurface,
    )
}
