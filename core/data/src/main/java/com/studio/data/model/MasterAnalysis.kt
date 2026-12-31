package com.studio.data.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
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
     * A 2048-point Hann-windowed FFT is folded into the bands by peak bin, so
     * a full-scale sine anywhere in a band maps close to 1.0.
     */
    fun spectrumBands(
        stereo: FloatArray,
        frames: Int,
        sampleRate: Float = 48000f,
        out: FloatArray = FloatArray(BAND_COUNT),
    ): FloatArray {
        require(out.size >= BAND_COUNT) { "out must hold at least $BAND_COUNT bands" }
        val totalFrames = frames.coerceAtMost(stereo.size / 2)
        val count = minOf(totalFrames.coerceAtLeast(0), WINDOW_FRAMES)
        if (count < 16 || sampleRate <= 0f) {
            for (i in 0 until BAND_COUNT) out[i] = 0f
            return out
        }
        val startFrame = (totalFrames - count).coerceAtLeast(0)
        val n = WINDOW_FRAMES
        val re = FloatArray(n)
        val im = FloatArray(n)
        val hannStep = (2.0 * PI / count).toFloat()
        for (i in 0 until count) {
            val frame = startFrame + i
            val mono = (stereo[frame * 2] + stereo[frame * 2 + 1]) * 0.5f
            val window = 0.5f - 0.5f * cos(hannStep * i)
            re[i] = mono * window
        }
        fft(re, im)
        val half = n / 2
        val magnitude = FloatArray(half + 1)
        val scale = 4f / count
        for (k in 1..half) {
            magnitude[k] = sqrt(re[k] * re[k] + im[k] * im[k]) * scale
        }
        val ratio = MAX_HZ / MIN_HZ
        for (band in 0 until BAND_COUNT) {
            val center = bandCenters[band]
            val lowHz = if (band == 0) MIN_HZ / ratio.pow(1f / (BAND_COUNT - 1) * 0.5f) else
                sqrt(bandCenters[band - 1] * center)
            val highHz = if (band == BAND_COUNT - 1) MAX_HZ * ratio.pow(1f / (BAND_COUNT - 1) * 0.5f) else
                sqrt(center * bandCenters[band + 1])
            var lowBin = (lowHz * n / sampleRate).toInt().coerceIn(1, half)
            var highBin = (highHz * n / sampleRate).toInt().coerceIn(1, half)
            if (highBin < lowBin) highBin = lowBin
            var peak = 0f
            for (k in lowBin..highBin) {
                if (magnitude[k] > peak) peak = magnitude[k]
            }
            val db = 20f * log10(peak + 1e-9f)
            out[band] = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
        }
        return out
    }

    /** In-place iterative radix-2 FFT; [re] length must be a power of two. */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wLenRe = cos(angle).toFloat()
            val wLenIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val halfLen = len shr 1
                for (k in 0 until halfLen) {
                    val a = i + k
                    val b = a + halfLen
                    val vRe = re[b] * wRe - im[b] * wIm
                    val vIm = re[b] * wIm + im[b] * wRe
                    val uRe = re[a]
                    val uIm = im[a]
                    re[a] = uRe + vRe
                    im[a] = uIm + vIm
                    re[b] = uRe - vRe
                    im[b] = uIm - vIm
                    val nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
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
