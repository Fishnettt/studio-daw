package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.GATE_DEFAULT_ATTACK_MS
import com.studio.data.model.GATE_DEFAULT_HOLD_MS
import com.studio.data.model.GATE_DEFAULT_RANGE_DB
import com.studio.data.model.GATE_DEFAULT_RELEASE_MS
import com.studio.data.model.GATE_DEFAULT_THRESHOLD_DB
import com.studio.data.model.Project
import com.studio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GateTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun defaultsOffAndRoundTrips() {
        val track = Track(id = "t", name = "Vocal", colorIndex = 0)
        assertFalse(track.gateEnabled)
        assertEquals(GATE_DEFAULT_THRESHOLD_DB, track.gateThresholdDb)
        assertEquals(GATE_DEFAULT_RANGE_DB, track.gateRangeDb)
        assertEquals(GATE_DEFAULT_ATTACK_MS, track.gateAttackMs)
        assertEquals(GATE_DEFAULT_HOLD_MS, track.gateHoldMs)
        assertEquals(GATE_DEFAULT_RELEASE_MS, track.gateReleaseMs)
        val project = Project(
            id = "p", name = "Mix", createdAt = 1, modifiedAt = 2,
            tracks = listOf(
                track.copy(
                    gateEnabled = true, gateThresholdDb = -52f, gateRangeDb = -60f,
                    gateAttackMs = 1.5f, gateHoldMs = 45f, gateReleaseMs = 300f,
                ),
            ),
        )
        val back = adapter.fromJson(adapter.toJson(project))!!
        assertEquals(project, back)
        assertEquals(-52f, back.tracks.first().gateThresholdDb)
        assertEquals(-60f, back.tracks.first().gateRangeDb)
        assertEquals(1.5f, back.tracks.first().gateAttackMs)
        assertEquals(45f, back.tracks.first().gateHoldMs)
        assertEquals(300f, back.tracks.first().gateReleaseMs)
    }

    @Test fun legacyTracksDefaultGateOff() {
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[{"id":"t","name":"Vox","colorIndex":0}]}""".trimIndent(),
        )!!
        assertFalse(legacy.tracks.first().gateEnabled)
        assertEquals(GATE_DEFAULT_THRESHOLD_DB, legacy.tracks.first().gateThresholdDb)
        assertEquals(GATE_DEFAULT_RANGE_DB, legacy.tracks.first().gateRangeDb)
        assertEquals(GATE_DEFAULT_ATTACK_MS, legacy.tracks.first().gateAttackMs)
        assertEquals(GATE_DEFAULT_HOLD_MS, legacy.tracks.first().gateHoldMs)
        assertEquals(GATE_DEFAULT_RELEASE_MS, legacy.tracks.first().gateReleaseMs)
    }
}
