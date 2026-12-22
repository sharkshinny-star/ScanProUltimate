package com.example.scanpro.feature.tools.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the Undo and Redo messages say happened, both ways round. */
class PageChangeTest {
    private val start = (0 until 6).map { ThumbnailPageModel(it) }
    private fun both(mode: String, a: List<ThumbnailPageModel>, b: List<ThumbnailPageModel>, forth: PageChange, back: PageChange) {
        assertEquals(forth, pageChange(mode, a, b))
        assertEquals(back, pageChange(mode, b, a))
    }

    @Test fun nothingChanged() = assertNull(pageChange("organize", start, start.toList()))

    @Test fun aRemovedPageComesBack() =
        both("delete", start, keepPage(start, 5, false), PageChange.Removed(listOf(6)), PageChange.Back(listOf(6)))

    @Test fun theNumberIsThePlaceInTheResult() {
        val oneGone = keepPage(start, 0, false)
        both("organize", oneGone, keepPage(oneGone, 3, false), PageChange.Removed(listOf(3)), PageChange.Back(listOf(3)))
    }

    @Test fun extractNamesThePdfsOwnPages() {
        val none = start.map { it.copy(selected = false) }
        both("extract", none, keepPage(none, 4, true), PageChange.Ticked(listOf(5)), PageChange.Unticked(listOf(5)))
    }

    @Test fun aTurn() = both("rotate", start, turnPageBy(start, 1, 1), PageChange.Turned(listOf(2)), PageChange.Turned(listOf(2)))

    @Test fun aMoveOverSeveralPages() {
        val moved = start.toMutableList().apply { add(4, removeAt(1)) }
        both("organize", start, moved, PageChange.Moved(2, 5), PageChange.Moved(5, 2))
    }

    @Test fun neighboursAreBothNamed() =
        both("organize", start, movePageBy("organize", start, 2, 1), PageChange.Swapped(3, 4), PageChange.Swapped(3, 4))

    @Test fun aNewOrderAndSeveralKindsAtOnce() {
        assertEquals(PageChange.Order, pageChange("organize", start, start.reversed()))
        assertEquals(PageChange.Several, pageChange("organize", start, turnPageBy(keepPage(start, 0, false), 2, 1)))
    }
}
