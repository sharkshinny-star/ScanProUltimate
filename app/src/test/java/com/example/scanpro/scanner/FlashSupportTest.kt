package com.example.scanpro.scanner

import androidx.camera.core.ImageCapture
import com.example.scanpro.R
import com.example.scanpro.scanner.ui.FlashMode
import com.example.scanpro.scanner.ui.FlashSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * flash-1: on a camera with no flash unit (front-only tablets, some phones) Torch gave no light, yet the screen treated
 * the page as lit, so the dark-room exposure boost stopped and the preview got darker.
 */
class FlashSupportTest {
    @Test
    fun withAFlashUnitNothingChanges() {
        assertTrue(FlashSupport.effectiveTorch(FlashMode.TORCH, hasFlash = true))
        assertFalse(FlashSupport.effectiveTorch(FlashMode.ON, hasFlash = true))
        assertEquals(ImageCapture.FLASH_MODE_AUTO, FlashSupport.captureFlashMode(FlashMode.AUTO, true))
        assertEquals(ImageCapture.FLASH_MODE_ON, FlashSupport.captureFlashMode(FlashMode.ON, true))
        assertEquals(ImageCapture.FLASH_MODE_OFF, FlashSupport.captureFlashMode(FlashMode.TORCH, true))
        assertEquals(ImageCapture.FLASH_MODE_OFF, FlashSupport.captureFlashMode(FlashMode.OFF, true))
        val cycle = generateSequence(FlashMode.OFF) { FlashSupport.next(it, true) }.take(5).toList()
        assertEquals(listOf(FlashMode.OFF, FlashMode.AUTO, FlashMode.ON, FlashMode.TORCH, FlashMode.OFF), cycle)
        assertEquals(R.string.scan_guidance_more_light, FlashSupport.guidanceRes(R.string.scan_guidance_more_light, true))
    }

    @Test
    fun withoutAFlashUnitNoLightIsAskedFor() {
        FlashMode.entries.forEach { mode ->
            assertFalse(FlashSupport.effectiveTorch(mode, hasFlash = false))
            assertEquals(ImageCapture.FLASH_MODE_OFF, FlashSupport.captureFlashMode(mode, false))
            assertEquals(FlashMode.OFF, FlashSupport.next(mode, false))
        }
        assertEquals(R.string.scan_guidance_more_light_no_flash, FlashSupport.guidanceRes(R.string.scan_guidance_more_light, false))
        assertEquals(R.string.scan_guidance_ready, FlashSupport.guidanceRes(R.string.scan_guidance_ready, false))
    }

    @Test
    fun torchChosenWithoutAFlashUnitStillRaisesTheExposureInADarkRoom() {
        val dark = DarkRoomExposure(1, -2, 2)
        val torchOn = FlashSupport.effectiveTorch(FlashMode.TORCH, hasFlash = false)
        var index = 0
        var t = 0L
        repeat(40) { dark.update(30.0, t, index, userSet = false, torchOn = torchOn)?.let { index = it }; t += 50 }
        assertEquals(2, index)
    }

    /** flash-3: "tap for flash" is shown only while a tap can turn the torch on. */
    @Test
    fun theDarkHintOffersATapOnlyWhenItCanHelp() {
        assertTrue(FlashSupport.darkHint(torchOn = false, hasFlash = true))
        assertFalse(FlashSupport.darkHint(torchOn = true, hasFlash = true))
        assertFalse(FlashSupport.darkHint(torchOn = false, hasFlash = false))
        val tap = "Too dark · tap for flash"
        val add = "Too dark · add more light"
        assertEquals(tap, FlashSupport.shownGuidance(tap, tap, add, torchOn = false, hasFlash = true))
        assertEquals(add, FlashSupport.shownGuidance(tap, tap, add, torchOn = true, hasFlash = true))
        assertEquals(add, FlashSupport.shownGuidance(tap, tap, add, torchOn = false, hasFlash = false))
        assertEquals("Hold steady", FlashSupport.shownGuidance("Hold steady", tap, add, torchOn = true, hasFlash = true))
    }

    /** flash-4: QR mode takes no photo, so the button goes Off to Torch and back; Auto and On show as Off there. */
    @Test
    fun qrModeTogglesOnlyBetweenOffAndTorch() {
        listOf(FlashMode.OFF, FlashMode.AUTO, FlashMode.ON).forEach {
            assertEquals(FlashMode.TORCH, FlashSupport.next(it, hasFlash = true, qrOnly = true))
        }
        assertEquals(FlashMode.OFF, FlashSupport.next(FlashMode.TORCH, hasFlash = true, qrOnly = true))
        assertEquals(FlashMode.OFF, FlashSupport.next(FlashMode.AUTO, hasFlash = false, qrOnly = true))
        assertEquals(FlashMode.OFF, FlashSupport.shown(FlashMode.AUTO, qrOnly = true))
        assertEquals(FlashMode.OFF, FlashSupport.shown(FlashMode.ON, qrOnly = true))
        assertEquals(FlashMode.TORCH, FlashSupport.shown(FlashMode.TORCH, qrOnly = true))
        FlashMode.entries.forEach { assertEquals(it, FlashSupport.shown(it, qrOnly = false)) }
        val cycle = generateSequence(FlashMode.OFF) { FlashSupport.next(it, true, qrOnly = false) }.take(5).toList()
        assertEquals(listOf(FlashMode.OFF, FlashMode.AUTO, FlashMode.ON, FlashMode.TORCH, FlashMode.OFF), cycle)
    }
}
