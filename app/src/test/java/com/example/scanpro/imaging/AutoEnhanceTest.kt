package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.util.Random
import kotlin.math.abs

/**
 * T50 auto-enhance: where it runs (before every named filter except Original) and what it must do on the scenes it is
 * for (dark room, uneven light, low contrast) without harming clean pages or pictures. The full measurements are in
 * `scripts/scan-bench` (mode `t50`); these lock the behaviour in the app's own build.
 */
class AutoEnhanceTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 400
    private val h = 560

    /** A page: paper of [paper], lines of thin [ink] text, lit by [light] (per channel, left to right), plus [noise]. */
    private fun page(paper: Int = 245, ink: Int = 35, light: (Double) -> DoubleArray = { doubleArrayOf(1.0, 1.0, 1.0) }, noise: Double = 0.0): Mat {
        val bytes = ByteArray(w * h * 3)
        val random = Random(7)
        for (y in 0 until h) for (x in 0 until w) {
            val text = y in 60..500 && (y / 6) % 3 == 0 && x in 30..370 && (x / 3) % 4 != 0
            val base = if (text) ink else paper
            val gain = light(x.toDouble() / w)
            for (c in 0 until 3) {
                val v = base * gain[c] + noise * random.nextGaussian()
                bytes[(y * w + x) * 3 + c] = v.toInt().coerceIn(0, 255).toByte()
            }
        }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun gray(m: Mat): Mat = Mat().also { Imgproc.cvtColor(m, it, Imgproc.COLOR_RGB2GRAY) }

    /** Mean grey level of the paper (a strip between text lines) at [fx] across the page. */
    private fun paperAt(m: Mat, fx: Double): Double {
        val g = gray(m)
        val x = (fx * w).toInt().coerceIn(5, w - 15)
        return Core.mean(g.submat(62, 64, x, x + 10)).`val`[0].also { g.release() }
    }

    private fun inkMean(m: Mat): Double {
        val g = gray(m)
        val mask = Mat.zeros(h, w, CvType.CV_8U)
        for (y in 60..500) if ((y / 6) % 3 == 0) for (x in 30..370) if ((x / 3) % 4 != 0) mask.put(y, x, byteArrayOf(-1))
        return Core.mean(g, mask).`val`[0].also { g.release(); mask.release() }
    }

    private fun bytesOf(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it); m.release() }

    @Test
    fun enhanceIsOffForNewPages() {
        assertFalse(PageAdjustments().enhance)
    }

    @Test
    fun originalIsNeverEnhanced() {
        val source = page(paper = 120, light = { doubleArrayOf(1.0, 0.9, 0.7) })
        val expected = bytesOf(source.clone())
        assertArrayEquals(expected, bytesOf(MatFilters.style(source, PageFilter.ORIGINAL, PageAdjustments(enhance = true))))
    }

    @Test
    fun aHardShadowIsEvenedOut() {
        // The left 40% in a hard shadow at 45% of the light.
        val shadowed = page(light = { fx -> if (fx < 0.4) doubleArrayOf(0.45, 0.45, 0.44) else doubleArrayOf(1.0, 1.0, 1.0) })
        val out = AutoEnhance.apply(shadowed)
        val ratio = paperAt(out, 0.1) / paperAt(out, 0.8)
        assertTrue("shadow and lit paper now match ($ratio)", ratio in 0.95..1.05)
        out.release()
    }

    /** P2-8 step 4: a hard shadow left a dark band on the paper just inside its edge (216 of 245 before). */
    @Test
    fun aHardShadowLeavesNoDarkBandAtItsEdge() {
        val shadowed = page(light = { fx -> if (fx < 0.4) doubleArrayOf(0.45, 0.45, 0.44) else doubleArrayOf(1.0, 1.0, 1.0) })
        val out = AutoEnhance.apply(shadowed)
        val ratio = paperAt(out, 0.37) / paperAt(out, 0.8)
        assertTrue("paper beside the edge matches lit paper ($ratio)", ratio >= 0.95)
        out.release()
    }

    /** P2-8 step 4: a shadow at 22% of the light, under the paper floor, was not lifted at all (53 of 245 before). */
    @Test
    fun aDeepShadowOverTextIsEvenedOut() {
        val shadowed = page(light = { fx -> if (fx < 0.4) doubleArrayOf(0.22, 0.22, 0.215) else doubleArrayOf(1.0, 1.0, 1.0) })
        val out = AutoEnhance.apply(shadowed)
        val ratio = paperAt(out, 0.12) / paperAt(out, 0.8)
        assertTrue("deep shadow and lit paper now match ($ratio)", ratio in 0.95..1.05)
        assertTrue("ink stays dark (${inkMean(out)})", inkMean(out) < 60)
        out.release()
    }

    /** R226: a shadow over 70% of a text-dense page left too little lit paper, so it was taken for a photo and kept. */
    @Test
    fun aShadowOverMostOfAPageIsStillEvenedOut() {
        for (soft in listOf(false, true)) {
            val shadowed = page(light = { fx ->
                val k = if (soft) ((0.75 - fx) / 0.1).coerceIn(0.0, 1.0) else if (fx < 0.7) 1.0 else 0.0
                val g = 1.0 - 0.55 * k
                doubleArrayOf(g, g, g * 0.98)
            })
            assertTrue("taken for a page (soft=$soft)", AutoEnhance.isPage(shadowed))
            val out = AutoEnhance.apply(shadowed)
            val ratio = paperAt(out, 0.3) / paperAt(out, 0.9)
            assertTrue("shadowed and lit paper match (soft=$soft, $ratio)", ratio in 0.93..1.07)
            assertTrue("ink stays dark (${inkMean(out)})", inkMean(out) < 60)
            out.release(); shadowed.release()
        }
    }

    /** The deep-shadow rule never takes a solid dark block on the page for shaded paper. */
    @Test
    fun aSolidDarkBlockIsNotLifted() {
        val m = page()
        val fill = byteArrayOf(30, 30, 30)
        for (y in 150 until 400) for (x in 60 until 300) m.put(y, x, fill)
        val out = AutoEnhance.apply(m)
        val g = gray(out)
        val level = Core.mean(g.submat(200, 350, 100, 260)).`val`[0]
        g.release(); out.release()
        assertTrue("dark block kept dark ($level)", level < 50)
    }

    /** Mean grey of a 250 x 240 grey "photo" on a white page before and after Auto: [kind] "texture" or "stripes". */
    private fun greyPhotoLevels(kind: String): Pair<Double, Double> {
        val m = page()
        val r = Random(3)
        val px = ByteArray(3)
        for (y in 150 until 400) for (x in 60 until 300) {
            val v = if (kind == "texture") 40 + r.nextInt(50) else 20 + ((x / 7 + y / 11) % 5) * 15 + r.nextInt(10)
            px.fill(v.toByte()); m.put(y, x, px)
        }
        val g0 = gray(m); val before = Core.mean(g0.submat(200, 350, 100, 260)).`val`[0]; g0.release()
        val out = AutoEnhance.apply(m)
        val g = gray(out); val after = Core.mean(g.submat(200, 350, 100, 260)).`val`[0]; g.release(); out.release()
        println("R225 $kind before=$before after=$after")
        return before to after
    }

    /** R225: a grey photo or texture on a page was washed out (65 → 200, 54 → 153): it keeps its tones now. */
    @Test
    fun aGreyPhotoOnAPageIsNotWashedOut() {
        for (kind in listOf("texture", "stripes")) {
            val (before, after) = greyPhotoLevels(kind)
            assertTrue("$kind kept dark ($before → $after)", after < before + 40)
        }
    }

    @Test
    fun aPageMostlyInASoftShadowIsStillFlattened() {
        // T123: 70% of the page at 45% of the light, with a soft edge: too little bright paper for the global page test.
        val shaded = page(ink = 215, light = { fx -> val k = ((fx - 0.3) / 0.15).coerceIn(0.0, 1.0); val g = 1.0 - 0.55 * k; doubleArrayOf(g, g, g * 0.98) })
        assertTrue("taken for a page", AutoEnhance.isPage(shaded))
        val out = AutoEnhance.apply(shaded)
        val ratio = paperAt(out, 0.8) / paperAt(out, 0.1)
        assertTrue("shaded and lit paper now match ($ratio)", ratio in 0.95..1.05)
        out.release()
    }

    @Test
    fun aDimWarmRoomGetsWhitePaperAndDarkInk() {
        val dim = page(light = { doubleArrayOf(0.36, 0.30, 0.22) }, noise = 5.0)
        val out = AutoEnhance.apply(dim)
        val paper = paperAt(out, 0.5)
        assertTrue("paper is lifted to near white ($paper)", paper > 215)
        // The lamp's colour is taken out of the paper.
        val mean = Core.mean(out.submat(62, 64, 150, 250)).`val`
        assertTrue("paper is neutral (${mean.toList()})", abs(mean[0] - mean[2]) < 12)
        assertTrue("ink stays dark (${inkMean(out)})", inkMean(out) < 90)
        out.release()
    }

    /** σ of the grey level on a paper strip between two text lines (rows 62-69, away from the strokes). */
    private fun paperGrain(m: Mat): Double {
        val g = gray(m)
        val mean = MatOfDouble(); val sd = MatOfDouble()
        Core.meanStdDev(g.submat(62, 70, 100, 300), mean, sd)
        return sd.toArray()[0].also { g.release(); mean.release(); sd.release() }
    }

    @Test
    fun theInkStretchLeavesTonesNearPaperAsTheyAre() {
        // R331: a toe-shaped stretch. Ink goes to the target, and tones within the toe of paper keep slope 1.
        val ink = 130.0; val paper = AutoEnhance.PAPER_TARGET
        val knee = paper - AutoEnhance.INK_STRETCH_TOE * (paper - ink)
        assertEquals(28.0, AutoEnhance.stretched(ink, ink, paper, 28.0), 1e-9)
        for (v in listOf(knee, knee + 5, paper - 1, paper, 250.0)) assertEquals("level $v", v, AutoEnhance.stretched(v, ink, paper, 28.0), 1e-9)
        var last = -1.0
        for (v in 0..255) {
            val out = AutoEnhance.stretched(v.toDouble(), ink, paper, 28.0)
            assertTrue("monotone at $v", out >= last); last = out
            assertTrue("never lighter at $v", out <= v + 1e-9)
        }
        // With no toe it is the old linear stretch: paper's neighbours are pushed down (slope 1.9 near paper here).
        assertEquals(paper - 217.0 / 115.0, AutoEnhance.stretched(paper - 1, ink, paper, 28.0, toe = 0.0), 1e-9)
    }

    @Test
    fun aHazyNoisyPageGetsDarkInkWithoutMoreGrain() {
        // R331: grey paper (225) with grey ink (95) and sensor grain. The old linear stretch multiplied the grain by
        // about 1.5 here; the toe keeps it at the gain that lifts the paper to white (245 / 225).
        val hazy = page(paper = 225, ink = 95, noise = 2.0)
        val before = paperGrain(hazy)
        val out = AutoEnhance.apply(hazy)
        assertTrue("ink darkened (${inkMean(out)})", inkMean(out) < 60)
        assertTrue("paper grain ${paperGrain(out)} against $before", paperGrain(out) < before * 1.25)
        out.release()
    }

    @Test
    fun aLowContrastPageGetsDarkerInk() {
        val hazy = page(paper = 215, ink = 130)
        val before = inkMean(hazy)
        val out = AutoEnhance.apply(hazy)
        assertTrue("ink darkened from $before to ${inkMean(out)}", inkMean(out) < before - 40)
        out.release()
    }

    @Test
    fun aCleanPageKeepsItsThinStrokes() {
        // The first version blurred clean pages with a median, which lightened thin strokes by 30 grey levels.
        val clean = page()
        val before = inkMean(clean)
        val out = AutoEnhance.apply(clean)
        assertEquals("ink", before, inkMean(out), 6.0)
        assertTrue("paper", paperAt(out, 0.5) in 238.0..250.0)
        out.release()
    }

    @Test
    fun aColourfulPictureIsNotFlattened() {
        // Saturated blocks with gentle shading, no paper (as in SmartAutoTest).
        val bytes = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val shade = 0.6 + 0.4 * x / w
            val (r, g, b) = when ((x / 80 + y / 60) % 3) { 0 -> Triple(200, 90, 30); 1 -> Triple(60, 120, 190); else -> Triple(140, 80, 50) }
            val i = (y * w + x) * 3
            bytes[i] = (r * shade).toInt().toByte(); bytes[i + 1] = (g * shade).toInt().toByte(); bytes[i + 2] = (b * shade).toInt().toByte()
        }
        val scene = Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
        fun saturation(m: Mat): Double {
            val hsv = Mat(); Imgproc.cvtColor(m, hsv, Imgproc.COLOR_RGB2HSV)
            return Core.mean(hsv).`val`[1].also { hsv.release() }
        }
        fun shading(m: Mat): Double = paperAt(m, 0.9) - paperAt(m, 0.05)
        val satBefore = saturation(scene)
        val shadeBefore = shading(scene)
        val out = AutoEnhance.apply(scene)
        assertTrue("colours kept (${saturation(out)} vs $satBefore)", saturation(out) > satBefore * 0.85)
        assertTrue("shading kept, not flattened (${shading(out)} vs $shadeBefore)", shading(out) > shadeBefore * 0.7)
        out.release()
    }

    @Test
    fun everyNamedFilterStartsFromTheEnhancedPage() {
        val shadowed = { page(light = { fx -> if (fx < 0.4) doubleArrayOf(0.45, 0.45, 0.44) else doubleArrayOf(1.0, 1.0, 1.0) }) }
        for (filter in PageFilter.entries.filter { it != PageFilter.ORIGINAL }) {
            val on = bytesOf(MatFilters.style(shadowed(), filter, PageAdjustments(enhance = true)))
            val off = bytesOf(MatFilters.style(shadowed(), filter, PageAdjustments(enhance = false)))
            assertTrue("$filter differs with enhance on", !on.contentEquals(off))
        }
    }

    @Test
    fun noiseIsMeasuredAtFullSize() {
        assertEquals(0.0, AutoEnhance.fullSizeNoise(page()), 0.3)
        assertTrue(AutoEnhance.fullSizeNoise(page(noise = 8.0)) > 4.0)
    }

    @Test
    fun emptyOrOddInputIsLeftAlone() {
        val gray = Mat(10, 10, CvType.CV_8UC1, Scalar(100.0))
        assertTrue(AutoEnhance.apply(gray) === gray)
        gray.release()
    }
    /**
     * R216: a colourful photo with some white in it (here a white wall over a fifth of the frame, the rest saturated red
     * and blue) used to pass the shaded-page rule, because dividing out the local light flattens colour too, and was
     * whitened like a page. It is a picture.
     */
    @Test
    fun aColourfulPhotoWithAWhiteWallIsNotTakenForAShadedPage() {
        val photo = Mat(512, 384, CvType.CV_8UC3, Scalar(200.0, 40.0, 60.0))
        Imgproc.rectangle(photo, org.opencv.core.Point(0.0, 0.0), org.opencv.core.Point(384.0, 105.0), Scalar(240.0, 240.0, 236.0), -1)
        Imgproc.rectangle(photo, org.opencv.core.Point(50.0, 200.0), org.opencv.core.Point(330.0, 480.0), Scalar(30.0, 90.0, 200.0), -1)
        assertTrue("strong colour measured (${AutoEnhance.colourfulFraction(photo)})", AutoEnhance.colourfulFraction(photo) > 0.5)
        assertEquals(false, AutoEnhance.isPage(photo))
        photo.release()
    }
}

