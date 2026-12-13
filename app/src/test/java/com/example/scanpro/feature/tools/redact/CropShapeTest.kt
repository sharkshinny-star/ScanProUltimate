package com.example.scanpro.feature.tools.redact

import com.example.scanpro.imaging.CropFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F518: Crop PDF's page shapes (A4, Letter, Legal, upright or turned) and the frame held to them while dragging. */
class CropShapeTest {
    private val a4W = 595f
    private val a4H = 842f

    /** The frame's real width over height, in points, on an A4 page. */
    private fun CropFraction.pointsRatio() = width * a4W / (height * a4H)

    @Test
    fun freeHasNoShape() {
        assertNull(CropShape.FREE.fractionRatio(false, a4W, a4H))
    }

    @Test
    fun a4OnAnA4PageIsTheWholePage() {
        val ratio = CropShape.A4.fractionRatio(false, a4W, a4H)!!
        val fitted = fitCropRatio(CropFraction(0.2f, 0.2f, 0.6f, 0.5f), ratio)
        assertEquals(0f, fitted.left, 0.01f); assertEquals(1f, fitted.right, 0.01f)
        assertEquals(0f, fitted.top, 0.01f); assertEquals(1f, fitted.bottom, 0.01f)
    }

    @Test
    fun turnedShapesFitTheWidthAndKeepTheirProportions() {
        for (shape in listOf(CropShape.A4, CropShape.LETTER, CropShape.LEGAL)) {
            val ratio = shape.fractionRatio(true, a4W, a4H)!!
            val fitted = fitCropRatio(CropFraction(0.1f, 0.6f, 0.9f, 0.9f), ratio)
            assertEquals("$shape spans the width", 1f, fitted.width, 0.001f)
            assertEquals("$shape keeps its proportions", shape.heightMm / shape.widthMm, fitted.pointsRatio(), 0.01f)
            assertTrue("$shape stays on the page", fitted.top >= 0f && fitted.bottom <= 1f)
        }
    }

    @Test
    fun draggingAnyHandleKeepsTheShapeAndTheOppositeCorner() {
        val ratio = CropShape.LETTER.fractionRatio(false, a4W, a4H)!!
        // A smaller Letter frame in the middle, so it can grow and shrink every way.
        val start = CropFraction(0.3f, 0.3f, 0.3f + 0.4f, 0.3f + 0.4f / ratio)
        val corner = dragCropLocked(start, CropHandle.BOTTOM_RIGHT, 0.1f, 0.02f, ratio, 0.05f, 0.05f)
        assertEquals(start.left, corner.left, 1e-5f); assertEquals(start.top, corner.top, 1e-5f)
        assertEquals(215.9f / 279.4f, corner.pointsRatio(), 0.01f)
        for (handle in CropHandle.entries.filter { it != CropHandle.MOVE }) {
            val dragged = dragCropLocked(start, handle, 0.05f, 0.05f, ratio, 0.05f, 0.05f)
            assertEquals("$handle keeps Letter's shape", 215.9f / 279.4f, dragged.pointsRatio(), 0.01f)
            assertTrue("$handle stays on the page", dragged.left >= 0f && dragged.top >= 0f && dragged.right <= 1f && dragged.bottom <= 1f)
        }
    }

    @Test
    fun aFrameDraggedPastThePageEdgeStopsThereWithItsShape() {
        val ratio = CropShape.A4.fractionRatio(true, a4W, a4H)!!
        val start = CropFraction(0.2f, 0.4f, 0.2f + 0.5f, 0.4f + 0.5f / ratio)
        val dragged = dragCropLocked(start, CropHandle.RIGHT, 0.9f, 0f, ratio, 0.05f, 0.05f)
        assertTrue(dragged.right <= 1f + 1e-5f)
        assertEquals(297f / 210f, dragged.pointsRatio(), 0.01f)
    }
}
