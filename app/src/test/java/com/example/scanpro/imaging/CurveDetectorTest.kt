package com.example.scanpro.imaging

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/**
 * T78: a page's bend read from its text lines. The full scenes (book pages, a receipt, a curled corner, flat pages in
 * perspective) are in `scripts/scan-bench`, mode `t78`; these lock the behaviour in the app's own build.
 */
class CurveDetectorTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 1000
    private val h = 1300
    private val pad = 80

    /** A page of text lines on a dark desk, its rows bent by [top] and [bottom] pixels at the middle (parabola). */
    private fun page(top: Double = 0.0, bottom: Double = 0.0, text: Boolean = true): Mat {
        val flat = Mat(h, w, CvType.CV_8UC1, Scalar(70.0))
        Imgproc.rectangle(flat, Point(0.0, pad.toDouble()), Point(w - 1.0, h - pad - 1.0), Scalar(235.0), -1)
        if (text) {
            var y = pad + 90.0
            var row = 0
            while (y < h - pad - 90) {
                var x = 90.0
                var word = 0
                while (x < w - 90) {
                    val len = 25.0 + (row * 31 + word * 47) % 60
                    Imgproc.rectangle(flat, Point(x, y), Point(minOf(x + len, w - 90.0), y + 11), Scalar(40.0), -1)
                    x += len + 12; word++
                }
                y += 32; row++
            }
        }
        if (top == 0.0 && bottom == 0.0) return flat
        val xs = FloatArray(w * h); val ys = FloatArray(w * h)
        val pageH = (h - 2 * pad - 1).toDouble()
        for (yy in 0 until h) for (x in 0 until w) {
            val u = x / (w - 1.0); val v = ((yy - pad) / pageH).coerceIn(0.0, 1.0)
            xs[yy * w + x] = x.toFloat()
            ys[yy * w + x] = (yy - ((1 - v) * top + v * bottom) * 4 * u * (1 - u)).toFloat()
        }
        val mapX = Mat(h, w, CvType.CV_32FC1).also { it.put(0, 0, xs) }
        val mapY = Mat(h, w, CvType.CV_32FC1).also { it.put(0, 0, ys) }
        val out = Mat()
        Imgproc.remap(flat, out, mapX, mapY, Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(70.0))
        listOf(flat, mapX, mapY).forEach { it.release() }
        return out
    }

    private val corners = arrayOf(
        CurvedPage.Pt(0f, pad.toFloat()), CurvedPage.Pt(w - 1f, pad.toFloat()),
        CurvedPage.Pt(w - 1f, (h - pad - 1).toFloat()), CurvedPage.Pt(0f, (h - pad - 1).toFloat())
    )

    @Test
    fun aFlatPageIsFlatAndLeftAlone() {
        val m = page()
        val found = CurveDetector.detect(m, corners)
        assertEquals(CurveDetector.Verdict.FLAT, found.verdict)
        assertTrue("lines ${found.lines}", found.lines >= CurveDetector.MIN_LINES)
        // The app's proposal returns nothing for it, so the outline stays exactly as it was.
        assertNull(ImageProcessor.withTextCurve(m, quadOf()))
        m.release()
    }

    @Test
    fun aBentPageIsFoundWithItsBends() {
        val pageH = h - 2 * pad - 1.0
        val m = page(top = -36.0, bottom = -22.0)
        val found = CurveDetector.detect(m, corners)
        assertEquals(CurveDetector.Verdict.CURVED, found.verdict)
        assertEquals(-36.0 / pageH, found.topBend.toDouble(), 0.003)
        assertEquals(-22.0 / pageH, found.bottomBend.toDouble(), 0.003)
        assertEquals(-36.0, found.topBow.y.toDouble(), 4.0)
        assertEquals(-22.0, found.bottomBow.y.toDouble(), 4.0)
        m.release()
    }

    @Test
    fun flatteningStraightensTheLines() {
        val m = page(top = 30.0, bottom = 30.0)
        val found = CurveDetector.detect(m, corners)
        val zero = CurvedPage.Pt(0f, 0f)
        val before = CurveDetector.flatten(m, corners, zero, zero)
        val after = CurveDetector.flatten(m, corners, found.topBow, found.bottomBow)
        val sb = CurveDetector.straightness(before)!!
        val sa = CurveDetector.straightness(after)!!
        assertTrue("straightness $sb → $sa", sa < sb * 0.3)
        listOf(m, before, after).forEach { it.release() }
    }

    @Test
    fun theProposalBendsTheOutlineInPhotoCoordinates() {
        val m = page(top = -36.0, bottom = -22.0)
        val proposed = ImageProcessor.withTextCurve(m, quadOf())!!
        assertTrue(proposed.isCurved)
        assertEquals(-36f / h, proposed.topBow!!.y, 4f / h)
        assertEquals(-22f / h, proposed.bottomBow!!.y, 4f / h)
        assertEquals(0f, proposed.topBow!!.x, 0.005f)
        m.release()
    }

    @Test
    fun aPageWithoutTextSaysNothing() {
        val m = page(text = false)
        assertEquals(CurveDetector.Verdict.UNKNOWN, CurveDetector.detect(m, corners).verdict)
        m.release()
    }

    @Test
    fun aParabolaIsFittedExactly() {
        val us = (0..50).map { it / 50.0 }
        val (c, residual) = CurveDetector.fitParabola(us, us.map { 5 + 3 * it - 8 * it * it })!!
        assertEquals(-8.0, c, 1e-6)
        assertEquals(0.0, residual, 1e-6)
    }

    private fun quadOf() = CropQuad(
        NormalizedPoint(0f, pad.toFloat() / h), NormalizedPoint((w - 1f) / w, pad.toFloat() / h),
        NormalizedPoint((w - 1f) / w, (h - pad - 1f) / h), NormalizedPoint(0f, (h - pad - 1f) / h)
    )
}
