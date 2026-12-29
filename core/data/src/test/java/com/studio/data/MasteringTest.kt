package com.studio.data

import com.studio.data.model.MASTERING_LIMITER_CEILING_DB
import com.studio.data.model.masteringGainLinear
import com.studio.data.model.planMastering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasteringTest {
    @Test fun boostsQuietMixToStreamingTarget() {
        val plan = planMastering(-20f, -10f, -14f, 0f)
        assertEquals(6f, plan.gainDb, 0.001f)
        assertEquals(6f, plan.newTrimDb, 0.001f)
        assertEquals(-14f, plan.predictedLufs, 0.001f)
        assertEquals(-4f, plan.predictedPeakDb, 0.001f)
        assertFalse(plan.limiterEngages)
        assertFalse(plan.limitedByTrimRange)
    }

    @Test fun turnsLoudMixDown() {
        val plan = planMastering(-10f, -2f, -16f, 0f)
        assertEquals(-6f, plan.gainDb, 0.001f)
        assertEquals(-16f, plan.predictedLufs, 0.001f)
        assertEquals(-8f, plan.predictedPeakDb, 0.001f)
        assertFalse(plan.limiterEngages)
    }

    @Test fun limiterEngagesWhenBoostedPeaksCrossCeiling() {
        val plan = planMastering(-20f, -3f, -12f, 0f)
        assertEquals(8f, plan.gainDb, 0.001f)
        assertEquals(-12f, plan.predictedLufs, 0.001f)
        assertTrue(plan.limiterEngages)
        assertEquals(MASTERING_LIMITER_CEILING_DB, plan.predictedPeakDb, 0.001f)
    }

    @Test fun trimRangeCapsLargeBoost() {
        val plan = planMastering(-34f, -20f, -14f, 0f)
        assertEquals(12f, plan.newTrimDb, 0.001f)
        assertEquals(12f, plan.gainDb, 0.001f)
        assertTrue(plan.limitedByTrimRange)
        assertEquals(-22f, plan.predictedLufs, 0.001f)
    }

    @Test fun existingTrimIsRelativeToCurrentSetting() {
        val plan = planMastering(-12f, -4f, -16f, 6f)
        assertEquals(2f, plan.newTrimDb, 0.001f)
        assertEquals(-4f, plan.gainDb, 0.001f)
        assertEquals(-16f, plan.predictedLufs, 0.001f)
    }

    @Test fun negativeRangeCapAndNonFiniteInput() {
        val plan = planMastering(-4f, 0f, -18f, 0f)
        assertEquals(-12f, plan.newTrimDb, 0.001f)
        assertTrue(plan.limitedByTrimRange)
        val bad = planMastering(Float.NaN, -1f, -14f, 3f)
        assertEquals(0f, bad.gainDb, 0.001f)
        assertEquals(3f, bad.newTrimDb, 0.001f)
    }

    @Test fun trimLinearGain() {
        assertEquals(1f, masteringGainLinear(0f), 0.0001f)
        assertEquals(2f, masteringGainLinear(6.0206f), 0.001f)
        assertEquals(0.5f, masteringGainLinear(-6.0206f), 0.001f)
        assertEquals(masteringGainLinear(12f), masteringGainLinear(60f), 0.0001f)
    }
}
