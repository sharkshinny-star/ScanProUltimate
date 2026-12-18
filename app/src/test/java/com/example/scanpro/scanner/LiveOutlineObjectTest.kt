package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertFalse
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

/**
 * Phone test, 2026-12-18: a large outline was drawn over a laptop seen at an angle, from a ceiling line down to the
 * keyboard's edge (TapScanner drew nothing). Such an inside is no lighter than its surroundings and has dark blocks in
 * it; a page is lighter than what is round it, or has only lines of print.
 */
class LiveOutlineObjectTest {
    @Before fun opencv() = NativeOpenCv.require()

    private fun fill(m: Mat, level: Double, vararg p: Pair<Double, Double>) =
        Imgproc.fillPoly(m, listOf(MatOfPoint(*p.map { Point(it.first, it.second) }.toTypedArray())), Scalar(level))

    /** A 900 × 1200 frame: a lit ceiling, a wall below a ceiling line, a laptop's lid and keyboard, a table. */
    private fun laptopScene(wall: Double, screen: Double): Mat {
        val w = 900.0; val h = 1200.0
        val m = Mat(h.toInt(), w.toInt(), CvType.CV_8UC1, Scalar(205.0))
        fill(m, wall, 0.0 to 170.0, w to 150.0, w to h, 0.0 to h)
        fill(m, 95.0, 0.0 to 820.0, w to 800.0, w to h, 0.0 to h)
        fill(m, 35.0, 120.0 to 300.0, 780.0 to 290.0, 800.0 to 700.0, 100.0 to 710.0)
        fill(m, screen, 145.0 to 325.0, 755.0 to 316.0, 772.0 to 680.0, 128.0 to 688.0)
        fill(m, 160.0, 100.0 to 710.0, 800.0 to 700.0, 860.0 to 930.0, 40.0 to 945.0)
        for (r in 0 until 5) for (c in 0 until 12) {
            val y = 735.0 + r * 38; val x = 120.0 + c * 55 - r * 8
            Imgproc.rectangle(m, Point(x, y), Point(x + 40, y + 26), Scalar(40.0), -1)
        }
        return Mat().also { Imgproc.GaussianBlur(m, it, Size(3.0, 3.0), 0.0); m.release() }
    }

    /** The outline of the phone test: along the ceiling line at the top, the keyboard's front edge at the bottom. */
    private val ceilingToKeyboard = listOf(Point(30.0, 168.0), Point(870.0, 152.0), Point(860.0, 930.0), Point(40.0, 945.0))

    @Test
    fun aCeilingToKeyboardOutlineOverALaptopIsNotAPage() {
        for ((wall, screen) in listOf(170.0 to 70.0, 180.0 to 90.0, 200.0 to 130.0)) {
            val frame = laptopScene(wall, screen)
            assertTrue("wall $wall, screen $screen", PageLikeness.dullWithDarkBlocks(ceilingToKeyboard, frame))
            frame.release()
        }
    }

    /** A page of print with [photos] dark blocks on a desk of [desk]. */
    private fun pageOnDesk(desk: Double, photos: Int): Pair<Mat, List<Point>> {
        val m = Mat(1200, 900, CvType.CV_8UC1, Scalar(desk))
        Imgproc.rectangle(m, Point(120.0, 150.0), Point(780.0, 1050.0), Scalar(215.0), -1)
        for (row in 0 until 30) Imgproc.line(m, Point(170.0, 210.0 + row * 27), Point(170.0 + (row * 37 % 420) + 120, 210.0 + row * 27), Scalar(40.0), 3)
        for (i in 0 until photos) Imgproc.rectangle(m, Point(180.0 + (i % 2) * 300, 300.0 + (i / 2) * 260), Point(420.0 + (i % 2) * 300, 500.0 + (i / 2) * 260), Scalar(50.0), -1)
        return m to listOf(Point(120.0, 150.0), Point(780.0, 150.0), Point(780.0, 1050.0), Point(120.0, 1050.0))
    }

    @Test
    fun pagesAreNotTakenForObjects() {
        // A brochure full of photos on a dark desk, a printed page on a desk as light as the paper, a plain page.
        for ((desk, photos) in listOf(60.0 to 4, 120.0 to 6, 210.0 to 0, 225.0 to 0, 90.0 to 0)) {
            val (frame, points) = pageOnDesk(desk, photos)
            assertFalse("desk $desk, photos $photos", PageLikeness.dullWithDarkBlocks(points, frame))
            frame.release()
        }
    }

    @Test
    fun aDarkObjectInsideIsNeitherDrawnNorCaptured() {
        val quad = CropQuad(NormalizedPoint(0.03f, 0.14f), NormalizedPoint(0.97f, 0.13f), NormalizedPoint(0.96f, 0.78f), NormalizedPoint(0.04f, 0.79f))
        fun found(dark: Boolean) = DocumentDetection(
            quad = quad, confidence = 0.7f, blurScore = 500.0, brightness = 140.0, frameWidth = 900, frameHeight = 1200,
            guidance = Guidance.READY, mlPageScore = 0.6f, darkObjectInside = dark
        )
        assertTrue(found(false).showsLiveOutline())
        assertTrue(found(false).isConvincingPage)
        assertFalse(found(true).showsLiveOutline())
        assertFalse(found(true).isConvincingPage)
        assertFalse(found(true).isReady)
    }
}
