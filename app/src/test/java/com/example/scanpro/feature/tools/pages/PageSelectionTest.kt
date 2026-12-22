package com.example.scanpro.feature.tools.pages

import com.example.scanpro.imaging.BlankPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A5 range model, T14 turns and T16 strictness: pure functions, no UI. */
class PageSelectionTest {
    @Test fun oddAndEvenArePageNumbersNotIndices() {
        assertEquals(setOf(0, 2, 4), PageSelection.odd(5))
        assertEquals(setOf(1, 3), PageSelection.even(5))
        assertEquals("1, 3, 5", PageSelection.label(PageSelection.odd(5)))
        assertEquals("2, 4", PageSelection.label(PageSelection.even(5)))
    }

    @Test fun invertFlipsEveryPage() {
        assertEquals(setOf(1, 3), PageSelection.invert(5, setOf(0, 2, 4)))
        assertEquals(PageSelection.all(4), PageSelection.invert(4, emptySet()))
        assertEquals(emptySet<Int>(), PageSelection.invert(4, PageSelection.all(4)))
    }

    @Test fun toHereAddsTheRangeWhicheverWayRound() {
        assertEquals(setOf(9, 2, 3, 4), PageSelection.toHere(setOf(9), 2, 4, 12))
        assertEquals(setOf(2, 3, 4), PageSelection.toHere(emptySet(), 4, 2, 12))
        assertEquals(setOf(5), PageSelection.toHere(emptySet(), 5, 5, 12))
        // Clipped to the document.
        assertEquals(setOf(10, 11), PageSelection.toHere(emptySet(), 10, 40, 12))
    }

    @Test fun typedRangesAreOneBasedAndKeepOnlyWholePages() {
        assertEquals(setOf(0, 1, 2, 6), PageSelection.parse("1-3, 7", 12).getOrThrow())
        assertEquals("1-3, 7", PageSelection.label(PageSelection.parse("7, 1-3", 12).getOrThrow()))
        assertTrue(PageSelection.parse("13", 12).isFailure)
        assertTrue(PageSelection.parse("0", 12).isFailure)
        assertTrue(PageSelection.parse("3-1", 12).isFailure)
        assertTrue(PageSelection.parse("a", 12).isFailure)
        assertTrue(PageSelection.parse("", 12).isFailure)
    }

    @Test fun runsJoinNeighboursOnly() {
        assertEquals(listOf(1..3, 7..7, 9..10), PageSelection.runs(setOf(0, 1, 2, 6, 8, 9)))
        assertEquals("", PageSelection.label(emptySet()))
    }

    @Test fun onePageFile() {
        assertEquals(setOf(0), PageSelection.all(1))
        assertEquals(setOf(0), PageSelection.odd(1))
        assertEquals(emptySet<Int>(), PageSelection.even(1))
        assertEquals(setOf(0), PageSelection.only(0, 1))
        assertEquals(emptySet<Int>(), PageSelection.only(1, 1))
        assertEquals(emptySet<Int>(), PageSelection.invert(1, setOf(0)))
        assertEquals("1", PageSelection.label(PageSelection.all(1)))
        assertEquals(setOf(0), PageSelection.parse("1", 1).getOrThrow())
    }

    @Test fun fiveHundredPageFile() {
        val n = 500
        assertEquals(500, PageSelection.all(n).size)
        assertEquals(250, PageSelection.odd(n).size)
        assertEquals(250, PageSelection.even(n).size)
        assertEquals("1-500", PageSelection.label(PageSelection.all(n)))
        assertEquals(250, PageSelection.invert(n, PageSelection.odd(n)).size)
        assertEquals(PageSelection.even(n), PageSelection.invert(n, PageSelection.odd(n)))
        assertEquals(500, PageSelection.parse("1-500", n).getOrThrow().size)
        assertTrue(PageSelection.parse("1-501", n).isFailure)
        assertEquals(setOf(99, 100, 101), PageSelection.toHere(emptySet(), 101, 99, n))
        // Alternate pages are 250 separate runs, still summarised in one pass.
        assertEquals(250, PageSelection.runs(PageSelection.odd(n)).size)
    }

