package com.example.scanpro.scanner.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShutterEnabledTest {
    @Test fun enabledWhenIdleAndBound() =
        assertTrue(shutterEnabled(barcodeMode = false, capturing = false, retaking = false, pageCount = 0, pageLimit = 5, imageCaptureBound = true))

    @Test fun disabledWhileCameraRebinding() =
        assertFalse(shutterEnabled(barcodeMode = false, capturing = false, retaking = false, pageCount = 0, pageLimit = 5, imageCaptureBound = false))

    @Test fun disabledInQrModeWhileCapturingOrAtLimit() {
        assertFalse(shutterEnabled(true, false, false, 0, 5, true))
        assertFalse(shutterEnabled(false, true, false, 0, 5, true))
        assertFalse(shutterEnabled(false, false, false, 5, 5, true))
    }

    @Test fun retakingIgnoresPageLimit() =
        assertTrue(shutterEnabled(false, false, true, 5, 5, true))

    /** After a photo the camera never answered it is bound again; a signal then must re-arm the gate, not be lost. */
    @Test fun anAutomaticShotNeedsABoundCamera() {
        fun starts(bound: Boolean, auto: Boolean = true, reviewing: Boolean = false) =
            autoShotStarts(auto, reviewing, shutterEnabled(false, false, false, 0, 5, imageCaptureBound = bound))
        assertTrue(starts(bound = true))
        assertFalse(starts(bound = false))
        assertFalse(starts(bound = true, auto = false))
        assertFalse(starts(bound = true, reviewing = true))
    }
}
