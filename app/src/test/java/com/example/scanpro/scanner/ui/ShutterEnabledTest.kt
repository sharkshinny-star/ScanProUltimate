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
}
