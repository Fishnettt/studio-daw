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

/** One automatic snapshot kept in a project's history/ folder. */
data class ProjectVersion(
    val timestamp: Long,
    val file: File,
    val name: String,
    val trackCount: Int,
    val clipCount: Int,
)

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

    /** Ensures the frozen-mixdown folder exists and returns (relativePath, file). */
    fun prepareFrozenFile(projectId: String, trackId: String): Pair<String, File> {
        val dir = File(projectDir(projectId), FROZEN_DIR)
        if (!dir.exists()) dir.mkdirs()
        val rel = "$FROZEN_DIR/$trackId.wav"
        return rel to File(projectDir(projectId), rel)
    }

    /** Absolute file of a track's frozen mixdown (falls back to its conventional path). */
    fun frozenFile(project: Project, track: Track): File =
        File(projectDir(project.id), track.frozenFile ?: "$FROZEN_DIR/${track.id}.wav")

    /** Removes a deleted/unfrozen track's rendered mixdown if present. */
    fun deleteFrozenFile(project: Project, track: Track) {
        frozenFile(project, track).delete()
    }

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

    /** Automatic snapshots of earlier project states, newest first. */
    @Synchronized
    fun listVersions(projectId: String): List<ProjectVersion> {
        val historyDir = File(projectDir(projectId), HISTORY_DIR)
        val files = historyDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?: return emptyList()
        return files.mapNotNull { file ->
            val project = readManifest(file) ?: return@mapNotNull null
            ProjectVersion(
                timestamp = file.nameWithoutExtension.toLongOrNull() ?: file.lastModified(),
                file = file,
                name = project.name,
                trackCount = project.tracks.size,
                clipCount = project.tracks.sumOf { it.clips.size },
            )
        }.sortedByDescending { it.timestamp }
    }

    /**
     * Replaces the project with snapshot [versionFile] (must live in this
     * project's history/ folder). The state being replaced is snapshotted
     * first, so a restore can itself be undone from history.
     */
    @Synchronized
    fun restoreVersion(projectId: String, versionFile: File): Project? {
        val dir = projectDir(projectId)
        val historyDir = File(dir, HISTORY_DIR).canonicalFile
        val candidate = versionFile.canonicalFile
        if (candidate.parentFile != historyDir) return null
        val version = readManifest(candidate) ?: return null
        if (!dir.exists() && !dir.mkdirs()) return null
        val target = manifestFile(projectId)
        if (target.isFile) {
            val oldJson = try {
                target.readText()
            } catch (e: IOException) {
                null
            }
            if (oldJson != null) {
                writeSnapshotFile(dir, System.currentTimeMillis(), oldJson)
            }
        }
        val stamped = version.copy(modifiedAt = System.currentTimeMillis())
        writeManifest(dir, target, adapter.toJson(stamped))
        pruneHistory(File(dir, HISTORY_DIR))
        return stamped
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
        if (target.isFile) {
            val oldJson = try {
                target.readText()
            } catch (e: IOException) {
                null
            }
            if (oldJson != null && oldJson != json) {
                maybeSnapshot(dir, oldJson)
            }
        }
        writeManifest(dir, target, json)
        return stamped
    }

    // Atomic manifest replacement: temp file + rename so a crash mid-write
    // cannot leave a truncated manifest that would make the project look lost.
    private fun writeManifest(dir: File, target: File, json: String) {
        val tmp = File(dir, "$MANIFEST.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(target)) {
            target.writeText(json)
            tmp.delete()
        }
    }

    // Snapshots are debounced for mixer-only changes but written immediately
    // whenever the arrangement changed, so structural edits are never lost.
    private fun maybeSnapshot(dir: File, oldJson: String) {
        val old = parseJson(oldJson) ?: return
        val historyDir = File(dir, HISTORY_DIR)
        val files = historyDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            ?: emptyList()
        val last = files.firstOrNull()
        val lastJson = last?.let { file ->
            try {
                file.readText()
            } catch (e: IOException) {
                null
            }
        }
        if (lastJson == oldJson) return
        val lastTime = last?.nameWithoutExtension?.toLongOrNull() ?: 0L
        val sameShape = lastJson?.let { json ->
            val previous = parseJson(json)
            previous != null && structureSignature(previous) == structureSignature(old)
        } ?: false
        if (sameShape && System.currentTimeMillis() - lastTime < SNAPSHOT_DEBOUNCE_MS) return
        writeSnapshotFile(dir, System.currentTimeMillis(), oldJson)
        pruneHistory(historyDir)
    }

    private fun parseJson(json: String): Project? = try {
        adapter.fromJson(json)
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    private fun structureSignature(project: Project): String = buildString {
        append(project.tracks.size)
        project.tracks.forEach { track ->
            append('|').append(track.id)
            track.clips.forEach { clip ->
                append(';').append(clip.id).append(',').append(clip.startMs)
                append(',').append(clip.durationMs).append(',').append(clip.file)
            }
        }
    }

    private fun writeSnapshotFile(dir: File, timestamp: Long, json: String) {
        val historyDir = File(dir, HISTORY_DIR)
        if (!historyDir.exists() && !historyDir.mkdirs()) return
        var stamp = timestamp
        while (File(historyDir, "$stamp.json").exists()) stamp++
        try {
            File(historyDir, "$stamp.json").writeText(json)
        } catch (e: IOException) {
            Log.w(TAG, "Could not write project snapshot", e)
        }
    }

    private fun pruneHistory(historyDir: File) {
        val files = historyDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?: return
        files.sortedByDescending { it.name }.drop(MAX_HISTORY).forEach { it.delete() }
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
        const val FROZEN_DIR = "frozen"
        const val HISTORY_DIR = "history"
        const val MAX_HISTORY = 20
        const val SNAPSHOT_DEBOUNCE_MS = 60_000L
        const val DEFAULT_NAME = "Untitled project"
    }
}
