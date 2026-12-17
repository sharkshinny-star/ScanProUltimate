package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.ui.DetectMode
import com.example.scanpro.scanner.ui.IdCardKind
import com.example.scanpro.scanner.ui.doneEnabledInIdMode
import com.example.scanpro.scanner.ui.hintPillShown
import com.example.scanpro.scanner.ui.idCardCrop
import com.example.scanpro.scanner.ui.modeHint
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ID card mode's auto-capture: it fires with the same steadiness gate as Document mode, but only once the card or page
 * outline fits the guide. Pure logic (no Android, no OpenCV), frame by frame at 10 frames a second.
 */
class IdCardAutoCaptureTest {
    private val spec = IdGuideSpec(viewWidth = 1080f, viewHeight = 2000f, density = 2.625f, heightRatio = IdCardKind.ONE_SIDE.heightRatio, aboveShare = 0f)
    private val frameW = 1440
    private val frameH = 1920

    /** The guide in the frame's 0..1 coordinates, the same crop the capture keeps. */
    private val guide: CropQuad = idCardCrop(1080f, 2000f, frameW, frameH, 2.625f, IdCardKind.ONE_SIDE.heightRatio)!!

    private fun quadInside(shrink: Float): CropQuad {
        val w = guide.topRight.x - guide.topLeft.x
        val h = guide.bottomLeft.y - guide.topLeft.y
        val dx = w * shrink / 2f
        val dy = h * shrink / 2f
        return CropQuad(
            NormalizedPoint(guide.topLeft.x + dx, guide.topLeft.y + dy), NormalizedPoint(guide.topRight.x - dx, guide.topLeft.y + dy),
            NormalizedPoint(guide.topRight.x - dx, guide.bottomLeft.y - dy), NormalizedPoint(guide.topLeft.x + dx, guide.bottomLeft.y - dy)
        )
    }

    @Test fun anOutlineInsideTheGuideFits() {
        assertTrue(idGuideAllowsCapture(ScanMode.ID_CARD, spec, frameW, frameH, quadInside(0.05f)))
    }

    @Test fun aTinyOutlineOrOneFarOutsideTheGuideDoesNotFit() {
        assertFalse("a patch of print, far smaller than the guide", idGuideAllowsCapture(ScanMode.ID_CARD, spec, frameW, frameH, quadInside(0.8f)))
        val wholeFrame = CropQuad(NormalizedPoint(0.01f, 0.01f), NormalizedPoint(0.99f, 0.01f), NormalizedPoint(0.99f, 0.99f), NormalizedPoint(0.01f, 0.99f))
        assertFalse("the desk round the card", idGuideAllowsCapture(ScanMode.ID_CARD, spec, frameW, frameH, wholeFrame))
    }

    @Test fun withoutAnOutlineAGuideOrAMeasuredViewNothingFitsInIdMode() {
        assertFalse(idGuideAllowsCapture(ScanMode.ID_CARD, spec, frameW, frameH, null))
        assertFalse(idGuideAllowsCapture(ScanMode.ID_CARD, null, frameW, frameH, quadInside(0.05f)))
        assertFalse(idGuideAllowsCapture(ScanMode.ID_CARD, spec.copy(viewWidth = 0f), frameW, frameH, quadInside(0.05f)))
    }

    @Test fun otherModesNeedNoGuide() {
        assertTrue(idGuideAllowsCapture(ScanMode.DOCUMENT, null, frameW, frameH, null))
        assertTrue(idGuideAllowsCapture(ScanMode.BOOK, spec, frameW, frameH, quadInside(0.8f)))
    }

    // The gate, frame by frame: the same one Document mode uses, with the guide check in front of it.
    private class Run {
        val gate = AutoCaptureGate()
        var t = 100_000L
        var captures = 0
        fun frame(fits: Boolean, stable: Boolean = true, mode: ScanMode = ScanMode.ID_CARD) {
            t += 100
            val d = gate.onFrame(
                now = t, mode = mode, quad = CropQuad.DEFAULT, isReady = true, stable = stable, autoCaptureEnabled = true,
                signature = { FloatArray(PageSignature.SIZE * PageSignature.SIZE) { 0.5f } }, sharpEnough = { true }, fitsGuide = fits
            )
            if (d.capture) captures++
        }
    }

