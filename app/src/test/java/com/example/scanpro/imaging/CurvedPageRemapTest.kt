package com.example.scanpro.imaging

import com.example.scanpro.imaging.CurvedPage.Pt
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * The flattening of a curved page ([CurvedPage.remap]) samples the photo bicubically (2026-12-16; it was bilinear, which
 * softened every book page). Checked against a picture whose value is known between pixels, so the ideal flattened page
 * can be computed exactly.
 */
class CurvedPageRemapTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 420
    private val h = 520

    /** A band-limited "fine print" pattern: its true value at any point, not only at pixel centres. */
    private fun g(x: Double, y: Double): Double =
        128 + 55 * sin(2 * PI * (0.23 * x + 0.04 * y)) + 45 * sin(2 * PI * (0.03 * x + 0.29 * y)) + 15 * sin(2 * PI * (0.17 * x - 0.19 * y))

    private fun photo(): Mat {
        val bytes = ByteArray(w * h) { i -> g((i % w).toDouble(), (i / w).toDouble()).roundToInt().coerceIn(0, 255).toByte() }
        return Mat(h, w, CvType.CV_8UC1).also { it.put(0, 0, bytes) }
    }

    /** A book page: the top and bottom edges bow by different amounts, the sides lean in. */
    private class Edges(val top: Array<Pt>, val bottom: Array<Pt>, val left: Array<Pt>, val right: Array<Pt>)

    private fun edges(columns: Int = 360, rows: Int = 450): Edges {
        val tl = Pt(30f, 40f); val tr = Pt(392f, 28f); val br = Pt(400f, 488f); val bl = Pt(22f, 496f)
        fun control(a: Pt, b: Pt, bow: Pt) = CurvedPage.control(a, Pt((a.x + b.x) / 2 + bow.x, (a.y + b.y) / 2 + bow.y), b)
        return Edges(
            CurvedPage.evenlySpaced(tl, control(tl, tr, Pt(0f, 22f)), tr, columns),
            CurvedPage.evenlySpaced(bl, control(bl, br, Pt(0f, 13f)), br, columns),
            CurvedPage.evenlySpaced(tl, control(tl, bl, Pt(0f, 0f)), bl, rows),
            CurvedPage.evenlySpaced(tr, control(tr, br, Pt(0f, 0f)), br, rows),
        )
    }

    private fun Mat.bytes(): ByteArray = ByteArray((total() * channels()).toInt()).also { get(0, 0, it) }

    /** PSNR of [out] against the exact pattern at each output pixel's source position (a 4-pixel border is ignored). */
    private fun psnr(out: Mat, e: Edges): Double {
        val columns = e.top.size; val rows = e.left.size
        val xs = FloatArray(rows * columns); val ys = FloatArray(rows * columns)
        CurvedPage.fillRows(e.top, e.bottom, e.left, e.right, 0, rows, xs, ys)
        val got = out.bytes()
        var sum = 0.0; var n = 0
        for (r in 4 until rows - 4) for (c in 4 until columns - 4) {
            val i = r * columns + c
            val d = got[i].u() - g(xs[i].toDouble(), ys[i].toDouble())
            sum += d * d; n++
        }
        return 10 * log10(255.0 * 255.0 / (sum / n))
    }

    @Test
    fun cubicFlatteningIsClearlySharperThanBilinear() {
        val source = photo()
        val e = edges()
        val default = CurvedPage.remap(source, e.top, e.bottom, e.left, e.right)
        val linear = CurvedPage.remap(source, e.top, e.bottom, e.left, e.right, interpolation = Imgproc.INTER_LINEAR)
        val cubic = psnr(default, e)
        val bilinear = psnr(linear, e)
        assertEquals(Imgproc.INTER_CUBIC, CurvedPage.REMAP_INTERPOLATION)
        // Measured 2026-12-16: cubic 40.2 dB, bilinear 26.7 dB on this fine pattern (bilinear averaging blurs it).
        assertTrue("cubic $cubic dB vs bilinear $bilinear dB", cubic > bilinear + 8.0)
        listOf(source, default, linear).forEach(Mat::release)
    }

    @Test
    fun stripsJoinSeamlessly() {
        val source = photo()
        val e = edges()
        val oneGo = CurvedPage.remap(source, e.top, e.bottom, e.left, e.right, stripRows = e.left.size)
        val strips = CurvedPage.remap(source, e.top, e.bottom, e.left, e.right, stripRows = 7)
        assertArrayEquals(oneGo.bytes(), strips.bytes())
        listOf(source, oneGo, strips).forEach(Mat::release)
    }

    /** Cubic weights overshoot beside a hard edge; the result is clipped to 0-255, never wrapped, and alpha stays opaque. */
    @Test
    fun ringingBesideAHardEdgeIsClippedNotWrapped() {
        // Opaque RGBA, as the app flattens it: black left half, white right half.
        val source = Mat(200, 200, CvType.CV_8UC4)
        val px = ByteArray(200 * 200 * 4) { i -> if ((i / 4) % 200 < 100 && i % 4 != 3) 0 else 255.toByte() }
        source.put(0, 0, px)
        // A slight shear and a sub-pixel shift, so every output pixel falls between source pixels.
        val top = CurvedPage.evenlySpaced(Pt(20.3f, 10.6f), Pt(100.3f, 12.6f), Pt(180.3f, 10.6f), 160)
        val bottom = CurvedPage.evenlySpaced(Pt(24.3f, 190.6f), Pt(104.3f, 188.6f), Pt(184.3f, 190.6f), 160)
        val left = CurvedPage.evenlySpaced(Pt(20.3f, 10.6f), Pt(22.3f, 100.6f), Pt(24.3f, 190.6f), 180)
        val right = CurvedPage.evenlySpaced(Pt(180.3f, 10.6f), Pt(182.3f, 100.6f), Pt(184.3f, 190.6f), 180)
        val out = CurvedPage.remap(source, top, bottom, left, right)
        val bytes = out.bytes()
        val xs = FloatArray(160 * 180); val ys = FloatArray(160 * 180)
        CurvedPage.fillRows(top, bottom, left, right, 0, 180, xs, ys)
        for (i in 0 until 160 * 180) {
            val sx = xs[i]
            for (c in 0 until 3) {
                val v = bytes[i * 4 + c].u()
                // A wrapped overshoot would put a near-white value on the black side or a near-black one on the white side.
                if (sx < 97.5f) assertTrue("black side at x=$sx got $v", v <= 8)
                if (sx > 101.5f) assertTrue("white side at x=$sx got $v", v >= 247)
            }
            assertEquals("alpha must stay opaque", 255, bytes[i * 4 + 3].u())
        }
        listOf(source, out).forEach(Mat::release)
    }
}
