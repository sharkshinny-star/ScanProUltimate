package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/**
 * T74 filter quality, in the app's own build (the measurements are in `scripts/scan-bench`, mode `t74`):
 * black and white keeps faint strokes and leaves paper clean, text-edge sharpening cannot ring, and coloured paper keeps
 * its tint under Auto and Colour while light's colour is still taken out.
 */
class FilterQualityT74Test {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 400
    private val h = 560

    /** Thin strokes, as pencil and print are: bars 2 px wide every 6 px, in bands of 10 rows every 30 rows. */
    private fun isText(x: Int, y: Int) = y in 60..500 && y % 30 < 10 && x in 30..370 && x % 6 < 2

    /** A page of [paper] with thin lines of [ink] text, lit by constant per-channel [light], plus Gaussian [noise]. */
    private fun page(paper: IntArray, ink: Int, light: DoubleArray = doubleArrayOf(1.0, 1.0, 1.0), noise: Double = 0.0): Mat {
        val bytes = ByteArray(w * h * 3)
        val random = Random(7)
        for (y in 0 until h) for (x in 0 until w) {
            val text = isText(x, y)
            for (c in 0 until 3) {
                val base = if (text) ink * paper[c] / 245.0 else paper[c].toDouble()
                bytes[(y * w + x) * 3 + c] = (base * light[c] + noise * random.nextGaussian()).toInt().coerceIn(0, 255).toByte()
            }
        }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun mask(text: Boolean): Mat {
        val m = Mat.zeros(h, w, CvType.CV_8U)
        for (y in 0 until h) for (x in 0 until w) if (isText(x, y) == text && (text || (y in 20..540 && x in 10..390 && !nearText(x, y)))) m.put(y, x, byteArrayOf(-1))
        return m
    }

    private fun nearText(x: Int, y: Int): Boolean {
        for (dy in -4..4) for (dx in -4..4) if (isText(x + dx, y + dy)) return true
        return false
    }

    /** Share (0..1) of the pixels under [m] that are black (grey below 128) in [image]. */
    private fun blackShare(image: Mat, m: Mat): Double {
        val gray = Mat(); Imgproc.cvtColor(image, gray, Imgproc.COLOR_RGB2GRAY)
        val black = Mat(); Imgproc.threshold(gray, black, 128.0, 255.0, Imgproc.THRESH_BINARY_INV)
        val on = Mat(); Core.bitwise_and(black, m, on)
        val share = Core.countNonZero(on).toDouble() / Core.countNonZero(m)
        listOf(gray, black, on).forEach(Mat::release)
        return share
    }

    /** The paper's mean colour in a strip between two text lines, as (max - min) / max (0 neutral). */
    private fun paperChroma(image: Mat): Double {
        val strip = image.submat(72, 74, 40, 360)
        val mean = Core.mean(strip).`val`
        strip.release()
        val hi = maxOf(mean[0], mean[1], mean[2]); val lo = minOf(mean[0], mean[1], mean[2])
        return (hi - lo) / hi
    }

    private fun paperMin(image: Mat): Double {
        val strip = image.submat(72, 74, 40, 360)
        val mean = Core.mean(strip).`val`
        strip.release()
        return minOf(mean[0], mean[1], mean[2])
    }

    private val white = intArrayOf(245, 243, 238)

    // ---- black and white -----------------------------------------------------------------------------------

    @Test
    fun blackAndWhiteKeepsPencilInADimRoomWhereTheOldRuleLostIt() {
        // Pencil (grey 185) on paper in a dim, tungsten-lit room: the stroke is only about 20 grey levels darker than the paper.
        val source = page(white, ink = 185, light = doubleArrayOf(0.36, 0.30, 0.22), noise = 6.0)
        val text = mask(true)
        val oldRule = MatFilters.adaptiveBlackWhite(source.clone())
        val newRule = MatFilters.blackWhiteDocument(source.clone())
        val before = blackShare(oldRule, text)
        val after = blackShare(newRule, text)
        listOf(oldRule, newRule, source, text).forEach(Mat::release)
        assertTrue("the new rule keeps the pencil ($after)", after >= 0.95)
        assertTrue("and keeps more of it than the old rule ($before)", after > before + 0.1)
    }

    @Test
    fun blackAndWhiteLeavesNoteSpecksOnNoisyPaper() {
        val source = page(white, ink = 40, light = doubleArrayOf(0.5, 0.5, 0.5), noise = 4.0)
        val paper = mask(false)
        val out = MatFilters.blackWhiteDocument(source)
        val specks = blackShare(out, paper)
        listOf(out, paper).forEach(Mat::release)
        assertTrue("paper specks $specks", specks < 0.001)
    }

    @Test
    fun blackAndWhiteKeepsAMidToneBlockToItsEdge() {
        // T74 review: on the golden page the red block (x 170 to 214, luminance about 91) lost its last 5 px, because
        // inside it the closing check's "paper" was the block itself. Every column of it must stay black.
        val out = MatFilters.blackWhiteDocument(SyntheticPage.create())
        for (x in 172..212) {
            val column = out.submat(244, 286, x, x + 1)
            val mean = Core.mean(column).`val`[0]
            column.release()
            assertTrue("column $x of the red block is $mean", mean < 10.0)
        }
        out.release()
    }

    @Test
    fun blackAndWhiteStillFillsASolidBlock() {
        val source = page(white, ink = 40)
        Imgproc.rectangle(source, org.opencv.core.Rect(100, 520, 120, 30), Scalar(30.0, 30.0, 34.0), -1)
        val out = MatFilters.blackWhiteDocument(source)
        val block = out.submat(526, 544, 108, 212)
        val black = Core.mean(block).`val`[0]
        block.release(); out.release()
        assertTrue("block mean $black", black < 10.0)
    }

    // ---- sharpening ----------------------------------------------------------------------------------------

    /** A page-sized soft step, 4 px wide, from ink 60 to paper 200 (the mask's sigma follows the picture's size). */
    private fun edge(): Mat {
        val width = 3000
        val bytes = ByteArray(width * 40 * 3)
        for (y in 0 until 40) for (x in 0 until width) {
            val t = ((x - 1498) / 4.0).coerceIn(0.0, 1.0)
            val v = (60 + 140 * t).toInt()
            for (c in 0 until 3) bytes[(y * width + x) * 3 + c] = v.toByte()
        }
        return Mat(40, width, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun range(m: Mat): Pair<Double, Double> {
        val g = Mat(); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
        val r = Core.minMaxLoc(g); g.release()
        return r.minVal to r.maxVal
    }

    private fun steepest(m: Mat): Double {
        val g = Mat(); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
        val gx = Mat(); Imgproc.Sobel(g, gx, CvType.CV_32F, 1, 0)
        val r = Core.minMaxLoc(gx); g.release(); gx.release()
        return r.maxVal
    }

    @Test
    fun textSharpeningNeverRingsAndSteepensTheEdge() {
        val plain = edge()
        val (lo, hi) = range(plain)
        val steepBefore = steepest(plain)
        val guarded = MatFilters.sharpenText(plain.clone(), 0.8, guard = true)
        val unguarded = MatFilters.sharpenText(plain.clone(), 0.8, guard = false)
        val (gLo, gHi) = range(guarded)
        val (uLo, uHi) = range(unguarded)
        val steepAfter = steepest(guarded)
        listOf(plain, guarded, unguarded).forEach(Mat::release)
        assertTrue("guarded stays inside $lo..$hi: $gLo..$gHi", gLo >= lo - 0.5 && gHi <= hi + 0.5)
        assertTrue("an unguarded mask rings: $uLo..$uHi", uHi > hi + 3 || uLo < lo - 3)
        assertTrue("the edge is steeper ($steepBefore -> $steepAfter)", steepAfter > steepBefore * 1.1)
    }

    // ---- coloured paper ------------------------------------------------------------------------------------

    private val yellow = intArrayOf(252, 238, 158)
    private val pink = intArrayOf(250, 214, 226)
    private val blue = intArrayOf(186, 214, 250)

    private fun look(source: Mat, filter: PageFilter): Mat = MatFilters.look(source, filter, PageAdjustments(enhance = true))

    @Test
    fun yellowPinkAndBluePaperKeepTheirTintUnderAutoAndColour() {
        for ((name, paper, wanted) in listOf(Triple("yellow", yellow, 0.2), Triple("pink", pink, 0.10), Triple("blue", blue, 0.15))) {
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) {
                val out = look(page(paper, ink = 40), filter)
                val chroma = paperChroma(out)
                out.release()
                assertTrue("$name under $filter keeps its tint ($chroma, wanted $wanted)", chroma >= wanted)
            }
        }
    }

    @Test
    fun greyAndBlackAndWhiteMakeColouredPaperWhite() {
        val grey = look(page(yellow, ink = 40), PageFilter.GRAY)
        assertTrue("grey paper is neutral and light (${paperChroma(grey)}, ${paperMin(grey)})", paperChroma(grey) < 0.01 && paperMin(grey) >= 235)
        grey.release()
        val bw = look(page(yellow, ink = 40), PageFilter.BW)
        assertTrue("black and white paper is white (${paperMin(bw)})", paperMin(bw) >= 250)
        bw.release()
    }

    @Test
    fun theLightsColourIsStillTakenOut() {
        val cases = listOf(
            "a warm lamp" to doubleArrayOf(1.0, 0.84, 0.62),
            "a dim tungsten room" to doubleArrayOf(0.36, 0.30, 0.22),
            "a green-blue office light" to doubleArrayOf(0.80, 0.97, 0.90),
            "a candle" to doubleArrayOf(1.0, 0.72, 0.42)
        )
        for ((name, light) in cases) for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) {
            val out = look(page(white, ink = 40, light = light), filter)
            val chroma = paperChroma(out)
            out.release()
            assertTrue("white paper under $name stays neutral under $filter ($chroma)", chroma < 0.04)
        }
    }

    @Test
    fun theFilterStripShowsTheSamePixelsAsTheSavedPageForColouredPaper() {
        // The strip runs the enhance step once and every filter after it (eachLook); saving runs the whole look per filter.
        for ((name, paper) in listOf("yellow" to yellow, "pink" to pink, "blue" to blue, "white" to white)) {
            val source = page(paper, ink = 40)
            val strip = ImageProcessor.eachLook(source, PageAdjustments(enhance = true)) { m -> ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it) } }
            for (filter in PageFilter.entries) {
                val saved = MatFilters.look(source.clone(), filter, PageAdjustments(enhance = true))
                val bytes = ByteArray((saved.total() * saved.channels()).toInt()).also { saved.get(0, 0, it) }
                saved.release()
                assertTrue("$name under $filter: the strip and the saved page agree", bytes.contentEquals(strip.getValue(filter)))
            }
            source.release()
        }
    }

    @Test
    fun theTintRuleSeparatesPaperFromLight() {
        // (paper colour / its brightest channel, brightness): what the photo says about the paper.
        fun ratio(r: Int, g: Int, b: Int) = doubleArrayOf(r / 255.0, g / 255.0, b / 255.0).let { v -> val m = v.max(); doubleArrayOf(v[0] / m, v[1] / m, v[2] / m) }
        assertNotNull("yellow paper", AutoEnhance.paperTint(ratio(252, 238, 158), 0.97))
        assertNotNull("pink paper", AutoEnhance.paperTint(ratio(250, 214, 226), 0.97))
        assertNotNull("blue paper", AutoEnhance.paperTint(ratio(186, 214, 250), 0.97))
        assertNull("white paper under a warm lamp", AutoEnhance.paperTint(ratio(255, 214, 158), 0.95))
        assertNull("a candle", AutoEnhance.paperTint(ratio(255, 184, 107), 0.95))
        assertNull("a dim tungsten room", AutoEnhance.paperTint(ratio(92, 77, 56), 0.36))
        assertNull("a green office tube", AutoEnhance.paperTint(ratio(204, 247, 230), 0.97))
        assertNull("a hint of cool shade", AutoEnhance.paperTint(ratio(238, 246, 255), 0.96))
        assertNull("a dim yellow paper in the evening", AutoEnhance.paperTint(ratio(252, 238, 158), 0.35))
        val tint = AutoEnhance.paperTint(ratio(252, 238, 158), 0.97)!!
        assertTrue("a strong tint is held back to a saturation of 0.28 (${1 - tint.min()})", 1 - tint.min() <= 0.2801)
        assertEquals(1.0, tint[0], 1e-9)
    }
}
