package com.example.scanpro.scanner

import android.app.Application
import com.example.scanpro.R
import com.example.scanpro.scanner.ui.autoGuidanceRes
import com.example.scanpro.scanner.ui.initialDetectMode
import com.example.scanpro.scanner.ui.initialHdCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * U1: a new install, or a phone with a screen reader on, starts in Auto; an update with no saved choice keeps Manual, its
 * earlier default; a saved choice always wins. HD capture is on by default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoCaptureDefaultTest {
    private val modes = listOf("AUTO", "MANUAL", "NO_DETECT")

    @Test
    fun aNewInstallStartsInAuto() {
        assertEquals("AUTO", initialDetectMode(saved = null, freshInstall = true, known = modes))
    }

    @Test
    fun aScreenReaderPhoneStartsInAutoEvenWhenUpdated() {
        assertEquals("AUTO", initialDetectMode(saved = null, freshInstall = false, known = modes, touchExploration = true))
        assertEquals("MANUAL", initialDetectMode(saved = "MANUAL", freshInstall = false, known = modes, touchExploration = true))
    }

    @Test
    fun anUpdateWithoutAChoiceStartsInManual() {
        assertEquals("MANUAL", initialDetectMode(saved = null, freshInstall = false, known = modes))
    }

    @Test
    fun aSavedChoiceAlwaysWins() {
        for (saved in modes) {
            assertEquals(saved, initialDetectMode(saved, freshInstall = true, known = modes))
            assertEquals(saved, initialDetectMode(saved, freshInstall = false, known = modes))
        }
        // A name from another version that no longer exists counts as no choice: a new install gets Auto, an update Manual.
        assertEquals("AUTO", initialDetectMode("SMART", freshInstall = true, known = modes))
        assertEquals("MANUAL", initialDetectMode("SMART", freshInstall = false, known = modes))
    }

    @Test
    fun hdCaptureIsEnabledByDefaultUnlessTurnedOff() {
        assertTrue(initialHdCapture(null))
        assertTrue(initialHdCapture(true))
        assertFalse(initialHdCapture(false))
    }

    @Test
    fun theHintShowsUntilTheFirstAutoCaptureThenTheShortLine() {
        assertEquals(R.string.scan_guidance_auto_first, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = true))
        assertEquals(R.string.scan_guidance_hold_capturing, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = false))
        assertNull("Manual: the live guidance", autoGuidanceRes(found = true, autoCaptureActive = false, firstTimeHint = true))
        assertNull("no page yet", autoGuidanceRes(found = false, autoCaptureActive = true, firstTimeHint = true))
    }

    @Test
    fun aPageThatIsFineButStillMovingAsksToBeHeld() {
        fun hint(auto: Boolean, live: Int) = autoGuidanceRes(found = false, autoCaptureActive = auto, firstTimeHint = false, liveHint = live)
        assertEquals(R.string.scan_guidance_page_found, hint(auto = true, live = R.string.scan_guidance_ready))
        assertNull("Manual: the page is ready for a tap", hint(auto = false, live = R.string.scan_guidance_ready))
        assertNull("what is wrong comes first", hint(auto = true, live = R.string.scan_guidance_more_light))
    }
}
