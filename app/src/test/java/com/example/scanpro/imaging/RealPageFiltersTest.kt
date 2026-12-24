package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What the named filters must do with pages as they are photographed (Enhance off, as the app saves them): faint pencil,
 * coloured pens, coloured paper, photos on the page, hard shadows. The measured version is `scan-bench quality`.
 */
class RealPageFiltersTest {
    private val w = 900
    private val h = 1200
    private val plain = PageAdjustments(enhance = false)
    private val mats = ArrayList<Mat>()

    @Before fun requireOpenCv() = NativeOpenCv.require()
    @After fun release() = mats.forEach(Mat::release)

    private fun keep(mat: Mat) = mat.also { mats += it }

    /** A page of [paper] with lines of print on it. */
    private fun page(paper: Scalar = Scalar(205.0, 204.0, 202.0), ink: Scalar = Scalar(45.0, 45.0, 48.0), from: Int = 100): Mat {
        val page = keep(Mat(h, w, CvType.CV_8UC3, paper))
        for (y in from until h - 80 step 60) for (x in 80 until w - 90 step 14) {
            if ((x / 14) % 7 != 0) Imgproc.rectangle(page, Point(x.toDouble(), y.toDouble()), Point(x + 6.0, y + 12.0), ink, 2)
        }
        return page
    }

    private fun look(page: Mat, filter: PageFilter = PageFilter.AUTO, preview: Boolean = false) = keep(MatFilters.look(page.clone(), filter, plain, preview = preview))

    private fun mean(image: Mat, x: Int, y: Int, width: Int, height: Int): DoubleArray {
        val part = image.submat(Rect(x, y, width, height))
        return try { Core.mean(part).`val`.copyOf(3) } finally { part.release() }
    }

    private fun spread(colour: DoubleArray) = colour.max() - colour.min()

    /** Multiplies the part of [page] inside [shape] by [level], with an edge [soft] px wide. */
    private fun shade(page: Mat, shape: List<Point>, level: Double, soft: Double = 1.5) {
        val map = Mat(h, w, CvType.CV_32F, Scalar(1.0)); val polygon = MatOfPoint(*shape.toTypedArray()); val map3 = Mat(); val f = Mat()
        Imgproc.fillPoly(map, listOf(polygon), Scalar(level))
        Imgproc.GaussianBlur(map, map, Size(0.0, 0.0), soft)
        Imgproc.cvtColor(map, map3, Imgproc.COLOR_GRAY2RGB)
        page.convertTo(f, CvType.CV_32F); Core.multiply(f, map3, f); f.convertTo(page, CvType.CV_8U)
        listOf(map, polygon, map3, f).forEach(Mat::release)
    }

    /** A grey photo: a ramp with texture. */
    private fun greyPhoto(page: Mat, at: Rect) {
        val bytes = ByteArray(at.width * at.height * 3)
        for (y in 0 until at.height) for (x in 0 until at.width) {
            val v = (50 + 90 * x / at.width + ((x * 7 + y * 13) % 11) * 2).toByte()
            for (c in 0..2) bytes[(y * at.width + x) * 3 + c] = v
        }
        val part = page.submat(at); part.put(0, 0, bytes); part.release()
    }

    @Test
    fun `a faint pencil line stays visible on white paper`() {
        val page = page()
        for (y in listOf(1000.0, 1030.0, 1060.0)) Imgproc.rectangle(page, Point(80.0, y - 20), Point(820.0, y + 20), Scalar(205.0, 204.0, 202.0), -1)
        Imgproc.line(page, Point(100.0, 1030.0), Point(800.0, 1030.0), Scalar(180.0, 179.0, 178.0), 2)
        val out = look(page)
        val paper = mean(out, 200, 990, 400, 15).average(); val line = mean(out, 200, 1029, 400, 2).average()
        assertTrue("the paper is white ($paper)", paper > 250)
        assertTrue("the line is at least as clear as on the page ($paper, $line)", paper - line >= 25)
    }

