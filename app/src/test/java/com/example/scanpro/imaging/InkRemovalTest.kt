package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** W8-B: pen ink comes off a printed page, black print stays; synthetic pages, so the numbers are exact. */
class InkRemovalTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 900
    private val h = 1200
    private val paperColour = Scalar(246.0, 244.0, 238.0)
    private val black = Scalar(22.0, 22.0, 24.0)
    private val darkGrey = Scalar(85.0, 85.0, 88.0)
    private val blueInk = Scalar(30.0, 52.0, 178.0)
    private val redInk = Scalar(202.0, 32.0, 42.0)

    private class Scene(val page: Mat, val text: Mat, val strokes: Mat)

    /** Printed lines in black and dark grey; the strokes of [colour] are drawn over them (and between them). */
    private fun scene(vararg inks: Scalar): Scene {
        val page = Mat(h, w, CvType.CV_8UC3, paperColour)
        val text = Mat.zeros(h, w, CvType.CV_8UC1)
        val strokes = Mat.zeros(h, w, CvType.CV_8UC1)
        val lines = listOf("Name and date of birth", "Question 1: add 245 and 378", "Answer the following", "Fill the boxes below")
        lines.forEachIndexed { i, line ->
            val colour = if (i % 2 == 0) black else darkGrey
            val at = Point(60.0, 140.0 + i * 120.0)
            Imgproc.putText(page, line, at, Imgproc.FONT_HERSHEY_SIMPLEX, 1.1, colour, 3, Imgproc.LINE_AA)
            Imgproc.putText(text, line, at, Imgproc.FONT_HERSHEY_SIMPLEX, 1.1, Scalar(255.0), 3, Imgproc.LINE_8)
        }
        // Pen marks: a tick-like scribble across a line of text, an underline, a circle and a note in the margin.
        inks.forEachIndexed { k, ink ->
            val dy = k * 40.0
            val marks = listOf(
                listOf(Point(80.0, 150.0 + dy), Point(300.0, 110.0 + dy), Point(520.0, 160.0 + dy), Point(700.0, 120.0 + dy)),
                listOf(Point(70.0, 300.0 + dy), Point(420.0, 312.0 + dy), Point(840.0, 296.0 + dy)),
                listOf(Point(200.0, 500.0 + dy), Point(260.0, 560.0 + dy), Point(330.0, 470.0 + dy), Point(450.0, 590.0 + dy))
            )
            for (m in marks) for (j in 0 until m.size - 1) {
                Imgproc.line(page, m[j], m[j + 1], ink, 5, Imgproc.LINE_AA)
                Imgproc.line(strokes, m[j], m[j + 1], Scalar(255.0), 5, Imgproc.LINE_8)
            }
            Imgproc.circle(page, Point(650.0, 800.0 + dy), 60, ink, 4, Imgproc.LINE_AA)
            Imgproc.circle(strokes, Point(650.0, 800.0 + dy), 60, Scalar(255.0), 4, Imgproc.LINE_8)
        }
        return Scene(page, text, strokes)
    }

    private fun grown(mask: Mat, px: Int): Mat {
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(2.0 * px + 1, 2.0 * px + 1))
        return Mat().also { Imgproc.dilate(mask, it, k) }
    }

    private fun bytes(m: Mat) = m.toBytes()

    /** Share of the pixels where [region] is set that satisfy [test] on (r, g, b). */
    private fun share(page: Mat, region: Mat, test: (Int, Int, Int) -> Boolean): Double {
        val px = bytes(page)
        val r = ByteArray(w * h).also { region.get(0, 0, it) }
        var n = 0; var ok = 0
        for (i in r.indices) if (r[i].toInt() != 0) {
            n++
            if (test(px[i * 3].toInt() and 0xFF, px[i * 3 + 1].toInt() and 0xFF, px[i * 3 + 2].toInt() and 0xFF)) ok++
        }
        require(n > 0) { "empty region" }
        return ok.toDouble() / n
    }

    private fun isPaper(r: Int, g: Int, b: Int) = minOf(r, g, b) > 205 && maxOf(r, g, b) - minOf(r, g, b) < 30

    private fun andNot(a: Mat, b: Mat): Mat {
        val inv = Mat(); Core.bitwise_not(b, inv)
        return Mat().also { Core.bitwise_and(a, inv, it) }
    }

    private fun dump(name: String, vararg images: Mat) {
        val dir = System.getenv("INK_IMG_DIR") ?: return
        File(dir).mkdirs()
        val strip = Mat()
        Core.hconcat(images.toList(), strip)
        Imgproc.resize(strip, strip, org.opencv.core.Size(), 0.6, 0.6, Imgproc.INTER_AREA)
        val px = strip.toBytes()
        val img = java.awt.image.BufferedImage(strip.cols(), strip.rows(), java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (i in 0 until strip.cols() * strip.rows()) {
            img.setRGB(i % strip.cols(), i / strip.cols(), ((px[i * 3].toInt() and 0xFF) shl 16) or ((px[i * 3 + 1].toInt() and 0xFF) shl 8) or (px[i * 3 + 2].toInt() and 0xFF))
        }
        javax.imageio.ImageIO.write(img, "png", File(dir, "$name.png"))
    }

    private fun check(ink: PenInk, vararg colours: Scalar) {
        val s = scene(*colours)
        val before = s.page.clone()
        val out = InkRemoval.remove(s.page, ink)
        dump("ink_${ink.name.lowercase()}", before, out)
        // Ink: the core of each stroke is gone (paper again); black print: untouched where no stroke runs over it.
        val inkCore = andNot(s.strokes, s.text)
        val removed = share(out, inkCore, ::isPaper)
        val textClear = andNot(s.text, grown(s.strokes, 3))
        val kept = share(out, textClear) { r, g, b -> r < 130 && g < 130 && b < 130 }
        assertTrue("ink removed $removed", removed >= 0.95)
        assertTrue("black print kept $kept", kept >= 0.98)
        // Text pixels are bit-exact where no stroke touches them.
        val diff = Mat(); Core.absdiff(out, before, diff)
        val diffGrey = Mat(); Imgproc.cvtColor(diff, diffGrey, Imgproc.COLOR_RGB2GRAY)
        val changedOnText = ByteArray(w * h).also { diffGrey.get(0, 0, it) }
        val region = ByteArray(w * h).also { textClear.get(0, 0, it) }
        var changed = 0
        for (i in region.indices) if (region[i].toInt() != 0 && changedOnText[i].toInt() != 0) changed++
        assertEquals("text pixels changed", 0, changed)
    }

    @Test fun blueInkComesOffAndBlackPrintStays() = check(PenInk.BLUE, blueInk)

    @Test fun redInkComesOffAndBlackPrintStays() = check(PenInk.RED, redInk)

    @Test fun bothColoursComeOffInOnePass() = check(PenInk.BOTH, blueInk, redInk)

    @Test fun onlyTheChosenColourIsLifted() {
        val s = scene(blueInk, redInk)
        val before = s.page.clone()
        val out = InkRemoval.remove(s.page, PenInk.BLUE)
        // Red strokes are still there: some red pixels remain in the output, and no blue ones.
        val px = bytes(out)
        var red = 0; var blue = 0
        for (i in 0 until w * h) {
            val r = px[i * 3].toInt() and 0xFF; val g = px[i * 3 + 1].toInt() and 0xFF; val b = px[i * 3 + 2].toInt() and 0xFF
            if (r > 170 && g < 80 && b < 80) red++
            if (b > 150 && r < 80 && g < 100) blue++
        }
        assertTrue("red kept: $red", red > 500)
        assertEquals("blue left: $blue", 0, blue)
        assertFalse(bytes(before).contentEquals(px))
    }

    @Test fun aPageWithoutPenInkComesBackUnchanged() {
        val s = scene()
        val before = s.page.clone()
        InkRemoval.remove(s.page, PenInk.BOTH)
        assertTrue(bytes(before).contentEquals(bytes(s.page)))
    }

    @Test fun offIsANoOp() {
        val s = scene(blueInk)
        val before = s.page.clone()
        InkRemoval.remove(s.page, PenInk.NONE)
        assertTrue(bytes(before).contentEquals(bytes(s.page)))
    }

    @Test fun paleRuledLinesAndALargeColouredBlockAreNotPenInk() {
        val page = Mat(h, w, CvType.CV_8UC3, paperColour)
        for (y in 100 until h step 60) Imgproc.line(page, Point(0.0, y.toDouble()), Point(w.toDouble(), y.toDouble()), Scalar(170.0, 200.0, 235.0), 2)
        Imgproc.rectangle(page, Rect(100, 700, 600, 300), blueInk, -1)
        val before = page.clone()
        InkRemoval.remove(page, PenInk.BLUE)
        assertTrue("ruled lines and the block stay", bytes(before).contentEquals(bytes(page)))
    }

    /** Printed lines of [colour] only, on the paper. */
    private fun printedPage(colour: Scalar): Mat {
        val page = Mat(h, w, CvType.CV_8UC3, paperColour)
        listOf("Name and date of birth", "Question 1: add 245 and 378", "Answer the following").forEachIndexed { i, line ->
            Imgproc.putText(page, line, Point(60.0, 140.0 + i * 120.0), Imgproc.FONT_HERSHEY_SIMPLEX, 1.1, colour, 3, Imgproc.LINE_AA)
        }
        return page
    }

    /** M3 (round 5): black print with a colour cast (cool or warm light) has "saturation" but is not pen ink. */
    @Test fun blackPrintWithAColourCastIsNotPenInk() {
        for (cast in listOf(Scalar(40.0, 45.0, 68.0), Scalar(68.0, 40.0, 42.0), Scalar(36.0, 40.0, 78.0), Scalar(74.0, 44.0, 46.0))) {
            val page = printedPage(cast)
            val before = page.clone()
            InkRemoval.remove(page, PenInk.BOTH)
            assertTrue("print of ${cast.`val`.toList()} stays", bytes(before).contentEquals(bytes(page)))
            val mask = InkRemoval.mask(before, PenInk.BOTH)
            assertEquals("no ink in the mask for ${cast.`val`.toList()}", 0, Core.countNonZero(mask))
        }
    }

    /** m3: thin red print (a heading, a stamp) is lifted like a red pen; the ink hint says so. */
    @Test fun aThinRedHeadingIsLiftedToo() {
        val page = printedPage(redInk)
        val region = Mat.zeros(h, w, CvType.CV_8UC1)
        Imgproc.putText(region, "Name and date of birth", Point(60.0, 140.0), Imgproc.FONT_HERSHEY_SIMPLEX, 1.1, Scalar(255.0), 3, Imgproc.LINE_8)
        InkRemoval.remove(page, PenInk.RED)
        assertTrue("a red heading is taken for ink", share(page, region, ::isPaper) > 0.8)
    }

    /** m4: a page larger than the patch-measuring copy still drops a big block and keeps a thin stroke. */
    @Test fun aLargePageKeepsTheBlockAndLiftsTheStroke() {
        val big = Mat(3000, 2400, CvType.CV_8UC3, paperColour)
        Imgproc.rectangle(big, Rect(200, 1500, 1500, 900), blueInk, -1)
        Imgproc.line(big, Point(200.0, 300.0), Point(2100.0, 340.0), blueInk, 12, Imgproc.LINE_AA)
        InkRemoval.remove(big, PenInk.BLUE)
        val px = bytes(big)
        fun at(x: Int, y: Int) = (y * 2400 + x) * 3
        assertEquals("block stays blue", 178, px[at(900, 1900) + 2].toInt() and 0xFF)
        assertTrue("stroke lifted", isPaper(px[at(1000, 320)].toInt() and 0xFF, px[at(1000, 320) + 1].toInt() and 0xFF, px[at(1000, 320) + 2].toInt() and 0xFF))
    }

    @Test fun theLookPipelineAppliesItAndLeavesItOutWhenOff() {
        val s = scene(blueInk)
        val on = MatFilters.cleanUp(s.page.clone(), PageAdjustments(enhance = false, penInk = PenInk.BLUE))
        val off = MatFilters.cleanUp(s.page.clone(), PageAdjustments(enhance = false))
        assertTrue(MatFilters.changesPixels(PageFilter.ORIGINAL, PageAdjustments(enhance = false, penInk = PenInk.RED)))
        assertFalse(MatFilters.changesPixels(PageFilter.ORIGINAL, PageAdjustments(enhance = false)))
        assertTrue(bytes(off).contentEquals(bytes(s.page)))
        assertFalse(bytes(on).contentEquals(bytes(s.page)))
        // Under the Black and white filter too: no blue left to turn into grey ink.
        val bw = MatFilters.look(s.page.clone(), PageFilter.BW, PageAdjustments(enhance = false, penInk = PenInk.BLUE))
        val bwOff = MatFilters.look(s.page.clone(), PageFilter.BW, PageAdjustments(enhance = false))
        val strokes = andNot(s.strokes, s.text)
        assertTrue(share(bw, strokes) { r, _, _ -> r > 200 } > 0.9)
        assertTrue(share(bwOff, strokes) { r, _, _ -> r < 100 } > 0.9)
    }
}
