package com.studio.data

import com.studio.data.model.CLIP_GAIN_MAX_DB
import com.studio.data.model.CLIP_GAIN_MIN_DB
import com.studio.data.model.normalizeClipGain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipNormalizeTest {
    @Test fun normalizesHalfScalePeakToMinusOne() {
        val result = normalizeClipGain(0.5f)!!
        assertEquals(5.0f, result.gainDb, 0.001f)
        assertEquals(-6.02f, result.peakDb, 0.02f)
        assertFalse(result.capped)
    }

    @Test fun fullScaleAndHotPeaksAreAttenuated() {
        assertEquals(-1.0f, normalizeClipGain(1.0f)!!.gainDb, 0.001f)
        val hot = normalizeClipGain(2.0f)!!
        assertEquals(-7.0f, hot.gainDb, 0.001f)
        assertFalse(hot.capped)
    }

    @Test fun gainIsClampedToClipLimits() {
        val quiet = normalizeClipGain(0.0001f)!!
        assertEquals(CLIP_GAIN_MAX_DB, quiet.gainDb, 0.001f)
        assertTrue(quiet.capped)
        val loud = normalizeClipGain(100f)!!
        assertEquals(CLIP_GAIN_MIN_DB, loud.gainDb, 0.001f)
        assertTrue(loud.capped)
    }

    @Test fun silenceAndInvalidPeaksReturnNull() {
        assertNull(normalizeClipGain(0f))
        assertNull(normalizeClipGain(-0.5f))
        assertNull(normalizeClipGain(Float.NaN))
        assertNull(normalizeClipGain(Float.POSITIVE_INFINITY))
    }
}
