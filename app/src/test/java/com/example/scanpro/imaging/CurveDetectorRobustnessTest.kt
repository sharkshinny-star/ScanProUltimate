package com.example.scanpro.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * R148 guard: the curve detector must never call a flat page curved, whatever is on it or wrong with the photo, and
 * must still straighten a bent page that is noisy or soft. Synthetic photos only (not a real-photo claim); the
 * [CurveDetectorTest] cases cover the plain scenes.
 */
class CurveDetectorRobustnessTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 1000
    private val h = 1300
    private val pad = 80

    private val corners = arrayOf(
        CurvedPage.Pt(0f, pad.toFloat()), CurvedPage.Pt(w - 1f, pad.toFloat()),
        CurvedPage.Pt(w - 1f, (h - pad - 1).toFloat()), CurvedPage.Pt(0f, (h - pad - 1).toFloat())
    )

    private fun flat(extra: (Mat) -> Unit = {}): Mat {
        val m = Mat(h, w, CvType.CV_8UC1, Scalar(70.0))
        Imgproc.rectangle(m, Point(0.0, pad.toDouble()), Point(w - 1.0, h - pad - 1.0), Scalar(235.0), -1)
        var y = pad + 90.0
        var row = 0
        while (y < h - pad - 90) {
            var x = 90.0
            var word = 0
            while (x < w - 90) {
                val len = 25.0 + (row * 31 + word * 47) % 60
                Imgproc.rectangle(m, Point(x, y), Point(minOf(x + len, w - 90.0), y + 11), Scalar(40.0), -1)
                x += len + 12; word++
            }
            y += 32; row++
        }
        extra(m)
        return m
    }

    /** Bends [src] by [top]/[bottom] pixels at the middle, as the other tests do. */
    private fun bend(src: Mat, top: Double, bottom: Double): Mat {
        val xs = FloatArray(w * h); val ys = FloatArray(w * h)
        val pageH = (h - 2 * pad - 1).toDouble()
        for (yy in 0 until h) for (x in 0 until w) {
            val u = x / (w - 1.0); val v = ((yy - pad) / pageH).coerceIn(0.0, 1.0)
            xs[yy * w + x] = x.toFloat()
            ys[yy * w + x] = (yy - ((1 - v) * top + v * bottom) * 4 * u * (1 - u)).toFloat()
        }
        val mapX = Mat(h, w, CvType.CV_32FC1).also { it.put(0, 0, xs) }
        val mapY = Mat(h, w, CvType.CV_32FC1).also { it.put(0, 0, ys) }
        val out = Mat()
        Imgproc.remap(src, out, mapX, mapY, Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(70.0))
        mapX.release(); mapY.release()
        return out
    }

    private fun noisy(src: Mat, sigma: Double): Mat {
        val n16 = Mat(src.size(), CvType.CV_16SC1)
        Core.setRNGSeed(7)
        Core.randn(n16, 0.0, sigma)
        val s16 = Mat(); val out = Mat()
        src.convertTo(s16, CvType.CV_16S)
        Core.add(s16, n16, s16); s16.convertTo(out, CvType.CV_8U)
        listOf(s16, n16).forEach { it.release() }
        return out
    }

    private fun blurred(src: Mat, k: Int): Mat = Mat().also { Imgproc.GaussianBlur(src, it, Size(k.toDouble(), k.toDouble()), 0.0) }

    private fun rotated(src: Mat, degrees: Double): Mat {
        val r = Imgproc.getRotationMatrix2D(Point(w / 2.0, h / 2.0), degrees, 1.0)
        val out = Mat()
        Imgproc.warpAffine(src, out, r, src.size(), Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(70.0))
        r.release()
        return out
    }

    private fun verdict(m: Mat, c: Array<CurvedPage.Pt> = corners) = CurveDetector.detect(m, c)

    private fun assertNotCurved(name: String, m: Mat, c: Array<CurvedPage.Pt> = corners) {
        val e = verdict(m, c)
        m.release()
        assertNotEquals("$name was called curved (${e.topBend}/${e.bottomBend})", CurveDetector.Verdict.CURVED, e.verdict)
    }

    @Test fun flatPageWithNoiseIsNotCurved() = assertNotCurved("noise", noisy(flat(), 18.0))

    @Test fun flatPageThatIsSoftIsNotCurved() = assertNotCurved("blur", blurred(flat(), 9))

    @Test fun flatPageWithLightGradientIsNotCurved() {
        val m = flat()
        val ramp = Mat(h, w, CvType.CV_8UC1)
        for (y in 0 until h) for (x in 0 until w) ramp.put(y, x, byteArrayOf((120 + 100 * x / w).toByte()))
        val out = Mat(); Core.addWeighted(m, 0.7, ramp, 0.3, -20.0, out)
        m.release(); ramp.release()
        assertNotCurved("gradient", out)
    }

    @Test fun flatPageWithRuledTableAndPhotoBlockIsNotCurved() = assertNotCurved("table", flat { m ->
        for (y in listOf(300, 500, 700)) Imgproc.line(m, Point(100.0, y.toDouble()), Point(900.0, y.toDouble()), Scalar(30.0), 2)
        Imgproc.rectangle(m, Point(150.0, 800.0), Point(850.0, 1100.0), Scalar(120.0), -1)
    })

    @Test fun flatPageWithSkewedTextInsideItsCornersIsNotCurved() = assertNotCurved("skew", rotated(flat(), 1.5))

    @Test fun flatPageWithSlightlyWrongCornersIsNotCurved() {
        val m = flat()
        val off = arrayOf(
            CurvedPage.Pt(corners[0].x + 14f, corners[0].y + 9f), CurvedPage.Pt(corners[1].x - 11f, corners[1].y + 12f),
            CurvedPage.Pt(corners[2].x - 16f, corners[2].y - 10f), CurvedPage.Pt(corners[3].x + 9f, corners[3].y - 14f)
        )
        assertNotCurved("corners", m, off)
    }

    @Test fun aNoisySoftBentPageStillStraightens() {
        val clean = flat()
        val bent = bend(clean, -34.0, -24.0)
        val photo = blurred(noisy(bent, 12.0), 5)
        val found = verdict(photo)
        assertEquals(CurveDetector.Verdict.CURVED, found.verdict)
        val zero = CurvedPage.Pt(0f, 0f)
        val before = CurveDetector.flatten(photo, corners, zero, zero)
        val after = CurveDetector.flatten(photo, corners, found.topBow, found.bottomBow)
        val sb = CurveDetector.straightness(before)!!
        val sa = CurveDetector.straightness(after)!!
        assertTrue("straightness $sb to $sa", sa < sb * 0.4)
        listOf(clean, bent, photo, before, after).forEach { it.release() }
    }
}
