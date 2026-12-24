package com.example.scanpro.scanner.ui

import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.lifecycle.Lifecycle
import com.example.scanpro.scanner.ShotTimedOut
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
    fun `the system destroying the activity keeps the session its saved state restores (review M1)`() {
        assertFalse(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = false, state = Lifecycle.State.DESTROYED, activityRecreating = true))
        // Discard chosen before that still discards.
        assertTrue(shouldDeleteCaptureSession(completed = false, changingConfigurations = false, discardRequested = true, state = Lifecycle.State.DESTROYED, activityRecreating = true))
    }

    @Test
    fun `a shot finished after the screen left is kept while its session is (review m3)`() {
        assertTrue(keepShotFinishedAfterDispose(rotating = true, completed = false, sessionDeleted = false))
        assertTrue("screen only covered", keepShotFinishedAfterDispose(rotating = false, completed = false, sessionDeleted = false))
        assertFalse(keepShotFinishedAfterDispose(rotating = false, completed = false, sessionDeleted = true))
        assertFalse(keepShotFinishedAfterDispose(rotating = false, completed = true, sessionDeleted = false))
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
        val needs = idCardNeedsComposing(isIdCard = true, kind = IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = false)
        assertTrue(needs)
        assertEquals(QuitSaveRoute.FINISH_FIRST, quitSaveRoute(needs, idCropsPending = false))
        assertEquals(QuitSaveRoute.FINISH_FIRST, quitSaveRoute(needsComposing = false, idCropsPending = true))
        assertEquals(QuitSaveRoute.SAVE_NOW, quitSaveRoute(needsComposing = false, idCropsPending = false))
        // Already composed, one side only, a retake or a plain document: nothing to compose.
        assertFalse(idCardNeedsComposing(true, IdCardKind.BOTH_SIDES, composed = true, pageCount = 1, retaking = false))
        assertFalse(idCardNeedsComposing(true, IdCardKind.BOTH_SIDES, composed = false, pageCount = 1, retaking = false))
        assertFalse(idCardNeedsComposing(true, IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = true))
        assertFalse(idCardNeedsComposing(false, IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = false))
    }

    @Test
    fun `only a two-sided ID card is asked for copies, once both sides are in`() {
        assertTrue(idCardAsksForCopies(true, IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = false))
        assertFalse(idCardAsksForCopies(true, IdCardKind.BOTH_SIDES, composed = false, pageCount = 1, retaking = false))
        assertFalse("already on its page", idCardAsksForCopies(true, IdCardKind.BOTH_SIDES, composed = true, pageCount = 1, retaking = false))
        assertFalse(idCardAsksForCopies(true, IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = true))
        assertFalse(idCardAsksForCopies(true, IdCardKind.ONE_SIDE, composed = false, pageCount = 1, retaking = false))
        (1..4).forEach { assertFalse(idCardAsksForCopies(true, IdCardKind.PASSPORT, composed = false, pageCount = it, retaking = false)) }
        assertFalse("Document, Book, Text", idCardAsksForCopies(false, IdCardKind.BOTH_SIDES, composed = false, pageCount = 2, retaking = false))
    }

    @Test
    fun `one-side ID cards and passports also open the preview`() {
        assertTrue(idCardNeedsComposing(true, IdCardKind.ONE_SIDE, composed = false, pageCount = 1, retaking = false))
        assertFalse(idCardNeedsComposing(true, IdCardKind.ONE_SIDE, composed = true, pageCount = 1, retaking = false))
        assertTrue(idCardNeedsComposing(true, IdCardKind.PASSPORT, composed = false, pageCount = 1, retaking = false))
        assertTrue(idCardNeedsComposing(true, IdCardKind.PASSPORT, composed = false, pageCount = 4, retaking = false))
        assertFalse(idCardNeedsComposing(true, IdCardKind.PASSPORT, composed = false, pageCount = 0, retaking = false))
    }

    @Test
    fun `a failed file write stops auto-capture re-arming, other errors re-arm (full phone)`() {
        assertFalse(rearmAfterCaptureError(ImageCapture.ERROR_FILE_IO))
        assertTrue(rearmAfterCaptureError(ImageCapture.ERROR_CAPTURE_FAILED))
        assertTrue(rearmAfterCaptureError(ImageCapture.ERROR_CAMERA_CLOSED))
        // Neither touches the flash or binds the camera again, whatever timed out before.
        val full = ImageCaptureException(ImageCapture.ERROR_FILE_IO, "full", null)
        assertEquals(FailedShotSteps(rearm = false), stepsAfterFailedShot(full, timeoutsBefore = 0, flashMayFire = true))
        val failed = ImageCaptureException(ImageCapture.ERROR_CAPTURE_FAILED, "failed", null)
        assertEquals(FailedShotSteps(rearm = true), stepsAfterFailedShot(failed, timeoutsBefore = 3, flashMayFire = true))
    }

    @Test
    fun `a photo the camera never answers binds again without flash, and stops auto-capture the second time`() {
        assertEquals(
            FailedShotSteps(rearm = true, rebind = true, flashOff = true),
            stepsAfterFailedShot(ShotTimedOut(), timeoutsBefore = 0, flashMayFire = true)
        )
        assertEquals(
            FailedShotSteps(rearm = false, rebind = true, flashOff = false),
            stepsAfterFailedShot(ShotTimedOut(), timeoutsBefore = 1, flashMayFire = false)
        )
    }

    @Test
    fun `an ID card finishes by itself after the last side (U2)`() {
        // Both sides: the front alone waits, the back finishes.
        assertFalse(idAutoFinish(isIdCard = true, pageCount = 1, pageLimit = 2))
        assertTrue(idAutoFinish(isIdCard = true, pageCount = 2, pageLimit = 2))
        // One side finishes after the one shot.
        assertTrue(idAutoFinish(isIdCard = true, pageCount = 1, pageLimit = 1))
        // A passport finishes only when all four pages are in; fewer wait for Done.
        assertFalse(idAutoFinish(isIdCard = true, pageCount = 3, pageLimit = IdCardKind.PASSPORT_MAX_PAGES))
        assertTrue(idAutoFinish(isIdCard = true, pageCount = IdCardKind.PASSPORT_MAX_PAGES, pageLimit = IdCardKind.PASSPORT_MAX_PAGES))
        // Other modes never do.
        assertFalse(idAutoFinish(isIdCard = false, pageCount = 2, pageLimit = 2))
        assertFalse(idAutoFinish(isIdCard = false, pageCount = 1, pageLimit = 1))
    }

    @Test
    fun `the confirmation names what was captured`() {
        assertEquals(com.example.scanpro.R.string.ux3_scan_id_both_sides_captured, idAutoFinishStatusRes(IdCardKind.BOTH_SIDES))
        assertEquals(com.example.scanpro.R.string.ux3_scan_id_captured, idAutoFinishStatusRes(IdCardKind.ONE_SIDE))
        assertEquals(com.example.scanpro.R.string.ux3_scan_passport_captured, idAutoFinishStatusRes(IdCardKind.PASSPORT))
        assertTrue("short enough to read at a glance", ID_AUTO_FINISH_DELAY_MS in 500L..1_000L)
    }
}
