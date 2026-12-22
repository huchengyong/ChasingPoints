package cn.dianzaozao.zhuifen.features.match.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对应 `uniapp/tests/slide-to-confirm.test.mjs` 与 `iOS/iOSAuthTests/SlideToConfirmTests.swift`。
 */
class SlideToConfirmTest {
    @Test
    fun progressClampsToUnitRangeAndGuardsInvalidInput() {
        assertEquals(0.0, SlideToConfirmRules.progress(deltaX = -5f, maxTrack = 200f), 1e-6)
        assertEquals(0.0, SlideToConfirmRules.progress(deltaX = 0f, maxTrack = 200f), 1e-6)
        assertEquals(0.5, SlideToConfirmRules.progress(deltaX = 100f, maxTrack = 200f), 1e-6)
        assertEquals(1.0, SlideToConfirmRules.progress(deltaX = 300f, maxTrack = 200f), 1e-6)
        assertEquals(0.0, SlideToConfirmRules.progress(deltaX = 100f, maxTrack = 0f), 1e-6)
        assertEquals(0.0, SlideToConfirmRules.progress(deltaX = Float.NaN, maxTrack = 200f), 1e-6)
        assertEquals(0.0, SlideToConfirmRules.progress(deltaX = 100f, maxTrack = Float.POSITIVE_INFINITY), 1e-6)
    }

    @Test
    fun onlyReleaseAtTrackEndCommits() {
        assertFalse(SlideToConfirmRules.isComplete(deltaX = 100f, maxTrack = 200f))
        assertTrue(SlideToConfirmRules.isComplete(deltaX = 200f, maxTrack = 200f))
        assertTrue(SlideToConfirmRules.shouldCommitOnRelease(deltaX = 198f, maxTrack = 200f))
        assertFalse(SlideToConfirmRules.shouldCommitOnRelease(deltaX = 195f, maxTrack = 200f))
        assertFalse(SlideToConfirmRules.shouldCommitOnRelease(deltaX = 10f, maxTrack = 0f))
        assertTrue(SlideToConfirmRules.COMPLETE_RATIO <= 1.0)
    }
}
