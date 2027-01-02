package com.example.scanpro.scanner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The shutter's countdown ring in waves (F1061): where it starts, how far it goes, and that it stays in its band. */
class WavyRingTest {
    private fun radii(p: FloatArray) = (p.indices step 2).map { hypot(p[it], p[it + 1]) }

    @Test fun startsAtTheTopAndRunsClockwise() {
        val p = wavyRingPoints(radius = 100f, amplitude = 4f, fraction = 0.25f)
        assertEquals(0f, p[0], 0.01f); assertEquals(-100f, p[1], 0.01f)
        assertTrue("a quarter of the way round is on the right: ${p[p.size - 2]}, ${p[p.size - 1]}", p[p.size - 2] > 90f && kotlin.math.abs(p[p.size - 1]) < 8f)
    }

    @Test fun staysBetweenTheTwoEdges() {
        listOf(0.1f, 0.5f, 1f).forEach { f ->
            val r = radii(wavyRingPoints(100f, 4f, f))
            assertTrue("never inside the inner edge", r.min() >= 95.99f)
            assertTrue("never outside the outer edge", r.max() <= 104.01f)
        }
        assertTrue("it does wave", radii(wavyRingPoints(100f, 4f, 1f)).let { it.max() - it.min() } > 7f)
    }

    @Test fun theWholeRingClosesAndAHalfStopsAtTheBottom() {
        val whole = wavyRingPoints(100f, 4f, 1f)
        assertEquals(whole[0], whole[whole.size - 2], 0.05f); assertEquals(whole[1], whole[whole.size - 1], 0.05f)
        val half = wavyRingPoints(100f, 4f, 0.5f)
        assertEquals(0f, half[half.size - 2], 0.05f); assertTrue(half[half.size - 1] > 95f)
    }

    @Test fun outOfRangeAmountsAreHeldToTheRing() {
        assertEquals(wavyRingPoints(100f, 4f, 1f).toList(), wavyRingPoints(100f, 4f, 3f).toList())
        val none = wavyRingPoints(100f, 4f, -1f)
        assertTrue("nothing to draw but a point at the top", radii(none).all { kotlin.math.abs(it - 100f) < 0.01f })
    }
}
