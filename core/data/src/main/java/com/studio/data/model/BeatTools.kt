package com.studio.data.model

/** Rotates one active pattern row-wise by [delta] steps, wrapping within [activeSteps]. */
fun shiftedBeatSteps(steps: List<Float>, delta: Int, activeSteps: Int): List<Float> {
    val active = activeSteps.coerceIn(1, BEAT_MAX_STEPS)
    if (steps.size < BEAT_SOUNDS * BEAT_MAX_STEPS || delta % active == 0) return steps
    val shift = ((delta % active) + active) % active
    if (shift == 0) return steps
    val out = steps.toMutableList()
    for (sound in 0 until BEAT_SOUNDS) {
        val base = sound * BEAT_MAX_STEPS
        for (step in 0 until active) {
            val src = (step - shift + active) % active
            out[base + step] = steps[base + src]
        }
    }
    return out
}

/** Moves all active steps of the selected pattern (0 = A, 1 = B) earlier/later. */
fun BeatPattern.shiftedPattern(
    delta: Int,
    activeSteps: Int,
    patternIndex: Int = 0,
): BeatPattern = if (patternIndex == 1) {
    copy(altSteps = shiftedBeatSteps(altSteps, delta, activeSteps))
} else {
    copy(steps = shiftedBeatSteps(steps, delta, activeSteps))
}

/** Adds gentle deterministic velocity variation to active, non-zero steps. */
fun humanizedBeatSteps(
    steps: List<Float>,
    seed: Int,
    activeSteps: Int,
    amount: Float = 0.12f,
): List<Float> {
    val active = activeSteps.coerceIn(1, BEAT_MAX_STEPS)
    val amt = amount.coerceIn(0f, 1f)
    val rng = java.util.Random(seed.toLong())
    return steps.mapIndexed { index, velocity ->
        val sound = index / BEAT_MAX_STEPS
        val step = index % BEAT_MAX_STEPS
        if (sound < BEAT_SOUNDS && step < active && velocity > 0f) {
            (velocity + (rng.nextFloat() * 2f - 1f) * amt).coerceIn(0.05f, 1f)
        } else {
            velocity
        }
    }
}

/** Humanizes velocities of the selected pattern; step positions stay untouched. */
fun BeatPattern.humanized(
    seed: Int,
    activeSteps: Int,
    amount: Float = 0.12f,
    patternIndex: Int = 0,
): BeatPattern = if (patternIndex == 1) {
    copy(altSteps = humanizedBeatSteps(altSteps, seed, activeSteps, amount))
} else {
    copy(steps = humanizedBeatSteps(steps, seed, activeSteps, amount))
}
