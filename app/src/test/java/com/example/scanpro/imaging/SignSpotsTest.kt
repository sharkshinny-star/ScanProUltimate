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
}
