package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/**
 * S6: the spine of a straightened book spread is found from its column brightness; with no clear gutter the cut stays
 * at the middle. Synthetic spreads: white paper, printed text on both pages (a few per cent darker on average), inner
 * margins beside the spine, and a soft shadow down the gutter.
 */
class BookGutterTest {
    private val w = 400
    private val h = 300

    /** A spread with its gutter at [gutter] (share of the width), or none, and text blocks on both pages. */
    private fun spread(gutter: Float?, shadow: Float = 70f, seed: Int = 1, textAcrossMiddle: Boolean = false): FloatArray {
        val r = Random(seed)
        val spine = (gutter ?: 0.5f) * w
        val margin = 0.06f * w
        return FloatArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var v = 210f + (r.nextFloat() - 0.5f) * 6f
            val inText = y in 30 until h - 30 && x in 20 until w - 20 &&
                (textAcrossMiddle || abs(x - spine) > margin) && (y / 6) % 2 == 0
            if (inText && r.nextFloat() < 0.12f) v -= 120f
            if (gutter != null) {
                val d = (x - spine) / (0.025f * w)
                v -= shadow * exp(-d * d)
            }
            v
        }
    }

    @Test fun findsAGutterLeftOfCentre() = assertEquals(0.44f, BookGutter.fraction(spread(0.44f), w, h), 0.01f)

    @Test fun findsAGutterAtTheCentre() = assertEquals(0.5f, BookGutter.fraction(spread(0.5f), w, h), 0.01f)

    @Test fun findsAGutterRightOfCentre() = assertEquals(0.56f, BookGutter.fraction(spread(0.56f), w, h), 0.01f)

    @Test fun aFlatPageKeepsTheMiddle() {
        assertEquals(0.5f, BookGutter.fraction(spread(null), w, h), 0f)
        assertEquals(0.5f, BookGutter.fraction(spread(null, textAcrossMiddle = true, seed = 7), w, h), 0f)
    }

    @Test fun aFaintShadowBelowTheThresholdKeepsTheMiddle() =
        assertEquals(0.5f, BookGutter.fraction(spread(0.45f, shadow = 8f), w, h), 0f)

    /** A dark picture near the centre, only in the top quarter, is not a spine: it does not run the full height. */
    @Test fun aPictureNearTheCentreIsNotASpine() {
        val g = spread(null)
        for (y in 30 until 100) for (x in 180 until 196) g[y * w + x] = 40f
        assertEquals(0.5f, BookGutter.fraction(g, w, h), 0f)
    }

    /** A gutter just beyond the search window is not chased: the cut stays at the middle. */
    @Test fun aGutterOutsideTheWindowKeepsTheMiddle() =
        assertEquals(0.5f, BookGutter.fraction(spread(0.30f), w, h), 0f)

    @Test fun tooSmallAnImageKeepsTheMiddle() = assertEquals(0.5f, BookGutter.fraction(FloatArray(10 * 3), 10, 3), 0f)
}
