package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Bus
import com.studio.data.model.MAX_BUSES
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.data.model.addBus
import com.studio.data.model.busIndexFor
import com.studio.data.model.busIndexForBeat
import com.studio.data.model.cleanBusName
import com.studio.data.model.defaultBusName
import com.studio.data.model.removeBusAt
import com.studio.data.model.renameBus
import com.studio.data.model.updateBus
import com.studio.data.model.withBeatBus
import com.studio.data.model.withTrackBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BusesTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    private fun project(buses: List<Bus> = emptyList(), tracks: List<Track> = emptyList()) = Project(
        id = "p",
        name = "Mix",
        createdAt = 0,
        modifiedAt = 0,
        buses = buses,
        tracks = tracks,
    )

    private fun bus(id: String, name: String) = Bus(id = id, name = name)

    private fun track(id: String, busId: String? = null) = Track(
        id = id,
        name = id,
        colorIndex = 0,
        busId = busId,
    )

    @Test fun defaultNamesSkipExistingOnes() {
        assertEquals("Bus 1", defaultBusName(emptyList()))
        assertEquals("Bus 2", defaultBusName(listOf(bus("a", "bus 1"))))
        assertEquals("Bus 2", defaultBusName(listOf(bus("a", "Drums"), bus("b", "Bus 1"))))
        assertEquals("Bus 1", defaultBusName(listOf(bus("a", "Vocal Bus"))))
    }

    @Test fun busNameIsTrimmedAndCapped() {
        assertEquals("Drums", cleanBusName("  Drums  "))
        assertEquals(20, cleanBusName("y".repeat(40)).length)
        assertEquals("", cleanBusName("   "))
    }

    @Test fun busIndexFindsRoutingAndTreatsMissingAsMaster() {
        val p = project(
            buses = listOf(bus("a", "Drums"), bus("b", "Vocals")),
            tracks = listOf(track("t1", "a"), track("t2", "b"), track("t3"), track("t4", "gone")),
        )
        assertEquals(0, p.busIndexFor(p.tracks[0]))
        assertEquals(1, p.busIndexFor(p.tracks[1]))
        assertEquals(-1, p.busIndexFor(p.tracks[2]))
        assertEquals(-1, p.busIndexFor(p.tracks[3]))
    }

    @Test fun routingAssignsClearsAndIgnoresBadInput() {
        val p = project(buses = listOf(bus("a", "Drums")), tracks = listOf(track("t1"), track("t2", "a")))
        val routed = p.withTrackBus(0, "a")
        assertEquals("a", routed.tracks[0].busId)
        assertEquals("a", routed.tracks[1].busId)
        // Assigning the same bus changes nothing (same instance).
        assertTrue(routed === routed.withTrackBus(0, "a"))
        val cleared = routed.withTrackBus(1, null)
        assertNull(cleared.tracks[1].busId)
        assertEquals("a", cleared.tracks[0].busId)
        assertTrue(routed === routed.withTrackBus(0, "missing"))
        assertTrue(routed === routed.withTrackBus(9, "a"))
    }

    @Test fun addRespectsLimitAndUniqueId() {
        var p = project()
        repeat(MAX_BUSES) { i -> p = p.addBus(bus("b$i", "Bus ${i + 1}")) }
        assertEquals(MAX_BUSES, p.buses.size)
        val full = p.addBus(bus("extra", "Extra"))
        assertEquals(MAX_BUSES, full.buses.size)
        assertTrue(p === full)
        val p2 = project().addBus(bus("x", "One")).addBus(bus("x", "Again"))
        assertEquals(1, p2.buses.size)
        assertEquals("One", p2.buses[0].name)
    }

    @Test fun renameTrimsCapsAndKeepsIdentity() {
        val p = project(buses = listOf(bus("a", "Drums"), bus("b", "Vocals")))
        val renamed = p.renameBus(1, "  Lead Vox  ")
        assertEquals("Drums", renamed.buses[0].name)
        assertEquals("Lead Vox", renamed.buses[1].name)
        assertEquals("b", renamed.buses[1].id)
        assertEquals(20, renamed.renameBus(1, "z".repeat(99)).buses[1].name.length)
        assertTrue(renamed === renamed.renameBus(1, "   "))
        assertTrue(renamed === renamed.renameBus(5, "Nope"))
    }

    @Test fun updateBusShapesOnlyTheTargetBus() {
        val p = project(buses = listOf(bus("a", "Drums"), bus("b", "Vocals")))
        val next = p.updateBus("a") { it.copy(volume = 0.5f, pan = -0.4f, muted = true, eqHighDb = 3f) }
        assertEquals(0.5f, next.buses[0].volume, 0f)
        assertEquals(-0.4f, next.buses[0].pan, 0f)
        assertTrue(next.buses[0].muted)
        assertEquals(3f, next.buses[0].eqHighDb, 0f)
        assertEquals(1f, next.buses[1].volume, 0f)
        assertFalse(next.buses[1].muted)
        assertTrue(next === next.updateBus("gone") { it.copy(volume = 0f) })
    }

    @Test fun removeBusReturnsOnlyItsTracksToMaster() {
        val p = project(
            buses = listOf(bus("a", "Drums"), bus("b", "Vocals")),
            tracks = listOf(track("t1", "a"), track("t2", "b"), track("t3", "a"), track("t4")),
        )
        val next = p.removeBusAt(0)
        assertEquals(listOf("b"), next.buses.map { it.id })
        assertNull(next.tracks[0].busId)
        assertEquals("b", next.tracks[1].busId)
        assertNull(next.tracks[2].busId)
        assertNull(next.tracks[3].busId)
        assertEquals("Vocals", next.buses[0].name)
        assertTrue(next === next.removeBusAt(7))
    }

    @Test fun beatRoutesToBusAndReturnsToMasterOnRemoval() {
        val p = project(buses = listOf(bus("a", "Drums"), bus("b", "Music")))
        assertEquals(-1, p.busIndexForBeat())
        assertNull(p.beat.busId)
        val routed = p.withBeatBus("b")
        assertEquals(1, routed.busIndexForBeat())
        assertEquals("b", routed.beat.busId)
        assertTrue(routed === routed.withBeatBus("b"))
        assertTrue(routed === routed.withBeatBus("missing"))
        val cleared = routed.withBeatBus(null)
        assertNull(cleared.beat.busId)
        assertEquals(-1, cleared.busIndexForBeat())
        val removed = routed.removeBusAt(0)
        assertEquals("b", removed.beat.busId)
        val gone = routed.removeBusAt(1)
        assertNull(gone.beat.busId)
        assertEquals(-1, gone.busIndexForBeat())
        assertEquals(listOf("a"), gone.buses.map { it.id })
    }

    @Test fun beatRoutingSurvivesJsonRoundTripAndLegacyDefaultsNull() {
        val p = project(buses = listOf(bus("a", "Drums"))).withBeatBus("a")
        val json = adapter.toJson(p)
        assertEquals(p, adapter.fromJson(json))
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertNull(legacy.beat.busId)
        assertEquals(-1, legacy.busIndexForBeat())
    }

    @Test fun routesAndBusesSurviveJsonRoundTrip() {
        val p = project(
            buses = listOf(
                Bus(id = "a", name = "Drums", volume = 0.8f, pan = 0.2f, solo = true, eqLowDb = 2f),
                Bus(id = "b", name = "Vocals", muted = true, eqHighDb = -1.5f),
            ),
            tracks = listOf(track("t1", "a"), track("t2")),
        )
        val json = adapter.toJson(p)
        assertEquals(p, adapter.fromJson(json))
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,
               "tracks":[{"id":"t1","name":"Vox","colorIndex":2}]}""".trimIndent(),
        )!!
        assertTrue(legacy.buses.isEmpty())
        assertNull(legacy.tracks[0].busId)
    }
}
