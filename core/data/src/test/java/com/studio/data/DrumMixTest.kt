package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.BeatPattern
import com.studio.data.model.DEFAULT_BEAT_SOUND_PANS
import com.studio.data.model.Project
import com.studio.data.model.soundDelaySend
import com.studio.data.model.soundMutedAt
import com.studio.data.model.soundPan
import com.studio.data.model.soundReverbSend
import com.studio.data.model.withSoundDelaySend
import com.studio.data.model.withSoundPan
import com.studio.data.model.withSoundReverbSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrumMixTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun defaultsMatchKitPanAndNoSends() {
        val b = BeatPattern()
        assertEquals(BEAT_SOUNDS, b.soundPans.size)
        for (i in 0 until BEAT_SOUNDS) {
            assertEquals(DEFAULT_BEAT_SOUND_PANS[i], b.soundPan(i), 1e-6f)
            assertEquals(0f, b.soundReverbSend(i), 1e-6f)
            assertEquals(0f, b.soundDelaySend(i), 1e-6f)
        }
    }

    @Test fun updatesClampAndKeepOtherDrums() {
        val b = BeatPattern()
            .withSoundPan(0, -2f)
            .withSoundPan(7, 3f)
            .withSoundReverbSend(2, 1.5f)
            .withSoundDelaySend(5, -1f)
        assertEquals(-1f, b.soundPan(0), 1e-6f)
        assertEquals(1f, b.soundPan(7), 1e-6f)
        assertEquals(1f, b.soundReverbSend(2), 1e-6f)
        assertEquals(0f, b.soundDelaySend(5), 1e-6f)
        assertEquals(DEFAULT_BEAT_SOUND_PANS[3], b.soundPan(3), 1e-6f)
        assertEquals(0f, b.soundReverbSend(3), 1e-6f)
        val same = b.withSoundPan(99, 0.4f)
        assertTrue(same === b)
        assertEquals(b, b.withSoundPan(0, -1f))
        assertEquals(BEAT_SOUNDS, b.soundReverbSends.size)
        assertEquals(BEAT_SOUNDS, b.soundDelaySends.size)
    }

    @Test fun drumMixSurvivesJsonAndLegacyDefaults() {
        val p = Project(id = "p", name = "Mix", createdAt = 1, modifiedAt = 2).copy(
            beat = BeatPattern()
                .withSoundPan(1, -0.5f)
                .withSoundReverbSend(1, 0.35f)
                .withSoundDelaySend(1, 0.2f),
        )
        val back = adapter.fromJson(adapter.toJson(p))!!
        assertEquals(p, back)
        assertEquals(-0.5f, back.beat.soundPan(1), 1e-6f)
        assertEquals(0.35f, back.beat.soundReverbSend(1), 1e-6f)
        assertEquals(0.2f, back.beat.soundDelaySend(1), 1e-6f)
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[],
               "beat":{"enabled":true,"gain":0.7}}""".trimIndent(),
        )!!
        for (i in 0 until BEAT_SOUNDS) {
            assertEquals(DEFAULT_BEAT_SOUND_PANS[i], legacy.beat.soundPan(i), 1e-6f)
            assertEquals(0f, legacy.beat.soundReverbSend(i), 1e-6f)
            assertTrue(!legacy.beat.soundMutedAt(i))
        }
    }
}
