package com.studio.data

import com.studio.data.model.Clip
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.Project
import com.studio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun newStore(): ProjectStore = ProjectStore(File(temp.root, "projects"))

    @Test
    fun createSaveLoadListAndDelete() {
        val store = newStore()
        val created = store.createProject("My Song")
        assertEquals("My Song", created.name)
        val saved = store.saveProject(created.copy(bpm = 96))
        assertEquals(96, saved.bpm)
        assertEquals(96, store.loadProject(created.id)!!.bpm)
        assertEquals(1, store.listProjects().size)

        val dir = File(temp.root, "projects/${created.id}")
        assertFalse(File(dir, "project.json.tmp").exists())

        store.deleteProject(created.id)
        assertNull(store.loadProject(created.id))
        assertTrue(store.listProjects().isEmpty())
    }

    @Test
    fun blankNameFallsBackToDefault() {
        val store = newStore()
        assertEquals("Untitled project", store.createProject("   ").name)
    }

    @Test
    fun historySnapshotsStructuralEditsAndRestores() {
        val store = newStore()
        val p = store.createProject("History")
        assertEquals(0, store.listVersions(p.id).size)
        val withTrack = store.addTrack(
            p.id,
            Track(
                id = "t1",
                name = "Vox",
                colorIndex = 0,
                clips = listOf(Clip("c1", "clips/c1.wav", 0, 1000)),
            ),
        )!!
        assertEquals(1, withTrack.tracks.size)
        val versions = store.listVersions(p.id)
        assertEquals(1, versions.size)
        assertEquals(0, versions[0].trackCount)
        assertEquals(0, versions[0].clipCount)

        // The first mixer change after an edit snapshots that edited state...
        store.saveProject(withTrack.copy(masterVolume = 0.5f))
        assertEquals(2, store.listVersions(p.id).size)
        // ...then mixer-only saves inside the debounce window are skipped.
        store.saveProject(withTrack.copy(masterVolume = 0.4f))
        assertEquals(2, store.listVersions(p.id).size)

        val restored = store.restoreVersion(p.id, versions[0].file)!!
        assertEquals(0, restored.tracks.size)
        assertEquals(0, store.loadProject(p.id)!!.tracks.size)
        // Restoring snapshotted the replaced state so it can be brought back.
        val after = store.listVersions(p.id)
        assertTrue(after.any { it.trackCount == 1 && it.clipCount == 1 })

        val outside = File(temp.root, "outside.json")
        outside.writeText("{}")
        assertNull(store.restoreVersion(p.id, outside))
    }

    @Test
    fun trackLimitIsEnforced() {
        val store = newStore()
        val p = store.createProject("Limit")
        for (i in 0 until MAX_TRACKS) {
            val updated = store.addTrack(p.id, Track(id = "t$i", name = "T$i", colorIndex = i % 8))
            assertEquals(i + 1, updated!!.tracks.size)
        }
        assertEquals(MAX_TRACKS, store.loadProject(p.id)!!.tracks.size)
        assertNull(store.addTrack(p.id, Track(id = "extra", name = "Extra", colorIndex = 0)))
        assertNull(store.addTrackWithClip(p.id, Clip("c", "clips/c.wav", 0, 1000)))
        assertEquals(MAX_TRACKS, store.loadProject(p.id)!!.tracks.size)
    }

    @Test
    fun addTrackWithClipClampsStartAndPreservesTrim() {
        val store = newStore()
        val p = store.createProject("Clip")
        val clip = Clip(
            id = "c1",
            file = "clips/c1.wav",
            startMs = -25,
            durationMs = 2000,
            sourceOffsetMs = 100,
            sourceDurationMs = 5000,
        )
        val updated = store.addTrackWithClip(p.id, clip)!!
        val saved = updated.tracks.single().clips.single()
        assertEquals(0L, saved.startMs)
        assertEquals(100L, saved.sourceOffsetMs)
        assertEquals(5000L, saved.sourceDurationMs)
    }

    @Test
    fun unreadableManifestIsSkipped() {
        val store = newStore()
        val p = store.createProject("Broken")
        File(temp.root, "projects/${p.id}/project.json").writeText("{not json")
        assertNull(store.loadProject(p.id))
        assertTrue(store.listProjects().isEmpty())
    }

    @Test
    fun updateTrackModifiesOnlyTargetTrack() {
        val store = newStore()
        val p = store.createProject("Tracks")
        store.addTrack(p.id, Track(id = "a", name = "A", colorIndex = 0))
        val two = store.addTrack(p.id, Track(id = "b", name = "B", colorIndex = 1))!!
        val changed = store.updateTrack(p.id, "b") { it.copy(name = "Guitar", volume = 0.5f) }!!
        assertEquals("A", changed.tracks[0].name)
        assertEquals("Guitar", changed.tracks[1].name)
        assertEquals(0.5f, changed.tracks[1].volume, 0.0001f)
        assertEquals(two.tracks[0], changed.tracks[0])
        assertNull(store.updateTrack(p.id, "missing") { it })
    }

    @Test
    fun savingUpdatesModifiedAtAndPersistsOnDisk() {
        val store = newStore()
        val p = store.createProject("Stamp")
        val saved: Project = store.saveProject(p.copy(bpm = 140))
        assertEquals(140, store.loadProject(p.id)!!.bpm)
        assertTrue(saved.modifiedAt >= p.modifiedAt)
        // A fresh store instance over the same directory sees the same project.
        val reopened = ProjectStore(File(temp.root, "projects")).loadProject(p.id)!!
        assertEquals(saved, reopened)
    }
}
