package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.Bus
import com.studio.data.model.Project
import com.studio.data.model.SOUND_BUS_FOLLOW
import com.studio.data.model.SOUND_BUS_MASTER
import com.studio.data.model.addBus
import com.studio.data.model.busIndexForBeatSound
import com.studio.data.model.removeBusAt
import com.studio.data.model.soundBusRoute
import com.studio.data.model.withBeatSoundBus
import org.junit.Assert.assertEquals
import org.junit.Test

class DrumRoutingTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)
    private val base = Project(
        id = "p", name = "Song", createdAt = 1, modifiedAt = 2,
        buses = listOf(Bus("b1", "Drums"), Bus("b2", "Music")),
    )

    @Test fun followMasterBusAndFallbacks() {
        assertEquals(-1, base.busIndexForBeatSound(0))
        var p = base.withBeatSoundBus(0, SOUND_BUS_MASTER)
        assertEquals(0, p.busIndexForBeatSound(0))
        p = p.withBeatSoundBus(1, "b2")
        assertEquals(2, p.busIndexForBeatSound(1))
        assertEquals(SOUND_BUS_MASTER, p.beat.soundBusRoute(0))
        assertEquals("", p.beat.soundBusRoute(99))
        assertEquals(p, p.withBeatSoundBus(2, "missing-bus"))
        p = p.withBeatSoundBus(1, SOUND_BUS_FOLLOW)
        assertEquals(-1, p.busIndexForBeatSound(1))
        assertEquals(BEAT_SOUNDS, p.beat.soundBusIds.size)
    }

    @Test fun removingBusClearsMatchingDrumRoutes() {
        val p = base.withBeatSoundBus(0, "b1").withBeatSoundBus(1, "b2")
        val after = p.removeBusAt(0)
        assertEquals(SOUND_BUS_FOLLOW, after.beat.soundBusRoute(0))
        assertEquals("b2", after.beat.soundBusRoute(1))
        assertEquals(1, after.busIndexForBeatSound(1))
    }

    @Test fun persistsAndLegacyDefaultsFollow() {
        val p = base.withBeatSoundBus(0, "b1").withBeatSoundBus(1, SOUND_BUS_MASTER)
        val back = adapter.fromJson(adapter.toJson(p))!!
        assertEquals(p, back)
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertEquals(-1, legacy.busIndexForBeatSound(0))
        assertEquals(SOUND_BUS_FOLLOW, legacy.beat.soundBusRoute(3))
    }
}
