package com.example.scanpro.scanner.ui

import androidx.camera.core.ImageCapture
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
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

    @Test
    fun `the screen lets go of a finished scan's hold, but not on a turn or for add page, retake and tools`() {
        assertTrue(releaseClaimOnDispose(completed = true, changingConfigurations = false, handedToImport = true))
        assertFalse(releaseClaimOnDispose(completed = true, changingConfigurations = true, handedToImport = true))
        assertFalse(releaseClaimOnDispose(completed = false, changingConfigurations = false, handedToImport = true))
        assertFalse(releaseClaimOnDispose(completed = true, changingConfigurations = false, handedToImport = false))
    }

    @Test
    fun `the quit dialog's Save composes a both-sides ID card first`() {
        val needs = idCardNeedsComposing(isIdCard = true, bothSides = true, composed = false, pageCount = 2, retaking = false)
        assertTrue(needs)
        assertEquals(QuitSaveRoute.FINISH_FIRST, quitSaveRoute(needs, idCropsPending = false))
        assertEquals(QuitSaveRoute.FINISH_FIRST, quitSaveRoute(needsComposing = false, idCropsPending = true))
        assertEquals(QuitSaveRoute.SAVE_NOW, quitSaveRoute(needsComposing = false, idCropsPending = false))
        // Already composed, one side only, a retake or a plain document: nothing to compose.
        assertFalse(idCardNeedsComposing(true, true, composed = true, pageCount = 1, retaking = false))
        assertFalse(idCardNeedsComposing(true, false, composed = false, pageCount = 2, retaking = false))
        assertFalse(idCardNeedsComposing(true, true, composed = false, pageCount = 2, retaking = true))
        assertFalse(idCardNeedsComposing(false, true, composed = false, pageCount = 2, retaking = false))
    }

    @Test
    fun `a failed file write stops auto-capture re-arming, other errors re-arm (full phone)`() {
        assertFalse(rearmAfterCaptureError(ImageCapture.ERROR_FILE_IO))
        assertTrue(rearmAfterCaptureError(ImageCapture.ERROR_CAPTURE_FAILED))
        assertTrue(rearmAfterCaptureError(ImageCapture.ERROR_CAMERA_CLOSED))
    }
}
