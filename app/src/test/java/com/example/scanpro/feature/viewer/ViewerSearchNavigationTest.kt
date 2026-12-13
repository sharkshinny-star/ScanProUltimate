package com.example.scanpro.feature.viewer

import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Next and Previous match in the PDF viewer go by the page on screen, not by the last match visited. */
class ViewerSearchNavigationTest {
    private val matches = listOf(2, 9, 30)

    @Test
    fun nextIsTheFirstMatchAfterThePageOnScreen() {
        assertEquals(0, nextMatchIndex(matches, 0))   // before the first match
        assertEquals(1, nextMatchIndex(matches, 2))   // on a match: the one after it
        assertEquals(2, nextMatchIndex(matches, 20))  // scrolled away to page 21: the match at 30, not the second one
    }

    @Test
    fun nextWrapsToTheFirstMatchPastTheEnd() {
        assertEquals(0, nextMatchIndex(matches, 30))
        assertEquals(0, nextMatchIndex(matches, 55))
    }

    @Test
    fun previousIsTheLastMatchBeforeThePageOnScreen() {
        assertEquals(1, previousMatchIndex(matches, 20))
        assertEquals(0, previousMatchIndex(matches, 9))
        assertEquals(2, previousMatchIndex(matches, 55))
    }

    @Test
    fun previousWrapsToTheLastMatchBeforeTheStart() {
        assertEquals(2, previousMatchIndex(matches, 2))
        assertEquals(2, previousMatchIndex(matches, 0))
    }

    @Test
    fun aNewSearchStartsFromThePageBeingRead() {
        val far = listOf(2, 10, 40)
        assertEquals(2, firstMatchFrom(far, 29))  // reading page 30: page 41's match, not page 3's
        assertEquals(1, firstMatchFrom(far, 10))  // a match on the page being read is the start
        assertEquals(0, firstMatchFrom(far, 41))  // past the last match: wrap to the first
        assertEquals(0, firstMatchFrom(emptyList(), 5))
    }

    @Test
    fun searchNoticeSaysWhyNothingWasFound() {
        assertNull(searchNotice(listOf("invoice"), false, listOf(0)))
        assertEquals(R.string.viewer_search_no_text, searchNotice(listOf("", "  "), false, emptyList()))
        assertEquals(R.string.viewer_no_matches, searchNotice(listOf("", "invoice"), false, emptyList()))
        assertEquals(R.string.viewer_search_failed, searchNotice(null, true, emptyList()))
        assertEquals(R.string.viewer_no_matches, searchNotice(emptyList(), false, emptyList()))
    }
}
