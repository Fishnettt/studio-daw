package com.studio.daw

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.studio.data.ProjectStore
import java.io.File

// Top-level navigation for P1: light Project Browser <-> dark recorder screen.
// The open project id survives process death via rememberSaveable; the project
// itself always comes back from ProjectStore on disk.
@Composable
fun StudioApp() {
    val context = LocalContext.current
    val store = remember {
        // App-specific external files dir is readable/writable with no runtime
        // permission on API 26+. Fall back to internal storage if the external
        // volume is not mounted.
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        ProjectStore(File(base, "projects"))
    }

    // Empty string = Project Browser; anything else is the open project's id.
    var openProjectId by rememberSaveable { mutableStateOf("") }
    val projectId = openProjectId
    if (projectId.isEmpty()) {
        BrowserScreen(
            store = store,
            onOpen = { project -> openProjectId = project.id },
        )
    } else {
        RecorderScreen(
            projectId = projectId,
            store = store,
            onBack = { openProjectId = "" },
        )
    }
}
