package com.example.scanpro.scanner

import androidx.camera.core.CameraState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F308: the scanner steps down to a setup the phone's camera can run instead of staying dark. */
class CameraSetupTest {

    @Test
    fun `with HD on, the photo size goes first, then the third stream`() {
        assertEquals(CameraSetup.STANDARD_PHOTO, CameraSetup.FULL.next(hdCapture = true))
        assertEquals(CameraSetup.TWO_STREAMS, CameraSetup.STANDARD_PHOTO.next(hdCapture = true))
        assertNull(CameraSetup.TWO_STREAMS.next(hdCapture = true))
    }

    @Test
    fun `with HD off, a step that would change nothing is skipped`() {
        assertEquals(CameraSetup.TWO_STREAMS, CameraSetup.FULL.next(hdCapture = false))
        assertNull(CameraSetup.TWO_STREAMS.next(hdCapture = false))
    }

    @Test
    fun `only the full setup asks for high-resolution photos, and only two streams drops one`() {
        assertTrue(CameraSetup.FULL.highResolution)
        assertFalse(CameraSetup.STANDARD_PHOTO.highResolution)
        assertTrue(CameraSetup.TWO_STREAMS.highResolution)
        assertTrue(CameraSetup.FULL.allStreams)
        assertTrue(CameraSetup.STANDARD_PHOTO.allStreams)
        assertFalse(CameraSetup.TWO_STREAMS.allStreams)
    }

    @Test
    fun `only stream failures step down, not a camera that is busy or disabled`() {
        assertTrue(CameraSetup.canStepDownFrom(CameraState.ERROR_STREAM_CONFIG))
        assertFalse(CameraSetup.canStepDownFrom(CameraState.ERROR_CAMERA_IN_USE))
        assertFalse(CameraSetup.canStepDownFrom(CameraState.ERROR_MAX_CAMERAS_IN_USE))
        assertFalse(CameraSetup.canStepDownFrom(CameraState.ERROR_CAMERA_DISABLED))
        assertFalse(CameraSetup.canStepDownFrom(CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED))
        // CameraX throws IllegalArgumentException when no stream combination fits; a closed lifecycle is not a reason.
        assertTrue(CameraSetup.canStepDownFrom(IllegalArgumentException("No supported surface combination")))
        assertFalse(CameraSetup.canStepDownFrom(IllegalStateException("Lifecycle destroyed")))
    }

    @Test
    fun `HD cannot be toggled while a shot or its processing is in flight (hd-oem-4)`() {
        assertTrue(CameraSetup.hdToggleAllowed(capturing = false, processing = false))
        assertFalse(CameraSetup.hdToggleAllowed(capturing = true, processing = false))
        assertFalse(CameraSetup.hdToggleAllowed(capturing = false, processing = true))
        assertFalse(CameraSetup.hdToggleAllowed(capturing = true, processing = true))
    }

    private fun pauseMs(model: String, sinceReleaseMs: Long, sdk: Int = 36, hardware: String = "qcom", manufacturer: String = "samsung"): Long {
        CameraReopen.onReleased(nowMs = 10_000)
        return CameraReopen.pauseMs(CameraReopen.needsFullClose(manufacturer, sdk, hardware, model), nowMs = 10_000 + sinceReleaseMs)
    }

    @Test
    fun `a Snapdragon Galaxy S22 to S24 on Android 16 waits for the camera to close (oem-camera-2)`() {
        for (model in listOf("SM-S921U1", "SM-S918B", "SM-S908U", "sm-s901e")) {
            assertEquals(model, 1_500L, pauseMs(model, 0))
            assertEquals(model, 500L, pauseMs(model, 1_000))
            assertEquals(model, 0L, pauseMs(model, 1_500))
            assertEquals(model, 0L, pauseMs(model, 60_000))
        }
        assertEquals(1_500L, pauseMs("SM-S921U1", 0, sdk = 37, hardware = "QCOM", manufacturer = "Samsung"))
    }

    @Test
    fun `other phones never wait for the camera to close (oem-camera-2)`() {
        assertEquals(0L, pauseMs("SM-S921U1", 0, sdk = 35))
        assertEquals(0L, pauseMs("SM-S921B", 0, hardware = "s5e9945"))
        assertEquals(0L, pauseMs("SM-S931U", 0))
        assertEquals(0L, pauseMs("Pixel 9", 0, hardware = "tokay", manufacturer = "Google"))
        assertFalse(CameraReopen.needsFullClose(null, 36, null, null))
    }

    @Test
    fun `the first binding does not wait (oem-camera-2)`() {
        CameraReopen.resetForTest()
        assertEquals(0L, CameraReopen.pauseMs(needsFullClose = true, nowMs = 10_000))
    }
}