    @Test
    fun `thin coloured strokes keep their colour and the paper beside them is white`() {
        val page = page()
        Imgproc.rectangle(page, Point(80.0, 980.0), Point(820.0, 1110.0), Scalar(205.0, 204.0, 202.0), -1)
        val pens = listOf(Scalar(190.0, 110.0, 112.0), Scalar(100.0, 120.0, 180.0), Scalar(200.0, 185.0, 110.0))
        pens.forEachIndexed { i, pen -> Imgproc.line(page, Point(100.0, 1000.0 + i * 40), Point(800.0, 1000.0 + i * 40), pen, 2) }
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) {
            val out = look(page, filter)
            pens.forEachIndexed { i, pen ->
                val stroke = mean(out, 200, 999 + i * 40, 400, 2)
                assertTrue("$filter pen $i keeps its colour (${stroke.toList()})", spread(stroke) >= 0.8 * spread(pen.`val`.copyOf(3)))
                assertTrue("$filter paper by pen $i", mean(out, 200, 1008 + i * 40, 400, 6).average() > 248)
            }
        }
        // None of them is lost in black and white.
        val bw = look(page, PageFilter.BW)
        for (i in 0..1) assertTrue("pen $i in black and white", mean(bw, 200, 999 + i * 40, 400, 2).average() < 60)
    }

    @Test
    fun `white paper under a violet light comes out white, a yellow sheet stays yellow and even`() {
        val violet = look(page(Scalar(178.0, 172.0, 203.0)))
        assertTrue("no violet left", spread(mean(violet, 300, 130, 200, 20)) < 8)

        val yellow = page(Scalar(225.0, 180.0, 50.0), Scalar(50.0, 40.0, 20.0))
        shade(yellow, listOf(Point(0.0, 0.0), Point(400.0, 0.0), Point(400.0, h.toDouble()), Point(0.0, h.toDouble())), 0.7, soft = 90.0)
        val out = look(yellow)
        val left = mean(out, 100, 130, 100, 20); val right = mean(out, 700, 130, 100, 20)
        assertTrue("still yellow (${right.toList()})", right[0] - right[2] > 100)
        for (c in 0..2) assertEquals("even in channel $c", right[c], left[c], 12.0)
    }

    @Test
    fun `a dim page half in the shade gets the page look`() {
        val page = page(Scalar(120.0, 118.0, 112.0), Scalar(30.0, 30.0, 30.0))
        shade(page, listOf(Point(0.0, 0.0), Point(620.0, 0.0), Point(500.0, h.toDouble()), Point(0.0, h.toDouble())), 0.5, soft = 20.0)
        val out = look(page)
        assertTrue("shaded paper is white", mean(out, 200, 130, 150, 20).average() > 245)
        assertTrue("lit paper is white", mean(out, 750, 130, 60, 20).average() > 245)
    }

    @Test
    fun `a hard shadow leaves no edge, and the print in it is as dark`() {
        val page = page()
        shade(page, listOf(Point(0.0, 500.0), Point(520.0, 420.0), Point(560.0, h.toDouble()), Point(0.0, h.toDouble())), 0.55)
        val out = look(page)
        for (x in 500 until 580 step 8) assertTrue("paper across the edge at $x", mean(out, x, 852, 8, 14).average() > 240)
        assertEquals("print", mean(out, 640, 940, 200, 14).average(), mean(out, 100, 940, 200, 14).average(), 30.0)
    }

    @Test
    fun `a grey photo and dark blocks on a page keep their tones`() {
        val page = page(from = 700)
        val at = Rect(120, 250, 640, 380)
        greyPhoto(page, at)
        Imgproc.rectangle(page, Point(80.0, 60.0), Point(820.0, 140.0), Scalar(40.0, 42.0, 48.0), -1)
        Imgproc.rectangle(page, Point(80.0, 160.0), Point(400.0, 220.0), Scalar(112.0, 112.0, 112.0), -1)
        val out = look(page)
        // Dividing the light out only: tones rise by paper white over paper as photographed.
        val gain = 255 / 204.0
        for (x in listOf(160, 400, 660)) assertEquals("photo at $x", mean(page, x, 400, 40, 40).average() * gain, mean(out, x, 400, 40, 40).average(), 18.0)
        assertEquals("mid-grey block", 112 * gain, mean(out, 150, 175, 200, 30).average(), 12.0)
        assertTrue("dark block is neither crushed nor washed out", mean(out, 150, 80, 500, 40).average() in 25.0..75.0)
        assertTrue("paper", mean(out, 820, 400, 50, 100).average() > 250)
        val bw = look(page, PageFilter.BW)
        assertTrue("the mid-grey block is solid in black and white", mean(bw, 150, 175, 200, 30).average() < 5)
    }

    @Test
    fun `photos and drawings are printed, a shadow from outside is light`() {
        val page = page(from = 700)
        greyPhoto(page, Rect(120, 120, 500, 300))
        Imgproc.circle(page, Point(700.0, 560.0), 90, Scalar(60.0, 60.0, 60.0), -1)
        shade(page, listOf(Point(0.0, 640.0), Point(420.0, 700.0), Point(430.0, h.toDouble()), Point(0.0, h.toDouble())), 0.6)
        val read = PageRegions.read(page); assertNotNull(read); read!!
        val scale = read.printed.cols() / w.toDouble()
        fun printed(x: Int, y: Int) = read.printed.get((y * scale).toInt(), (x * scale).toInt())[0]
        assertEquals("photo", 255.0, printed(370, 270), 1.0)
        assertEquals("drawing", 255.0, printed(700, 560), 1.0)
        assertEquals("shadow", 0.0, printed(200, 1000), 1.0)
        assertTrue("the light falls in the shadow", read.light.get((1000 * scale).toInt(), (200 * scale).toInt())[0] < 0.7 * read.light.get((1000 * scale).toInt(), (800 * scale).toInt())[0])
        read.release()
    }

    /** A pale box [share] as light as the paper, ruled round, with a line of dark text on it. */
    private fun header(page: Mat, at: Rect, share: Double) {
        Imgproc.rectangle(page, at, Scalar(205 * share, 204 * share, 202 * share), -1)
        Imgproc.rectangle(page, at, Scalar(60.0, 60.0, 60.0), 1)
        for (x in at.x + 20 until at.x + 240 step 14) if ((x / 14) % 7 != 0) Imgproc.rectangle(page, Point(x.toDouble(), at.y + 18.0), Point(x + 6.0, at.y + 30.0), Scalar(45.0, 45.0, 48.0), 2)
    }

    @Test
    fun `pale table headers keep their grey, evenly, under black text and across a shadow`() {
        val boxes = mapOf(0.80 to Rect(80, 80, 740, 48), 0.88 to Rect(80, 200, 740, 48), 0.94 to Rect(80, 320, 740, 48))
        for (shadow in listOf(false, true)) {
            val page = page(from = 500)
            boxes.forEach { (share, at) -> header(page, at, share) }
            if (shadow) shade(page, listOf(Point(520.0, 0.0), Point(w.toDouble(), 0.0), Point(w.toDouble(), 760.0), Point(780.0, 700.0)), 0.65, soft = 12.0)
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY)) {
                val out = look(page, filter)
                for ((share, at) in boxes) {
                    val left = mean(out, at.x + 330, at.y + 12, 60, 24).average(); val right = mean(out, at.x + 640, at.y + 12, 60, 24).average()
                    assertEquals("$filter $share shadow=$shadow", 255 * share, left, 8.0)
                    assertEquals("$filter $share is even, shadow=$shadow", left, right, 6.0)
                    assertTrue("$filter $share text", mean(out, at.x + 20, at.y + 18, 220, 12).average() < 0.72 * left)
                }
                assertTrue("$filter paper", mean(out, 330, 150, 200, 30).average() > 250)
            }
        }
    }

    @Test
    fun `a pale drawing stays, and no box is seen in blurred print, shade or a photo`() {
        val drawn = page(from = 500)
        Imgproc.circle(drawn, Point(300.0, 260.0), 90, Scalar(168.0, 167.0, 166.0), -1)
        assertEquals("drawing", 168 * 255 / 205.0, mean(look(drawn), 270, 230, 60, 60).average(), 8.0)

        val page = page(from = 560)
        greyPhoto(page, Rect(120, 100, 640, 380))
        shade(page, listOf(Point(0.0, 700.0), Point(420.0, 760.0), Point(430.0, h.toDouble()), Point(0.0, h.toDouble())), 0.7, soft = 3.0)
        Imgproc.GaussianBlur(page, page, Size(0.0, 0.0), 2.5)
        val read = PageRegions.read(page); assertNotNull(read); read!!
        assertEquals("pale fills", 0, Core.countNonZero(read.fills))
        read.release()
    }

    @Test
    fun `the shadow of a finger or a pen held over the page is no pale box`() {
        for (soft in listOf(3.0, 5.0)) for (lean in listOf(60.0, 90.0, 120.0)) {
            val page = page()
            shade(page, listOf(Point(400.0, 300.0), Point(520.0, 300.0), Point(530.0 + lean, 900.0), Point(410.0 + lean, 900.0)), 0.85, soft)
            val read = PageRegions.read(page); assertNotNull(read); read!!
            assertEquals("pale fills under a finger's shadow, edge $soft, leaning $lean", 0, Core.countNonZero(read.fills))
            read.release()
        }
    }

    @Test
    fun `a preview and the saved page decide alike whatever share of the page is a picture`() {
        for (share in listOf(0.35, 0.5, 0.55, 0.6, 0.7)) {
            val page = page(from = 1040)
            val height = (h * share).toInt()
            for (y in 0 until height) Imgproc.line(page, Point(60.0, 60.0 + y), Point(w - 60.0, 60.0 + y), Scalar(40 + 120.0 * y / height, 90 + 60.0 * y / height, 60.0), 1)
            val small = keep(Mat()); Imgproc.resize(page, small, Size(w * 0.6, h * 0.6), 0.0, 0.0, Imgproc.INTER_AREA)
            val saved = mean(look(page), 100, 100, w - 200, h - 200); val preview = mean(look(small, preview = true), 60, 60, (w * 0.6).toInt() - 120, (h * 0.6).toInt() - 120)
            for (c in 0..2) assertTrue("picture share $share (${saved.toList()}, ${preview.toList()})", abs(saved[c] - preview[c]) < 6)
        }
    }

    @Test
    fun `a photograph is not taken for a page`() {
        val photo = keep(Mat(h, w, CvType.CV_8UC3))
        val bytes = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) { val i = (y * w + x) * 3; val n = (x * 31 + y * 17) % 60
            bytes[i] = min(255, 60 + n + x / 12).toByte(); bytes[i + 1] = max(0, 110 + n - y / 20).toByte(); bytes[i + 2] = (30 + n).toByte() }
        photo.put(0, 0, bytes)
        assertEquals(0.0, PageRegions.weight(photo, paper = 0.1, strong = false), 0.0)
        assertEquals(1.0, PageRegions.weight(page(), paper = 0.1, strong = false), 0.0)
    }

    /** [page] under a light that goes from [left] to [right] (R, G, B, each 0 to 1) across it. */
    private fun lit(page: Mat, left: DoubleArray, right: DoubleArray): Mat {
        val b = ByteArray(w * h * 3).also { page.get(0, 0, it) }
        for (y in 0 until h) for (x in 0 until w) {
            val t = 1 / (1 + kotlin.math.exp((x.toDouble() / w + 0.4 * y / h - 0.7) * -7))
            for (c in 0..2) { val i = (y * w + x) * 3 + c; b[i] = ((b[i].toInt() and 0xFF) * (left[c] + (right[c] - left[c]) * t)).toInt().toByte() }
        }
        page.put(0, 0, b)
        return page
    }

    private fun assertWhite(what: String, out: Mat) {
        for ((x, y) in listOf(20 to 40, 820 to 40, 20 to 1120, 820 to 1120, 400 to 76)) {
            val paper = mean(out, x, y, 50, 12)
            assertTrue("$what: paper at $x, $y is ${paper.toList()}", paper.min() > 236 && spread(paper) < 14)
        }
    }

    /** F822: a page in a dark room was taken for a photo of a dark room and stayed dark grey. */
    @Test fun aPageInADarkRoomComesOutWhite() {
        val dim = doubleArrayOf(0.36, 0.35, 0.34)
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY)) assertWhite("$filter", look(lit(page(), dim, dim), filter))
    }

    /** F822: one light colour was looked for, so the side of the page away from the lamp stayed dark and turned blue. */
    @Test fun aPageUnderTwoLightsComesOutWhite() {
        val shade = doubleArrayOf(0.35, 0.35, 0.35)
        for (lamp in listOf(doubleArrayOf(0.95, 0.78, 0.52), doubleArrayOf(0.50, 0.64, 0.80))) {
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) assertWhite("$filter, lamp ${lamp.toList()}", look(lit(page(), lamp, shade), filter))
        }
    }

    /** The other half of the rule: a sheet that is blue everywhere is blue paper, also with a shadow on it. */
    @Test fun aBlueSheetHalfInTheShadeStaysBlue() {
        val sheet = lit(page(paper = Scalar(140.0, 180.0, 225.0)), doubleArrayOf(1.0, 1.0, 1.0), doubleArrayOf(0.6, 0.6, 0.6))
        val out = look(sheet)
        for (x in listOf(20, 820)) { val paper = mean(out, x, 40, 50, 12); assertTrue("at $x: ${paper.toList()}", paper[2] - paper[0] > 25) }
    }

    /** Wood in a dark room is smooth, has dark strokes and is a little redder on one side, but it is not a page. */
    @Test fun aDimWoodenTableIsNotTakenForAPage() {
        val wood = keep(Mat(h, w, CvType.CV_8UC3)); val b = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val grain = 0.94 + 0.06 * kotlin.math.sin(y / 9.0 + 3 * kotlin.math.sin(x / 90.0))
            val blue = 40.0 + 12.0 * x / w
            for (c in 0..2) b[(y * w + x) * 3 + c] = (doubleArrayOf(90.0, 70.0, blue)[c] * grain).toInt().toByte()
        }
        wood.put(0, 0, b)
        val mean = mean(look(wood), 0, 0, w, h)
        assertTrue("wood came out ${mean.toList()}", mean.average() < 150)
    }
}
