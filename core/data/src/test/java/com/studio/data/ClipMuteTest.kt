package com.studio.data

import com.studio.data.model.Clip
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipMuteTest {
    @Test fun clipsStartUnmutedAndToggleIndependently() {
        val clip = Clip(id = "c1", file = "clips/c1.wav", durationMs = 1200L)
        assertFalse(clip.muted)
        val muted = clip.copy(muted = true)
        assertTrue(muted.muted)
        assertFalse(clip.muted)
        // New trailing field keeps existing copy calls and defaults intact.
        assertFalse(clip.copy(gainDb = 3f).muted)
    }
}
