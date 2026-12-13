package com.example.scanpro.imaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Stage 2c (F445, R150): the glare and show-through steps of [AutoEnhance]. They act only where every sign agrees and leave
 * clean pages, lighting gradients, faint pencil and faint print exactly as before. Measured in `scripts/scan-bench` (mode
 * `stage2`); these lock the behaviour in the app's own build.
 */
class GlareShowThroughTest {
    @Before fun opencv() = NativeOpenCv.require()

    private val w = 400
    private val h = 560

    /** Front print: 4 px lines of 8 px dashes every 24 rows (about 7 % of the page), as on a page of text. */
    private fun isPrint(x: Int, y: Int) = y in 60..500 && y % 24 < 4 && x in 30..370 && (x / 4) % 3 != 0

    /** Pale marks between the lines (the back page's print, or pencil): the same kind of lines, mirrored, 12 rows lower. */
    private fun isBetween(x: Int, y: Int) = y in 60..500 && y % 24 in 12..15 && x in 30..370 && ((w - 1 - x) / 4) % 3 != 0

    /**
     * A page: [paper] with [ink] print, marks between the lines [between] darker than the paper (0: none), everything
     * multiplied by [exposure], plus [glare] levels of added light at each point (clipped like a sensor).
     */
    private fun page(
        paper: Int = 245, ink: Int = 35, between: Double = 0.0, exposure: (Int) -> Double = { 1.0 }, glare: (Int, Int) -> Double = { _, _ -> 0.0 },
        soft: Boolean = false, inkColour: IntArray? = null
    ): Mat {
        val bytes = ByteArray(w * h * 3)
        // Show-through is blurred by the paper: [soft] spreads the marks over a few pixels (σ 2.5), pencil stays crisp.
        val weight = if (soft) blurred { x, y -> if (isBetween(x, y)) 1.0 else 0.0 } else null
        for (y in 0 until h) for (x in 0 until w) {
            val printed = isPrint(x, y)
            val base = when {
                printed -> ink.toDouble()
                weight != null -> paper * (1.0 - between * weight[y * w + x])
                isBetween(x, y) -> paper * (1.0 - between)
                else -> paper.toDouble()
            }
            for (c in 0 until 3) {
                val level = if (printed && inkColour != null) inkColour[c].toDouble() else base
                val v = (level * exposure(x) + glare(x, y)).coerceIn(0.0, 255.0)
                bytes[(y * w + x) * 3 + c] = v.toInt().toByte()
            }
        }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    /** [f] over the page, blurred with a Gaussian of σ 2.5 (two passes). */
    private fun blurred(f: (Int, Int) -> Double): FloatArray {
        val k = DoubleArray(17) { exp(-((it - 8) * (it - 8)) / (2 * 2.5 * 2.5)) }.let { a -> val t = a.sum(); a.map { it / t } }
        val a = FloatArray(w * h) { f(it % w, it / w).toFloat() }
        val b = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) { var v = 0.0; for (i in -8..8) v += k[i + 8] * a[y * w + (x + i).coerceIn(0, w - 1)]; b[y * w + x] = v.toFloat() }
        for (y in 0 until h) for (x in 0 until w) { var v = 0.0; for (i in -8..8) v += k[i + 8] * b[(y + i).coerceIn(0, h - 1) * w + x]; a[y * w + x] = v.toFloat() }
        return a
    }

