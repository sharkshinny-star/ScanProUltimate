package com.example.scanpro.scanner

import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/**
 * T70 / F369: ID-card mode has its own page-finder tuning, and every other mode must leave the detector exactly as it
 * was. The golden scenes are drawn here (a page on a desk, a turned page, a card with a panel on it, an empty desk).
 */
class ScanModeFinderTest {
    @Before
    fun setUp() {
        NativeOpenCv.require()
    }

    private fun desk(): Mat = Mat(1200, 900, CvType.CV_8UC1, Scalar(45.0))

    private fun text(m: Mat, r: Rect) {
        var y = r.y + 30
        while (y < r.y + r.height - 20) {
            Imgproc.line(m, Point(r.x + 25.0, y.toDouble()), Point(r.x + r.width - 25.0, y.toDouble()), Scalar(90.0), 3)
            y += 26
        }
    }

    private fun pageScene(): Mat {
        val m = desk()
        val r = Rect(150, 200, 600, 800)
        Imgproc.rectangle(m, r, Scalar(225.0), -1)
        text(m, r)
        return m
    }

    private fun turnedPageScene(): Mat {
        val m = desk()
        val pts = MatOfPoint(Point(250.0, 180.0), Point(780.0, 300.0), Point(650.0, 1000.0), Point(130.0, 880.0))
        Imgproc.fillConvexPoly(m, pts, Scalar(220.0))
        pts.release()
        return m
    }

    private fun cardScene(): Mat {
        val m = desk()
        val card = Rect(120, 380, 660, 416)
        Imgproc.rectangle(m, card, Scalar(215.0), -1)
        Imgproc.rectangle(m, Rect(150, 420, 170, 220), Scalar(120.0), -1)
        text(m, Rect(340, 400, 420, 380))
        return m
    }

    private fun scenes(): List<Mat> = listOf(pageScene(), turnedPageScene(), cardScene(), desk())

    @Test
    fun documentModeIsTheDefaultAndEveryOtherNonCardModeMatchesItExactlyOnTheGoldenScenes() {
        for ((i, scene) in scenes().withIndex()) {
            val reference = DocumentEdgeDetector.detect(scene)
            for (mode in ScanMode.values().filter { it != ScanMode.ID_CARD }) {
                assertEquals("scene $i, mode $mode", reference, DocumentEdgeDetector.detect(scene, mode = mode))
            }
            scene.release()
        }
    }

    @Test
    fun idCardModeFindsTheWholeCardOnTheCardScene() {
        val scene = cardScene()
        val card = DocumentEdgeDetector.detect(scene, mode = ScanMode.ID_CARD)
        scene.release()
        val quad = card.quad
        assertNotNull("the card is found", quad)
        quad!!
        val xs = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft).map { it.x }
        val ys = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft).map { it.y }
        // The card spans x 120..780 of 900 and y 380..796 of 1200.
        assertEquals(120f / 900f, xs.min(), 0.03f)
        assertEquals(780f / 900f, xs.max(), 0.03f)
        assertEquals(380f / 1200f, ys.min(), 0.03f)
        assertEquals(796f / 1200f, ys.max(), 0.03f)
    }

    @Test
    fun idCardModeDoesNotInventAPageOnAnEmptyDesk() {
        val empty = desk()
        val result = DocumentEdgeDetector.detect(empty, mode = ScanMode.ID_CARD)
        empty.release()
        assertTrue("empty desk is not usable", !result.isUsableOutline(0f))
    }
}
