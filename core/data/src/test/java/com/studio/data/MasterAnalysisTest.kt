package com.studio.data

import com.studio.data.model.MasterAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class MasterAnalysisTest {
    private fun tone(freq: Float, amp: Float, frames: Int, leftPhase: Float = 0f, rightPhase: Float = 0f): FloatArray {
        val out = FloatArray(frames * 2)
        for (n in 0 until frames) {
            val t = 2.0 * PI * freq * n / 48000.0
            out[n * 2] = (amp * sin(t + leftPhase)).toFloat()
            out[n * 2 + 1] = (amp * sin(t + rightPhase)).toFloat()
        }
        return out
    }

    @Test fun bandCentersCoverAudibleRange() {
        assertEquals(MasterAnalysis.BAND_COUNT, MasterAnalysis.bandCenters.size)
        assertEquals(MasterAnalysis.MIN_HZ, MasterAnalysis.bandCenters.first(), 0.01f)
        assertEquals(MasterAnalysis.MAX_HZ, MasterAnalysis.bandCenters.last(), 0.5f)
        for (i in 1 until MasterAnalysis.bandCenters.size) {
            assertTrue(MasterAnalysis.bandCenters[i] > MasterAnalysis.bandCenters[i - 1])
        }
    }

    @Test fun fullScaleToneLightsItsBand() {
        val frames = MasterAnalysis.WINDOW_FRAMES
        val stereo = tone(1000f, 1f, frames)
        val bands = MasterAnalysis.spectrumBands(stereo, frames)
        val nearest = MasterAnalysis.bandCenters.indices.minByOrNull {
            kotlin.math.abs(MasterAnalysis.bandCenters[it] - 1000f)
        }!!
        assertTrue("tone band should be strong", bands[nearest] > 0.75f)
        assertTrue("low band should be quiet", bands[0] < 0.3f)
        assertTrue("top band should be quiet", bands[bands.lastIndex] < 0.3f)
    }

    @Test fun silentInputIsSilent() {
        val bands = MasterAnalysis.spectrumBands(FloatArray(MasterAnalysis.WINDOW_FRAMES * 2), MasterAnalysis.WINDOW_FRAMES)
        assertTrue(bands.all { it == 0f })
        assertEquals(0f, MasterAnalysis.correlation(FloatArray(MasterAnalysis.WINDOW_FRAMES * 2), MasterAnalysis.WINDOW_FRAMES))
    }

    @Test fun correlationDetectsMonoAndOutOfPhase() {
        val frames = MasterAnalysis.WINDOW_FRAMES
        assertEquals(1f, MasterAnalysis.correlation(tone(440f, 0.5f, frames), frames), 0.0001f)
        val inverted = tone(440f, 0.5f, frames, 0f, Math.PI.toFloat())
        assertEquals(-1f, MasterAnalysis.correlation(inverted, frames), 0.0001f)
        val quadrature = tone(440f, 0.5f, frames, 0f, (Math.PI / 2).toFloat())
        assertEquals(0f, MasterAnalysis.correlation(quadrature, frames), 0.001f)
    }

    @Test fun usesLatestWindowWhenMoreFramesProvided() {
        val base = MasterAnalysis.WINDOW_FRAMES * 2
        val stereo = FloatArray(base * 2)
        val lateTone = tone(2000f, 1f, MasterAnalysis.WINDOW_FRAMES)
        for (i in lateTone.indices) stereo[base * 2 - lateTone.size + i] = lateTone[i]
        val bands = MasterAnalysis.spectrumBands(stereo, base)
        val nearest = MasterAnalysis.bandCenters.indices.minByOrNull {
            kotlin.math.abs(MasterAnalysis.bandCenters[it] - 2000f)
        }!!
        assertTrue(bands[nearest] > 0.7f)
    }
}
