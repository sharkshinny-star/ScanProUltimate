package com.example.scanpro.imaging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** F530: Whiteboard auto-detect says yes to a board with marker writing and no to paper pages and blank walls. */
class WhiteboardLookTest {
    @Before fun opencv() = NativeOpenCv.require()

    /** A light grey-white surface, [w] × [h], a little brighter on the left as a room light makes it. */
    private fun surface(w: Int, h: Int, level: Int = 225): Mat {
        val m = Mat(h, w, CvType.CV_8UC3)
        val row = ByteArray(w * 3)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val v = (level + 15 - 30.0 * x / w).toInt().coerceIn(0, 255).toByte()
                row[x * 3] = v; row[x * 3 + 1] = v; row[x * 3 + 2] = (v.toInt() and 0xFF).plus(2).coerceAtMost(255).toByte()
            }
            m.put(y, 0, row)
        }
        return m
    }

    /** Hand-written marker words: short wavy strokes [thickness] px thick in [colour], in [lines] rows. */
    private fun writeMarker(m: Mat, colour: Scalar, thickness: Int, lines: Int = 4) {
        val w = m.cols(); val h = m.rows()
        for (line in 0 until lines) {
            val y = h * (line + 1) / (lines + 2.0)
            var x = w * 0.08
            while (x < w * 0.8) {
                val word = w * (0.04 + 0.03 * ((x.toInt() / 7) % 3))
                var px = x
                while (px < x + word) {
                    val nx = px + w * 0.012
                    val dy = if (((px / (w * 0.012)).toInt()) % 2 == 0) h * 0.03 else -h * 0.03
                    Imgproc.line(m, Point(px, y), Point(nx, y + dy), colour, thickness, Imgproc.LINE_AA)
                    px = nx
                }
                x += word + w * 0.03
            }
        }
    }

    @Test
    fun aBoardWithBlackMarkerIsAWhiteboard() {
        val board = surface(1600, 900)
        writeMarker(board, Scalar(30.0, 30.0, 35.0), thickness = 7)
        val m = WhiteboardLook.measure(board)!!
        assertTrue("measured $m", m.isWhiteboard)
        board.release()
    }

    @Test
    fun aBoardWithColouredMarkerIsAWhiteboard() {
        val board = surface(1400, 900)
        writeMarker(board, Scalar(30.0, 60.0, 190.0), thickness = 4)
        val m = WhiteboardLook.measure(board)!!
        assertTrue("measured $m", m.isWhiteboard)
        board.release()
    }

    @Test
    fun aPrintedPageIsNot() {
        // Portrait A4-like page of dense thin black text.
        val page = surface(1000, 1414, level = 235)
        for (row in 0 until 50) {
            val y = 80.0 + row * 25.0
            var x = 70.0
            while (x < 920.0) {
                Imgproc.line(page, Point(x, y), Point(x + 40.0, y), Scalar(20.0, 20.0, 20.0), 2)
                x += 52.0
            }
        }
        assertFalse("measured ${WhiteboardLook.measure(page)}", WhiteboardLook.isWhiteboard(page))
        page.release()
    }

    @Test
    fun aWidePrintedPageWithThinTextIsNot() {
        // A landscape printout (a slide or a form turned sideways): wide, but its print is thin and black.
        val page = surface(1414, 1000, level = 235)
        for (row in 0 until 30) {
            val y = 80.0 + row * 28.0
            var x = 70.0
            while (x < 1340.0) {
                Imgproc.line(page, Point(x, y), Point(x + 36.0, y), Scalar(20.0, 20.0, 20.0), 1)
                x += 46.0
            }
        }
        assertFalse("measured ${WhiteboardLook.measure(page)}", WhiteboardLook.isWhiteboard(page))
        page.release()
    }

    @Test
    fun aBlankWallIsNot() {
        val wall = surface(1600, 900)
        assertFalse(WhiteboardLook.isWhiteboard(wall))
        wall.release()
    }
}
