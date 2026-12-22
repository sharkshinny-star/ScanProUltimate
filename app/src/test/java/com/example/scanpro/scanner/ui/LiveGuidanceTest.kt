package com.example.scanpro.scanner.ui

import com.example.scanpro.R
import com.example.scanpro.scanner.Guidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F644: the camera's live hint never shows the blur message ("Hold steady · the image is blurry"); every other hint stays. */
class LiveGuidanceTest {
    @Test fun theBlurHintIsNotShown() = assertFalse(showsLiveGuidance(Guidance.HOLD_STEADY))

    @Test fun everyOtherHintIsShown() {
        Guidance.entries.filter { it != Guidance.HOLD_STEADY }.forEach { assertTrue(it.name, showsLiveGuidance(it)) }
    }

    @Test fun aBlurryFrameKeepsAFittingHint() {
        assertEquals(null, liveHintRes(Guidance.HOLD_STEADY, Guidance.GLARE.labelRes))
        assertEquals(null, liveHintRes(Guidance.HOLD_STEADY, Guidance.READY.labelRes))
        assertEquals(Guidance.MOVE_CLOSER.labelRes, liveHintRes(Guidance.MOVE_CLOSER, Guidance.POINT_AT_DOCUMENT.labelRes))
    }

    @Test fun aBlurryFrameOverAPageReplacesPointTheCamera() {
        // Phone test, 2026-12-17: "Point the camera at a document" stayed over an outlined page that read as blurred.
        assertEquals(R.string.scan_guidance_page_found, liveHintRes(Guidance.HOLD_STEADY, Guidance.POINT_AT_DOCUMENT.labelRes))
        assertEquals(R.string.scan_guidance_page_found, liveHintRes(Guidance.HOLD_STEADY, Guidance.MORE_LIGHT.labelRes))
    }

    /** "Not sure it is a page" gives way as soon as something on the outline speaks for a page, blurred or not. */
    @Test fun aPageThatWasInDoubtIsFound() {
        assertEquals(R.string.scan_guidance_unsure_page, liveHintRes(Guidance.UNSURE_PAGE, Guidance.POINT_AT_DOCUMENT.labelRes))
        assertEquals(R.string.scan_guidance_page_found, liveHintRes(Guidance.HOLD_STEADY, Guidance.UNSURE_PAGE.labelRes))
    }
}
