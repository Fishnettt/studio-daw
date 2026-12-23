package com.studio.data

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Clip
import com.studio.data.model.Project
import com.studio.data.model.Track
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Local-only project storage: one directory per project containing a Moshi
 * JSON manifest and a `clips/` folder with WAV takes. No database, no network.
 *
 * The root is provided by the app (app-specific external files dir on API 26+,
 * which needs no runtime permission). All calls are small synchronous file
 * operations; they are serialised so a UI call and a stop-recording call can
 * never interleave a read-modify-write of the same manifest.
 */
class ProjectStore(private val projectsDir: File) {

    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(Project::class.java)
        .indent("  ")

    init {
        if (!projectsDir.exists()) {
            projectsDir.mkdirs()
        }
    }

    @Synchronized
    fun listProjects(): List<Project> {
        val dirs = projectsDir.listFiles { file -> file.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir -> readManifest(File(dir, MANIFEST)) }
            .sortedByDescending { it.modifiedAt }
    }

    @Synchronized
    fun createProject(name: String): Project {
        val now = System.currentTimeMillis()
        val project = Project(
            id = UUID.randomUUID().toString(),
            name = name.trim().takeIf { it.isNotEmpty() } ?: DEFAULT_NAME,
            createdAt = now,
            modifiedAt = now,
        )
        return save(project)
    }

    @Synchronized
    fun loadProject(id: String): Project? = readManifest(manifestFile(id))

    @Synchronized
    fun deleteProject(id: String) {
        val dir = projectDir(id)
        if (dir.exists() && !dir.deleteRecursively()) {
            Log.w(TAG, "Could not fully delete $dir")
        }
    }

    /** Ensures the clip directory exists and returns the WAV destination for [clipId]. */
    @Synchronized
    fun newClipFile(projectId: String, clipId: String): File {
        val dir = clipDir(projectId)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, "$clipId.wav")
    }

    /** Absolute file for a clip referenced by a project manifest. */
    fun clipFile(project: Project, clip: Clip): File = File(projectDir(project.id), clip.file)

    /**
     * Appends a finished take to the project's audio track and bumps
     * modifiedAt. The first take creates "Track 1"; later takes are laid
     * end-to-end after the existing clips, so P2's timeline shows one
     * continuous track. Returns the saved project, or null if it vanished.
     */
    @Synchronized
    fun addClip(projectId: String, clip: Clip): Project? {
        val current = loadProject(projectId) ?: return null
        val track = current.tracks.firstOrNull()
        val updatedTracks: List<Track>
        if (track == null) {
            updatedTracks = listOf(
                Track(
                    id = UUID.randomUUID().toString(),
                    name = "Track 1",
                    colorIndex = 0,
                    clips = listOf(clip.copy(startMs = 0L)),
                ),
            )
        } else {
            val endMs = track.clips.maxOfOrNull { it.startMs + it.durationMs } ?: 0L
            updatedTracks = listOf(
                track.copy(clips = track.clips + clip.copy(startMs = endMs)),
            ) + current.tracks.drop(1)
        }
        return save(current.copy(tracks = updatedTracks))
    }

    // Caller holds the monitor (or is inside @Synchronized).
    private fun save(project: Project): Project {
        val dir = projectDir(project.id)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Cannot create project directory $dir")
        }
        val stamped = project.copy(modifiedAt = System.currentTimeMillis())
        val json = adapter.toJson(stamped)
        val target = manifestFile(project.id)
        // Write to a temp file and rename so a crash mid-write cannot leave a
        // truncated manifest that would make the project look lost.
        val tmp = File(dir, "$MANIFEST.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(target)) {
            target.writeText(json)
            tmp.delete()
        }
        return stamped
    }

    private fun readManifest(file: File): Project? {
        if (!file.isFile) {
            return null
        }
        return try {
            adapter.fromJson(file.readText())
        } catch (e: IOException) {
            Log.w(TAG, "Skipping unreadable project manifest $file", e)
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Skipping invalid project manifest $file", e)
            null
        }
    }

    private fun projectDir(id: String): File = File(projectsDir, id)

    private fun clipDir(projectId: String): File = File(projectDir(projectId), CLIPS_DIR)

    private fun manifestFile(id: String): File = File(projectDir(id), MANIFEST)

    private companion object {
        const val TAG = "ProjectStore"
        const val MANIFEST = "project.json"
        const val CLIPS_DIR = "clips"
        const val DEFAULT_NAME = "Untitled project"
    }
}
