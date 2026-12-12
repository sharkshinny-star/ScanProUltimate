package com.example.scanpro.imaging

import com.example.scanpro.scanner.ui.REVIEW_PREVIEW_MAX_SIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** T52b: the Crop view's filtered photo is no larger than the review's other previews, and keeps the photo's shape. */
class CropViewPreviewSizeTest {
    @Test
    fun cropViewUsesTheReviewPreviewSize() {
        assertEquals(REVIEW_PREVIEW_MAX_SIDE, ImageProcessor.CROP_VIEW_MAX_SIDE)
    }

    @Test
    fun theReviewDecodeIsScaledToTheCap() {
        // The review decodes at 1,800 px on the long side.
        assertEquals(1280 to 960, ImageProcessor.fitWithin(1800, 1350, ImageProcessor.CROP_VIEW_MAX_SIDE))
        assertEquals(720 to 1280, ImageProcessor.fitWithin(1013, 1800, ImageProcessor.CROP_VIEW_MAX_SIDE))
    }

    @Test
    fun theShapeIsKeptSoTheOutlineStillLinesUp() {
        for ((w, h) in listOf(1800 to 1350, 1350 to 1800, 1800 to 811, 4000 to 3000, 1799 to 1013, 1800 to 37)) {
            val (sw, sh) = ImageProcessor.fitWithin(w, h, 1280)
            assertEquals(1280, maxOf(sw, sh))
            // Within one pixel of the exact shape, so a corner moves less than one shown pixel.
            assertTrue("$w×$h → $sw×$sh", abs(sw - w * 1280.0 / maxOf(w, h)) <= 1.0 && abs(sh - h * 1280.0 / maxOf(w, h)) <= 1.0)
        }
    }

    @Test
    fun smallPhotosAreNotScaledUp() {
        assertEquals(900 to 600, ImageProcessor.fitWithin(900, 600, 1280))
        assertEquals(1280 to 700, ImageProcessor.fitWithin(1280, 700, 1280))
    }
}
