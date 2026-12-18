package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import java.util.Random
import kotlin.math.sqrt

/**
 * T98 (F412) filter fidelity, in the app's own build (the measurements are in `scripts/scan-bench`, mode `enhance`): the
 * colour filters keep coloured areas within 6 CIE76 units of their colour, no filter lowers the text contrast of the
 * page as photographed, and Whiteboard no longer lightens grey print.
 */
class FilterFidelityT98Test {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 400
    private val h = 560
    private val paper = intArrayOf(248, 247, 242)
    private val colours = listOf(intArrayOf(200, 40, 40), intArrayOf(40, 140, 60), intArrayOf(40, 70, 180), intArrayOf(220, 170, 30), intArrayOf(120, 60, 150))

    /** Thin text bars (2 px wide every 6 px, bands of 10 rows every 30 rows) above five colour blocks of 64 x 60. */
    private fun isText(x: Int, y: Int) = y in 40..380 && y % 30 < 10 && x in 30..370 && x % 6 < 2
    private fun block(i: Int) = Rect(20 + i * 76, 440, 64, 60)

    /** The page with [ink] text, lit by [light] (per channel, a function of x), plus Gaussian [noise]. */
    private fun page(ink: Int = 30, noise: Double = 0.0, light: (Int) -> DoubleArray = { doubleArrayOf(1.0, 1.0, 1.0) }): Mat {
        val bytes = ByteArray(w * h * 3)
        val random = Random(11)
        val rects = (0 until 5).map(::block)
        for (y in 0 until h) for (x in 0 until w) {
            val inBlock = rects.indexOfFirst { x >= it.x && x < it.x + it.width && y >= it.y && y < it.y + it.height }
            val l = light(x)
            for (c in 0 until 3) {
                val base = when {
                    inBlock >= 0 -> colours[inBlock][c].toDouble()
                    isText(x, y) -> ink.toDouble()
                    else -> paper[c].toDouble()
                }
                bytes[(y * w + x) * 3 + c] = (base * l[c] + noise * random.nextGaussian()).toInt().coerceIn(0, 255).toByte()
            }
        }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun lab(image: Mat): Mat {
        val f = Mat(); image.convertTo(f, CvType.CV_32FC3, 1 / 255.0)
        val lab = Mat(); Imgproc.cvtColor(f, lab, Imgproc.COLOR_RGB2Lab)
        f.release()
        return lab
    }

    /** Mean CIE76 distance of the five blocks' inner areas between [image] and [truth]. */
    private fun blockDeltaE(image: Mat, truth: Mat): Double {
        val a = lab(image); val b = lab(truth)
        val d = (0 until 5).map { i ->
            val r = block(i).let { Rect(it.x + 10, it.y + 10, it.width - 20, it.height - 20) }
            val x = Core.mean(a.submat(r)).`val`; val y = Core.mean(b.submat(r)).`val`
            sqrt((x[0] - y[0]) * (x[0] - y[0]) + (x[1] - y[1]) * (x[1] - y[1]) + (x[2] - y[2]) * (x[2] - y[2]))
        }
        a.release(); b.release()
        return d.average()
    }

    /** Paper L* minus ink L*, on the text bars and the paper between the text bands. */
    private fun textContrast(image: Mat): Double {
        val l = lab(image).let { m -> Mat().also { Core.extractChannel(m, it, 0); m.release() } }
        var ink = 0.0; var inkN = 0; var bare = 0.0; var bareN = 0
        val row = FloatArray(w)
        for (y in 40..380) {
            l.get(y, 0, row)
            for (x in 30..370) {
                if (isText(x, y)) { ink += row[x]; inkN++ } else if (y % 30 in 15..25) { bare += row[x]; bareN++ }
            }
        }
        l.release()
        return bare / bareN - ink / inkN
    }

    @Test
    fun `auto keeps coloured blocks within 6 of their colour and Magic Colour boosts them within 30`() {
        val truth = page()
        val shade: (Int) -> DoubleArray = { x -> val d = 1.0 - 0.45 * x / w; doubleArrayOf(d * 1.03, d * 0.99, d * 0.90) }
        for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) {
            for ((name, input) in listOf("clean" to page(), "side light" to page(light = shade), "warm cast" to page(light = { doubleArrayOf(1.02, 0.97, 0.84) }))) {
                val out = MatFilters.look(input, filter, PageAdjustments.DEFAULT)
                val dE = blockDeltaE(out, truth)
                out.release()
                // Magic Colour boosts colour on purpose (2026-12-18, so it differs from Auto Clean): a looser limit, the hue stays.
                val limit = if (filter == PageFilter.COLOR) 30.0 else 6.0
                assertTrue("$filter on the $name page: blocks are $dE off their colour (target under $limit)", dE < limit)
            }
        }
        truth.release()
    }

