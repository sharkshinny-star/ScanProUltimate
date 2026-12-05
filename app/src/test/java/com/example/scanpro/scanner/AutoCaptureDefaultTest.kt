package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.autoGuidanceRes
import com.example.scanpro.scanner.ui.initialDetectMode
import com.example.scanpro.scanner.ui.isFreshInstall
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** U2 (F395): Auto by default on a new install only; a saved choice wins; the first-time hint, then the short line. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoCaptureDefaultTest {
    private val modes = listOf("AUTO", "MANUAL", "NO_DETECT")

    @Test
    fun aNewInstallStartsInAuto() {
        assertEquals("AUTO", initialDetectMode(saved = null, freshInstall = true, known = modes))
    }

    @Test
    fun anUpdateWithoutAChoiceKeepsTheOldManualDefault() {
        assertEquals("MANUAL", initialDetectMode(saved = null, freshInstall = false, known = modes))
    }

    @Test
    fun aSavedChoiceAlwaysWins() {
        for (saved in modes) {
            assertEquals(saved, initialDetectMode(saved, freshInstall = true, known = modes))
            assertEquals(saved, initialDetectMode(saved, freshInstall = false, known = modes))
        }
        // A name from another version that no longer exists falls back like no choice.
        assertEquals("AUTO", initialDetectMode("SMART", freshInstall = true, known = modes))
    }

    @Test
    fun aFreshTestInstallCountsAsNew() {
        // Robolectric installs the app once and never updates it.
        assertTrue(isFreshInstall(ApplicationProvider.getApplicationContext()))
    }

    @Test
    fun theHintShowsUntilTheFirstAutoCaptureThenTheShortLine() {
        assertEquals(R.string.scan_guidance_auto_first, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = true))
        assertEquals(R.string.scan_guidance_hold_capturing, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = false))
        assertNull("Manual: the live guidance", autoGuidanceRes(found = true, autoCaptureActive = false, firstTimeHint = true))
        assertNull("no page yet", autoGuidanceRes(found = false, autoCaptureActive = true, firstTimeHint = true))
    }
}
