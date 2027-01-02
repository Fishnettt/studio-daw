package com.studio.data

import com.studio.data.model.CLIP_FADE_LINEAR
import com.studio.data.model.CLIP_FADE_SMOOTH
import com.studio.data.model.Clip
import com.studio.data.model.safeFadeShape
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipFadeShapeTest {
    @Test fun fadeShapeDefaultsLinearAndClampsUnknownValues() {
        val clip = Clip(id = "c1", file = "clips/c1.wav", durationMs = 1000L)
        assertEquals(CLIP_FADE_LINEAR, clip.fadeShape)
        assertEquals(CLIP_FADE_LINEAR, clip.safeFadeShape())
        assertEquals(CLIP_FADE_SMOOTH, clip.copy(fadeShape = CLIP_FADE_SMOOTH).safeFadeShape())
        assertEquals(CLIP_FADE_LINEAR, clip.copy(fadeShape = -3).safeFadeShape())
        assertEquals(CLIP_FADE_SMOOTH, clip.copy(fadeShape = 9).safeFadeShape())
    }
}
