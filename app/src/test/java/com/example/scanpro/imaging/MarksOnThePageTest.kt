package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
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
        val out = PageCleanup.removeFingers(source)
        val inside = Rect(5, 340, 60, 120)           // well inside where the finger was
        val paper = meanOn(out, inside)
        val spread = Mat(); Core.absdiff(out.submat(inside), Scalar(244.0, 242.0, 236.0), spread)
        val worst = Core.mean(spread).`val`.max()
        spread.release(); out.release()
        assertTrue("the finger's place is paper (${paper.toList()})", paper[0] > 228 && paper[2] > 220 && worst < 14.0)
    }

    @Test
    fun printedBlocksAtTheEdgeAreNotFingers() {
        val source = page()
        // Skin-coloured, but square: a printed bar from the left edge and a block in the corner.
        Imgproc.rectangle(source, Rect(0, 300, 150, 60), Scalar(224.0, 150.0, 120.0), -1)
        Imgproc.rectangle(source, Rect(440, 640, 160, 160), Scalar(190.0, 90.0, 80.0), -1)
        val before = source.clone()
        assertTrue("no finger is seen", !PageCleanup.hasFingers(source))
        val out = PageCleanup.removeFingers(source)
        val change = Core.norm(before, out, Core.NORM_INF)
        listOf(before, out).forEach(Mat::release)
        assertTrue("the page is left as it was ($change)", change == 0.0)
    }

    /** A room, not a page: a warm wall lit from one side, a deep red cloth below and a pink frame at the edge. */
    private fun room(): Mat {
        val m = Mat(h, w, CvType.CV_8UC3)
        for (y in 0 until h) {
            val row = ByteArray(w * 3)
            for (x in 0 until w) {
                val light = 0.45 + 0.55 * x / w
                val c = when {
                    y > 470 -> intArrayOf(120, 22, 34)
                    x < 170 && y < 330 && (x > 130 || y > 290) -> intArrayOf(196, 80, 130)
                    else -> intArrayOf(205, 172, 150)
                }
                val grain = ((x * 7 + y * 13) % 11) - 5
                for (k in 0..2) row[x * 3 + k] = (c[k] * light + grain).toInt().coerceIn(0, 255).toByte()
            }
            m.put(y, 0, row)
        }
        return m
    }

    @Test
    fun aPhotoKeepsItsColoursWhenShadowsAndFingersAreRemoved() {
        // The owner's report: Remove shadows turned a red bed white with noise and a hard line; Remove fingers painted
        // wall over a pink window frame.
        val source = room()
        assertTrue("a pink frame is not a finger", !PageCleanup.hasFingers(source))
        val cloth = Rect(80, 560, 440, 160)
        val before = meanOn(source, cloth)
        val out = PageCleanup.evenLight(source.clone())
        val after = meanOn(out, cloth)
        // Still a deep red: brighter by no more than the most a shadow is lifted, and the same colour.
        assertTrue("the cloth is not washed out (${before.toList()} to ${after.toList()})", after[0] < 210 && after[1] < 60 && after[2] < 75)
        assertTrue("its colour is kept", kotlin.math.abs(after[0] / after[1] - before[0] / before[1]) < 1.0)
        // No line that was not there: neighbouring bands of the wall differ no more than before by a few levels.
        val steps = (200 until 560 step 20).map { x -> lightness(out, Rect(x, 100, 20, 150)) }.zipWithNext { a, b -> kotlin.math.abs(a - b) }
        source.release(); out.release()
        assertTrue("the wall stays smooth (${steps.max()})", steps.max() < 14.0)
    }

    /** People in pale clothes against a pale wall: low colour and bright nearly everywhere, as paper is, but nothing is a sheet. */
    private fun paleClothes(): Mat {
        val m = Mat(h, w, CvType.CV_8UC3)
        val r = java.util.Random(5)
        // A busy, darker place behind them; folds and prints in the cloth.
        for (y in 0 until h step 20) for (x in 0 until w step 20) {
            val v = 40 + r.nextInt(120).toDouble()
            Imgproc.rectangle(m, Rect(x, y, minOf(20, w - x), minOf(20, h - y)), Scalar(v * 0.75, v * 0.95, v), -1)
        }
        for (i in 0 until 3) {
            val x = 110.0 + i * 190
            // Khaki, white and pale blue.
            val warm = (1 - i) * 32
            Imgproc.ellipse(m, Point(x, 560.0), Size(92.0, 300.0), 0.0, 0.0, 360.0, Scalar(186.0 + warm / 2, 187.0, 190.0 - warm), -1)
            for (k in 0 until 60) {
                val at = Point(x - 80 + r.nextInt(160), 330.0 + r.nextInt(450)); val v = 120.0 + r.nextInt(100)
                Imgproc.line(m, at, Point(at.x + r.nextInt(50) - 25, at.y + 45), Scalar(v + warm / 2, v + 1, v + 4 - warm), 7)
            }
            Imgproc.circle(m, Point(x, 215.0), 62, Scalar(168.0, 122.0, 96.0), -1)
        }
        Imgproc.GaussianBlur(m, m, Size(0.0, 0.0), 3.0)
        return m
    }

    @Test
    fun aPhotoOfPeopleInPaleClothesIsNotBleachedAsAPage() {
        // F828 (owner, 2026-12-25): Remove shadows took such a photo for a page and whitened it in blotches.
        val source = paleClothes()
        assertTrue("the plain share of pale, bright pixels says page: what went wrong", !AutoEnhance.looksLikePicture(source))
        val cloth = Rect(80, 420, 60, 120)
        val before = lightness(source, cloth)
        val out = PageCleanup.evenLight(source.clone())
        val after = lightness(out, cloth); val spots = Core.mean(out)
        listOf(source, out).forEach(Mat::release)
        assertTrue("the shirt went from $before to $after", after - before < 25)
        assertTrue("the picture is not white all over: $spots", spots.`val`[0] < 225)
    }

    @Test
    fun aShadowAcrossAPageGoesAndThePaperIsWhite() {
        val source = page()
        val shade = Mat(h, w, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0))
        Imgproc.ellipse(shade, Point(420.0, 520.0), Size(260.0, 220.0), 20.0, 0.0, 360.0, Scalar(0.5, 0.5, 0.52), -1)
        Imgproc.GaussianBlur(shade, shade, Size(0.0, 0.0), 14.0)
        val f = Mat(); source.convertTo(f, CvType.CV_32FC3); Core.multiply(f, shade, f); f.convertTo(source, CvType.CV_8UC3)
        val out = PageCleanup.evenLight(source)
        // The blank strips between two bands of print, in the shadow and out of it.
        val inShade = lightness(out, Rect(380, 523, 80, 14)); val clear = lightness(out, Rect(60, 73, 80, 14))
        listOf(shade, f, out).forEach(Mat::release)
        assertTrue("shadow $inShade, clear $clear", inShade > 235 && kotlin.math.abs(inShade - clear) < 12)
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

    /** [source] with a soft-edged wash (an ellipse blurred by 22 px) that darkens each channel by [strength] × [tint]. */
    private fun washed(source: Mat, centre: Point, axes: Size, tint: Scalar, strength: Double = 0.55): Mat {
        val shape = Mat(h, w, CvType.CV_8UC3, Scalar(0.0, 0.0, 0.0))
        Imgproc.ellipse(shape, centre, axes, 0.0, 0.0, 360.0, Scalar(255.0, 255.0, 255.0), -1)
        Imgproc.GaussianBlur(shape, shape, Size(0.0, 0.0), 22.0)
        val f = Mat(); source.convertTo(f, CvType.CV_32FC3); val a = Mat(); shape.convertTo(a, CvType.CV_32FC3, strength / 255.0)
        val t = Mat(h, w, CvType.CV_32FC3, tint); Core.multiply(a, t, a)
        val keep = Mat(h, w, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0)); Core.subtract(keep, a, keep); Core.multiply(f, keep, f)
        f.convertTo(source, CvType.CV_8UC3)
        listOf(shape, f, a, t, keep).forEach(Mat::release)
        return source
    }

    @Test
    fun aSoftEdgedPaleColourIsKeptLikeAPrintedWash() {
        // T74c (F385 review): a watercolour wash or a gradient banner fades out like a stain but is part of the page. Made
        // exactly like the coffee stain above, only blue and green instead of brown: it must keep its colour.
        val source = washed(page(), Point(300.0, 260.0), Size(150.0, 100.0), Scalar(0.78, 0.40, 0.08))   // pale blue
        // Pale green, saturation about 95 of 255. Paler still (under 70) counts as tinted paper since T50, stain step or not.
        washed(source, Point(300.0, 600.0), Size(220.0, 70.0), Scalar(0.70, 0.12, 0.62), 0.60)
        val blueBefore = meanOn(source, Rect(260, 235, 80, 50)); val greenBefore = meanOn(source, Rect(240, 585, 120, 30))
        val out = AutoEnhance.apply(source)
        val blue = meanOn(out, Rect(260, 235, 80, 50)); val green = meanOn(out, Rect(240, 585, 120, 30))
        out.release()
        val blueCast = blue[2] - blue[0]; val greenCast = green[1] - (green[0] + green[2]) / 2
        assertTrue("the blue wash keeps its colour (${blue.toList()}, was ${blueBefore.toList()})", blueCast > 0.6 * (blueBefore[2] - blueBefore[0]))
        assertTrue("the green banner keeps its colour (${green.toList()}, was ${greenBefore.toList()})", greenCast > 0.6 * (greenBefore[1] - (greenBefore[0] + greenBefore[2]) / 2))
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
