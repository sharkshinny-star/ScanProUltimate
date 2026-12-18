package com.example.scanpro.feature.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** S14: the fold of a synthetic two-page spread is found by the pure-Kotlin ink-gap search (no OpenCV). */
class BookGutterTest {
    private fun spread(width: Int, height: Int, textFrom: List<IntRange>): IntArray {
        val luma = IntArray(width * height) { 240 }
        for (y in 0 until height) for (x in 0 until width) {
            // Text lines: dark on every other row inside the text blocks.
            if (textFrom.any { x in it } && y % 6 < 3) luma[y * width + x] = 30
        }
        return luma
    }

    @Test fun theLineDefaultsToTheGapBetweenTheTwoTextBlocks() {
        val found = BookGutter.find(spread(400, 300, listOf(20..150, 190..380)), 400, 300)
        assertNotNull(found)
        assertEquals(170f / 400f, found!!, 0.02f)
    }

    @Test fun anOffCentreGapOnTheOtherSideIsFoundToo() {
        val found = BookGutter.find(spread(400, 300, listOf(20..225, 260..380)), 400, 300)
        assertEquals(242f / 400f, found!!, 0.02f)
    }

    @Test fun aPageWithNoGapKeepsTheMiddle() {
        assertNull(BookGutter.find(spread(400, 300, listOf(20..380)), 400, 300))
        assertNull(BookGutter.find(IntArray(400 * 300) { 250 }, 400, 300))
    }
}
