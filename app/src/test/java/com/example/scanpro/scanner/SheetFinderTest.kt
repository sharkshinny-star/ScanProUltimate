package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import kotlin.math.hypot
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** F986: the whole page, not its coloured half, and the top sheet, not the pile it lies on. */
class SheetFinderTest {
    @Before fun opencv() = NativeOpenCv.require()

    private fun detect(scene: PaperScenes.Scene, longSide: Int): DocumentDetection {
        val rgba = Mat(); Imgproc.cvtColor(scene.rgb, rgba, Imgproc.COLOR_RGB2RGBA)
        val k = longSide / 1440.0; Imgproc.resize(rgba, rgba, Size(), k, k, Imgproc.INTER_AREA)
        val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        return DocumentEdgeDetector.detect(gray, DocumentEdgeDetector.chromaMap(rgba), DocumentEdgeDetector.colourPlanes(rgba)).also { rgba.release(); gray.release() }
    }

    private fun assertFound(name: String, scene: PaperScenes.Scene) {
        for (longSide in listOf(640, 1280)) {
            val quad = detect(scene, longSide).quad
            assertNotNull("$name at $longSide: no outline", quad)
            val found = listOf(quad!!.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
            found.zip(scene.page).forEach { (f, e) ->
                val off = hypot(f.x * 1080.0 - e.x, f.y * 1440.0 - e.y)
                assertTrue("$name at $longSide: a corner is $off px off (${f.x * 1080}, ${f.y * 1440} for $e)", off < 30)
            }
        }
        scene.rgb.release()
    }

    @Test fun `a page printed half in a strong colour is found whole`() {
        for (band in listOf(0.5, 0.6, 0.7, 0.8)) assertFound("band $band", PaperScenes.twoTonePage(band))
    }

    @Test fun `the top sheet of a pile is found, not the pile`() = assertFound("pile", PaperScenes.sheetOnPile())

    @Test fun `a good outline is left alone, and a part of it or the pile is not`() {
        val scene = PaperScenes.sheetOnPile()
        val gray = Mat(); Imgproc.cvtColor(scene.rgb, gray, Imgproc.COLOR_RGB2GRAY)
        assertNull("the page itself", SheetFinder.better(gray, scene.page))
        val pile = listOf(Point(0.0, 0.0), Point(985.0, 190.0), Point(1060.0, 1439.0), Point(0.0, 1439.0))
        val better = SheetFinder.better(gray, pile)
        assertNotNull("the pile", better)
        better!!.points.zip(scene.page).forEach { (f, e) -> assertTrue("$f for $e", hypot(f.x - e.x, f.y - e.y) < 30) }
        gray.release(); scene.rgb.release()
    }
}
