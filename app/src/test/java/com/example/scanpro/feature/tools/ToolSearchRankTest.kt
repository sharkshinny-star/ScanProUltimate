package com.example.scanpro.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** E10: natural phrases find tools; filler words no longer empty the list. */
class ToolSearchRankTest {
    // Shaped like the real catalogue: name = title + label, rest = section + keywords.
    private val texts = listOf(
        ToolSearchText("merge pdf combine files", "organise join combine put together concatenate"),
        ToolSearchText("images to pdf photos to pdf", "convert photos pictures jpg png create make pdf"),
        ToolSearchText("compress pdf make it smaller", "optimise shrink reduce smaller size email"),
        ToolSearchText("protect pdf add a password", "security password encrypt lock secure")
    )
    private fun search(q: String) = rankToolSearch(q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }, texts)

    @Test fun fillerWordsAreIgnored() {
        assertEquals(listOf(2), search("how to compress"))
        assertEquals(listOf(3), search("add a password to my pdf"))
    }

    @Test fun aPhraseSpanningTwoToolsStillOffersBoth() {
        val hits = search("combine photos into pdf")
        assertTrue(hits.containsAll(listOf(0, 1)))
        assertTrue(hits.indexOf(1) < 3)
    }

    @Test fun fullMatchesComeFirstAndNamesBeatKeywords() {
        assertEquals(listOf(2), search("shrink"))
        assertEquals(0, search("merge")[0])
    }

    @Test fun onlyFillerStillSearchesAndNonsenseFindsNothing() {
        assertTrue(search("pdf").isNotEmpty())
        assertEquals(emptyList<Int>(), search("zebra"))
    }
}
