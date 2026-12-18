package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.scanner.reviewAdjustments
import com.example.scanpro.scanner.ui.reviewLiveToneCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The brightness and contrast maths behind the review's side sliders, on plain numbers (no OpenCV, no screen). */
class ToneCurveTest {
    @Test fun neutralAdjustmentsLeaveEveryValueAlone() {
        val c = ToneCurve.of(PageAdjustments.DEFAULT)
        for (v in listOf(0f, 40f, 128f, 200f, 255f)) assertEquals(v, c.apply(v), 0.01f)
    }

    @Test fun brightnessMovesEveryToneAndContrastPivotsOnMidGrey() {
        val brighter = ToneCurve.of(PageAdjustments(brightness = 0.5f))
        assertEquals(40f + 46f, brighter.apply(40f), 0.01f)
        val punchier = ToneCurve.of(PageAdjustments(contrast = 1.4f))
        assertEquals(128f, punchier.apply(128f), 0.01f)
        assertTrue(punchier.apply(180f) > 180f && punchier.apply(80f) < 80f)
    }

    @Test fun everyStepOfTheSlidersChangesTheOutputOnAMidTone() {
        // A drag must show: each slider step moves a mid-tone by at least a fifth of a level, in both directions.
        var last = ToneCurve.of(reviewAdjustments(-50, 0, 0)).apply(100f)
        for (step in -49..50) {
            val now = ToneCurve.of(reviewAdjustments(step, 0, 0)).apply(100f)
            assertTrue("brightness step $step", now - last > 0.2f)
            last = now
        }
        var lastContrast = ToneCurve.of(reviewAdjustments(0, -50, 0)).apply(200f)
        for (step in -49..50) {
            val now = ToneCurve.of(reviewAdjustments(0, step, 0)).apply(200f)
            assertTrue("contrast step $step", now - lastContrast > 0.1f)
            lastContrast = now
        }
    }

    @Test fun theLiveToneIsWhatTheRenderedPictureNeedsToReachTheNewLook() {
        val rendered = PageAdjustments(brightness = 0.2f, contrast = 1.1f)
        val now = PageAdjustments(brightness = 0.6f, contrast = 1.3f)
        val live = reviewLiveToneCurve(rendered, now)!!
        for (v in listOf(30f, 90f, 150f)) {
            val shown = ToneCurve.of(rendered).gain * v + ToneCurve.of(rendered).offset
            assertEquals(ToneCurve.of(now).gain * v + ToneCurve.of(now).offset, live.gain * shown + live.offset, 0.01f)
        }
        // Nothing to add when the picture already has the look, or was not rendered with any.
        assertNull(reviewLiveToneCurve(now, now))
        assertNull(reviewLiveToneCurve(null, now))
        assertNotNull(reviewLiveToneCurve(PageAdjustments.DEFAULT, now))
    }
}
