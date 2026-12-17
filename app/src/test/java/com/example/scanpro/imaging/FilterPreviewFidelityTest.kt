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
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.Random
import kotlin.math.max

/**
 * Filter fidelity (2026-12-17, `scan-bench fidelity`): a preview is a faithful small version of the saved page. The review
 * filters a 1,280 px copy and the filter strip a 360 px one, while the page is saved at 3,400 px; every size-dependent step
 * (sharpening radius, Sauvola window and closing, B&W's solid-ink median, the shadow estimate's kernels) now follows the
 * picture's size, and a B&W preview is thresholded at twice its size and averaged down. Also: Grey keeps a highlighter
 * visible, and the saved B&W page stays pure black and white.
 */
class FilterPreviewFidelityTest {
    @Before fun opencv() = NativeOpenCv.require()

    /**
     * A page [w] × [h] drawn at any size from the same layout: text lines of thin strokes (a few per cent of the width), a
     * blue pen line, a yellow highlighter bar, a grey photo gradient, light falling off to the right, sensor noise and a
     * slight lens blur.
     */
    private fun page(w: Int, h: Int, noise: Double = 2.0): Mat {
        val bytes = ByteArray(w * h * 3)
        val random = Random(5)
        for (y in 0 until h) for (x in 0 until w) {
            val u = x.toDouble() / w; val v = y.toDouble() / h
            val light = 1.0 - 0.18 * u
            // Strokes: vertical bars 0.25 % of the width wide every 1.2 %, in line bands.
            val inLine = (v * 40).let { it - it.toInt() } < 0.35 && v in 0.08..0.55 && u in 0.08..0.92
            val stroke = inLine && (u * 83).let { it - it.toInt() } < 0.22
            val pen = v in 0.60..0.605 && u in 0.1..0.7
            val highlighter = v in 0.64..0.66 && u in 0.1..0.6
            val photo = v in 0.72..0.92 && u in 0.15..0.85
            val rgb = when {
                stroke -> intArrayOf(40, 40, 45)
                pen -> intArrayOf(40, 60, 170)
                highlighter -> intArrayOf(250, 240, 90)
                photo -> (150 + 90 * (u - 0.15) / 0.7).toInt().let { intArrayOf(it, it - 4, it - 8) }
                else -> intArrayOf(240, 238, 232)
            }
            for (c in 0 until 3) bytes[(y * w + x) * 3 + c] = (rgb[c] * light + noise * random.nextGaussian()).toInt().coerceIn(0, 255).toByte()
        }
        // A lens blur of about one pixel on a 1,800 px page, in proportion, as on a sharp phone photo.
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes); Imgproc.GaussianBlur(it, it, Size(0.0, 0.0), max(w, h) / 2400.0) }
    }

    private fun shrunk(image: Mat, size: Size): Mat = Mat().also { Imgproc.resize(image, it, size, 0.0, 0.0, Imgproc.INTER_AREA) }

    /** Mean absolute grey difference of [a] and [b], both softened by σ 1 px (a stroke edge one pixel off counts little). */
    private fun difference(a: Mat, b: Mat): Double {
        val x = Mat(); val y = Mat(); val d = Mat()
        Imgproc.GaussianBlur(a, x, Size(0.0, 0.0), 1.0); Imgproc.GaussianBlur(b, y, Size(0.0, 0.0), 1.0)
        Core.absdiff(x, y, d)
        val mean = Core.mean(d).`val`.take(3).average()
        listOf(x, y, d).forEach(Mat::release)
        return mean
    }

    private companion object {
        /** Mean grey difference allowed between a preview and the saved page shrunk to its size. */
        const val LIMIT = 2.5
    }

    @Test
    fun `a preview looks like the saved page shrunk to its size`() {
        // Saved at 1,800 × 2,400 against a 904 px preview: the same ratio as 3,400 against the review's 1,280. Measured on
        // this page: 0.3-1.2 grey levels for the colour filters, B&W 1.4-1.6 (2.4-2.9 when thresholded at preview size).
        val full = page(1800, 2400)
        val small = shrunk(full, Size(678.0, 904.0))
        try {
            for (enhance in listOf(false, true)) for (filter in PageFilter.entries) {
                val adjustments = PageAdjustments.DEFAULT.copy(enhance = enhance)
                val saved = MatFilters.look(full.clone(), filter, adjustments)
                val preview = MatFilters.look(small.clone(), filter, adjustments, preview = true)
                val savedSmall = shrunk(saved, preview.size())
                val diff = difference(savedSmall, preview)
                assertTrue("$filter enhance=$enhance: preview differs from the shrunk saved page by $diff", diff < LIMIT)
                if (filter == PageFilter.BW) {
                    // Thresholded at its own size, as before, the B&W preview's strokes were heavier than the saved page's.
                    val plain = MatFilters.look(small.clone(), filter, adjustments, preview = false)
                    val plainDiff = difference(savedSmall, plain)
                    assertTrue("enhance=$enhance: supersampled B&W preview $diff against plain $plainDiff", diff < 0.8 * plainDiff)
                    plain.release()
                }
                listOf(saved, preview, savedSmall).forEach(Mat::release)
            }
        } finally {
            full.release(); small.release()
        }
    }

    @Test
    fun `the saved black and white page stays pure black and white, a preview has soft edges`() {
        val full = page(1200, 1600)
        val small = shrunk(full, Size(450.0, 600.0))
        val saved = MatFilters.look(full.clone(), PageFilter.BW, PageAdjustments.DEFAULT)
        val preview = MatFilters.look(small.clone(), PageFilter.BW, PageAdjustments.DEFAULT, preview = true)
        try {
            val bytes = saved.toBytes()
            assertTrue("saved B&W has only black and white", bytes.all { it.u() == 0 || it.u() == 255 })
            val previewBytes = preview.toBytes()
            assertTrue("the preview's edges are grey, like the saved page shrunk", previewBytes.count { it.u() in 20..235 } > previewBytes.size / 1000)
        } finally {
            listOf(full, small, saved, preview).forEach(Mat::release)
        }
    }

    @Test
    fun `black and white strokes keep their weight at every page size`() {
        // The solid-ink median and Sauvola's window follow the page: the ink share is the same at the old B&W size (2,200 px)
        // and the new one (3,300 px), so raising the size does not change the look (measured 9.97 % and 10.41 %).
        fun inkShare(h: Int): Double {
            val src = page(h * 3 / 4, h)
            val bw = MatFilters.look(src, PageFilter.BW, PageAdjustments.DEFAULT.copy(enhance = false))
            val gray = Mat(); Imgproc.cvtColor(bw, gray, Imgproc.COLOR_RGB2GRAY)
            val share = 1.0 - Core.countNonZero(gray).toDouble() / gray.total()
            bw.release(); gray.release()
            return share
        }
        val small = inkShare(2200); val large = inkShare(3300)
        assertEquals("ink share at 2,200 px ($small) and 3,300 px ($large)", small, large, max(0.004, 0.08 * large))
    }

    @Test
    fun `grey keeps a yellow highlighter and a blue pen visible`() {
        val src = page(900, 1200)
        for (enhance in listOf(false, true)) {
            val grey = MatFilters.look(src.clone(), PageFilter.GRAY, PageAdjustments.DEFAULT.copy(enhance = enhance))
            val g = Mat(); Imgproc.cvtColor(grey, g, Imgproc.COLOR_RGB2GRAY)
            fun mean(v0: Double, v1: Double, u0: Double, u1: Double) =
                Core.mean(g.submat((v0 * 1200).toInt(), (v1 * 1200).toInt(), (u0 * 900).toInt(), (u1 * 900).toInt())).`val`[0]
            val paper = mean(0.67, 0.70, 0.2, 0.5)
            val highlighter = mean(0.643, 0.657, 0.2, 0.5)
            // Plain luminance put the bar about 25 levels under the paper; it now stands about 60 under it.
            assertTrue("enhance=$enhance: highlighter $highlighter against paper $paper", paper - highlighter > 45)
            assertTrue("enhance=$enhance: paper stays white ($paper)", paper > 245)
            grey.release(); g.release()
        }
        src.release()
    }

    @Test
    fun `sharpening radius follows the page size with a half-pixel floor`() {
        fun sigma(w: Int, h: Int) = Mat(h, w, CvType.CV_8UC3).let { m -> MatFilters.sharpenSigma(m).also { m.release() } }
        assertEquals(3400 / 1500.0, sigma(2550, 3400), 1e-9)
        assertEquals(1280 / 1500.0, sigma(960, 1280), 1e-9)
        assertEquals(0.5, sigma(270, 360), 1e-9)
        assertEquals(5, MatFilters.solidInkMedian(2200))
        assertEquals(7, MatFilters.solidInkMedian(3400))
        assertEquals(3, MatFilters.solidInkMedian(1280))
    }
}
