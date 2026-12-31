package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.COMP_ATTACK_DEFAULT_MS
import com.studio.data.model.COMP_KNEE_DEFAULT_DB
import com.studio.data.model.COMP_MAKEUP_DEFAULT_DB
import com.studio.data.model.COMP_RELEASE_DEFAULT_MS
import com.studio.data.model.Project
import com.studio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class CompressorTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun defaultsAndRoundTrip() {
        val track = Track(id = "t", name = "Vocal", colorIndex = 0)
        assertEquals(COMP_ATTACK_DEFAULT_MS, track.compAttackMs)
        assertEquals(COMP_RELEASE_DEFAULT_MS, track.compReleaseMs)
        assertEquals(COMP_KNEE_DEFAULT_DB, track.compKneeDb)
        assertEquals(COMP_MAKEUP_DEFAULT_DB, track.compMakeupDb)
        val project = Project(
            id = "p", name = "Mix", createdAt = 1, modifiedAt = 2,
            tracks = listOf(
                track.copy(
                    compEnabled = true, compAttackMs = 2.5f, compReleaseMs = 320f,
                    compKneeDb = 8f, compMakeupDb = 4.5f,
                ),
            ),
        )
        val back = adapter.fromJson(adapter.toJson(project))!!
        assertEquals(project, back)
        assertEquals(2.5f, back.tracks.first().compAttackMs)
        assertEquals(320f, back.tracks.first().compReleaseMs)
        assertEquals(8f, back.tracks.first().compKneeDb)
        assertEquals(4.5f, back.tracks.first().compMakeupDb)
    }

    @Test fun legacyTracksUseDefaults() {
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[{"id":"t","name":"Vox","colorIndex":0}]}""".trimIndent(),
        )!!
        val track = legacy.tracks.first()
        assertEquals(COMP_ATTACK_DEFAULT_MS, track.compAttackMs)
        assertEquals(COMP_RELEASE_DEFAULT_MS, track.compReleaseMs)
        assertEquals(COMP_KNEE_DEFAULT_DB, track.compKneeDb)
        assertEquals(COMP_MAKEUP_DEFAULT_DB, track.compMakeupDb)
    }
}
