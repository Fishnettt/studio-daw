package com.studio.data

import com.studio.data.model.BEAT_MAX_STEPS
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.BeatPattern
import com.studio.data.model.humanized
import com.studio.data.model.shiftedPattern
import com.studio.data.model.withStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatToolsTest {
    private fun pattern(): BeatPattern {
        var beat = BeatPattern()
        beat = beat.withStep(0, 0, 1f)
        beat = beat.withStep(1, 15, 0.6f)
        beat = beat.withStep(0, 4, 0.4f)
        return beat
    }

    @Test fun shiftRotatesEachSoundWithinActiveStepsOnly() {
        val beat = pattern()
        val later = beat.shiftedPattern(1, activeSteps = 16, patternIndex = 0)
        val kickBase = 0
        val snareBase = 1 * BEAT_MAX_STEPS
        assertEquals(1f, later.steps[kickBase + 1], 0f)
        assertEquals(0.4f, later.steps[kickBase + 5], 0f)
        assertEquals(0f, later.steps[kickBase + 0], 0f)
        assertEquals(0.6f, later.steps[snareBase + 0], 0f)
        assertEquals(0f, later.steps[snareBase + 15], 0f)
        // Columns beyond the active pattern and pattern B stay untouched.
        beat.steps.forEachIndexed { index, value ->
            if (index % BEAT_MAX_STEPS >= 16) assertEquals(value, later.steps[index], 0f)
        }
        assertEquals(beat.altSteps, later.altSteps)
        val back = later.shiftedPattern(-1, activeSteps = 16, patternIndex = 0)
        assertEquals(beat.steps, back.steps)
        // Pattern B is independent.
        val alt = beat.shiftedPattern(1, activeSteps = 16, patternIndex = 1)
        assertEquals(beat.steps, alt.steps)
        assertEquals(beat.altSteps.size, alt.altSteps.size)
    }

    @Test fun humanizeChangesOnlyActiveNonZeroStepsAndIsDeterministic() {
        val beat = pattern()
        val a = beat.humanized(seed = 42, activeSteps = 16, patternIndex = 0)
        val b = beat.humanized(seed = 42, activeSteps = 16, patternIndex = 0)
        val c = beat.humanized(seed = 43, activeSteps = 16, patternIndex = 0)
        assertEquals(a, b)
        assertNotEquals(a.steps, c.steps)
        assertEquals(beat.altSteps, a.altSteps)
        beat.steps.forEachIndexed { index, value ->
            val sound = index / BEAT_MAX_STEPS
            val step = index % BEAT_MAX_STEPS
            if (sound >= BEAT_SOUNDS || step >= 16 || value <= 0f) {
                assertEquals(value, a.steps[index], 0f)
            } else {
                assertTrue(a.steps[index] in 0.05f..1f)
            }
        }
        assertTrue(a.steps.withIndex().any { (i, v) -> v != beat.steps[i] })
        val extreme = beat.humanized(seed = 7, activeSteps = 16, amount = 5f)
        extreme.steps.forEach { assertTrue(it in 0f..1f) }
        assertTrue(extreme.steps.withIndex().all { (i, v) -> beat.steps[i] == 0f || v in 0.05f..1f })
    }
}
