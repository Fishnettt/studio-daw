package com.studio.daw

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.studio.data.ProjectStore
import com.studio.data.UserPresetStore
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTheme
import com.studio.design.TrackColors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Top-level shell: Home / Studio bottom navigation with an open project
// replacing it. No account, network or backend is needed anywhere here.
@Composable
fun StudioApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // App-specific external files dir is readable/writable with no runtime
    // permission on API 26+. Fall back to internal storage if the external
    // volume is not mounted.
    val baseDir = remember { context.getExternalFilesDir(null) ?: context.filesDir }
    val store = remember { ProjectStore(File(baseDir, "projects")) }
    val presetStore = remember { UserPresetStore(File(baseDir, "user_presets.json")) }

    var tab by rememberSaveable { mutableStateOf("home") }
    var openProjectId by rememberSaveable { mutableStateOf("") }
    var openTip by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var templateOpen by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var pendingStems by remember { mutableStateOf<List<Uri>?>(null) }

    fun openProject(project: Project) {
        openProjectId = project.id
        refreshKey++
    }

    fun closeProject() {
        openProjectId = ""
        openTip = null
        refreshKey++
    }

    fun createAndOpen(
        baseName: String,
        template: StudioTemplate? = null,
        clickOn: Boolean? = null,
        tip: String? = null,
    ) {
        scope.launch {
            busyLabel = "Creating project…"
            val created = withContext(Dispatchers.IO) {
                try {
                    val name = uniqueProjectName(store, baseName)
                    var project = store.createProject(name)
                    if (clickOn != null) {
                        project = store.saveProject(project.copy(metronomeEnabled = clickOn))
                    }
                    if (template == null && clickOn == null) {
                        // Blank project: start with the built-in beat switched on so
                        // the first Play press makes sound.
                        project = store.saveProject(
                            project.copy(beat = project.beat.copy(enabled = true)),
                        )
                    }
                    if (template != null) {
                        project = store.saveProject(
                            project.copy(
                                bpm = template.bpm,
                                metronomeEnabled = template.click,
                            ),
                        )
                        template.tracks.forEachIndexed { index, laneName ->
                            val updated = store.addTrack(
                                project.id,
                                Track(
                                    id = UUID.randomUUID().toString(),
                                    name = laneName,
                                    colorIndex = index % TrackColors.size,
                                ),
                            )
                            if (updated != null) project = updated
                        }
                    }
                    project
                } catch (e: Exception) {
                    null
                }
            }
            busyLabel = null
            if (created != null) {
                openTip = tip
                openProject(created)
            } else {
                notice = "Could not create the project. Check free storage and try again."
            }
        }
    }

    val stemPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingStems = uris
        }
    }

    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        delay(6000L)
        if (notice == message) notice = null
    }

    SystemBarIcons(darkIcons = false)

    if (openProjectId.isNotEmpty()) {
        EditorScreen(
            projectId = openProjectId,
            store = store,
            presetStore = presetStore,
            initialStatus = openTip,
            onBack = { closeProject() },
        )
        return
    }

    val projects = remember(refreshKey, tab) { store.listProjects() }

    StudioTheme {
        Box(modifier = Modifier.fillMaxSize().background(StudioSurface)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (tab == "studio") {
                        StudioLibraryScreen(
                            projects = projects,
                            notice = notice,
                            onNewProject = { createAndOpen("Untitled project") },
                            onOpenTemplates = { templateOpen = true },
                            onGoHome = { tab = "home"; refreshKey++ },
                            onOpenProject = { project -> openProject(project) },
                            onDeleteProject = { project -> deleteTarget = project },
                        )
                    } else {
                        HomeScreen(
                            projects = projects,
                            totalProjects = projects.size,
                            notice = notice,
                            onRecordVocals = {
                                createAndOpen(
                                    baseName = "Vocal take",
                                    clickOn = true,
                                    tip = "Tap Record to capture your vocal. Microphone access is asked only when you start.",
                                )
                            },
                            onImportStems = { stemPicker.launch(arrayOf("audio/*")) },
                            onOpenTemplates = { templateOpen = true },
                            onNewProject = { createAndOpen("Untitled project") },
                            onOpenProject = { project -> openProject(project) },
                            onDeleteProject = { project -> deleteTarget = project },
                            onShowAllProjects = { tab = "studio"; refreshKey++ },
                        )
                    }
                }
                StudioBottomNav(
                    current = tab,
                    onSelect = { next ->
                        if (next != tab) {
                            tab = next
                            refreshKey++
                        }
                    },
                )
            }

            val busy = busyLabel
            if (busy != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(StudioSurface.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(StudioSurfaceElevated)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = busy,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextPrimary,
                        )
                    }
                }
            }
        }

        if (templateOpen) {
            TemplateSheet(
                onPick = { template ->
                    templateOpen = false
                    createAndOpen(baseName = template.title, template = template)
                },
                onDismiss = { templateOpen = false },
            )
        }

        val stems = pendingStems
        if (stems != null) {
            StemTempoDialog(
                stemCount = stems.size,
                onDismiss = { pendingStems = null },
                onConfirm = { bpm ->
                    pendingStems = null
                    scope.launch {
                        busyLabel = if (stems.size == 1) "Importing file…" else "Importing ${stems.size} files…"
                        val result = withContext(Dispatchers.IO) {
                            try {
                                importStemsToNewProject(context, store, stems, bpm = bpm)
                            } catch (e: Exception) {
                                null to "Could not read the selected files. Check free storage and try again."
                            }
                        }
                        busyLabel = null
                        val project = result.first
                        if (project != null) {
                            openTip = result.second
                                ?: if (stems.size == 1) {
                                    "Imported at bar 1, $bpm BPM. Tap Record to add your vocal or another track."
                                } else {
                                    "Imported ${stems.size} files at bar 1, $bpm BPM, each on its own track."
                                }
                            openProject(project)
                        } else {
                            notice = result.second ?: "Nothing was imported."
                        }
                    }
                },
            )
        }

        val target = deleteTarget
        if (target != null) {
            DeleteProjectDialog(
                project = target,
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    store.deleteProject(target.id)
                    deleteTarget = null
                    refreshKey++
                },
            )
        }
    }
}

private fun uniqueProjectName(store: ProjectStore, base: String): String {
    val existing = store.listProjects().map { it.name }.toSet()
    var name = base
    var suffix = 2
    while (name in existing) {
        name = "$base ${suffix++}"
    }
    return name
}
