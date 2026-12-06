package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSizesTest {
    @Test
    fun `a 12 MP camera like the CPH2569 gets no HD button`() {
        // The JPEG sizes that phone's main camera lists, largest first.
        val sizes = listOf(4096 to 3072, 4096 to 2304, 3840 to 2160, 3456 to 2592, 3280 to 2464, 1920 to 1080)
        assertFalse(CaptureSizes.offersHd(sizes))
    }

    @Test
    fun `a 50 MP camera that exposes its full size gets HD`() {
        assertTrue(CaptureSizes.offersHd(listOf(4080 to 3060, 8160 to 6120)))
    }

    @Test
    fun `a large photo of another shape does not count`() {
        // 16:9 at 24 MP: the scanner shoots 4:3, so this would never be used.
        assertFalse(CaptureSizes.offersHd(listOf(4096 to 3072, 6528 to 3672)))
    }

    @Test
    fun `no sizes known means no HD`() {
        assertFalse(CaptureSizes.offersHd(emptyList()))
    }

    // R191: the HD switch is always offered, whatever JPEG sizes or fallback setup the camera reports.
    private val twelveMp = listOf(4096 to 3072, 4096 to 2304, 3840 to 2160, 3456 to 2592, 1920 to 1080)
    private val fiftyMp = listOf(4096 to 3072, 4096 to 2304, 8192 to 6144)

    @Test
    fun `hd switch is always offered regardless of reported size list`() {
        assertTrue(CaptureSizes.hdOffer(twelveMp))
        assertTrue(CaptureSizes.hdOffer(fiftyMp))
        assertTrue("sizes unreadable: keep the switch", CaptureSizes.hdOffer(emptyList()))
    }

    @Test
    fun `a fallback setup keeps the switch and can try hd again`() {
        // The offer ignores the setup; the setups that may ask for HD are the full one and the photo-only two streams.
        assertTrue(CaptureSizes.hdOffer(fiftyMp))
        assertTrue(CameraSetup.TWO_STREAMS.highResolution)
        assertFalse(CameraSetup.STANDARD_PHOTO.highResolution)
        // A refusal in the smallest setup switches HD off instead of showing the error.
        val recovery = CameraErrorRecovery()
        val stream = androidx.camera.core.CameraState.ERROR_STREAM_CONFIG
        recovery.onStateError(CameraSetup.TWO_STREAMS, hdCapture = true, errorCode = stream)
        assertEquals(CameraErrorRecovery.Step.DropHd, recovery.onStateError(CameraSetup.TWO_STREAMS, hdCapture = true, errorCode = stream))
    }

    @Test
    fun `the device log line lists the largest sizes`() {
        assertEquals("8192x6144, 4096x3072, 4096x2304, 3456x2592, 3840x2160, 1920x1080", CaptureSizes.describe(fiftyMp + twelveMp))
        assertEquals("none", CaptureSizes.describe(emptyList()))
    }
}