    @Test fun theGateFiresOnlyWhenTheOutlineFitsAndIsSteady() {
        val run = Run()
        repeat(40) { run.frame(fits = false) }
        assertEquals("steady, but not in the guide: nothing", 0, run.captures)
        repeat(5) { run.frame(fits = true, stable = false) }
        assertEquals("in the guide, but moving: nothing", 0, run.captures)
        run.frame(fits = true)
        assertEquals("in the guide and steady: one shot", 1, run.captures)
        repeat(40) { run.frame(fits = true) }
        assertEquals("a card held in place is not taken twice", 1, run.captures)
    }

    @Test fun theGuideCheckDefaultsToPassSoDocumentModeIsUnchanged() {
        val gate = AutoCaptureGate()
        val d = gate.onFrame(
            now = 1_000_000L, mode = ScanMode.DOCUMENT, quad = CropQuad.DEFAULT, isReady = true, stable = true, autoCaptureEnabled = true,
            signature = { FloatArray(PageSignature.SIZE * PageSignature.SIZE) { 0.5f } }, sharpEnough = { true }
        )
        assertTrue(d.capture)
    }

    @Test fun manualModeNeverFires() {
        val gate = AutoCaptureGate()
        repeat(30) {
            val d = gate.onFrame(
                now = 1_000_000L + it * 100L, mode = ScanMode.ID_CARD, quad = CropQuad.DEFAULT, isReady = true, stable = true,
                autoCaptureEnabled = false, signature = { null }, sharpEnough = { true }, fitsGuide = true
            )
            assertFalse(d.capture)
        }
    }

    // The small decisions the camera screen makes from these.
    @Test fun theHintPillShowsInIdModeToo() {
        assertTrue("glare and too-dark warnings reach ID card and passport scans", hintPillShown(barcodeMode = false, hasStatus = false, DetectMode.AUTO))
        assertTrue(hintPillShown(barcodeMode = false, hasStatus = false, DetectMode.MANUAL))
        assertFalse(hintPillShown(barcodeMode = true, hasStatus = false, DetectMode.AUTO))
        assertFalse(hintPillShown(barcodeMode = false, hasStatus = true, DetectMode.AUTO))
        assertFalse(hintPillShown(barcodeMode = false, hasStatus = false, DetectMode.NO_DETECT))
    }

    @Test fun theBlurryHintStaysOff() {
        assertFalse(com.example.scanpro.scanner.ui.showsLiveGuidance(Guidance.HOLD_STEADY))
    }

    @Test fun aPassportCanBeFinishedAfterAnyPageButACardWaitsForItsSides() {
        assertTrue(doneEnabledInIdMode(ScanMode.DOCUMENT, IdCardKind.BOTH_SIDES, 1, 100))
        assertFalse("one side of two", doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.BOTH_SIDES, 1, 2))
        assertTrue(doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.BOTH_SIDES, 2, 2))
        assertTrue(doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.ONE_SIDE, 1, 1))
        assertTrue("the data page alone is enough", doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.PASSPORT, 1, 4))
        assertTrue(doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.PASSPORT, 3, 4))
        assertFalse(doneEnabledInIdMode(ScanMode.ID_CARD, IdCardKind.PASSPORT, 0, 4))
    }

    @Test fun eachIdOptionHasItsOwnModeHint() {
        val hints = IdCardKind.entries.map { modeHint(ScanMode.ID_CARD, it) }
        assertEquals("one text per option", hints.size, hints.toSet().size)
        assertEquals(R.string.scan_hint_id_one_side, modeHint(ScanMode.ID_CARD, IdCardKind.ONE_SIDE))
        assertEquals(R.string.scan_hint_id_card, modeHint(ScanMode.ID_CARD, IdCardKind.BOTH_SIDES))
        assertEquals(R.string.scan_hint_id_passport, modeHint(ScanMode.ID_CARD, IdCardKind.PASSPORT))
        assertNotEquals(R.string.scan_hint_id_card, modeHint(ScanMode.DOCUMENT))
    }
}
