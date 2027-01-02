package com.studio.data

import com.studio.data.model.Project
import com.studio.data.model.QuantizeGrid
import com.studio.data.model.TempoChange
import com.studio.data.model.barStartMs
import com.studio.data.model.beatPatternMs
import com.studio.data.model.beatToMs
import com.studio.data.model.bpmAtMs
import com.studio.data.model.formatBarBeat
import com.studio.data.model.msToBarBeat
import com.studio.data.model.normalizeTempoChanges
import com.studio.data.model.snapToBeatMs
import com.studio.data.model.snapToGridMs
import com.studio.data.model.stepAtMs
import com.studio.data.model.tempoAtBar
import com.studio.data.model.tempoMap
import org.junit.Assert.assertEquals
import org.junit.Test

class TempoMapTest {
    private fun project(bpm: Int = 120, changes: List<TempoChange> = emptyList(), num: Int = 4, den: Int = 4) =
        Project(
            id = "p", name = "Tempo", createdAt = 1, modifiedAt = 2,
            bpm = bpm, tempoChanges = changes,
            timeSignatureNumerator = num, timeSignatureDenominator = den,
        )

    @Test fun legacyProjectHasSingleTempo() {
        val map = project().tempoMap()
        assertEquals(listOf(TempoChange(1, 120)), map)
        assertEquals(2000L, map.barStartMs(2))
        assertEquals(4000L, map.barStartMs(3))
    }

    @Test fun mapNormalizesAndDropsRedundantChanges() {
        val map = project(
            changes = listOf(
                TempoChange(4, 90),
                TempoChange(2, 140),
                TempoChange(3, 120),
                TempoChange(2, 100),
            ),
        ).tempoMap()
        assertEquals(
            listOf(TempoChange(1, 120), TempoChange(2, 100), TempoChange(3, 120), TempoChange(4, 90)),
            map,
        )
        assertEquals(100, map.tempoAtBar(2).bpm)
        assertEquals(120, map.tempoAtBar(3).bpm)
        assertEquals(90, map.tempoAtBar(9).bpm)
    }

    @Test fun slowerBarTwoStartsAtSameTimeAndDelaysFollowingBars() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals(2000L, map.barStartMs(2))
        assertEquals(6000L, map.barStartMs(3))
        assertEquals(10000L, map.barStartMs(4))
        assertEquals(120, map.bpmAtMs(1999))
        assertEquals(60, map.bpmAtMs(2000))
        assertEquals(60, map.bpmAtMs(6000))
    }

    @Test fun barBeatResolvesAcrossChange() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals("1.1", map.formatBarBeat(0))
        assertEquals("2.1", map.formatBarBeat(2000))
        assertEquals("2.3", map.formatBarBeat(4000))
        assertEquals("3.1", map.formatBarBeat(6000))
        assertEquals("3.2", map.formatBarBeat(7000))
        assertEquals(3L, map.msToBarBeat(7000).bar)
        assertEquals(2, map.msToBarBeat(7000).beat)
        assertEquals(60, map.msToBarBeat(7000).bpm)
    }

    @Test fun beatToMsFollowsMeterAndTempoChange() {
        val map = project(changes = listOf(TempoChange(3, 90))).tempoMap()
        assertEquals(0L, map.beatToMs(1, 1))
        assertEquals(500L, map.beatToMs(1, 2))
        assertEquals(2000L, map.beatToMs(2, 1))
        assertEquals(4000L, map.beatToMs(3, 1))
        assertEquals(4667L, map.beatToMs(3, 2))
        val threeFour = project(num = 3, den = 4).tempoMap()
        assertEquals(1500L, threeFour.barStartMs(2, 3, 4))
        assertEquals(2500L, threeFour.beatToMs(2, 3, 3, 4))
        val sixEight = project(num = 6, den = 8).tempoMap()
        assertEquals(1500L, sixEight.barStartMs(2, 6, 8))
        assertEquals(250L, sixEight.beatToMs(1, 2, 6, 8))
    }

    @Test fun snapUsesMusicalBeatsAtSegmentTempo() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals(2000L, map.snapToBeatMs(1900))
        assertEquals(2000L, map.snapToBeatMs(2400))
        assertEquals(3000L, map.snapToBeatMs(2600))
        assertEquals(4000L, map.snapToBeatMs(3900))
        assertEquals(0L, map.snapToBeatMs(120))
    }

    @Test fun stepPositionFollowsTempoAndMeter() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals(0.0, map.stepAtMs(0), 1e-6)
        assertEquals(1.0, map.stepAtMs(125), 1e-6)
        assertEquals(16.0, map.stepAtMs(2000), 1e-6)
        assertEquals(18.0, map.stepAtMs(2500), 1e-6)
        val sixEight = project(num = 6, den = 8).tempoMap()
        assertEquals(12.0, sixEight.stepAtMs(1500, 6, 8), 1e-6)
    }

    @Test fun beatPatternLengthCoversAllBarsThroughTempoMap() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals(6000L, map.beatPatternMs(2))
        assertEquals(14000L, map.beatPatternMs(4))
        assertEquals(8000L, project().tempoMap().beatPatternMs(4))
    }

    @Test fun snapToGridCoversBarsBeatsAndSubdivisions() {
        val map = project(changes = listOf(TempoChange(2, 60))).tempoMap()
        assertEquals(0L, map.snapToGridMs(900, QuantizeGrid.BAR))
        assertEquals(2000L, map.snapToGridMs(1100, QuantizeGrid.BAR))
        assertEquals(3000L, map.snapToGridMs(2600, QuantizeGrid.BEAT))
        assertEquals(2500L, map.snapToGridMs(2600, QuantizeGrid.HALF))
        assertEquals(2750L, map.snapToGridMs(2650, QuantizeGrid.QUARTER))
        assertEquals(6000L, map.snapToGridMs(4900, QuantizeGrid.BAR))
        val sixEight = project(num = 6, den = 8).tempoMap()
        assertEquals(750L, sixEight.snapToGridMs(700, QuantizeGrid.BEAT, 6, 8))
        assertEquals(1500L, sixEight.snapToGridMs(1400, QuantizeGrid.BAR, 6, 8))
    }

    @Test fun storedChangesDropNoOpsAfterBaseTempoEdit() {
        val cleaned = normalizeTempoChanges(
            100,
            listOf(TempoChange(3, 140), TempoChange(2, 100), TempoChange(3, 90)),
        )
        assertEquals(listOf(TempoChange(3, 90)), cleaned)
    }

}
