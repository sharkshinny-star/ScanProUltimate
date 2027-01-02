package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

/** The steps round the learned page finder (F1082): the picture that goes in, the outline its maps become, and what the detector does with it. */
class PageNetTest {
    @Before fun setUp() = NativeOpenCv.require()

    private fun sheet(x0: Double, y0: Double, x1: Double, y1: Double) = listOf(Point(x0, y0), Point(x1, y0), Point(x1, y1), Point(x0, y1))

    /** The maps of a network that is sure of the page [quad] (shares of a frame [width] x [height]), with [strength] on it. */
    private fun maps(quad: List<Point>, width: Int, height: Int, strength: Float = 0.97f): FloatArray {
        val side = PageNet.GRID * 8
        val f = side.toDouble() / maxOf(width, height)
        val dots = quad.map { Point(it.x * width * f, it.y * height * f) }
        val big = Mat.zeros(side, side, CvType.CV_32F); val small = Mat()
        val shape = MatOfPoint(*dots.toTypedArray())
        try {
            Imgproc.fillConvexPoly(big, shape, Scalar(strength.toDouble()))
            Imgproc.resize(big, small, org.opencv.core.Size(PageNet.GRID.toDouble(), PageNet.GRID.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            val page = FloatArray(PageNet.GRID * PageNet.GRID).also { small.get(0, 0, it) }
            return FloatArray(PageNet.OUTPUT_FLOATS) { i ->
                val x = i / PageNet.MAPS % PageNet.GRID; val y = i / PageNet.MAPS / PageNet.GRID
                when (i % PageNet.MAPS) {
                    0 -> page[i / PageNet.MAPS]
                    2 -> dots.maxOf { d -> Math.exp(-(Math.pow(d.x / 8 - 0.5 - x, 2.0) + Math.pow(d.y / 8 - 0.5 - y, 2.0)) / 3.0) }.toFloat()
                    else -> 0f
                }
            }
        } finally { big.release(); small.release(); shape.release() }
    }

    private fun assertNear(expected: List<Point>, actual: List<Point>, slack: Double) =
        expected.zip(actual).forEach { (a, b) -> assertTrue("$b is not at $a", hypot(a.x - b.x, a.y - b.y) <= slack) }

    @Test fun thePictureIsShrunkToFitWithItsColoursInPlace() {
        // Orange, twice as high as wide: the right half of the input stays black.
        val gray = Mat(800, 400, CvType.CV_8UC1, Scalar(150.0)); val planes = Mat(400, 200, CvType.CV_8UC2, Scalar(60.0, 190.0))
        try {
            val out = PageNet.write(gray, planes, FloatArray(PageNet.INPUT_FLOATS))
            val at = (100 * PageNet.SIZE + 60) * 3
            assertTrue("red ${out[at]}, green ${out[at + 1]}, blue ${out[at + 2]}", out[at] > out[at + 1] && out[at + 1] > out[at + 2])
            val beside = (100 * PageNet.SIZE + 200) * 3
            assertArrayEquals(floatArrayOf(-1f, -1f, -1f), out.copyOfRange(beside, beside + 3), 0f)
            val grey = PageNet.write(gray, null, FloatArray(PageNet.INPUT_FLOATS))
            assertArrayEquals(FloatArray(3) { 150 / 127.5f - 1f }, grey.copyOfRange(at, at + 3), 0.01f)
        } finally { gray.release(); planes.release() }
    }

    @Test fun theMapsBecomeFourCornersOfTheFrame() {
        val slanted = listOf(Point(0.2, 0.15), Point(0.82, 0.22), Point(0.78, 0.85), Point(0.16, 0.76))
        for ((w, h) in listOf(900 to 1200, 1200 to 900, 1000 to 1000)) {
            val found = PageNet.read(maps(slanted, w, h), w, h)
            assertNotNull("$w x $h", found.points)
            assertNear(slanted, found.points!!, 0.02)
            assertTrue("sure ${found.sure}", found.sure > 0.85f)
        }
    }

    @Test fun anEmptyAnswerIsNoPage() {
        val none = PageNet.read(FloatArray(PageNet.OUTPUT_FLOATS), 900, 1200)
        assertNull(none.points); assertEquals(0f, none.most, 0f)
        assertNull("a faint guess is none either", PageNet.read(maps(sheet(0.2, 0.2, 0.8, 0.8), 900, 1200, 0.4f), 900, 1200).points)
    }

    @Test fun theSharedSurfaceOfTwoOutlines() {
        val a = sheet(0.0, 0.0, 100.0, 100.0)
        assertEquals(1.0, PageNet.overlap(a, a), 0.01)
        assertEquals(1 / 3.0, PageNet.overlap(a, sheet(50.0, 0.0, 150.0, 100.0)), 0.01)
        assertEquals(0.0, PageNet.overlap(a, sheet(200.0, 200.0, 300.0, 300.0)), 0.01)
    }

    /** A white sheet on a grey desk, both easily told apart. */
    private fun desk(body: (Mat) -> Unit) {
        val gray = Mat(1200, 900, CvType.CV_8UC1, Scalar(95.0))
        try {
            Imgproc.rectangle(gray, Point(180.0, 200.0), Point(720.0, 960.0), Scalar(238.0), -1)
            for (r in 0 until 14) Imgproc.line(gray, Point(230.0, 270.0 + r * 45), Point(660.0, 270.0 + r * 45), Scalar(50.0), 3)
            body(gray)
        } finally { gray.release() }
    }
    private val page = sheet(180 / 900.0, 200 / 1200.0, 720 / 900.0, 960 / 1200.0)
    private fun corners(d: DocumentDetection) = d.quad!!.let { q -> listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft).map { Point(it.x.toDouble(), it.y.toDouble()) } }

    @Test fun whereBothFindThePageTheEdgesOutlineStaysAndIsTrustedMore() = desk { gray ->
        val plain = DocumentEdgeDetector.detect(gray)
        val near = page.map { Point(it.x + 0.01, it.y - 0.008) }
        val both = DocumentEdgeDetector.detect(gray, learned = PageNet.Found(near, 0.95f, 0.99f))
        assertEquals("the edges know best where the page ends", plain.quad, both.quad)
        assertTrue("${plain.confidence} then ${both.confidence}", both.confidence >= plain.confidence)
        assertTrue(both.mlPageScore >= PageNet.BOTH_AGREE)
    }

    @Test fun anotherOutlineIsTakenWhenTheFinderIsSureOfItAndSlidOntoTheEdges() {
        // The page lies on a pale table it hardly stands out from, beside a dark strip that the edges follow.
        val gray = Mat(1200, 900, CvType.CV_8UC1, Scalar(214.0))
        try {
            Imgproc.rectangle(gray, Point(180.0, 200.0), Point(720.0, 960.0), Scalar(232.0), -1)
            Imgproc.rectangle(gray, Point(0.0, 1020.0), Point(900.0, 1200.0), Scalar(40.0), -1)
            val found = DocumentEdgeDetector.detect(gray, learned = PageNet.Found(page.map { Point(it.x + 0.006, it.y + 0.005) }, 0.9f, 0.98f))
            assertNear(page, corners(found), 0.012)
            assertTrue(found.isUsableOutline()); assertTrue(found.isConvincingPage)
        } finally { gray.release() }
    }

    @Test fun anOutlineTheFinderIsNotSureOfChangesNothing() = desk { gray ->
        val plain = DocumentEdgeDetector.detect(gray)
        val guess = DocumentEdgeDetector.detect(gray, learned = PageNet.Found(sheet(0.1, 0.1, 0.4, 0.4), 0.4f, 0.7f))
        assertEquals(plain.quad, guess.quad); assertEquals(plain.mlPageScore, guess.mlPageScore, 0f); assertEquals(plain.confidence, guess.confidence, 0f)
    }

    /** On real photos an unsure finder was right 2 times and the edges 8 times of 11 where both meant roughly the same page. */
    @Test fun anUnsureFinderDoesNotMoveAnOutlineOfTheSamePage() = desk { gray ->
        val plain = DocumentEdgeDetector.detect(gray); val shorter = sheet(180 / 900.0, 200 / 1200.0, 720 / 900.0, 850 / 1200.0)
        assertEquals(plain.quad, DocumentEdgeDetector.detect(gray, learned = PageNet.Found(shorter, 0.72f, 0.95f)).quad)
        assertTrue(PageNet.samePage(0.75, 0.7f)); assertFalse(PageNet.samePage(0.75, 0.9f)); assertTrue(PageNet.samePage(0.92, 0.99f)); assertFalse(PageNet.samePage(0.5, 0.65f))
    }

    @Test fun nothingLikeAPageInTheFrameMeansNoOutline() = desk { gray ->
        val none = DocumentEdgeDetector.detect(gray, learned = PageNet.Found(null, 0f, 0.05f))
        assertFalse(none.isUsableOutline())
    }

    /** A door is a plain rectangle too: however sure the finder is, Auto waits for something on the page that speaks for one. */
    @Test fun autoStillAsksForEvidenceOfAPage() {
        val gray = Mat(1200, 900, CvType.CV_8UC1, Scalar(120.0))
        try {
            // A grey leaf with raised panels in two columns, each with a dark and a light side to its moulding.
            Imgproc.rectangle(gray, Point(180.0, 200.0), Point(720.0, 960.0), Scalar(170.0), -1)
            for (x in listOf(230.0, 480.0)) for (y in listOf(250.0, 490.0, 730.0)) {
                Imgproc.rectangle(gray, Point(x, y), Point(x + 190, y + 180), Scalar(110.0), 8)
                Imgproc.line(gray, Point(x, y + 180), Point(x + 190, y + 180), Scalar(205.0), 8); Imgproc.line(gray, Point(x + 190, y), Point(x + 190, y + 180), Scalar(205.0), 8)
            }
            val door = DocumentEdgeDetector.detect(gray, learned = PageNet.Found(page, 0.97f, 0.99f))
            assertNear(page, corners(door), 0.012)
            assertTrue("used as a photo's crop", door.isUsableOutline())
            assertNotEquals(PageVerdict.NOT_MEASURED, door.pageVerdict)
            assertNotEquals(PageVerdict.PAGE, door.pageVerdict); assertFalse("no photo by itself", door.isReady)
        } finally { gray.release() }
    }

    /** It learned single pages, so it has no say over an open book. */
    @Test fun inBookModeTheEdgesDecideAlone() = desk { gray ->
        val plain = DocumentEdgeDetector.detect(gray, mode = ScanMode.BOOK)
        val half = DocumentEdgeDetector.detect(gray, mode = ScanMode.BOOK, learned = PageNet.Found(sheet(0.2, 0.17, 0.5, 0.8), 0.97f, 0.99f))
        assertEquals(plain.quad, half.quad); assertEquals(plain.mlPageScore, half.mlPageScore, 0f)
    }

    /** Off until the owner says yes and it was checked on a phone (R106). */
    @Test fun theFinderIsOff() = assertFalse(PageNet.IS_ON)
}
