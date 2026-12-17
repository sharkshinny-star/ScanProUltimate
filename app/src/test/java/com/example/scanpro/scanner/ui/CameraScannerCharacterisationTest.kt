package com.example.scanpro.scanner.ui

import com.example.scanpro.R
import com.example.scanpro.imaging.BookSpread
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.cameraMode
import com.example.scanpro.scanner.CameraSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C3 (2026-12-12): characterisation tests written against the camera screen before its UI state moves into a state
 * holder. They pin the rules the screen's state follows today, so the move can be checked against them: the names
 * saved in scanner_prefs and in the saved instance state, the mode the screen opens in, the page limit, the shutter
 * and review gates, the HD switch gate, the flash cycle and the book order swap.
 */
class CameraScannerCharacterisationTest {

    @Test
    fun `saved enum names do not change (scanner_prefs and the saved state store them by name)`() {
        // "flash", "id_kind" and the saved mode are read back with valueOf / a name match: a rename loses the choice.
        assertEquals(listOf("OFF", "AUTO", "ON", "TORCH"), FlashMode.entries.map { it.name })
        assertEquals(listOf("ONE_SIDE", "BOTH_SIDES", "PASSPORT"), IdCardKind.entries.map { it.name })
        assertEquals(
            listOf("DOCUMENT", "RECEIPT", "WHITEBOARD", "ID_CARD", "BOOK", "TEXT"),
            ScanMode.entries.map { it.name }
        )
    }

    @Test
    fun `the screen opens in the mode it was asked for, older modes opening Document`() {
        fun opening(initialMode: String): ScanMode =
            ScanMode.entries.firstOrNull { it.name == initialMode }?.cameraMode ?: ScanMode.DOCUMENT
        assertEquals(ScanMode.DOCUMENT, opening(""))
        assertEquals(ScanMode.DOCUMENT, opening("QR"))
        assertEquals(ScanMode.ID_CARD, opening("ID_CARD"))
        assertEquals(ScanMode.BOOK, opening("BOOK"))
        assertEquals(ScanMode.TEXT, opening("TEXT"))
        assertEquals(ScanMode.DOCUMENT, opening("RECEIPT"))
        assertEquals(ScanMode.DOCUMENT, opening("WHITEBOARD"))
    }

    @Test
    fun `detect mode defaults to Auto on a new install, Manual on an update, and keeps a valid saved choice`() {
        val known = listOf("AUTO", "MANUAL", "NO_DETECT")
        assertEquals("AUTO", initialDetectMode(null, freshInstall = true, known = known))
        assertEquals("MANUAL", initialDetectMode(null, freshInstall = false, known = known))
        assertEquals("AUTO", initialDetectMode("AUTO", freshInstall = false, known = known))
        assertEquals("NO_DETECT", initialDetectMode("NO_DETECT", freshInstall = true, known = known))
        assertEquals("MANUAL", initialDetectMode("SMART", freshInstall = false, known = known))
    }

    @Test
    fun `auto guidance line only while Auto holds a page`() {
        assertNull(autoGuidanceRes(found = false, autoCaptureActive = true, firstTimeHint = true))
        assertNull(autoGuidanceRes(found = true, autoCaptureActive = false, firstTimeHint = true))
        assertEquals(R.string.scan_guidance_auto_first, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = true))
        assertEquals(R.string.scan_guidance_hold_capturing, autoGuidanceRes(found = true, autoCaptureActive = true, firstTimeHint = false))
    }

    @Test
    fun `shutter takes a page only when bound, not in QR, not mid-shot and below the limit unless retaking`() {
        assertTrue(shutterEnabled(barcodeMode = false, capturing = false, retaking = false, pageCount = 0, pageLimit = 100, imageCaptureBound = true))
        assertFalse(shutterEnabled(barcodeMode = false, capturing = false, retaking = false, pageCount = 0, pageLimit = 100, imageCaptureBound = false))
        assertFalse(shutterEnabled(barcodeMode = true, capturing = false, retaking = false, pageCount = 0, pageLimit = 100, imageCaptureBound = true))
        assertFalse(shutterEnabled(barcodeMode = false, capturing = true, retaking = false, pageCount = 0, pageLimit = 100, imageCaptureBound = true))
        // An ID card with both sides stops at two; a retake of a saved page stops at one.
        assertFalse(shutterEnabled(barcodeMode = false, capturing = false, retaking = false, pageCount = 2, pageLimit = 2, imageCaptureBound = true))
        assertTrue(shutterEnabled(barcodeMode = false, capturing = false, retaking = true, pageCount = 2, pageLimit = 2, imageCaptureBound = true))
    }

    @Test
    fun `review opens only between shots and HD switches only when idle`() {
        assertTrue(canOpenReview(capturing = false))
        assertFalse(canOpenReview(capturing = true))
        assertTrue(CameraSetup.hdToggleAllowed(capturing = false, processing = false))
        assertFalse(CameraSetup.hdToggleAllowed(capturing = true, processing = false))
        assertFalse(CameraSetup.hdToggleAllowed(capturing = false, processing = true))
    }

    @Test
    fun `HD is on unless switched off`() {
        assertTrue(initialHdCapture(null))
        assertFalse(initialHdCapture(false))
    }

    @Test
    fun `the torch is lit only in Torch on a camera with a flash`() {
        assertTrue(FlashSupport.effectiveTorch(FlashMode.TORCH, hasFlash = true))
        assertFalse(FlashSupport.effectiveTorch(FlashMode.TORCH, hasFlash = false))
        assertFalse(FlashSupport.effectiveTorch(FlashMode.ON, hasFlash = true))
    }

    @Test
    fun `book order swap turns A then B into B then A and leaves one page alone`() {
        assertEquals(2, BookSpread.swapped(1))
        assertEquals(1, BookSpread.swapped(2))
        assertEquals(0, BookSpread.swapped(0))
        assertTrue(BookSpread.leftFirst(1))
        assertFalse(BookSpread.leftFirst(2))
    }
}
