package com.studio.daw

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.studio.data.ProjectStore
import com.studio.data.model.Project
import java.util.UUID

internal fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    } catch (e: Exception) {
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/')
}

/**
 * Creates a new project and imports every picked WAV file onto its own track,
 * all starting at [startMs] (bar 1 by default). Non-WAV or unreadable files
 * are reported; if nothing could be imported the empty project is removed.
 */
internal fun importStemsToNewProject(
    context: Context,
    store: ProjectStore,
    uris: List<Uri>,
    startMs: Long = 0L,
    bpm: Int = 120,
): Pair<Project?, String?> {
    if (uris.isEmpty()) return null to "No files were picked."

    val base = queryDisplayName(context, uris.first())
        ?.substringBeforeLast('.')
        ?.trim()
        ?.take(60)
        ?.takeIf { it.isNotEmpty() }
        ?: "Imported song"
    val existingNames = store.listProjects().map { it.name }.toSet()
    var name = base
    var suffix = 2
    while (name in existingNames) {
        name = "$base ${suffix++}"
    }

    var created = try {
        store.createProject(name)
    } catch (e: Exception) {
        return null to "Could not create the project. Check free storage and try again."
    }
    val tempo = bpm.coerceIn(40, 240)
    if (tempo != created.bpm) {
        created = store.saveProject(created.copy(bpm = tempo))
    }

    var latest: Project? = null
    var added = 0
    var firstError: String? = null
    for (uri in uris) {
        val (updated, error) = importWav(
            context = context,
            store = store,
            projectId = created.id,
            uri = uri,
            clipId = UUID.randomUUID().toString(),
            startMs = startMs,
        )
        if (updated != null) {
            latest = updated
            added++
        } else if (firstError == null) {
            firstError = error ?: "Could not import a file."
        }
    }

    if (added == 0) {
        store.deleteProject(created.id)
        return null to (firstError ?: "Nothing was imported.")
    }
    val note = if (added < uris.size) {
        "$added of ${uris.size} files imported. ${firstError ?: ""}".trim()
    } else {
        null
    }
    return latest to note
}
