package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.opencv.core.Point
import kotlin.math.abs

/** F415: the open-book gutter cut, on hand-drawn edge maps (no OpenCV native code needed). */
class GutterFinderTest {
    private val cols = 900
    private val rows = 675

    private fun map(vararg lines: Pair<Point, Point>): ByteArray {
        val m = ByteArray(cols * rows)
        for ((a, b) in lines) {
            val n = 2000
            for (k in 0..n) {
                val x = (a.x + (b.x - a.x) * k / n).toInt(); val y = (a.y + (b.y - a.y) * k / n).toInt()
                if (x in 0 until cols && y in 0 until rows) m[y * cols + x] = 1
            }
        }
        return m
    }

    // A portrait page outline: left and right are the long sides.
    private val outline = listOf(Point(200.0, 60.0), Point(600.0, 60.0), Point(600.0, 620.0), Point(200.0, 620.0))

    @Test
    fun aFoldAlongALongSideCutsTheOutlineThere() {
        // The fold 40 px (10 %) in from the left side, along its whole length.
        val cut = GutterFinder.find(outline, map(Point(240.0, 60.0) to Point(240.0, 620.0)), cols, rows)
        assertNotNull(cut)
        assertEquals(3, cut!!.side)
        assertEquals(240.0, cut.points[0].x, 3.0)
        assertEquals(240.0, cut.points[3].x, 3.0)
        assertEquals(600.0, cut.points[1].x, 0.01)
        assertEquals(600.0, cut.points[2].x, 0.01)
    }

    @Test
    fun aPrintedFrameOrALineAlongAShortSideIsNotAGutter() {
        val frame = map(Point(240.0, 100.0) to Point(240.0, 580.0), Point(560.0, 100.0) to Point(560.0, 580.0),
            Point(240.0, 100.0) to Point(560.0, 100.0), Point(240.0, 580.0) to Point(560.0, 580.0))
        assertNull("a frame has lines along every side", GutterFinder.find(outline, frame, cols, rows))
        assertNull("a heading rule along the short top side", GutterFinder.find(outline, map(Point(200.0, 110.0) to Point(600.0, 110.0)), cols, rows))
        assertNull("nothing inside", GutterFinder.find(outline, map(), cols, rows))
    }

    /** Paper at 235; the strip left of x = [foldX] inside the outline at [strip] (the facing page, or the same paper). */
    private fun grey(foldX: Int, strip: Int): ByteArray {
        val g = ByteArray(cols * rows) { 60 }
        for (y in 60..620) for (x in 200..600) g[y * cols + x] = (if (x < foldX) strip else 235).toByte()
        return g
    }

    @Test
    fun aMarginRuleOnAFlatPageIsNotCutOnlyAFoldWithAShadedFacingPage() {
        val line = map(Point(240.0, 60.0) to Point(240.0, 620.0))
        assertNull("T96 review: a printed rule on a flat page", GutterFinder.find(outline, line, cols, rows) { grey(240, 235) })
        val cut = GutterFinder.find(outline, line, cols, rows) { grey(240, 200) }
        assertNotNull("a fold with the curled facing page beyond it", cut)
        assertEquals(35.0, cut!!.stripShade, 1.0)
    }

    @Test
    fun aSideAlongTheFrameBorderIsNotSearched() {
        // A page cut off by the left frame border, with a line 40 px inside that border.
        val atBorder = listOf(Point(2.0, 60.0), Point(400.0, 60.0), Point(400.0, 620.0), Point(2.0, 620.0))
        assertNull(GutterFinder.find(atBorder, map(Point(42.0, 60.0) to Point(42.0, 620.0)), cols, rows))
        assert(abs(atBorder[0].x - 2.0) < 1e-9)
    }
}
