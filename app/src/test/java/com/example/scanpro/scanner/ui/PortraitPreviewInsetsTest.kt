package com.example.scanpro.scanner.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The portrait viewfinder: a 4:3 frame that fills the width wherever it can (no black side bars), ends above the control
 * panel, and rises at most [maxRise] px under the hint chips. The owner's phone (896 x 2000 px, panel 498 px) showed
 * about 36 px bars on each side before.
 */
class PortraitPreviewInsetsTest {
    private val maxRise = 56f * 2.2f

    @Test fun theOwnersPhoneGetsAFullWidthFrame() {
        val (top, bottom) = portraitPreviewInsets(896, 2000, 498, maxRise)
        // The box is exactly as tall as the full-width frame, so FIT_CENTER leaves no bars.
        assertEquals("box height", 896 * 4f / 3f, 2000 - top - bottom, 0.5f)
        assertEquals(498f, bottom, 0f)
        assertTrue("rises by at most the limit: ${402 - top}", 402f - top <= maxRise + 0.5f)
    }

    @Test fun aShortScreenRisesAsFarAsItMayAndNoFurther() {
        val (top, bottom) = portraitPreviewInsets(900, 1800, 700, maxRise)
        val natural = (1800 - 1200f) / 2f
        assertEquals(natural - maxRise, top, 0.5f)
        assertEquals(700f, bottom, 0f)
        assertTrue("some bars remain but narrower: box ${1800 - top - bottom} < frame 1200", 1800 - top - bottom < 1200f)
    }

    @Test fun aTallScreenWhereTheFrameAlreadyFitsIsUntouched() {
        assertEquals(PreviewInsets.NONE, portraitPreviewInsets(900, 2600, 500, maxRise))
    }

    @Test fun neverAboveTheScreen() {
        val (top, _) = portraitPreviewInsets(1000, 1400, 600, 5000f)
        assertTrue(top >= 0f)
    }

    /** A small phone's split-screen half, wider than tall, with the controls below the picture (oem-display-2). */
    @Test fun aSplitScreenWindowWiderThanTallKeepsAPicture() {
        val (top, bottom) = portraitPreviewInsets(360, 310, 160, 56f)
        assertTrue("picture height ${310 - top - bottom}", top >= 0f && 310 - top - bottom >= 140f)
    }

    @Test fun thePageStripIsLeftOutWhereItWouldLieOnTheTopBar() {
        // Above a 160 dp panel in a 310 dp window the strip would reach 64 dp; the bar ends at 24 + 56 dp.
        assertFalse(pageStripFits(310.dp, 160.dp, 24.dp))
        assertTrue(pageStripFits(340.dp, 160.dp, 24.dp))
        assertFalse("its tip needs more", pageStripFits(340.dp, 160.dp, 24.dp, withTip = true))
        // The smallest phones upright, with the ID card row and the navigation buttons in the panel.
        assertTrue(pageStripFits(568.dp, 264.dp, 24.dp, withTip = true))
    }

    /** F1019: the owner's phone (895 x 2000 px, buttons end at 228): no black band between the buttons and the picture. */
    @Test fun onATallPhoneThePictureReachesTheButtons() {
        val insets = portraitPreviewInsets(895, 2000, 498, maxRise).grownTo(244f, 895, 2000, 498)
        assertEquals(244f, insets.top, 0.5f)
        assertEquals(498f, insets.bottom, 0.5f)
        val w = 895 + 2 * insets.side; val h = 2000 - insets.top - insets.bottom
        assertEquals("the box is the frame's shape, so nothing is black", 4f / 3f, h / w, 0.001f)
        assertTrue("little is off the screen: ${insets.side}", insets.side < 895 * 0.06f)
    }

    @Test fun aVeryTallPhoneStopsBeforeMuchIsCutOff() {
        val insets = PreviewInsets.NONE.grownTo(200f, 900, 2600, 500)
        assertEquals(900 * 0.06f, insets.side, 1f)
        assertEquals(500f, insets.bottom, 0f)
    }

    @Test fun aShortPhoneIsUnchanged() {
        val before = portraitPreviewInsets(900, 1800, 700, maxRise)
        assertEquals(before, before.grownTo(200f, 900, 1800, 700))
    }
}