    @Test fun togglingAddsAndRemoves() {
        assertEquals(setOf(1, 3), PageSelection.toggle(setOf(1), 3))
        assertEquals(setOf(1), PageSelection.toggle(setOf(1, 3), 3))
    }

    // ---- T14: turns ------------------------------------------------------------------------------------------------

    private val six = (0 until 6).map { ThumbnailPageModel(it) }

    @Test fun rotateLeftThenRightIsNoChange() {
        val picked = setOf(1, 4)
        assertEquals(six, turnPicked(turnPicked(six, picked, -90), picked, 90))
        assertEquals(six, turnPicked(turnPicked(six, picked, 90), picked, -90))
        assertEquals(270, turnPicked(six, picked, -90)[1].rotation)
        assertEquals(0, turnPicked(six, picked, -90)[0].rotation)
        // Four lefts come full circle.
        var pages = six
        repeat(4) { pages = turnPicked(pages, picked, -90) }
        assertEquals(six, pages)
        assertEquals(0, turned(90, -90))
        assertEquals(270, turned(0, -90))
        assertEquals(90, turned(270, 180))
    }

    @Test fun extractAndDeleteChoicesMapToTheTicks() {
        val pages = (0 until 4).map { ThumbnailPageModel(it, selected = it == 1) }
        assertEquals(setOf(1), chosenPages(pages, "extract"))
        assertEquals(setOf(0, 2, 3), chosenPages(pages, "delete"))
        assertEquals(listOf(true, false, true, false), withChosenPages(pages, "extract", setOf(0, 2)).map { it.selected })
        // Delete: chosen pages are the removed ones.
        assertEquals(listOf(false, true, false, true), withChosenPages(pages, "delete", setOf(0, 2)).map { it.selected })
    }

    /** Extract from Organise keeps the arranged order: Odd and typed ranges mean the numbers on the cards, not the original pages. */
    @Test fun afterAReorderTheChoicesFollowTheNumbersOnTheCards() {
        val arranged = listOf(4, 0, 1, 2, 3).map { ThumbnailPageModel(it, selected = false) }
        val odd = withChosenPages(arranged, "extract", PageSelection.odd(arranged.size))
        assertEquals("cards 1, 3 and 5", listOf(4, 1, 3), odd.filter { it.selected }.map { it.index })
        assertEquals(setOf(0, 2, 4), chosenPages(odd, "extract"))
        val range = withChosenPages(arranged, "extract", PageSelection.parse("2-4", arranged.size).getOrThrow())
        assertEquals("cards 2 to 4", listOf(0, 1, 2), range.filter { it.selected }.map { it.index })
    }

    // ---- T16: strictness ---------------------------------------------------------------------------------------------

    /** A 100 x 100 sheet of paper (level 200) with [ink] dark pixels. */
    private fun sheet(ink: Int): ByteArray = ByteArray(10_000) { if (it < ink) 20 else 200.toByte() }

    @Test fun strictnessStepsWidenWhatCountsAsBlank() {
        // 3 dark pixels in 10 000 (0.03 %): too many for strict, fine for normal.
        assertTrue(BlankPage.isBlank(sheet(0), BlankPage.Strictness.STRICT))
        assertTrue(!BlankPage.isBlank(sheet(5), BlankPage.Strictness.STRICT))
        assertTrue(BlankPage.isBlank(sheet(5), BlankPage.Strictness.NORMAL))
        assertTrue(!BlankPage.isBlank(sheet(30), BlankPage.Strictness.NORMAL))
        assertTrue(BlankPage.isBlank(sheet(30), BlankPage.Strictness.NOISE))
        // Real content stays content at every step: 2 % ink.
        BlankPage.Strictness.entries.forEach { assertTrue(!BlankPage.isBlank(sheet(200), it)) }
        // The default is unchanged.
        assertEquals(BlankPage.isBlank(sheet(5)), BlankPage.isBlank(sheet(5), BlankPage.Strictness.NORMAL))
    }
}
