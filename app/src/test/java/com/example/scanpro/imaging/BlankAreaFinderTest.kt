package com.example.scanpro.imaging

import com.example.scanpro.imaging.BlankAreaFinder.Area
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** S3: new text is dropped in the largest blank area, never over printed words, ink or other mark-up. */
class BlankAreaFinderTest {
    private class Fixture(val name: String, val w: Int, val h: Int, val ink: List<Area>, val words: List<Area>)

    /** A grey-white page ([w] x [h]) with solid dark blocks where [ink] says, plus scanner dust. */
    private fun luma(f: Fixture, seed: Int): IntArray {
        val random = Random(seed)
        val pixels = IntArray(f.w * f.h) { 235 + random.nextInt(15) }
        for (box in f.ink) {
            val x0 = (box.left * f.w).toInt(); val x1 = (box.right * f.w).toInt()
            val y0 = (box.top * f.h).toInt(); val y1 = (box.bottom * f.h).toInt()
            for (y in y0 until y1) for (x in x0 until x1) pixels[y * f.w + x] = 20 + random.nextInt(40)
        }
        repeat(30) { pixels[random.nextInt(pixels.size)] = 10 } // lone dust specks
        return pixels
    }

    private fun lines(top: Float, bottom: Float, count: Int, left: Float = 0.08f, right: Float = 0.92f): List<Area> {
        val step = (bottom - top) / count
        return (0 until count).map { i -> Area(left, top + i * step, right, top + i * step + step * 0.55f) }
    }

    private val fixtures = listOf(
        // A letter: heading and body words known from OCR, a signature scrawl in ink, blank space at the foot.
        Fixture("letter", 240, 340, ink = listOf(Area(0.6f, 0.62f, 0.85f, 0.68f)), words = lines(0.08f, 0.58f, 14)),
        // A form: two columns of printed labels (ink only, no OCR), blank answers on the right.
        Fixture("form", 240, 340, ink = lines(0.1f, 0.9f, 12, 0.05f, 0.35f), words = emptyList()),
        // A full page of text with a gap in the middle.
        Fixture("gap", 240, 340, ink = lines(0.05f, 0.4f, 9) + lines(0.6f, 0.95f, 9), words = lines(0.05f, 0.4f, 9)),
        // A receipt: narrow, text down the centre.
        Fixture("receipt", 120, 400, ink = lines(0.05f, 0.95f, 30, 0.2f, 0.8f), words = emptyList()),
        // A photo page: a big picture block on top, a caption, existing mark-up as an occupied box.
        Fixture("photo", 300, 300, ink = listOf(Area(0.05f, 0.05f, 0.95f, 0.55f), Area(0.1f, 0.6f, 0.7f, 0.65f)), words = listOf(Area(0.1f, 0.6f, 0.7f, 0.65f), Area(0.5f, 0.8f, 0.9f, 0.9f)))
    )

    @Test fun neverOverlapsTextOrInkOnFiveFixturePages() {
        fixtures.forEachIndexed { i, f ->
            val cells = BlankAreaFinder.inkCells(luma(f, i), f.w, f.h)
            val spot = BlankAreaFinder.find(f.words, cells, targetW = 0.5f, targetH = 0.06f)
            assertNotNull(f.name, spot)
            spot!!
            (f.ink + f.words).forEach { box -> assertFalse("${f.name}: $spot overlaps $box", spot.overlaps(box)) }
            assertTrue("${f.name}: on the page $spot", spot.left >= 0f && spot.top >= 0f && spot.right <= 1f && spot.bottom <= 1f)
            assertTrue("${f.name}: a usable size $spot", spot.width > 0.05f && spot.height > 0.01f)
        }
    }

    @Test fun picksTheLargestBlankAreaAndKeepsTheRequestedSizeWhenItFits() {
        // Text fills the top 70%: the box goes into the free foot of the page at full size.
        val words = lines(0.05f, 0.7f, 16)
        val spot = BlankAreaFinder.find(words, null, 0.5f, 0.05f)!!
        assertTrue("in the blank foot: $spot", spot.top > 0.7f)
        assertTrue(kotlin.math.abs(spot.width - 0.5f) < 1e-4f && kotlin.math.abs(spot.height - 0.05f) < 1e-4f)
    }

    @Test fun aFullPageHasNoBlankArea() {
        val ink = BooleanArray(BlankAreaFinder.GRID * BlankAreaFinder.GRID) { true }
        assertTrue(BlankAreaFinder.find(emptyList(), ink, 0.3f, 0.05f) == null)
    }
}
