package com.example.scanpro.scanner

import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** T71: the decisions around the shutter (focus on the page, best of a burst, dark-room exposure). Unmeasured on a phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class CaptureAssistTest {
    private fun quad(vararg xy: Float) = CropQuad(
        NormalizedPoint(xy[0], xy[1]), NormalizedPoint(xy[2], xy[3]), NormalizedPoint(xy[4], xy[5]), NormalizedPoint(xy[6], xy[7])
    )

    // ---------------------------------------------------------------- focus

    @Test
    fun theFocusPointIsThePagesOwnCentre() {
        val (x, y) = PreShutterFocus.pageCentre(quad(0.2f, 0.1f, 0.8f, 0.1f, 0.8f, 0.9f, 0.2f, 0.9f))
        assertEquals(0.5f, x, 1e-4f); assertEquals(0.5f, y, 1e-4f)
        // Seen at an angle (top edge far away and short): where the diagonals cross, nearer the far edge than the
        // corners' mean, which drifts towards the wide near edge.
        val tilted = quad(0.35f, 0.2f, 0.65f, 0.2f, 0.95f, 0.9f, 0.05f, 0.9f)
        val (_, cy) = PreShutterFocus.pageCentre(tilted)
        assertTrue("centre y $cy above the corners' mean 0.55", cy < 0.55f)
        assertEquals(0.5f, PreShutterFocus.pageCentre(tilted).first, 1e-4f)
    }

    @Test
    fun aDegenerateOutlineFallsBackToTheMeanOfItsCorners() {
        val (x, y) = PreShutterFocus.pageCentre(quad(0.4f, 0.4f, 0.4f, 0.4f, 0.4f, 0.4f, 0.4f, 0.4f))
        assertEquals(0.4f, x, 1e-4f); assertEquals(0.4f, y, 1e-4f)
    }

    @Test
    fun theCentreLandsOnTheViewAsTheOutlineIsDrawn() {
        // A 900 × 1200 frame shown whole (FIT_CENTER) in a 1080 × 1920 view: scale 1.2, 240 px bars above and below.
        val (vx, vy) = PreShutterFocus.toView(0.5f to 0.5f, 900, 1200, 1080f, 1920f)!!
        assertEquals(540f, vx, 0.01f); assertEquals(960f, vy, 0.01f)
        val (tx, ty) = PreShutterFocus.toView(0f to 0f, 900, 1200, 1080f, 1920f)!!
        assertEquals(0f, tx, 0.01f); assertEquals(240f, ty, 0.01f)
        assertNull(PreShutterFocus.toView(0.5f to 0.5f, 0, 1200, 1080f, 1920f))
    }

    @Test
    fun aRecentFocusOnTheSameSpotIsReused() {
        val done = PreShutterFocus.Done(0.5f, 0.5f, atMs = 10_000, focused = true)
        assertFalse(PreShutterFocus.needed(done, 0.52f to 0.5f, 10_800))
        assertTrue("too long ago", PreShutterFocus.needed(done, 0.5f to 0.5f, 10_000 + PreShutterFocus.REUSE_MS + 1))
        assertTrue("another page", PreShutterFocus.needed(done, 0.7f to 0.5f, 10_800))
        assertTrue("it did not focus", PreShutterFocus.needed(done.copy(focused = false), 0.5f to 0.5f, 10_800))
        assertTrue(PreShutterFocus.needed(null, 0.5f to 0.5f, 0))
    }

    // ---------------------------------------------------------------- burst

    @Test
    fun aSharpFirstPhotoTakesNoMore() {
        assertFalse(SharpestOfBurst.takeAnother(firstBlurry = false, extrasTaken = 0, elapsedMs = 0, lastShotMs = 300, flashMayFire = false))
    }

    @Test
    fun aBlurredFirstPhotoTakesUpToTwoMoreWithinTheBudget() {
        assertTrue(SharpestOfBurst.takeAnother(true, 0, 150, 400, false))
        assertTrue(SharpestOfBurst.takeAnother(true, 1, 700, 400, false))
        assertFalse("at most two more", SharpestOfBurst.takeAnother(true, 2, 800, 400, false))
        assertFalse("past the budget", SharpestOfBurst.takeAnother(true, 1, 1_300, 400, false))
        assertFalse("never with a flash that may fire", SharpestOfBurst.takeAnother(true, 0, 0, 400, true))
        // T54-16: one page, one sound: where every photo must click, the page keeps its single photo.
        assertFalse("never where a shutter sound is required", SharpestOfBurst.takeAnother(true, 0, 0, 400, false, soundRequired = true))
    }

    @Test
    fun theSharpestPhotoIsKept() {
        assertEquals(2, SharpestOfBurst.sharpest(listOf(40.0, 55.0, 120.0)))
        assertEquals(0, SharpestOfBurst.sharpest(listOf(90.0, 90.0)))
        assertEquals("an unreadable extra is skipped", 0, SharpestOfBurst.sharpest(listOf(60.0, null)))
        assertEquals(1, SharpestOfBurst.sharpest(listOf(null, 30.0)))
    }

    // ---------------------------------------------------------------- dark room

    @Test
    fun aDarkRoomRaisesTheExposureAStepAtATimeUpToTwoEv() {
        // A camera with 1/3 EV steps from -6 to +6: one EV is 3 steps, the ceiling +2 EV is 6.
        val dark = DarkRoomExposure(DarkRoomExposure.stepsPerEv(1, 3), -6, 6)
        var index = 0
        var t = 0L
        val changes = mutableListOf<Int>()
        repeat(80) {
            dark.update(30.0, t, index, userSet = false, torchOn = false)?.let { index = it; changes += it }
            t += 50
        }
        assertEquals(listOf(3, 6), changes)
        assertEquals(6, dark.raised)
    }

    @Test
    fun oneDarkFrameIsNotADarkRoom() {
        val dark = DarkRoomExposure(1, -2, 2)
        assertNull(dark.update(30.0, 0, 0, false, false))
        assertNull(dark.update(140.0, 100, 0, false, false))
        assertNull(dark.update(30.0, 700, 0, false, false))
    }

    @Test
    fun theRaisedExposureIsTakenBackWhenTheSceneIsBrightAgain() {
        val dark = DarkRoomExposure(1, -2, 2)
        var index = 0
        var t = 0L
        repeat(40) { dark.update(30.0, t, index, false, false)?.let { index = it }; t += 50 }
        assertEquals(2, index)
        repeat(60) { dark.update(200.0, t, index, false, false)?.let { index = it }; t += 50 }
        assertEquals(0, index)
        assertEquals(0, dark.raised)
    }

    @Test
    fun theUsersExposureAndTheTorchAreLeftAlone() {
        val dark = DarkRoomExposure(1, -2, 2)
        var t = 0L
        repeat(40) { assertNull(dark.update(30.0, t, -1, userSet = true, torchOn = false)); t += 50 }
        repeat(40) { assertNull(dark.update(30.0, t, 0, userSet = false, torchOn = true)); t += 50 }
        val none = DarkRoomExposure(1, 0, 0)
        repeat(40) { assertNull(none.update(30.0, t, 0, false, false)); t += 50 }
    }

    @Test
    fun stepsPerEvFollowsTheCamerasStep() {
        assertEquals(3, DarkRoomExposure.stepsPerEv(1, 3))
        assertEquals(2, DarkRoomExposure.stepsPerEv(1, 2))
        assertEquals(6, DarkRoomExposure.stepsPerEv(1, 6))
        assertEquals(1, DarkRoomExposure.stepsPerEv(0, 0))
    }

    /** R177: a first photo that cannot be read is not taken for a sharp one; the burst tries again. */
    @Test
    fun anUnreadableFirstPhotoNeedsASharperOne() {
        assertTrue(SharpestOfBurst.needsSharper(null))
        assertTrue(SharpestOfBurst.needsSharper(PageQuality.BLUR_LIMIT - 1.0))
        assertFalse(SharpestOfBurst.needsSharper(PageQuality.BLUR_LIMIT))
        // And an unreadable first photo loses to any extra one that could be read.
        assertEquals(1, SharpestOfBurst.sharpest(listOf(null, 10.0)))
    }

    // ---------------------------------------------------------------- a photo the camera never answers

    private val photo = File.createTempFile("shot", ".jpg").apply { deleteOnExit() }

    @Test
    fun aShotThatNeverAnswersEndsAtTheLimitEvenWhenNotCancellable() = runTest {
        var result: ImageCaptureException? = null
        launch(NonCancellable) { result = awaitShot(photo) { } }
        advanceTimeBy(SHOT_TIMEOUT_MS)
        assertNull("not before the limit", result)
        runCurrent()
        assertTrue(result is ShotTimedOut)
    }

    @Test
    fun anAnswerJustBeforeTheLimitCounts() = runTest {
        assertNull(awaitShot(photo) { answer -> launch { delay(SHOT_TIMEOUT_MS - 1); answer(null) } })
        assertTrue("a saved photo stays", photo.exists())
        val error = ImageCaptureException(ImageCapture.ERROR_FILE_IO, "full", null)
        assertSame(error, awaitShot(photo) { answer -> answer(error) })
    }

    @Test
    fun anAnswerAfterTheLimitIsIgnoredAndItsFileDeleted() = runTest {
        lateinit var late: (ImageCaptureException?) -> Unit
        assertTrue(awaitShot(photo) { late = it } is ShotTimedOut)
        photo.writeText("late")
        late(null)
        assertFalse(photo.exists())
        late(ImageCaptureException(ImageCapture.ERROR_CAMERA_CLOSED, "aborted", null))
    }
}