    private fun bytesOf(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it); m.release() }

    /** Mean of the first channel over the pixels [where] says. */
    private fun meanWhere(bytes: ByteArray, where: (Int, Int) -> Boolean): Double {
        var sum = 0.0; var n = 0
        for (y in 0 until h) for (x in 0 until w) if (where(x, y)) { sum += bytes[(y * w + x) * 3].toInt() and 0xFF; n++ }
        return sum / n
    }

    private fun enhanced(input: Mat, steps: Boolean, probe: AutoEnhance.Probe? = null): ByteArray =
        bytesOf(AutoEnhance.apply(input, glare = steps, showThrough = steps, probe = probe))

    /** Distance from the glare band's centre line, a diagonal through the middle of the page. */
    private fun band(x: Int, y: Int) = abs((x - 200.0) * 1.0 - (y - 280.0) * 0.45) / hypot(0.45, 1.0)

    @Test
    fun glareIsOffByDefaultAndShowThroughIsOn() {
        fun glarePage() = page(exposure = { 0.86 }, glare = { x, y -> 110.0 * exp(-(band(x, y) / 45.0) * (band(x, y) / 45.0)) })
        val byDefault = bytesOf(AutoEnhance.apply(glarePage()))
        val showThroughOnly = bytesOf(AutoEnhance.apply(glarePage(), glare = false, showThrough = true))
        assertTrue("default output is byte-identical to glare off, show-through on", byDefault.contentEquals(showThroughOnly))
        assertTrue("the show-through default is the documented one", AutoEnhance.SHOW_THROUGH_DEFAULT)
    }

    @Test
    fun glareOnAPageWithHeadroomIsTakenOut() {
        // Exposed at 86 % (paper 211), plus up to 110 levels of glare along a band: the paper clips, the ink turns grey.
        fun glarePage() = page(exposure = { 0.86 }, glare = { x, y -> 110.0 * exp(-(band(x, y) / 45.0) * (band(x, y) / 45.0)) })
        val probe = AutoEnhance.Probe()
        val on = enhanced(glarePage(), steps = true, probe = probe)
        val off = enhanced(glarePage(), steps = false)
        assertTrue("glare found (${probe.glareCells} cells)", probe.glareCells >= 3)
        val core = { x: Int, y: Int -> isPrint(x, y) && band(x, y) < 25.0 }
        val inkOff = meanWhere(off, core)
        val inkOn = meanWhere(on, core)
        assertTrue("ink under the glare was washed out ($inkOff)", inkOff > 100.0)
        assertTrue("and is dark again ($inkOn)", inkOn < 80.0)
        // The paper stays paper, under the glare and away from it.
        val paperCore = { x: Int, y: Int -> !isPrint(x, y) && !isBetween(x, y) && band(x, y) < 25.0 && y in 70..490 }
        assertTrue("paper under the glare (${meanWhere(on, paperCore)})", meanWhere(on, paperCore) > 235.0)
        val far = { x: Int, y: Int -> isPrint(x, y) && band(x, y) > 120.0 }
        assertEquals("ink far from the glare", meanWhere(off, far), meanWhere(on, far), 2.0)
    }

    @Test
    fun cleanPagesAndALightGradientAreLeftExactlyAsBefore() {
        val pages = listOf<() -> Mat>(
            { page() },
            // A lamp at the left: the paper clips there, but the ink is as dark as anywhere: light, not glare.
            { page(exposure = { x -> 1.06 - 0.5 * x / w }) },
            // A page exposed near white everywhere gives no sign of glare.
            { page(paper = 252) },
        )
        pages.forEachIndexed { i, make ->
            val probe = AutoEnhance.Probe()
            val on = enhanced(make(), steps = true, probe = probe)
            assertEquals("page $i: glare", 0, probe.glareCells)
            assertFalse("page $i: show-through", probe.ghostLifted)
            assertArrayEquals("page $i changed", enhanced(make(), steps = false), on)
        }
    }

    @Test
    fun showThroughOnBlankPaperIsLiftedAndThePrintKept() {
        val probe = AutoEnhance.Probe()
        val on = enhanced(page(between = 0.17, soft = true), steps = true, probe = probe)
        val off = enhanced(page(between = 0.17, soft = true), steps = false)
        assertTrue("show-through found (share ${probe.ghostShare}, depth ${probe.ghostDepth}, sharp ${probe.ghostSharpShare}, step ${probe.ghostStep})", probe.ghostLifted)
        val ghostOff = meanWhere(off, ::isBetween)
        val ghostOn = meanWhere(on, ::isBetween)
        assertTrue("the back page showed ($ghostOff)", ghostOff < 240.0)
        assertTrue("and is lifted towards the paper ($ghostOn)", ghostOn > ghostOff + 4.0 && ghostOn > 241.0)
        assertEquals("print", meanWhere(off, ::isPrint), meanWhere(on, ::isPrint), 1.0)
    }

    @Test
    fun pencilAndFaintPrintAreNotTakenForShowThrough() {
        // Pencil between the lines, 28 % darker than the paper: deeper than show-through, kept as it is.
        val pencil = AutoEnhance.Probe()
        val on = enhanced(page(between = 0.28), steps = true, probe = pencil)
        assertFalse("pencil lifted (depth ${pencil.ghostDepth})", pencil.ghostLifted)
        assertArrayEquals(enhanced(page(between = 0.28), steps = false), on)
        // Faint print with nothing darker on the page (small text shot from afar): the pale marks are the text itself.
        val faint = AutoEnhance.Probe()
        val faintOn = enhanced(page(ink = 200, between = 0.10), steps = true, probe = faint)
        assertFalse("faint print lifted (print depth ${faint.printDepth})", faint.ghostLifted)
        assertArrayEquals(enhanced(page(ink = 200, between = 0.10), steps = false), faintOn)
    }

    /** R221: faint pencil or hairlines with crisp edges are not show-through, even at show-through's depth. */
    @Test
    fun crispFaintPencilIsKeptAsItIs() {
        val probe = AutoEnhance.Probe()
        val on = enhanced(page(between = 0.10), steps = true, probe = probe)
        assertFalse("crisp 10 % pencil lifted", probe.ghostLifted)
        assertTrue("seen as crisp", probe.ghostSharp)
        assertArrayEquals(enhanced(page(between = 0.10), steps = false), on)
    }

    /** R221: only the marks' surroundings are lifted; blank paper elsewhere stays as the page had it. */
    @Test
    fun theLiftStaysNearTheMarksFound() {
        val on = enhanced(page(between = 0.17, soft = true), steps = true)
        val off = enhanced(page(between = 0.17, soft = true), steps = false)
        // The margin under the last text line holds no marks and is further than the lift's reach: untouched.
        val margin = { x: Int, y: Int -> y in 520..550 && x in 30..370 }
        assertEquals(meanWhere(off, margin), meanWhere(on, margin), 0.01)
    }

    /** R221: a lamp over a page whose only marks are pencil (or pale print) is not glare to take out. */
    @Test
    fun pencilUnderALampIsNotTakenForWashedOutInk() {
        fun lamp() = page(ink = 150, exposure = { 0.86 }, glare = { x, y -> 110.0 * exp(-(band(x, y) / 45.0) * (band(x, y) / 45.0)) })
        val probe = AutoEnhance.Probe()
        val on = enhanced(lamp(), steps = true, probe = probe)
        assertEquals("glare cells", 0, probe.glareCells)
        assertArrayEquals(enhanced(lamp(), steps = false), on)
    }

    /** R221: coloured print under a lamp (orange blocks, a stamp) is not ink the glare washed out. */
    @Test
    fun colouredPrintUnderALampIsNotTakenForGlare() {
        fun lamp() = page(inkColour = intArrayOf(140, 60, 10), exposure = { 0.86 }, glare = { x, y -> 110.0 * exp(-(band(x, y) / 45.0) * (band(x, y) / 45.0)) })
        val probe = AutoEnhance.Probe()
        val on = enhanced(lamp(), steps = true, probe = probe)
        assertEquals("glare cells", 0, probe.glareCells)
        assertArrayEquals(enhanced(lamp(), steps = false), on)
    }
}
