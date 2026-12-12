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

/** Default capture mode is Manual and HD capture is enabled on fresh and updated installs; a saved choice wins. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoCaptureDefaultTest {
    private val modes = listOf("AUTO", "MANUAL", "NO_DETECT")

    @Test
    fun aNewInstallStartsInManual() {
        assertEquals("MANUAL", initialDetectMode(saved = null, freshInstall = true, known = modes))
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
        // A name from another version that no longer exists falls back to Manual.
        assertEquals("MANUAL", initialDetectMode("SMART", freshInstall = true, known = modes))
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
}
