package com.studio.data

import com.studio.data.model.Clip
import com.studio.data.model.Project
import com.studio.data.model.Take
import com.studio.data.model.Track
import com.studio.data.model.applyComp
import com.studio.data.model.assignCompTake
import com.studio.data.model.compRangeMs
import com.studio.data.model.initialCompSegments
import com.studio.data.model.splitCompAt
import com.studio.data.model.withPunchTake
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompingTest {
    private fun baseTrack(vararg clips: Clip) = Track(
        id = "t",
        name = "Vox",
        colorIndex = 0,
        clips = clips.toList(),
    )

    private fun clip(id: String, file: String, start: Long, dur: Long, srcOff: Long = 0L) =
        Clip(
            id = id,
            file = file,
            startMs = start,
            durationMs = dur,
            sourceOffsetMs = srcOff,
            sourceDurationMs = srcOff + dur,
        )

    @Test
    fun punchOverlapKeepsTailsAndStoresBothTakes() {
        val old = clip("old", "clips/a.wav", 0, 4000)
        val new = clip("new", "clips/b.wav", 1000, 1500, srcOff = 80)
        val result = baseTrack(old).withPunchTake(new)

        assertEquals(3, result.clips.size)
        val left = result.clips.first { it.id.startsWith("old-left") }
        assertEquals(0L, left.startMs)
        assertEquals(1000L, left.durationMs)
        assertEquals(0L, left.sourceOffsetMs)
        val right = result.clips.first { it.id.startsWith("old-right") }
        assertEquals(2500L, right.startMs)
        assertEquals(1500L, right.durationMs)
        assertEquals(2500L, right.sourceOffsetMs)
        assertTrue(result.clips.any { it.id == "new" && it.file == "clips/b.wav" })
        assertEquals(2, result.takes.size)
        val oldTake = result.takes.first { it.file == "clips/a.wav" }
        assertEquals(0L, oldTake.startMs)
        assertEquals(4000L, oldTake.durationMs)
        val newTake = result.takes.first { it.file == "clips/b.wav" }
        assertEquals(1000L, newTake.startMs)
        assertEquals(1500L, newTake.durationMs)
        assertEquals(80L, newTake.sourceOffsetMs)
    }

    @Test
    fun punchWithoutOverlapIsPlainOverdub() {
        val old = clip("old", "clips/a.wav", 0, 1000)
        val new = clip("new", "clips/b.wav", 2000, 500)
        val result = baseTrack(old).withPunchTake(new)
        assertEquals(2, result.clips.size)
        assertTrue(result.takes.isEmpty())
    }

    @Test
    fun initialCompFollowsActiveClipsAndFallsBackToNewestTake() {
        val old = clip("old", "clips/a.wav", 0, 4000)
        val new = clip("new", "clips/b.wav", 1000, 1500)
        val track = baseTrack(old).withPunchTake(new)
        val segs = initialCompSegments(track)
        assertEquals(3, segs.size)
        val takeA = track.takes.first { it.file == "clips/a.wav" }.id
        val takeB = track.takes.first { it.file == "clips/b.wav" }.id
        assertEquals(listOf(0L, 1000L, 2500L), segs.map { it.startMs })
        assertEquals(listOf(1000L, 2500L, 4000L), segs.map { it.endMs })
        assertEquals(listOf(takeA, takeB, takeA), segs.map { it.takeId })

        val fresh = Track(id = "t2", name = "T", colorIndex = 0, takes = track.takes)
        val fallback = initialCompSegments(fresh)
        assertEquals(1, fallback.size)
        assertEquals(0L, fallback[0].startMs)
        assertEquals(4000L, fallback[0].endMs)
        assertEquals(takeB, fallback[0].takeId)
    }

    @Test
    fun splitAndAssignOperateAroundPlayhead() {
        val takes = listOf(
            Take(id = "a", file = "clips/a.wav", startMs = 0, durationMs = 4000),
            Take(id = "b", file = "clips/b.wav", startMs = 1000, durationMs = 1500),
        )
        var segs = listOf(com.studio.data.model.CompSegment(0, 4000, "a"))
        segs = splitCompAt(segs, 2000)
        assertEquals(2, segs.size)
        assertEquals(2000L, segs[0].endMs)
        assertEquals(2000L, segs[1].startMs)
        // too close to the edge: no split
        assertTrue(splitCompAt(segs, 2020) == segs)
        segs = assignCompTake(segs, 2500, "b")
        assertEquals(listOf("a", "b"), segs.map { it.takeId })
        // assigning the same take merges neighbouring segments back
        segs = assignCompTake(segs, 500, "b")
        assertEquals(1, segs.size)
        assertEquals("b", segs[0].takeId)
    }

    @Test
    fun applyCompTrimsToChosenTakeCoverageAndKeepsTakes() {
        val old = clip("old", "clips/a.wav", 0, 4000)
        val new = clip("new", "clips/b.wav", 1000, 1500, srcOff = 80)
        val punched = baseTrack(old).withPunchTake(new)
        val takeA = punched.takes.first { it.file == "clips/a.wav" }
        val takeB = punched.takes.first { it.file == "clips/b.wav" }
        val segs = listOf(
            com.studio.data.model.CompSegment(0, 2000, takeA.id),
            com.studio.data.model.CompSegment(2000, 2500, takeB.id),
            com.studio.data.model.CompSegment(2500, 4000, takeA.id),
        )
        val comped = applyComp(punched, punched.takes, segs)
        assertEquals(3, comped.clips.size)
        val first = comped.clips[0]
        assertEquals("clips/a.wav", first.file)
        assertEquals(0L, first.startMs)
        assertEquals(2000L, first.durationMs)
        assertEquals(0L, first.sourceOffsetMs)
        val second = comped.clips[1]
        assertEquals("clips/b.wav", second.file)
        assertEquals(2000L, second.startMs)
        assertEquals(500L, second.durationMs)
        // B starts at timeline 1000 with source offset 80 -> at 2000 add 1000ms
        assertEquals(1080L, second.sourceOffsetMs)
        val third = comped.clips[2]
        assertEquals("clips/a.wav", third.file)
        assertEquals(2500L, third.startMs)
        assertEquals(1500L, third.durationMs)
        assertEquals(2500L, third.sourceOffsetMs)
        assertEquals(2, comped.takes.size)
        // clip outside the comp range stays untouched
        val extra = clip("extra", "clips/c.wav", 5000, 1000)
        val withExtra = punched.copy(clips = punched.clips + extra)
        val compedExtra = applyComp(withExtra, withExtra.takes, segs)
        assertTrue(compedExtra.clips.any { it.id == "extra" })
        // choosing a take outside its audio leaves a gap, not a broken clip
        val clean = Track(id = "clean", name = "C", colorIndex = 0, takes = punched.takes)
        val gap = applyComp(clean, punched.takes, listOf(com.studio.data.model.CompSegment(2500, 3500, takeB.id)))
        assertTrue(gap.clips.isEmpty())
    }

    @Test
    fun takesSurviveJsonRoundTripAndLegacyDefaultsEmpty() {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val adapter: JsonAdapter<Project> = moshi.adapter(Project::class.java)
        val p = Project(
            id = "p",
            name = "Comp",
            createdAt = 0L,
            modifiedAt = 0L,
            tracks = listOf(
                Track(
                    id = "t",
                    name = "V",
                    colorIndex = 0,
                    takes = listOf(
                        Take(id = "k", file = "clips/k.wav", startMs = 100, durationMs = 900, sourceOffsetMs = 20, sourceDurationMs = 950),
                    ),
                ),
            ),
        )
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
        val legacy = adapter.fromJson(
            "{\"id\":\"q\",\"name\":\"Q\",\"createdAt\":0,\"modifiedAt\":0,\"tracks\":[{\"id\":\"t\",\"name\":\"T\",\"colorIndex\":0}]}",
        )!!
        assertTrue(legacy.tracks[0].takes.isEmpty())
        assertNull(compRangeMs(emptyList()))
        assertFalse(baseTrack().withPunchTake(clip("n", "clips/n.wav", 0, 100)).takes.isNotEmpty())
    }
}
