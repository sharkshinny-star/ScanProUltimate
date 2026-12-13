package com.example.scanpro.imaging

import com.example.scanpro.data.eraserAnnotation
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** R147 "Erase marks": the fill under a painted mask and the stored eraser step (strokes as page fractions, clamped brush). */
class EraseMarksTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 600
    private val h = 800

    private fun paper() = Mat(h, w, CvType.CV_8UC3, Scalar(244.0, 242.0, 236.0))

    private fun disc(radius: Int, cx: Int = 300, cy: Int = 400): Mat {
        val m = Mat.zeros(h, w, CvType.CV_8UC1)
        Imgproc.circle(m, Point(cx.toDouble(), cy.toDouble()), radius, Scalar(255.0), -1)
        return m
    }

    private fun stats(m: Mat, rect: Rect): Pair<Double, Double> {
        val g = Mat(); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
        val sub = g.submat(rect); val mean = MatOfDouble(); val sd = MatOfDouble()
        Core.meanStdDev(sub, mean, sd)
        val r = mean.toArray()[0] to sd.toArray()[0]
        sub.release(); g.release(); mean.release(); sd.release(); return r
    }

    @Test
    fun aDarkBlotchOnPaperIsFilledWithFlatPaper() {
        val page = paper()
        Imgproc.circle(page, Point(300.0, 400.0), 40, Scalar(70.0, 55.0, 45.0), -1)
        // Thin print elsewhere so the surround is not blank.
        for (y in 100 until 140) for (x in 60 until 540) if (x % 6 < 2) page.put(y, x, byteArrayOf(40, 40, 44))
        val mask = disc(50)
        val out = Mat()
        val usedPaperFill = MatFilters.fillMarks(page, mask, 12.0, out)
        val area = Rect(240, 340, 120, 120)
        val before = stats(page, area)
        val after = stats(out, area)
        val paperL = stats(paper(), area).first
        assertTrue(usedPaperFill)
        assertTrue("blotch was dark: ${before.first}", before.first < paperL - 15)
        assertEquals("mean matches the paper", paperL, after.first, 2.0)
        assertTrue("stddev ${after.second} should be flat", after.second < 2.5)
        // Pixels outside the mask are untouched (feather aside, well beyond it).
        val far = Rect(0, 0, 200, 90)
        assertEquals(stats(page, far).first, stats(out, far).first, 0.01)
    }

    @Test
    fun aMarkOnAPhotoSurroundKeepsInpainting() {
        val page = Mat(h, w, CvType.CV_8UC3, Scalar(60.0, 70.0, 80.0))
        Imgproc.circle(page, Point(300.0, 400.0), 30, Scalar(250.0, 250.0, 250.0), -1)
        val out = Mat()
        assertFalse(MatFilters.fillMarks(page, disc(40), 10.0, out))
        val after = stats(out, Rect(280, 380, 40, 40))
        assertEquals(stats(page, Rect(100, 100, 40, 40)).first, after.first, 6.0)
    }

    @Test
    fun theEraserStepStoresStrokesAsFractionsOfItsBoxAndClampsTheBrush() {
        assertNull(eraserAnnotation(listOf(emptyList()), 0.03f))
        val a = eraserAnnotation(listOf(listOf(NormalizedPoint(0.4f, 0.4f), NormalizedPoint(0.6f, 0.5f))), 5f)!!
        assertEquals(AnnotationType.ERASE, a.type)
        assertEquals(0.2f, a.brushSize, 0f)
        val tiny = eraserAnnotation(listOf(listOf(NormalizedPoint(0.5f, 0.5f))), 0f)!!
        assertEquals(0.005f, tiny.brushSize, 0f)
        a.strokes.flatten().forEach { assertTrue(it.x in 0f..1f && it.y in 0f..1f) }
        // Mapping back through the box returns the painted points.
        val p = a.strokes[0][1]
        assertEquals(0.6f, a.x + p.x * a.width, 1e-4f)
        assertEquals(0.5f, a.y + p.y * a.height, 1e-4f)
    }
}
