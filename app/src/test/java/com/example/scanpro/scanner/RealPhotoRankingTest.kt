package com.example.scanpro.scanner

import com.example.scanpro.data.CropQuad
import com.example.scanpro.data.NormalizedPoint
import com.example.scanpro.data.ScanMode
import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

/**
 * T97 / F411: the failure modes found on real photos (DocScanner val). A small page lying on a large lighter region
 * of the desk (a rug, a mat, a pool of light) that the frame border closes must be found as the page, not as that
 * region, and a far page found exactly is used as the crop although it covers less than [DocumentDetection.MIN_PAGE_AREA].
 */
class RealPhotoRankingTest {
    @Before
    fun setUp() {
        NativeOpenCv.require()
    }

    private val page = listOf(Point(520.0, 470.0), Point(760.0, 490.0), Point(745.0, 800.0), Point(500.0, 785.0))

    /** A dark floor, a mid-grey rug over its right part (its left side a slanted line, closed by the frame), a small page on the rug. */
    private fun farPageOnRug(): Mat {
        val m = Mat(1200, 900, CvType.CV_8UC1, Scalar(40.0))
        val rug = MatOfPoint(Point(260.0, 0.0), Point(899.0, 0.0), Point(899.0, 1199.0), Point(120.0, 1199.0))
        Imgproc.fillConvexPoly(m, rug, Scalar(120.0)); rug.release()
        val sheet = MatOfPoint(*page.toTypedArray())
        Imgproc.fillConvexPoly(m, sheet, Scalar(225.0)); sheet.release()
        var y = 520.0
        while (y < 760.0) { Imgproc.line(m, Point(540.0, y), Point(720.0, y + 10), Scalar(110.0), 2); y += 22.0 }
        return m
    }

    private fun cornerErrorPct(quad: CropQuad, w: Int, h: Int): Double {
        val found = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        return page.indices.sumOf { i -> hypot(found[i].x * w - page[i].x, found[i].y * h - page[i].y) } / 4 / hypot(w.toDouble(), h.toDouble()) * 100
    }

    @Test
    fun aSmallPageOnALargerLighterRegionIsThePage() {
        val scene = farPageOnRug()
        try {
            val det = DocumentEdgeDetector.detect(scene, mode = ScanMode.DOCUMENT)
            val quad = det.quad
            assertNotNull(quad)
            val err = cornerErrorPct(quad!!, scene.cols(), scene.rows())
            assertTrue("the page, not the rug (corner error $err %)", err < 2.0)
            assertTrue("a far page (area ${det.areaRatio}) found exactly is the crop", det.areaRatio < DocumentDetection.MIN_PAGE_AREA)
            assertTrue(det.clearPageOutline)
            assertTrue(det.isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        } finally {
            scene.release()
        }
    }

    private fun detection(area: Float, clear: Boolean): DocumentDetection {
        val s = kotlin.math.sqrt(area)
        val quad = CropQuad(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.1f + s, 0.1f), NormalizedPoint(0.1f + s, 0.1f + s), NormalizedPoint(0.1f, 0.1f + s))
        return DocumentDetection(quad, 0.5f, 500.0, 150.0, 900, 1200, Guidance.MOVE_CLOSER, clearPageOutline = clear)
    }

    @Test
    fun onlyAClearPageOutlineGoesBelowTheAreaFloor() {
        assertFalse(detection(0.08f, clear = false).isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        assertTrue(detection(0.08f, clear = true).isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        assertFalse("never below the far-page floor", detection(0.03f, clear = true).isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        assertTrue("ID-card mode's floor (0) is not raised", detection(0.03f, clear = false).isUsableOutline(0f))
    }
}
