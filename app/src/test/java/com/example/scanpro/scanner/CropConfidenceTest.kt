package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T107 (F420): a confident outline is the crop as before; a usable but unsure one keeps the frame and is flagged. */
class CropConfidenceTest {
    private val page = CropQuad(
        NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.9f, 0.9f), NormalizedPoint(0.1f, 0.9f)
    )

    private fun detection(confidence: Float, quad: CropQuad? = page) =
        DocumentDetection(quad, confidence, 500.0, 160.0, 900, 1200, Guidance.READY)

    @Test fun confidentOutlineIsTheCrop() {
        val d = CropConfidence.decide(detection(0.7f), DocumentDetection.MIN_PAGE_AREA)
        assertEquals(page, d.quad)
        assertFalse(d.uncertain)
    }

    @Test fun exactlyAtTheFloorIsStillConfident() {
        assertFalse(CropConfidence.decide(detection(CropConfidence.CONFIDENT), DocumentDetection.MIN_PAGE_AREA).uncertain)
    }

    @Test fun usableButUnsureKeepsFullFrameAndIsFlagged() {
        val d = CropConfidence.decide(detection(0.40f), DocumentDetection.MIN_PAGE_AREA)
        assertEquals(CropQuad.DEFAULT, d.quad)
        assertTrue(d.uncertain)
    }

    @Test fun unusableOutlineOrNoneStaysFullFrameWithoutTheEdgesFlag() {
        // Below the usable floor, and no detection at all: the review already flags these through the identity crop.
        assertFalse(CropConfidence.decide(detection(0.2f), DocumentDetection.MIN_PAGE_AREA).uncertain)
        assertFalse(CropConfidence.decide(detection(0.9f, quad = null), DocumentDetection.MIN_PAGE_AREA).uncertain)
        assertEquals(CropQuad.DEFAULT, CropConfidence.decide(null, DocumentDetection.MIN_PAGE_AREA).quad)
    }

    @Test fun anUnsurePageSendsFastSaveToReview() {
        assertTrue(FastSave.needsReview(CropQuad.DEFAULT, setOf(PageIssue.CHECK_EDGES)))
    }
}
