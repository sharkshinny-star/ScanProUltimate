package com.example.scanpro.scanner

import com.example.scanpro.imaging.NativeOpenCv
import kotlin.math.abs
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** A printed table taken for the page: the sheet round it is found, and nothing is made up where there is no sheet. */
class PrintedBlockPageTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val table = listOf(Point(170.0, 220.0), Point(500.0, 220.0), Point(500.0, 640.0), Point(170.0, 640.0))

    /** A ruled table on a [paper] grey sheet (none when null) on a [desk] grey desk, as the detector sees it (lightly blurred). */
    private fun scene(desk: Double, paper: Double?, sheet: List<Point> = listOf(Point(110.0, 120.0), Point(570.0, 120.0), Point(570.0, 780.0), Point(110.0, 780.0))): Mat {
        val gray = Mat(900, 675, CvType.CV_8UC1, Scalar(desk))
        if (paper != null) Imgproc.rectangle(gray, sheet[0], sheet[2], Scalar(paper), -1)
        for (y in 220..640 step 30) Imgproc.line(gray, Point(170.0, y.toDouble()), Point(500.0, y.toDouble()), Scalar(40.0), 1)
        for (x in 170..500 step 110) Imgproc.line(gray, Point(x.toDouble(), 220.0), Point(x.toDouble(), 640.0), Scalar(40.0), 1)
        for (y in 175..205 step 12) for (x in 170..480 step 24) Imgproc.rectangle(gray, Point(x.toDouble(), y.toDouble()), Point(x + 16.0, y + 5.0), Scalar(70.0), -1)
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
        return gray
    }

    private fun assertCorners(expected: List<Point>, found: PrintedBlockPage.Page?, within: Double) {
        assertNotNull("no page found", found)
        for ((e, p) in expected.zip(found!!.points)) assertTrue("$p should be $e", abs(e.x - p.x) <= within && abs(e.y - p.y) <= within)
    }

    @Test
    fun `the sheet round a table is found on a dark and on a pale desk`() {
        val sheet = listOf(Point(110.0, 120.0), Point(570.0, 120.0), Point(570.0, 780.0), Point(110.0, 780.0))
        for (desk in listOf(60.0, 150.0, 205.0)) {
            val gray = scene(desk, 235.0)
            assertCorners(sheet, PrintedBlockPage.find(table, gray), 5.0)
            gray.release()
        }
    }

    @Test
    fun `a dim photo works like a bright one`() {
        val gray = scene(desk = 62.0, paper = 80.0)
        assertCorners(listOf(Point(110.0, 120.0), Point(570.0, 120.0), Point(570.0, 780.0), Point(110.0, 780.0)), PrintedBlockPage.find(table, gray), 5.0)
        gray.release()
    }

    @Test
    fun `a sheet that runs off the photo ends at the frame`() {
        val gray = scene(90.0, 235.0, listOf(Point(110.0, 120.0), Point(674.0, 120.0), Point(674.0, 780.0), Point(110.0, 780.0)))
        assertCorners(listOf(Point(110.0, 120.0), Point(674.0, 120.0), Point(674.0, 780.0), Point(110.0, 780.0)), PrintedBlockPage.find(table, gray), 8.0)
        gray.release()
    }

    @Test
    fun `no sheet is made up`() {
        // Lines on a plain wall, with no edge round them.
        val wall = scene(220.0, null)
        assertNull(PrintedBlockPage.find(table, wall))
        // The block is the sheet itself: a dark desk beside it.
        val page = Mat(900, 675, CvType.CV_8UC1, Scalar(70.0))
        Imgproc.rectangle(page, table[0], table[2], Scalar(235.0), -1)
        assertNull(PrintedBlockPage.find(table, page))
        // A pale table with things on it: what lies between is not paper.
        val cluttered = scene(150.0, 235.0)
        Imgproc.rectangle(cluttered, Point(112.0, 660.0), Point(330.0, 770.0), Scalar(40.0), -1)
        assertNull(PrintedBlockPage.find(table, cluttered))
        // The pane of a window or the panel of a door: a frame round it, but nothing written in it.
        val pane = Mat(900, 675, CvType.CV_8UC1, Scalar(90.0))
        Imgproc.rectangle(pane, Point(110.0, 120.0), Point(570.0, 780.0), Scalar(225.0), -1)
        Imgproc.rectangle(pane, table[0], table[2], Scalar(120.0), 3)
        Imgproc.GaussianBlur(pane, pane, Size(5.0, 5.0), 0.0)
        assertNull(PrintedBlockPage.find(table, pane))
        listOf(wall, page, cluttered, pane).forEach { it.release() }
    }

    @Test
    fun `the live camera keeps its answer for a few frames and moves it with the block`() {
        val sheet = listOf(Point(110.0, 120.0), Point(570.0, 120.0), Point(570.0, 780.0), Point(110.0, 780.0))
        val gray = scene(60.0, 235.0); val nothing = Mat(900, 675, CvType.CV_8UC1, Scalar(60.0))
        val memory = PrintedBlockPage.Memory()
        assertCorners(sheet, PrintedBlockPage.find(table, gray, memory), 5.0)
        // The next five frames are not searched (there is nothing in them to find): the page moves as the block does.
        repeat(5) { assertCorners(sheet.map { Point(it.x + 9, it.y - 6) }, PrintedBlockPage.find(table.map { Point(it.x + 9, it.y - 6) }, nothing, memory), 5.0) }
        assertNull("then it is looked for again", PrintedBlockPage.find(table, nothing, memory))
        assertNull("and none is remembered too", PrintedBlockPage.find(table, gray, memory))
        // Another block is looked at straight away.
        assertNotNull(PrintedBlockPage.Memory().let { PrintedBlockPage.find(table.map { p -> Point(p.x + 80, p.y) }, nothing, it); PrintedBlockPage.find(table, gray, it) })
        gray.release(); nothing.release()
    }
}
