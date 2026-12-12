package com.example.scanpro.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S4: a long receipt keeps its short side at the render (3400), OCR (2400) and PDF caps, within the pixels of a 4:3 page
 * at the same cap; a page up to 2:1 keeps exactly the long side it had before.
 */
class ReceiptResolutionTest {
    private fun allowed(width: Int, height: Int, cap: Int) =
        ImageProcessor.longestSideAllowed(width, height, cap, ImageProcessor.stripPixelBudget(cap))

    @Test
    fun ordinaryPagesAreUnchanged() {
        for (cap in listOf(1400, 2200, 2400, 2800, 3200, 3400, 4600)) {
            assertEquals("A4 portrait at $cap", cap, allowed(2480, 3508, cap))
            assertEquals("A4 landscape at $cap", cap, allowed(3508, 2480, cap))
            assertEquals("4:3 photo at $cap", cap, allowed(3000, 4000, cap))
            assertEquals("16:9 photo at $cap", cap, allowed(2250, 4000, cap))
            assertEquals("exactly 2:1 at $cap", cap, allowed(2000, 4000, cap))
            assertEquals("50 MP photo at $cap", cap, allowed(6120, 8160, cap))
        }
    }

    @Test
    fun aReceiptKeepsItsShortSideForTextRecognition() {
        // 4000 x 650 used to be read at about 2400 x 390.
        val long = allowed(650, 4000, 2400)
        val short = 650.0 * long / 4000
        assertTrue("short side $short", short >= 600.0)
        // And at the render cap.
        assertTrue(650.0 * allowed(650, 4000, 3400) / 4000 >= 600.0)
    }

    @Test
    fun aHugeStripStaysWithinTheBudget() {
        for (cap in listOf(2400, 3400)) {
            val long = allowed(3000, 20000, cap)
            val short = 3000.0 * long / 20000
            val pixels = long * short
            assertTrue("pixels $pixels at $cap", pixels <= ImageProcessor.stripPixelBudget(cap) * 1.01)
            assertTrue("never under the old cap", long >= cap)
            assertTrue("never past 16000", long <= 16_000)
        }
    }
}
