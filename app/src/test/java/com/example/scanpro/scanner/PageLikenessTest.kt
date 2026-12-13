package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** T72 (F374): the post-capture gate's page-likeness check, on the same synthetic scenes as [PageFramingTest]. */
class PageLikenessTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val outline = listOf(Point(200.0, 150.0), Point(700.0, 150.0), Point(700.0, 550.0), Point(200.0, 550.0))

    private fun scene(desk: Double, body: Double, inner: Double): Mat {
        val m = Mat(700, 900, CvType.CV_8UC1, Scalar(desk))
        Imgproc.rectangle(m, Point(200.0, 150.0), Point(700.0, 550.0), Scalar(body), -1)
        Imgproc.rectangle(m, Point(230.0, 180.0), Point(670.0, 520.0), Scalar(inner), -1)
        return m
    }

    private fun withText(m: Mat): Mat {
        for (row in 0 until 14) Imgproc.line(m, Point(250.0, 200.0 + row * 22), Point(620.0, 200.0 + row * 22), Scalar(30.0), 3)
        return m
    }

    private fun objectLike(m: Mat): Boolean =
        PageLikeness.looksLikeObject(outline, m, PageFraming.framedSides(outline, m)).also { m.release() }

    @Test
    fun laptopWithABlankScreenIsAnObject() {
        assertTrue(objectLike(scene(desk = 105.0, body = 50.0, inner = 210.0)))
    }

    @Test
    fun keyboardIsAnObject() {
        // A dark body with a grid of light keys: its dark gaps cover far more of the inside than text does.
        val m = scene(desk = 205.0, body = 40.0, inner = 40.0)
        for (r in 0 until 6) for (c in 0 until 8) Imgproc.rectangle(m, Point(240.0 + c * 54, 190.0 + r * 54), Point(286.0 + c * 54, 234.0 + r * 54), Scalar(225.0), -1)
        assertTrue(objectLike(m))
    }

    @Test
    fun blankCoverDarkerThanTheDeskIsAnObject() {
        // A red notebook cover on wood: uniform, nothing written, darker than the desk round it.
        assertTrue(objectLike(scene(desk = 107.0, body = 76.0, inner = 76.0)))
    }

    @Test
    fun printedPageWithADarkBorderIsAPage() {
        // Framed on every side by its printed border, but written on inside.
        val m = withText(scene(desk = 105.0, body = 30.0, inner = 245.0))
        assertTrue(PageFraming.framedSides(outline, m) >= DocumentDetection.FRAMED_OBJECT_SIDES)
        assertFalse(objectLike(m))
    }

    @Test
    fun pagesOnAnyDeskArePages() {
        for (desk in listOf(40.0, 105.0, 235.0)) assertFalse("desk $desk", objectLike(withText(scene(desk = desk, body = 245.0, inner = 245.0))))
    }

    @Test
    fun blankPagesBrighterThanTheDeskArePages() {
        for (desk in listOf(105.0, 235.0)) assertFalse("desk $desk", objectLike(scene(desk = desk, body = 248.0, inner = 248.0)))
    }

    @Test
    fun shadowedPageIsAPage() {
        val m = withText(scene(desk = 105.0, body = 245.0, inner = 245.0))
        Imgproc.rectangle(m, Point(200.0, 150.0), Point(530.0, 550.0), Scalar(100.0), -1)
        for (row in 0 until 14) Imgproc.line(m, Point(250.0, 200.0 + row * 22), Point(520.0, 200.0 + row * 22), Scalar(20.0), 3)
        assertFalse(objectLike(m))
    }

    @Test
    fun textMeasureSeesWritingButNotABlankScreen() {
        val page = withText(scene(desk = 105.0, body = 245.0, inner = 245.0))
        val screen = scene(desk = 105.0, body = 50.0, inner = 210.0)
        assertTrue(PageLikeness.measure(outline, page)!!.texty)
        assertFalse(PageLikeness.measure(outline, screen)!!.texty)
        page.release(); screen.release()
    }
}
