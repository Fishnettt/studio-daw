package com.studio.data.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Lightweight live-analysis helpers for the master bus: log-spaced spectrum
 * bands via Goertzel and a stereo correlation coefficient. Pure Kotlin so the
 * math is unit-testable off-device.
 */
object MasterAnalysis {
    const val BAND_COUNT = 32
    const val MIN_HZ = 40f
    const val MAX_HZ = 16000f
    const val WINDOW_FRAMES = 2048
    const val FLOOR_DB = -72f

    val bandCenters: FloatArray = FloatArray(BAND_COUNT) { i ->
        MIN_HZ * (MAX_HZ / MIN_HZ).pow(i.toFloat() / (BAND_COUNT - 1).toFloat())
    }

    /**
     * Fills [out] with 0..1 magnitudes for each log-spaced band, analysing the
     * last min(frames, WINDOW_FRAMES) interleaved stereo frames of [stereo].
     * A full-scale sine in a band's centre maps close to 1.0.
     */
    fun spectrumBands(
        stereo: FloatArray,
        frames: Int,
        sampleRate: Float = 48000f,
        out: FloatArray = FloatArray(BAND_COUNT),
    ): FloatArray {
        require(out.size >= BAND_COUNT) { "out must hold at least $BAND_COUNT bands" }
        val count = minOf(frames.coerceAtLeast(0), WINDOW_FRAMES, stereo.size / 2)
        if (count < 16 || sampleRate <= 0f) {
            for (i in 0 until BAND_COUNT) out[i] = 0f
            return out
        }
        val startFrame = (frames.coerceAtMost(stereo.size / 2) - count).coerceAtLeast(0)
        val twoPiOverSr = (2.0 * PI / sampleRate).toFloat()
        val hannStep = (2.0 * PI / (count - 1)).toFloat()
        for (band in 0 until BAND_COUNT) {
            val freq = bandCenters[band].coerceAtMost(sampleRate * 0.45f)
            val coeff = 2f * cos(twoPiOverSr * freq)
            var s1 = 0f
            var s2 = 0f
            for (n in 0 until count) {
                val frame = startFrame + n
                val mono = (stereo[frame * 2] + stereo[frame * 2 + 1]) * 0.5f
                val window = 0.5f - 0.5f * cos(hannStep * n.toFloat())
                val x = mono * window
                val s0 = x + coeff * s1 - s2
                s2 = s1
                s1 = s0
            }
            val power = (s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0f)
            // Hann window coherent gain is 0.5, so scale the magnitude by 4/N.
            val magnitude = sqrt(power) / count * 4f
            val db = 20f * log10(magnitude + 1e-9f)
            out[band] = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Pearson correlation between left and right over the last
     * min(frames, WINDOW_FRAMES) frames: +1 = mono/in phase, 0 = wide,
     * -1 = fully out of phase. Returns 0 when either side is silent.
     */
    fun correlation(stereo: FloatArray, frames: Int): Float {
        val count = minOf(frames.coerceAtLeast(0), WINDOW_FRAMES, stereo.size / 2)
        if (count < 2) return 0f
        val startFrame = (frames.coerceAtMost(stereo.size / 2) - count).coerceAtLeast(0)
        var sumLR = 0.0
        var sumLL = 0.0
        var sumRR = 0.0
        for (n in 0 until count) {
            val f = (startFrame + n) * 2
            val l = stereo[f].toDouble()
            val r = stereo[f + 1].toDouble()
            sumLR += l * r
            sumLL += l * l
            sumRR += r * r
        }
        val denom = sqrt(sumLL * sumRR)
        if (denom < 1e-9) return 0f
        return (sumLR / denom).toFloat().coerceIn(-1f, 1f)
    }
}
