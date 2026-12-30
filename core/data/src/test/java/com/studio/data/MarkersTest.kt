package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.MAX_MARKERS
import com.studio.data.model.Project
import com.studio.data.model.addMarker
import com.studio.data.model.markerById
import com.studio.data.model.moveMarker
import com.studio.data.model.nextMarkerName
import com.studio.data.model.removeMarker
import com.studio.data.model.renameMarker
import com.studio.data.model.sortedMarkers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkersTest {
    private val base = Project(id = "p", name = "Song", createdAt = 1, modifiedAt = 2)
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun addsSortsRenamesMovesAndRemoves() {
        var p = base.addMarker("a", " Chorus  ", 8000)
            .addMarker("b", "intro", 0)
            .addMarker("c", "   ", 4000)
        assertEquals(listOf("intro", "Section 3", "Chorus"), p.sortedMarkers().map { it.name })
        assertEquals(listOf(0L, 4000L, 8000L), p.sortedMarkers().map { it.positionMs })
        p = p.renameMarker("b", "  Verse   1 ")
        assertEquals("Verse 1", p.markerById("b")?.name)
        p = p.renameMarker("b", "   ")
        assertEquals("Verse 1", p.markerById("b")?.name)
        p = p.moveMarker("a", -50)
        assertEquals(0L, p.markerById("a")?.positionMs)
        p = p.removeMarker("c")
        assertEquals(2, p.markers.size)
        assertEquals("Section 1", nextMarkerName(p.markers))
        val withFirst = p.addMarker("s1", "Section 1", 100L)
        assertEquals("Section 2", nextMarkerName(withFirst.markers))
        assertEquals(p, p.removeMarker("missing"))
    }

    @Test fun capsAtMaxAndRejectsDuplicateIds() {
        var p = base
        for (i in 0 until MAX_MARKERS) p = p.addMarker("m$i", "Section ${i + 1}", i * 1000L)
        assertEquals(MAX_MARKERS, p.markers.size)
        assertEquals(p, p.addMarker("overflow", "Extra", 5000))
        assertEquals(p, p.addMarker("m0", "Duplicate", 5000))
    }

    @Test fun persistsAndLegacyDefaultsEmpty() {
        val p = base.addMarker("a", "Intro", 0).addMarker("b", "Drop", 12000)
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertTrue(legacy.markers.isEmpty())
    }
}