    @Test
    fun `no filter lowers the text contrast of the page`() {
        val pages = listOf(page(ink = 30), page(ink = 110), page(ink = 120, noise = 4.0), page(ink = 90, light = { doubleArrayOf(0.42, 0.42, 0.40) }))
        for ((i, input) in pages.withIndex()) {
            val before = textContrast(input)
            for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY, PageFilter.BW, PageFilter.WHITEBOARD)) {
                for (enhance in listOf(true, false)) {
                    val out = MatFilters.look(input.clone(), filter, PageAdjustments(enhance = enhance))
                    val after = textContrast(out)
                    out.release()
                    assertTrue("page $i, $filter, enhance $enhance: text contrast $before -> $after", after >= before - 0.5)
                }
            }
            input.release()
        }
    }

    @Test
    fun `whiteboard never lightens grey print and still whitens a light board`() {
        // Grey print at 120 on a 200 board, and a red marker stroke.
        val bytes = ByteArray(30 * 3 * 3)
        fun set(p: Int, r: Int, g: Int, b: Int) { bytes[p * 3] = r.toByte(); bytes[p * 3 + 1] = g.toByte(); bytes[p * 3 + 2] = b.toByte() }
        for (p in 0 until 90) set(p, 200, 200, 200)
        for (p in 0 until 10) set(p, 120, 120, 120)
        for (p in 10 until 20) set(p, 200, 40, 40)
        val input = Mat(3, 30, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
        val out = MatFilters.whiteboard(input)
        val result = ByteArray(bytes.size).also { out.get(0, 0, it) }
        out.release()
        fun u(i: Int) = result[i].toInt() and 0xFF
        assertTrue("grey print stays as dark or darker (${u(0)})", u(0) <= 120)
        assertTrue("the board turns white (${u(60 * 3)})", u(60 * 3) >= 250)
        assertTrue("the red marker stays red (${u(10 * 3)}, ${u(10 * 3 + 1)})", u(10 * 3) - u(10 * 3 + 1) > 120)
    }

    @Test
    fun `levels reach neutral pixels in full and leave coloured ones as they are`() {
        val input = Mat(64, 64, CvType.CV_8UC3)
        val bytes = ByteArray(64 * 64 * 3)
        for (y in 0 until 64) for (x in 0 until 64) {
            val c = if (x < 32) intArrayOf(100, 100, 100) else intArrayOf(40, 70, 180)
            for (k in 0 until 3) bytes[(y * 64 + x) * 3 + k] = c[k].toByte()
        }
        input.put(0, 0, bytes)
        val invert = Mat(1, 256, CvType.CV_8U).also { m -> m.put(0, 0, ByteArray(256) { (255 - it).toByte() }) }
        MatFilters.onNeutralPixels(input, invert)
        val out = ByteArray(bytes.size).also { input.get(0, 0, it) }
        invert.release(); input.release()
        assertEquals("a neutral pixel takes the table", 155, out[(10 * 64 + 4) * 3].toInt() and 0xFF)
        assertEquals("a coloured pixel keeps its value", 180, out[(10 * 64 + 60) * 3 + 2].toInt() and 0xFF)
    }
}
