package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R176: the live outline fitted to the preview like the picture, mirrored with a front camera's preview. */
class OverlayMappingTest {
    // A 1080 x 2160 px portrait preview showing a 3:4 portrait frame (900 x 1200 analysed).
    private val fit = OverlayMapping.fit(1080f, 2160f, 900f, 1200f)

    @Test fun theFrameIsFittedAndCentred() {
        assertEquals(1.2f, fit.scale, 1e-4f)
        assertEquals(0f, fit.left, 1e-3f)
        assertEquals((2160f - 1440f) / 2f, fit.top, 1e-3f)
        val (x, y) = OverlayMapping.toView(0.5f, 0.5f, fit, mirrored = false)
        assertEquals(540f, x, 1e-3f)
        assertEquals(1080f, y, 1e-3f)
    }

    @Test fun aFrontCameraMirrorsLeftAndRightOnly() {
        val (backX, backY) = OverlayMapping.toView(0.1f, 0.2f, fit, mirrored = false)
        val (frontX, frontY) = OverlayMapping.toView(0.1f, 0.2f, fit, mirrored = true)
        assertEquals("same height", backY, frontY, 1e-3f)
        assertEquals("mirror image about the centre", 1080f - backX, frontX, 1e-3f)
        // The centre line stays put.
        assertEquals(540f, OverlayMapping.toView(0.5f, 0.9f, fit, mirrored = true).first, 1e-3f)
    }

    @Test fun shapesAreComparedEitherWayRound() {
        assertTrue(OverlayMapping.sameShape(1440, 1080, 1080, 1440))   // 4:3 landscape and portrait
        assertTrue(OverlayMapping.sameShape(1600, 1200, 640, 480))      // both 4:3, different sizes
        assertFalse(OverlayMapping.sameShape(1920, 1080, 640, 480))     // 16:9 against 4:3: the outline would be offset
        assertTrue("unknown sizes are not reported", OverlayMapping.sameShape(0, 0, 640, 480))
    }
}
