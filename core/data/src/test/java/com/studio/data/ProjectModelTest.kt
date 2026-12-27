package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Clip
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.data.model.maxFadeMs
import com.studio.data.model.safeFadeInMs
import com.studio.data.model.safeFadeOutMs
import com.studio.data.model.safeSourceOffsetMs
import com.studio.data.model.sourceLengthMs
import com.studio.data.model.totalDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectModelTest {

    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(Project::class.java)

    @Test
    fun legacyJsonWithoutNewFieldsGetsDefaults() {
        val json = """
            {"id":"p1","name":"Legacy","createdAt":1,"modifiedAt":2,
             "bpm":100,"masterVolume":0.8,
             "tracks":[{"id":"t1","name":"Vox","colorIndex":2,
               "clips":[{"id":"c1","file":"clips/c1.wav","startMs":500,"durationMs":1000}]}]}
        """.trimIndent()
        val project = adapter.fromJson(json)!!
        assertTrue(project.snapEnabled)
        assertFalse(project.metronomeEnabled)
        val clip = project.tracks[0].clips[0]
        assertEquals(0L, clip.sourceOffsetMs)
        assertEquals(0L, clip.sourceDurationMs)
        assertEquals(1000L, clip.sourceLengthMs())
        assertEquals(0L, clip.safeSourceOffsetMs())
        assertEquals(0L, clip.fadeInMs)
        assertEquals(0L, clip.fadeOutMs)
        assertNull(clip.groupId)
        assertEquals(0f, clip.gainDb)
        assertEquals(1f, clip.speed)
        assertEquals(0, project.countInBars)
        assertEquals(0, project.recordOffsetMs)
        assertTrue(project.limiterEnabled)
        assertEquals(0f, project.tracks[0].reverbSend)
        assertEquals(0f, project.tracks[0].delaySend)
        assertFalse(project.tracks[0].compEnabled)
        assertEquals(-18f, project.tracks[0].compThresholdDb)
        assertEquals(4f, project.tracks[0].compRatio)
        assertFalse(project.tracks[0].frozen)
        assertNull(project.tracks[0].frozenFile)
        assertEquals(0L, clip.safeFadeInMs())
        assertEquals(0L, clip.safeFadeOutMs())
    }

    @Test
    fun clipFadeHelpersClampToHalfDurationAndTwoSeconds() {
        val clip = Clip(id = "c", file = "clips/c.wav", startMs = 0, durationMs = 1200)
        assertEquals(600L, clip.maxFadeMs())
        assertEquals(500L, clip.copy(fadeInMs = 500).safeFadeInMs())
        assertEquals(600L, clip.copy(fadeInMs = 900).safeFadeInMs())
        assertEquals(0L, clip.copy(fadeOutMs = -20).safeFadeOutMs())
        val long = clip.copy(durationMs = 20_000)
        assertEquals(2000L, long.maxFadeMs())
        assertEquals(2000L, long.copy(fadeOutMs = 5000).safeFadeOutMs())
        val faded = clip.copy(fadeInMs = 150, fadeOutMs = 300)
        val project = Project(
            id = "p", name = "Fades", createdAt = 1, modifiedAt = 2,
            tracks = listOf(Track(id = "t", name = "T", colorIndex = 0, clips = listOf(faded))),
        )
        val roundTrip = adapter.fromJson(adapter.toJson(project))!!
        val saved = roundTrip.tracks[0].clips[0]
        assertEquals(150L, saved.fadeInMs)
        assertEquals(300L, saved.fadeOutMs)
    }

    @Test
    fun clipTrimHelpersClampOffset() {
        val clip = Clip(
            id = "c",
            file = "clips/c.wav",
            startMs = 800,
            durationMs = 1200,
            sourceOffsetMs = 300,
            sourceDurationMs = 2500,
        )
        assertEquals(2500L, clip.sourceLengthMs())
        assertEquals(300L, clip.safeSourceOffsetMs())
        assertEquals(0L, clip.copy(sourceOffsetMs = -50).safeSourceOffsetMs())
        assertEquals(2499L, clip.copy(sourceOffsetMs = 99_999).safeSourceOffsetMs())
        assertEquals(2500L, clip.copy(sourceOffsetMs = 300, durationMs = 600).sourceLengthMs())
    }

    @Test
    fun totalDurationIsLastClipEnd() {
        val p = Project(
            id = "p",
            name = "Song",
            createdAt = 0,
            modifiedAt = 0,
            tracks = listOf(
                Track(id = "a", name = "A", colorIndex = 0, clips = listOf(Clip("c1", "clips/c1.wav", 0, 4000))),
                Track(id = "b", name = "B", colorIndex = 1, clips = listOf(Clip("c2", "clips/c2.wav", 1000, 5000))),
            ),
        )
        assertEquals(6000L, p.totalDurationMs())
        assertEquals(0L, p.copy(tracks = emptyList()).totalDurationMs())
    }

    @Test
    fun roundTripKeepsAllFields() {
        val p = Project(
            id = "id",
            name = "Mix",
            createdAt = 10,
            modifiedAt = 20,
            bpm = 96,
            masterVolume = 0.75f,
            snapEnabled = false,
            metronomeEnabled = true,
            tracks = listOf(
                Track(
                    id = "t",
                    name = "Gtr",
                    colorIndex = 4,
                    volume = 0.6f,
                    pan = -0.3f,
                    muted = true,
                    solo = false,
                    eqLowDb = 2.5f,
                    eqMidDb = -1.5f,
                    eqHighDb = 3.0f,
                    clips = listOf(
                        Clip(
                            id = "c",
                            file = "clips/c.wav",
                            startMs = 1234,
                            durationMs = 4321,
                            sourceOffsetMs = 500,
                            sourceDurationMs = 9000,
                        ),
                    ),
                ),
            ),
        )
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
    }
}
