package com.example.scanpro.imaging

import com.example.scanpro.imaging.BlankAreaFinder.Area
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** E23: the overlap check against a page's words and ink, the nudge to the nearest blank place, and suggested places. */
class SignSpotsTest {
    private val words = listOf(Area(0.1f, 0.10f, 0.9f, 0.14f), Area(0.1f, 0.16f, 0.9f, 0.20f))

    @Test fun coverageCountsWordsAndInkedCells() {
        assertEquals(0f, SignSpots.coverage(Area(0.1f, 0.5f, 0.4f, 0.6f), words, null), 0.0001f)
        assertEquals(1f, SignSpots.coverage(Area(0.2f, 0.11f, 0.3f, 0.13f), words, null), 0.0001f)
        val ink = BooleanArray(BlankAreaFinder.GRID * BlankAreaFinder.GRID).also { it[32 * BlankAreaFinder.GRID + 32] = true }
        assertTrue(SignSpots.coverage(Area(0.49f, 0.49f, 0.53f, 0.53f), emptyList(), ink) > 0.1f)
    }

    @Test fun aStampClearOfTheWordsStaysAndOneOverThemMovesTheShortWay() {
        assertNull(SignSpots.nudge(Area(0.3f, 0.5f, 0.6f, 0.55f), words, null, 1.414f))
        val moved = SignSpots.nudge(Area(0.3f, 0.12f, 0.6f, 0.17f), words, null, 1.414f)!!
        assertFalse(SignSpots.overlaps(moved, words, null))
        assertEquals("same size", 0.3f, moved.width, 0.0001f)
        assertTrue("near where it was dropped: $moved", kotlin.math.abs(moved.top - 0.12f) < 0.12f)
    }

    @Test fun labelsAndLinesSuggestPlaces() {
        val spots = SignSpots.suggest(
            listOf(
                SignSpots.Word("Date", Area(0.6f, 0.70f, 0.66f, 0.72f)),
                SignSpots.Word("Sign here", Area(0.1f, 0.70f, 0.22f, 0.72f)),
                SignSpots.Word("Rent is due monthly", Area(0.1f, 0.2f, 0.5f, 0.22f))
            ),
            listOf(Area(0.1f, 0.9f, 0.5f, 0.902f), Area(0.1f, 0.3f, 0.6f, 0.302f))
        )
        assertEquals(listOf(SignSpots.Kind.SIGNATURE, SignSpots.Kind.DATE, SignSpots.Kind.SIGNATURE), spots.map { it.kind })
        assertEquals("Sign here", spots[0].label)
        assertTrue("beside its label", spots[0].centreX - spots[0].maxWidth / 2f >= 0.22f)
        assertNull("an unlabelled line low on the page", spots[2].label)
        assertEquals(0.9f, spots[2].baseY, 0.005f)
    }

    // ---- the place a new stamp takes by itself ----

    private fun first(
        spots: List<SignSpots.Spot> = emptyList(), words: List<BlankAreaFinder.Area> = emptyList(), taken: List<BlankAreaFinder.Area> = emptyList(),
        width: Float = 0.35f, height: Float = 0.07f, kind: SignSpots.Kind = SignSpots.Kind.SIGNATURE
    ) = SignSpots.firstPlace(kind, width, height, spots, words, null, taken, 1.414f)

    private fun clear(a: BlankAreaFinder.Area, b: BlankAreaFinder.Area) = a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top

    @Test fun `a new signature goes low and to the right on a blank page`() {
        val at = first()
        assertEquals(SignSpots.USUAL_X, (at.left + at.right) / 2f, 0.001f)
        assertEquals(SignSpots.USUAL_Y, (at.top + at.bottom) / 2f, 0.001f)
    }

    @Test fun `a new signature goes on the line that asks for it, no wider than the line`() {
        val spot = SignSpots.Spot(SignSpots.Kind.SIGNATURE, 0.3f, 0.6f, 0.2f, "Signature:")
        val date = SignSpots.Spot(SignSpots.Kind.DATE, 0.8f, 0.6f, 0.2f, "Date:")
        val at = first(listOf(date, spot))
        assertEquals(0.3f, (at.left + at.right) / 2f, 0.001f)
        assertTrue(at.bottom in 0.59f..0.6f && at.width <= 0.2f)
        assertEquals("a date goes to the date line", 0.8f, first(listOf(spot, date), kind = SignSpots.Kind.DATE).let { (it.left + it.right) / 2f }, 0.001f)
    }

    @Test fun `a line without a label is only suggested, never taken by itself`() {
        val at = first(listOf(SignSpots.Spot(SignSpots.Kind.SIGNATURE, 0.3f, 0.6f, 0.4f, null)))
        assertEquals(SignSpots.USUAL_X, (at.left + at.right) / 2f, 0.001f)
    }

    @Test fun `a new stamp covers neither words nor the stamp already there`() {
        val words = listOf(BlankAreaFinder.Area(0.1f, 0.7f, 0.95f, 0.9f))
        val one = first(words = words)
        assertTrue("clear of the words: $one", clear(one, words[0]))
        val two = first(words = words, taken = listOf(one))
        assertTrue("clear of the first stamp: $two", SignSpots.coverage(two, listOf(one), null) <= SignSpots.COVER_LIMIT)
        val spot = SignSpots.Spot(SignSpots.Kind.SIGNATURE, 0.3f, 0.6f, 0.3f, "Signature:")
        val signed = first(listOf(spot))
        assertTrue("a second signature does not go over the first", SignSpots.coverage(first(listOf(spot), taken = listOf(signed)), listOf(signed), null) <= SignSpots.COVER_LIMIT)
    }

    @Test fun `a stamp as wide as the page stays on it`() {
        val at = first(width = 1f, height = 0.3f)
        assertTrue("$at", at.left >= -0.001f && at.right <= 1.001f && at.bottom <= 1.001f)
    }
}
