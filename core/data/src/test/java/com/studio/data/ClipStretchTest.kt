package com.studio.data

import com.studio.data.model.CLIP_STRETCH_MAX
import com.studio.data.model.CLIP_STRETCH_MIN
import com.studio.data.model.Clip
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.data.model.safeStretch
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipStretchTest {
    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(Project::class.java)

    @Test fun legacyClipDefaultsToNoStretch() {
        val json = """{"id":"p","name":"Legacy","createdAt":1,"modifiedAt":2,"tracks":[{"id":"t","name":"Audio","colorIndex":0,"clips":[{"id":"c","file":"a.wav","durationMs":1000}]}]}"""
        val clip = adapter.fromJson(json)!!.tracks[0].clips[0]
        assertEquals(1f, clip.stretch, 0f)
        assertEquals(1f, clip.safeStretch(), 0f)
    }

    @Test fun stretchRoundTripsAndClamps() {
        val clip = Clip(id = "c", file = "a.wav", durationMs = 1000L, stretch = 1.5f)
        assertEquals(1.5f, clip.safeStretch(), 0.0001f)
        val project = Project(
            id = "p",
            name = "Stretch",
            createdAt = 1L,
            modifiedAt = 2L,
            tracks = listOf(Track(id = "t", name = "Audio", colorIndex = 0, clips = listOf(clip))),
        )
        val restored = adapter.fromJson(adapter.toJson(project))!!
        assertEquals(1.5f, restored.tracks[0].clips[0].stretch, 0.0001f)
        assertEquals(CLIP_STRETCH_MIN, clip.copy(stretch = 0.2f).safeStretch(), 0f)
        assertEquals(CLIP_STRETCH_MAX, clip.copy(stretch = 3f).safeStretch(), 0f)
    }
}
