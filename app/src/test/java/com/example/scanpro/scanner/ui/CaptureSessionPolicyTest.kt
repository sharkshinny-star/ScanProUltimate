package com.example.scanpro.scanner.ui

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSessionPolicyTest {
    @Test
    fun `a screen only covered or locked keeps the session files (audit A1)`() {
        // The lock screen or a notification destination takes the camera out of composition; its entry stays CREATED.
        assertFalse(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = false, state = Lifecycle.State.CREATED))
        assertFalse(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = false, state = Lifecycle.State.STARTED))
    }

    @Test
    fun `leaving for good discards the session`() {
        assertTrue(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = true, state = Lifecycle.State.CREATED))
        assertTrue(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = false, state = Lifecycle.State.DESTROYED))
    }

    @Test
    fun `done and rotation never delete`() {
        assertFalse(shouldDeleteCaptureSession(completed = true, changingConfigurations = false, discardRequested = true, state = Lifecycle.State.DESTROYED))
        assertFalse(shouldDeleteCaptureSession(completed = false, changingConfigurations = true, discardRequested = true, state = Lifecycle.State.DESTROYED))
    }

    @Test
    fun `a thumbnail cannot open the review while a shot is in flight (audit A2)`() {
        assertFalse(canOpenReview(capturing = true))
        assertTrue(canOpenReview(capturing = false))
    }
}
