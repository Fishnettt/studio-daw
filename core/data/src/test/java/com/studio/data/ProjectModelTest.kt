package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.AutomationPoint
import com.studio.data.model.BEAT_MAX_STEPS
import com.studio.data.model.BeatPattern
import com.studio.data.model.Clip
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.data.model.automationEndMs
import com.studio.data.model.automationGainAt
import com.studio.data.model.automationValueAt
import com.studio.data.model.maxFadeMs
import com.studio.data.model.normalizedAutomation
import com.studio.data.model.chainSlot
import com.studio.data.model.soundLevel
import com.studio.data.model.soundMutedAt
import com.studio.data.model.velocityAt
import com.studio.data.model.withChain
import com.studio.data.model.withChainSlot
import com.studio.data.model.withSoundLevel
import com.studio.data.model.withSoundMuted
import com.studio.data.model.withStep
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
        assertEquals(0f, project.masteringGainDb)
        assertTrue(project.limiterEnabled)
        assertEquals(0f, project.tracks[0].reverbSend)
        assertEquals(0f, project.tracks[0].delaySend)
        assertTrue(project.masterAutomation.isEmpty())
        assertFalse(project.tracks[0].compEnabled)
        assertEquals(-18f, project.tracks[0].compThresholdDb)
        assertEquals(4f, project.tracks[0].compRatio)
        assertFalse(project.tracks[0].frozen)
        assertNull(project.tracks[0].frozenFile)
        assertEquals(0L, clip.safeFadeInMs())
        assertEquals(0L, clip.safeFadeOutMs())
        assertFalse(project.beat.enabled)
        assertEquals(0, project.beat.kit)
        assertEquals(1, project.beat.bars)
        assertEquals(0f, project.beat.swing)
        assertEquals(0.8f, project.beat.gain)
        assertEquals(0f, project.beat.pan)
        assertEquals(0f, project.beat.eqLowDb)
        assertEquals(0f, project.beat.eqMidDb)
        assertEquals(0f, project.beat.eqHighDb)
        assertEquals(0f, project.beat.reverbSend)
        assertEquals(0f, project.beat.delaySend)
        assertEquals(8 * BEAT_MAX_STEPS, project.beat.steps.size)
        assertEquals(0.92f, project.beat.velocityAt(0, 0))
        assertEquals(0f, project.beat.velocityAt(7, 31))
    }

    @Test
    fun beatPatternEditsAndTiming() {
        val beat = Project(
            id = "p", name = "Beat", createdAt = 1, modifiedAt = 2,
        ).beat
        val edited = beat.withStep(2, 7, 0.85f).withStep(2, 7, 0.4f)
        assertEquals(0.4f, edited.velocityAt(2, 7))
        assertEquals(0f, beat.velocityAt(2, 7))
        // Out-of-range edits are ignored, values are clamped.
        assertEquals(edited, edited.withStep(9, 0, 1f))
        assertEquals(1f, edited.withStep(1, 2, 5f).velocityAt(1, 2))
        // 16 steps at 120 BPM = 2 s; 32 steps = 4 s.
        assertEquals(2000L, com.studio.data.model.beatPatternMs(120, 1))
        assertEquals(4000L, com.studio.data.model.beatPatternMs(120, 2))
        assertEquals(4000L, com.studio.data.model.beatPatternMs(60, 1))
        // Pattern B is edited independently; chain helpers clamp and default.
        assertEquals(8 * BEAT_MAX_STEPS, beat.altSteps.size)
        assertTrue(beat.altSteps.any { it > 0f })
        val withB = beat.withStep(0, 0, 0f, pattern = 1).withStep(1, 2, 0.8f, pattern = 1)
        assertEquals(0f, withB.velocityAt(0, 0, pattern = 1))
        assertEquals(0.8f, withB.velocityAt(1, 2, pattern = 1))
        assertEquals(beat.velocityAt(0, 0), withB.velocityAt(0, 0, pattern = 0))
        assertEquals(listOf(0), beat.chain)
        assertEquals(0, beat.chainSlot(0))
        assertEquals(0, beat.chainSlot(5))
        val chained = beat.withChain(listOf(0, 1, 0, 1)).withChainSlot(2, 1)
        assertEquals(listOf(0, 1, 1, 1), chained.chain)
        assertEquals(1, chained.chainSlot(3))
        assertEquals(8, beat.withChain(List(12) { it % 2 }).chain.size)
        assertEquals(listOf(0), beat.withChain(emptyList()).chain)
        assertEquals(listOf(0, 1), beat.withChain(listOf(0, 9)).chain)
        // Round trip keeps edited velocities and settings.
        val project = Project(
            id = "p", name = "Beat", createdAt = 1, modifiedAt = 2,
            beat = edited.copy(
                enabled = true, kit = 2, bars = 2, swing = 0.25f, gain = 0.5f,
                altSteps = withB.altSteps, chain = chained.chain,
            ),
        )
        val roundTrip = adapter.fromJson(adapter.toJson(project))!!
        assertEquals(project.beat, roundTrip.beat)
        // Per-drum mix defaults, clamping and round trip.
        assertEquals(8, roundTrip.beat.soundLevels.size)
        assertEquals(8, roundTrip.beat.soundMuted.size)
        val tuned = project.beat
            .withSoundLevel(3, 1.25f)
            .withSoundLevel(0, 5f)
            .withSoundMuted(2, true)
        assertEquals(1.25f, tuned.soundLevel(3))
        assertEquals(1.5f, tuned.soundLevel(0))
        assertEquals(1f, tuned.soundLevel(7))
        assertTrue(tuned.soundMutedAt(2))
        assertFalse(tuned.soundMutedAt(1))
        val mixed = adapter.fromJson(adapter.toJson(project.copy(beat = tuned)))!!
        assertEquals(tuned, mixed.beat)
    }

    @Test
    fun beatPresetsArePlayable() {
        val presets = com.studio.data.model.beatPresets()
        assertTrue(presets.size >= 5)
        assertEquals("STARTER", presets[0].name)
        for (preset in presets) {
            assertEquals(8 * BEAT_MAX_STEPS, preset.steps.size)
            assertTrue(preset.swing in 0f..0.5f)
            assertTrue(preset.steps.any { it > 0f })
        }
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
            masteringGainDb = 4.5f,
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
            beat = BeatPattern(
                bars = 2,
                swing = 0.1f,
                duckAmount = 0.35f,
                duckReleaseMs = 180,
            ),
        )
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
    }

    @Test
    fun clipPitchDefaultsToZeroAndSurvivesJson() {
        val clip = Clip(id = "c", file = "clips/c.wav", durationMs = 1000)
        assertEquals(0f, clip.pitchSemitones, 0f)
        val p = Project(
            id = "p",
            name = "Pitch",
            createdAt = 0L,
            modifiedAt = 0L,
            tracks = listOf(
                Track(
                    id = "t",
                    name = "T",
                    colorIndex = 0,
                    clips = listOf(clip.copy(gainDb = -3f, speed = 1.25f, pitchSemitones = -5f)),
                ),
            ),
        )
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
    }

    @Test
    fun automationEnvelopeInterpolatesAndHolds() {
        val lane = listOf(AutomationPoint(1000, 0.2f), AutomationPoint(3000, 1.0f))
        assertEquals(0.2f, lane.automationGainAt(0), 1e-4f)
        assertEquals(0.6f, lane.automationGainAt(2000), 1e-4f)
        assertEquals(1.0f, lane.automationGainAt(5000), 1e-4f)
        assertEquals(1f, emptyList<AutomationPoint>().automationGainAt(1234), 0f)
    }

    @Test
    fun automationNormalizationSortsDedupesAndClamps() {
        val raw = listOf(
            AutomationPoint(2000, 3f),
            AutomationPoint(-5, 1f),
            AutomationPoint(1000, 0.5f),
            AutomationPoint(2000, 0.8f),
        )
        assertEquals(
            listOf(AutomationPoint(1000, 0.5f), AutomationPoint(2000, 0.8f)),
            raw.normalizedAutomation(),
        )
        assertEquals(listOf(AutomationPoint(0, 1.5f)), listOf(AutomationPoint(0, 5f)).normalizedAutomation())
    }

    @Test
    fun automationSurvivesJsonAndExtendsProject() {
        val p = Project(
            id = "p",
            name = "Auto",
            createdAt = 0L,
            modifiedAt = 0L,
            tracks = listOf(
                Track(
                    id = "t",
                    name = "T",
                    colorIndex = 0,
                    automation = listOf(AutomationPoint(2500, 0.4f), AutomationPoint(0, 1.2f)),
                ),
            ),
        )
        assertEquals(2500L, p.automationEndMs())
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
        assertEquals(0L, Project(id = "q", name = "Q", createdAt = 0L, modifiedAt = 0L).automationEndMs())
    }

    @Test
    fun masterAutomationSurvivesJsonAndExtendsProject() {
        val p = Project(
            id = "p",
            name = "MasterAuto",
            createdAt = 0L,
            modifiedAt = 0L,
            masterVolume = 0.7f,
            masterAutomation = listOf(AutomationPoint(4000, 0.3f), AutomationPoint(0, 1f)),
        )
        assertEquals(4000L, p.automationEndMs())
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
        val sorted = p.masterAutomation.normalizedAutomation(0f, 1f)
        assertEquals(0.65f, sorted.automationValueAt(2000, 0.7f), 1e-4f)
        val raw = listOf(AutomationPoint(500, 5f), AutomationPoint(100, -2f))
        assertEquals(
            listOf(AutomationPoint(100, 0f), AutomationPoint(500, 1f)),
            raw.normalizedAutomation(0f, 1f),
        )
    }

    @Test
    fun panAndSendLanesUseCustomRangesAndDefaults() {
        val lane = listOf(AutomationPoint(0, -1f), AutomationPoint(1000, 1f))
        assertEquals(0f, lane.automationGainAt(500), 1e-4f)
        assertEquals(0.25f, emptyList<AutomationPoint>().automationValueAt(100, 0.25f), 1e-4f)
        val raw = listOf(AutomationPoint(2000, 4f), AutomationPoint(1000, -3f), AutomationPoint(-1, 0f))
        assertEquals(
            listOf(AutomationPoint(1000, -1f), AutomationPoint(2000, 1f)),
            raw.normalizedAutomation(-1f, 1f),
        )
        assertEquals(
            listOf(AutomationPoint(1000, 0f), AutomationPoint(2000, 1f)),
            raw.normalizedAutomation(0f, 1f),
        )
    }

    @Test
    fun extendedAutomationLanesSurviveJsonAndExtendProject() {
        val p = Project(
            id = "p",
            name = "Auto2",
            createdAt = 0L,
            modifiedAt = 0L,
            tracks = listOf(
                Track(
                    id = "t",
                    name = "T",
                    colorIndex = 0,
                    automation = listOf(AutomationPoint(1000, 0.5f)),
                    panAutomation = listOf(AutomationPoint(0, -0.5f), AutomationPoint(4000, 0.5f)),
                    reverbAutomation = listOf(AutomationPoint(3200, 0.3f)),
                    delayAutomation = listOf(AutomationPoint(2600, 0.2f)),
                ),
            ),
        )
        assertEquals(4000L, p.automationEndMs())
        assertEquals(p, adapter.fromJson(adapter.toJson(p)))
    }

    @Test
    fun sidechainDefaultsAndClampedValuesSurviveJson() {
        val d = BeatPattern()
        assertEquals(0f, d.duckAmount, 0f)
        assertEquals(160, d.duckReleaseMs)
        val withPump = Project(id = "p", name = "Pump", createdAt = 1L, modifiedAt = 1L, beat = BeatPattern(duckAmount = 0.5f, duckReleaseMs = 80))
        assertEquals(withPump, adapter.fromJson(adapter.toJson(withPump)))
    }
}
