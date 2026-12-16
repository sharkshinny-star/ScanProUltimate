package com.example.scanpro.scanner.ui

import com.example.scanpro.scanner.Guidance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F644: the camera's live hint never shows the blur message ("Hold steady · the image is blurry"); every other hint stays. */
class LiveGuidanceTest {
    @Test fun theBlurHintIsNotShown() = assertFalse(showsLiveGuidance(Guidance.HOLD_STEADY))

    @Test fun everyOtherHintIsShown() {
        Guidance.entries.filter { it != Guidance.HOLD_STEADY }.forEach { assertTrue(it.name, showsLiveGuidance(it)) }
    }
}
