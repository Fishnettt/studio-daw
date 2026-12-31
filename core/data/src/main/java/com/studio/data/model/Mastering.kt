package com.studio.data.model

import kotlin.math.pow

/** Loudness mastering suggestion relative to the project's current mastering trim. */
data class MasteringPlan(
    /** Additional gain in dB to add to the mastering trim. */
    val gainDb: Float,
    /** New absolute mastering trim in dB (-12..+12). */
    val newTrimDb: Float,
    /** Estimated integrated loudness after the gain (before any limiter action). */
    val predictedLufs: Float,
    /** Estimated true peak after the gain, capped by the limiter ceiling when it engages. */
    val predictedPeakDb: Float,
    /** True when the +-12 dB trim range stopped the mix from reaching the target. */
    val limitedByTrimRange: Boolean,
    /** True when peaks would cross the limiter ceiling and get caught. */
    val limiterEngages: Boolean,
)

const val MASTER_LIMITER_CEILING_MIN_DB = -6f
const val MASTER_LIMITER_CEILING_MAX_DB = 0f
const val MASTER_LIMITER_RELEASE_MIN_MS = 20f
const val MASTER_LIMITER_RELEASE_MAX_MS = 500f
const val MASTER_LIMITER_DEFAULT_CEILING_DB = -0.5f
const val MASTER_LIMITER_DEFAULT_RELEASE_MS = 70f
const val MASTER_LIMITER_LOOKAHEAD_MIN_MS = 0f
const val MASTER_LIMITER_LOOKAHEAD_MAX_MS = 10f
const val MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS = 2f
const val MASTER_LIMITER_DEFAULT_TRUE_PEAK = true

const val MASTERING_MIN_DB = -12f
const val MASTERING_MAX_DB = 12f
/** Sample ceiling of StudioLimiter (0.945 linear, about -0.49 dBFS). */
const val MASTERING_LIMITER_CEILING_DB = -0.5f

/**
 * Works out the trim change that brings [measuredLufs] to [targetLufs], keeping
 * the +/-12 dB trim range. Peaks above the limiter ceiling are caught by the
 * limiter rather than lowering the loudness target.
 */
fun planMastering(
    measuredLufs: Float,
    truePeakDb: Float,
    targetLufs: Float,
    currentTrimDb: Float,
    limiterCeilingDb: Float = MASTERING_LIMITER_CEILING_DB,
): MasteringPlan {
    if (!measuredLufs.isFinite() || !truePeakDb.isFinite() || !targetLufs.isFinite()) {
        val trim = currentTrimDb.coerceIn(MASTERING_MIN_DB, MASTERING_MAX_DB)
        return MasteringPlan(0f, trim, measuredLufs, truePeakDb, false, false)
    }
    val wantedTrim = currentTrimDb + (targetLufs - measuredLufs)
    val newTrim = wantedTrim.coerceIn(MASTERING_MIN_DB, MASTERING_MAX_DB)
    val gain = newTrim - currentTrimDb
    val rawPeak = truePeakDb + gain
    val limiterEngages = gain > 0f && rawPeak > limiterCeilingDb + 0.05f
    val predictedPeak = if (limiterEngages) limiterCeilingDb else rawPeak
    return MasteringPlan(
        gainDb = gain,
        newTrimDb = newTrim,
        predictedLufs = measuredLufs + gain,
        predictedPeakDb = predictedPeak,
        limitedByTrimRange = kotlin.math.abs(wantedTrim - newTrim) > 0.01f,
        limiterEngages = limiterEngages,
    )
}

/** Linear gain for a mastering trim in dB. */
fun masteringGainLinear(trimDb: Float): Float =
    10.0.pow(trimDb.coerceIn(MASTERING_MIN_DB, MASTERING_MAX_DB) / 20.0).toFloat()
