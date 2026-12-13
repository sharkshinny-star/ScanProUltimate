package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.ScanMode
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
import org.opencv.core.Size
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

    @Test
    fun aTablePrintedOnThePageIsNotThePage() {
        // F414 (DocScanner D26-S2): a page on a darker desk with a ruled table over its upper half; the outline is the page.
        val m = Mat(1200, 900, CvType.CV_8UC1, Scalar(70.0))
        val sheet = listOf(Point(110.0, 90.0), Point(800.0, 110.0), Point(790.0, 1110.0), Point(100.0, 1100.0))
        val poly = MatOfPoint(*sheet.toTypedArray()); Imgproc.fillConvexPoly(m, poly, Scalar(232.0)); poly.release()
        Imgproc.rectangle(m, Point(170.0, 160.0), Point(735.0, 620.0), Scalar(20.0), 5)
        Imgproc.line(m, Point(450.0, 160.0), Point(450.0, 620.0), Scalar(20.0), 4)
        Imgproc.line(m, Point(170.0, 215.0), Point(735.0, 215.0), Scalar(20.0), 4)
        lines(m, 200, 240, 420, 600); lines(m, 480, 240, 710, 600); lines(m, 170, 680, 730, 1060)
        try {
            val quad = DocumentEdgeDetector.detect(m, mode = ScanMode.DOCUMENT).quad
            assertNotNull(quad)
            val found = listOf(quad!!.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
            val err = sheet.indices.sumOf { i -> hypot(found[i].x * 900 - sheet[i].x, found[i].y * 1200 - sheet[i].y) } / 4 / hypot(900.0, 1200.0) * 100
            assertTrue("the page, not the table (corner error $err %)", err < 2.0)
        } finally { m.release() }
    }

    @Test
    fun aSmallSquareStickyNoteIsNotAFarPage() {
        // T97 review: a blank square note at 5% of the frame, edged on every side and lighter than the desk.
        val m = Mat(1200, 900, CvType.CV_8UC1, Scalar(105.0))
        Imgproc.rectangle(m, Point(330.0, 480.0), Point(565.0, 715.0), Scalar(222.0), -1)
        try {
            val det = DocumentEdgeDetector.detect(m, mode = ScanMode.DOCUMENT)
            assertFalse(det.clearPageOutline)
            assertFalse(det.isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        } finally { m.release() }
    }

    private fun quad(vararg xy: Double) = listOf(Point(xy[0], xy[1]), Point(xy[2], xy[3]), Point(xy[4], xy[5]), Point(xy[6], xy[7]))

    private fun lines(m: Mat, x0: Int, y0: Int, x1: Int, y1: Int) {
        var y = y0
        while (y < y1) { Imgproc.rectangle(m, Point(x0.toDouble(), y.toDouble()), Point(x1 - (y % 70).toDouble(), y + 5.0), Scalar(40.0), -1); y += 18 }
    }

    @Test
    fun aScreenInsideADarkBezelIsAnObject() {
        // Wood-grey desk, a tablet: a near-black bezel 22 px wide round a white screen showing lines of text.
        val m = Mat(675, 900, CvType.CV_8UC1, Scalar(130.0))
        Imgproc.rectangle(m, Point(250.0, 80.0), Point(650.0, 600.0), Scalar(12.0), -1)
        Imgproc.rectangle(m, Point(272.0, 102.0), Point(628.0, 578.0), Scalar(245.0), -1)
        lines(m, 300, 130, 600, 560)
        try {
            assertTrue(PageLikeness.screenInBezel(quad(272.0, 102.0, 628.0, 102.0, 628.0, 578.0, 272.0, 578.0), m))
            assertTrue(PageLikeness.looksLikeObject(quad(272.0, 102.0, 628.0, 102.0, 628.0, 578.0, 272.0, 578.0), m, 0))
        } finally { m.release() }
    }

    @Test
    fun aLaptopLidRoundADarkBezelIsAnObject() {
        // Dark desk, a silver lid (rim 20 px), a near-black bezel 28 px, a blank pale screen.
        val m = Mat(675, 900, CvType.CV_8UC1, Scalar(34.0))
        Imgproc.rectangle(m, Point(180.0, 120.0), Point(710.0, 490.0), Scalar(178.0), -1)
        Imgproc.rectangle(m, Point(200.0, 140.0), Point(690.0, 470.0), Scalar(34.0), -1)
        Imgproc.rectangle(m, Point(228.0, 168.0), Point(662.0, 442.0), Scalar(208.0), -1)
        try {
            assertTrue(PageLikeness.blankInsideBezel(quad(180.0, 120.0, 710.0, 120.0, 710.0, 490.0, 180.0, 490.0), m))
            assertTrue(PageLikeness.looksLikeObject(quad(180.0, 120.0, 710.0, 120.0, 710.0, 490.0, 180.0, 490.0), m, 0))
        } finally { m.release() }
    }

    @Test
    fun pagesOnDarkDesksAndPagesWithAPrintedBorderAreNotObjects() {
        // A written page on a dark desk: dark all the way out, so no bezel.
        val dark = Mat(675, 900, CvType.CV_8UC1, Scalar(30.0))
        Imgproc.rectangle(dark, Point(250.0, 80.0), Point(650.0, 600.0), Scalar(235.0), -1)
        lines(dark, 290, 120, 610, 560)
        // A written page on a grey desk with a thick printed border inset from its edge.
        val bordered = Mat(675, 900, CvType.CV_8UC1, Scalar(120.0))
        Imgproc.rectangle(bordered, Point(250.0, 80.0), Point(650.0, 600.0), Scalar(240.0), -1)
        Imgproc.rectangle(bordered, Point(266.0, 96.0), Point(634.0, 584.0), Scalar(25.0), 18)
        lines(bordered, 300, 130, 600, 550)
        val page = quad(250.0, 80.0, 650.0, 80.0, 650.0, 600.0, 250.0, 600.0)
        try {
            assertFalse(PageLikeness.looksLikeObject(page, dark, 0))
            assertFalse(PageLikeness.looksLikeObject(page, bordered, 0))
        } finally { dark.release(); bordered.release() }
    }

    @Test
    fun aPageOnADeskWhoseOnlyRealEdgeIsTheFarEdgeIsNotTheWholeDesk() {
        // F573 (SmartDoc background 04): a light desk filling the frame, with a darker floor strip beyond its far edge: the desk is
        // edged on one side only (the rest is the frame border), the page on it is written on and edged on all four.
        val m = Mat(1200, 900, CvType.CV_8UC1, Scalar(196.0))
        Imgproc.rectangle(m, Point(0.0, 0.0), Point(899.0, 90.0), Scalar(95.0), -1)
        val sheet = listOf(Point(300.0, 420.0), Point(600.0, 440.0), Point(590.0, 800.0), Point(290.0, 785.0))
        val poly = MatOfPoint(*sheet.toTypedArray()); Imgproc.fillConvexPoly(m, poly, Scalar(236.0)); poly.release()
        lines(m, 330, 470, 570, 760)
        try {
            val det = DocumentEdgeDetector.detect(m, mode = ScanMode.DOCUMENT)
            assertTrue("not the whole desk (area ${det.areaRatio})", det.quad == null || det.areaRatio < 0.5f)
        } finally { m.release() }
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

    @Test
    fun aColouredPouchWithABrightInnerPanelIsDetectedAsTheWholePouch() {
        // Reproduces a dark-teal snack pouch (top printed header + slim side/bottom margins + bright yellow/blue inner
        // nutrition panel) resting on a mixed neutral background (black bag, grey sweater, white bag, dark grey desk
        // matching the pouch's bottom brightness). Tested at live quarter-res chroma and full-res map size.
        val rgba = Mat(1200, 900, CvType.CV_8UC4, Scalar(76.0, 76.0, 70.0, 255.0)) // dark grey desk bottom
        Imgproc.rectangle(rgba, Point(0.0, 0.0), Point(900.0, 260.0), Scalar(24.0, 24.0, 26.0, 255.0), -1) // black bag top
        Imgproc.rectangle(rgba, Point(0.0, 180.0), Point(290.0, 920.0), Scalar(136.0, 138.0, 134.0, 255.0), -1) // grey sweater left
        var ky = 200
        while (ky < 900) {
            Imgproc.line(rgba, Point(20.0, ky.toDouble()), Point(270.0, ky + 18.0), Scalar(112.0, 114.0, 110.0, 255.0), 3)
            ky += 22
        }
        Imgproc.rectangle(rgba, Point(690.0, 160.0), Point(900.0, 620.0), Scalar(224.0, 224.0, 220.0, 255.0), -1) // white bag upper right

        val pouch = listOf(Point(245.0, 215.0), Point(745.0, 220.0), Point(740.0, 865.0), Point(240.0, 860.0))
        val pouchPoly = MatOfPoint(*pouch.toTypedArray())
        Imgproc.fillConvexPoly(rgba, pouchPoly, Scalar(20.0, 95.0, 85.0, 255.0)) // dark teal pouch
        pouchPoly.release()

        // Printed header lines across the top teal band ("WHAT MAKES IT NOICE? ...")
        for (row in 0 until 4) {
            Imgproc.rectangle(rgba, Point(280.0, 250.0 + row * 28), Point(705.0 - (row % 2) * 35, 262.0 + row * 28), Scalar(205.0, 232.0, 224.0, 255.0), -1)
        }
        // Bright yellow/blue inner nutrition panel inside the pouch
        Imgproc.rectangle(rgba, Point(280.0, 395.0), Point(680.0, 825.0), Scalar(190.0, 180.0, 94.0, 255.0), -1)
        Imgproc.rectangle(rgba, Point(300.0, 520.0), Point(495.0, 740.0), Scalar(180.0, 198.0, 216.0, 255.0), -1)
        Imgproc.rectangle(rgba, Point(694.0, 395.0), Point(724.0, 820.0), Scalar(175.0, 196.0, 214.0, 255.0), -1)
        var ty = 415
        while (ty < 805) {
            Imgproc.rectangle(rgba, Point(305.0, ty.toDouble()), Point(660.0 - (ty % 60), ty + 6.0), Scalar(35.0, 40.0, 38.0, 255.0), -1)
            ty += 20
        }

        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val fullChroma = DocumentEdgeDetector.chromaMap(rgba)
        val fullPlanes = DocumentEdgeDetector.colourPlanes(rgba)
        val quarterChroma = Mat()
        val quarterPlanes = Mat()
        Imgproc.resize(fullChroma, quarterChroma, Size(225.0, 300.0), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.resize(fullPlanes, quarterPlanes, Size(225.0, 300.0), 0.0, 0.0, Imgproc.INTER_AREA)
        try {
            fun check(label: String, chroma: Mat, planes: Mat) {
                val det = DocumentEdgeDetector.detect(gray, chroma, planes, mode = ScanMode.DOCUMENT)
                val q = det.quad
                assertNotNull("$label: pouch should be detected", q)
                val found = listOf(q!!.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
                val err = pouch.indices.sumOf { i ->
                    hypot(found[i].x * 900.0 - pouch[i].x, found[i].y * 1200.0 - pouch[i].y)
                } / 4.0 / hypot(900.0, 1200.0) * 100.0
                assertTrue("$label: whole pouch, not inner panel (corner error $err %)", err < 2.5)
                assertTrue("$label: pouch outline should be usable", det.isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
            }
            check("live quarter-res", quarterChroma, quarterPlanes)
            check("full map", fullChroma, fullPlanes)
        } finally {
            listOf(rgba, gray, fullChroma, fullPlanes, quarterChroma, quarterPlanes).forEach(Mat::release)
        }
    }

    @Test
    fun aSmallBrightPageOnAColouredMatDoesNotExpandOntoTheMat() {
        // Counter-case: a small white printed sheet resting cleanly aligned inside a blank green cutting mat (both inside
        // the frame); the wide uniform green margins have no printed content, so the crop stays on the white sheet.
        val rgba = Mat(1200, 900, CvType.CV_8UC4, Scalar(42.0, 42.0, 46.0, 255.0)) // dark desk
        Imgproc.rectangle(rgba, Point(120.0, 140.0), Point(780.0, 1040.0), Scalar(45.0, 118.0, 74.0, 255.0), -1) // blank green mat
        val sheet = listOf(Point(270.0, 330.0), Point(630.0, 330.0), Point(630.0, 850.0), Point(270.0, 850.0))
        Imgproc.rectangle(rgba, sheet[0], sheet[2], Scalar(242.0, 242.0, 238.0, 255.0), -1)
        var ty = 370
        while (ty < 810) {
            Imgproc.rectangle(rgba, Point(305.0, ty.toDouble()), Point(595.0 - (ty % 55), ty + 5.0), Scalar(35.0, 35.0, 40.0, 255.0), -1)
            ty += 22
        }
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val chroma = DocumentEdgeDetector.chromaMap(rgba)
        val planes = DocumentEdgeDetector.colourPlanes(rgba)
        try {
            val det = DocumentEdgeDetector.detect(gray, chroma, planes, mode = ScanMode.DOCUMENT)
            val q = det.quad
            assertNotNull(q)
            val found = listOf(q!!.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
            val err = sheet.indices.sumOf { i ->
                hypot(found[i].x * 900.0 - sheet[i].x, found[i].y * 1200.0 - sheet[i].y)
            } / 4.0 / hypot(900.0, 1200.0) * 100.0
            assertTrue("sheet, not cutting mat (corner error $err %)", err < 2.0)
        } finally {
            listOf(rgba, gray, chroma, planes).forEach(Mat::release)
        }
    }
}
