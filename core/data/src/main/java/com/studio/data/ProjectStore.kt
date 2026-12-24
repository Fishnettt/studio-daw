package com.studio.data

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Clip
import com.studio.data.model.MAX_TRACKS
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
     * Adds a new track containing [clip] at its own startMs (the playhead when
     * it was recorded or imported) and bumps modifiedAt. Track N+1 is named by
     * position and cycles through the eight track colours. Returns null when
     * the project vanished or already has MAX_TRACKS tracks.
     */
    @Synchronized
    fun addTrackWithClip(projectId: String, clip: Clip): Project? {
        val current = loadProject(projectId) ?: return null
        val index = current.tracks.size
        return addTrack(
            projectId,
            Track(
                id = UUID.randomUUID().toString(),
                name = "Track ${index + 1}",
                colorIndex = index % 8,
                clips = listOf(clip),
            ),
        )
    }

    /** Appends a fully described track (name, colour, clips) if there is room. */
    @Synchronized
    fun addTrack(projectId: String, track: Track): Project? {
        val current = loadProject(projectId) ?: return null
        if (current.tracks.size >= MAX_TRACKS) return null
        val normalized = track.copy(
            clips = track.clips.map { it.copy(startMs = it.startMs.coerceAtLeast(0L)) },
        )
        return save(current.copy(tracks = current.tracks + normalized))
    }

    /** Applies [transform] to the track with [trackId] and bumps modifiedAt. */
    @Synchronized
    fun updateTrack(projectId: String, trackId: String, transform: (Track) -> Track): Project? {
        val current = loadProject(projectId) ?: return null
        if (current.tracks.none { it.id == trackId }) return null
        val updated = current.tracks.map { if (it.id == trackId) transform(it) else it }
        return save(current.copy(tracks = updated))
    }

    /** Persists an edited copy of the project (e.g. live mixer values). */
    @Synchronized
    fun saveProject(project: Project): Project = save(project)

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
