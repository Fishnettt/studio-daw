package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.BEAT_MAX_STEPS
import com.studio.data.model.Project
import com.studio.data.model.TIME_SIGNATURES
import com.studio.data.model.beatPatternMs
import com.studio.data.model.beatStepsFor
import com.studio.data.model.normalizeTimeSignature
import com.studio.data.model.stepsPerBar
import com.studio.data.model.timeSignatureLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeSignatureTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun supportedMetersAndStepCounts() {
        assertEquals(16, stepsPerBar(4, 4))
        assertEquals(12, stepsPerBar(3, 4))
        assertEquals(8, stepsPerBar(2, 4))
        assertEquals(20, stepsPerBar(5, 4))
        assertEquals(28, stepsPerBar(7, 4))
        assertEquals(12, stepsPerBar(6, 8))
        assertEquals(14, stepsPerBar(7, 8))
        assertEquals(18, stepsPerBar(9, 8))
        assertEquals(24, stepsPerBar(12, 8))
        TIME_SIGNATURES.forEach { (n, d) ->
            assertTrue(beatStepsFor(2, n, d) <= BEAT_MAX_STEPS)
        }
        assertEquals(4 to 4, normalizeTimeSignature(11, 16))
        assertEquals("6/8", timeSignatureLabel(6, 8))
    }

    @Test fun patternLengthFollowsMeter() {
        assertEquals(12, beatStepsFor(1, 3, 4))
        assertEquals(24, beatStepsFor(2, 6, 8))
        assertEquals(56, beatStepsFor(2, 7, 4))
        assertEquals(1500L, beatPatternMs(120, 1, 3, 4))
        assertEquals(1500L, beatPatternMs(120, 1, 6, 8))
        assertEquals(2500L, beatPatternMs(120, 1, 5, 4))
    }

    @Test fun projectDefaultsRoundTripAndLegacy() {
        val p = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertEquals(4, p.timeSignatureNumerator)
        assertEquals(4, p.timeSignatureDenominator)
        val changed = p.copy(timeSignatureNumerator = 6, timeSignatureDenominator = 8)
        val back = adapter.fromJson(adapter.toJson(changed))!!
        assertEquals(6, back.timeSignatureNumerator)
        assertEquals(8, back.timeSignatureDenominator)
        assertEquals(changed, back)
    }
}
