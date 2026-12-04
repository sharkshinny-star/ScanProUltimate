package com.example.scanpro.imaging

import com.example.scanpro.data.PageAdjustments
import com.example.scanpro.data.PageFilter
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * T74b (R147 stains and fingers) in the app's own build; the measurements, with the four scenes (finger, stain, glare,
 * show-through), are in `scripts/scan-bench` (mode `marks`). Each test builds one page with one mark and checks what the
 * enhance step and the finger removal leave of it, and that a logo or ordinary print is left alone.
 */
class MarksOnThePageTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 600
    private val h = 800

    /** Paper with thin print (bars 2 px wide every 6 px in bands of 10 rows every 30), lit evenly. */
    private fun page(): Mat {
        val m = Mat(h, w, CvType.CV_8UC3, Scalar(244.0, 242.0, 236.0))
        for (y in 40 until 760) if (y % 30 < 10) for (x in 40 until 560) if (x % 6 < 2) m.put(y, x, byteArrayOf(40, 40, 44))
        return m
    }

    private fun meanOn(m: Mat, rect: Rect): DoubleArray {
        val sub = m.submat(rect); val v = Core.mean(sub).`val`; sub.release(); return v
    }

    private fun lightness(m: Mat, rect: Rect): Double {
        val g = Mat(); Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
        val sub = g.submat(rect); val v = Core.mean(sub).`val`[0]; sub.release(); g.release(); return v
    }

    // ---- fingers --------------------------------------------------------------------------------------------

    @Test
    fun aLargeFingerAtTheEdgeIsFilledWithPaperNotSmeared() {
        val source = page()
        Imgproc.ellipse(source, Point(0.0, 400.0), Size(100.0, 140.0), 0.0, 0.0, 360.0, Scalar(224.0, 172.0, 105.0), -1)
        val out = MatFilters.removeFingers(source)
        val inside = Rect(5, 340, 60, 120)           // well inside where the finger was
        val paper = meanOn(out, inside)
        val spread = Mat(); Core.absdiff(out.submat(inside), Scalar(244.0, 242.0, 236.0), spread)
        val worst = Core.mean(spread).`val`.max()
        spread.release(); out.release()
        assertTrue("the finger's place is paper (${paper.toList()})", paper[0] > 228 && paper[2] > 220 && worst < 14.0)
    }

    // ---- stains ---------------------------------------------------------------------------------------------

    @Test
    fun aCoffeeStainIsDividedOutButALogoIsKept() {
        val source = page()
        // A brown stain with a soft edge, and a sharp red logo block.
        val stain = Mat(h, w, CvType.CV_8UC3, Scalar(0.0, 0.0, 0.0))
        Imgproc.ellipse(stain, Point(380.0, 280.0), Size(120.0, 90.0), 0.0, 0.0, 360.0, Scalar(255.0, 255.0, 255.0), -1)
        Imgproc.GaussianBlur(stain, stain, Size(0.0, 0.0), 22.0)
        val f = Mat(); source.convertTo(f, CvType.CV_32FC3); val a = Mat(); stain.convertTo(a, CvType.CV_32FC3, 0.55 / 255.0)
        val tint = Mat(h, w, CvType.CV_32FC3, Scalar(0.30, 0.52, 0.78))        // darkens blue most: brown
        Core.multiply(a, tint, a)
        val keep = Mat(h, w, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0)); Core.subtract(keep, a, keep); Core.multiply(f, keep, f)
        f.convertTo(source, CvType.CV_8UC3)
        Imgproc.rectangle(source, Rect(60, 640, 120, 80), Scalar(200.0, 30.0, 30.0), -1)
        val out = AutoEnhance.apply(source)
        val inStain = Rect(340, 250, 80, 60); val clear = Rect(480, 560, 60, 40)
        val dark = lightness(out, inStain); val bright = lightness(out, clear)
        val logo = meanOn(out, Rect(80, 655, 80, 50))
        listOf(out, stain, f, a, tint, keep).forEach(Mat::release)
        assertTrue("the stain is as light as the paper ($dark against $bright)", Math.abs(dark - bright) < 6.0)
        assertTrue("the logo keeps its red (${logo.toList()})", logo[0] > 150 && logo[1] < 90 && logo[2] < 90)
    }

    @Test
    fun aPageWithoutMarksKeepsItsPaperAndPrint() {
        // Ordinary thin print on even paper: the stain step finds nothing to add, the print keeps its darkness and the paper its level.
        val out = AutoEnhance.apply(page())
        val print = lightness(out, Rect(40, 60, 520, 10)); val paper = lightness(out, Rect(40, 200, 520, 8))
        out.release()
        assertTrue("paper ($paper) and print ($print) as on any page", paper in 240.0..250.0 && print < 190.0)
    }
}
