package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.RunStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** F950: Enter in a list goes on with the next letter or number, and a list goes on from what is printed. */
class ListNumbersTest {
    private var line = 0
    private fun p(marker: String, text: String = "words"): DocParagraph = DocParagraph(
        listOf(DocRun(text, RunStyle.PLAIN)), DocRect(0f, 0f, 100f, 10f), list = if (marker.isEmpty()) ListStyle.NONE else ListStyle.NUMBER, listMarker = marker, baseline = 12f * ++line
    )
    private fun text(ps: List<DocParagraph>) = ps.joinToString("\n") { it.text }
    /** Enter at the end of paragraph [i], then "new" typed. */
    private fun enter(ps: List<DocParagraph>, i: Int): List<String> {
        val at = RichFormat.startOf(ps, i) + ps[i].text.length
        return RichText.edit(ps, text(ps).let { it.substring(0, at) + "\nnew" + it.substring(at) }).map { it.listMarker }
    }

    @Test fun lettersGoOn() = assertEquals(listOf("a.", "b.", "c.", "d.", "e."), enter(listOf(p("a."), p("b."), p("c."), p("d.")), 2))

    @Test fun linesBetweenItemsDoNotStartTheCountAgain() =
        assertEquals(listOf("1.", "", "2.", "3.", "", "4."), enter(listOf(p("1."), p(""), p("2."), p(""), p("3.")), 2))

    @Test fun eachListOfABlockKeepsItsOwnCount() =
        assertEquals(listOf("a.", "b.", "c.", "", "a.", "b."), enter(listOf(p("a."), p("b."), p(""), p("a."), p("b.")), 1))

    @Test fun bracketsCapitalsAndRomanNumbers() {
        assertEquals(listOf("(i)", "(ii)", "(iii)", "(iv)"), enter(listOf(p("(i)"), p("(ii)"), p("(iii)")), 0))
        assertEquals(listOf("A)", "B)", "C)"), enter(listOf(p("A)"), p("B)")), 1))
        assertEquals(listOf("h.", "i.", "j."), enter(listOf(p("h."), p("i.")), 1))
        assertEquals(listOf("y.", "z.", "aa."), enter(listOf(p("y."), p("z.")), 1))
        assertEquals(listOf("2.1", "2.2", "2.3"), enter(listOf(p("2.1"), p("2.2")), 0))
    }

    @Test fun aListThatStartsAtFiveStillDoes() = assertEquals(listOf("5.", "6.", "7."), enter(listOf(p("5."), p("6.")), 0))

    @Test fun aNestedListLeavesTheOuterCountAlone() =
        assertEquals(listOf("1.", "a)", "b)", "c)", "2."), enter(listOf(p("1."), p("a)"), p("b)"), p("2.")), 1))

    @Test fun takingTheFirstItemOutMovesTheOthersUp() {
        val ps = listOf(p("1.", "one"), p("2.", "two"), p("3.", "three"))
        assertEquals(listOf("1.", "2."), RichText.edit(ps, "two\nthree").map { it.listMarker })
    }

    @Test fun typingAWordTouchesNoNumber() {
        val ps = listOf(p("3.", "one"), p("7.", "two"))
        assertEquals(listOf("3.", "7."), RichText.edit(ps, "one more\ntwo").map { it.listMarker })
    }

    @Test fun splittingKeepsOneCountAndJoiningClosesTheGap() {
        val ps = listOf(p("1.", "one"), p("2.", "two"), p("3.", "three"))
        val (a, b) = RichFormat.split(ps, 5)!!
        assertEquals(listOf("1.", "2."), a.map { it.listMarker })
        assertEquals(listOf("3.", "4."), b.map { it.listMarker })
        assertEquals(listOf("1.", "2.", "3."), RichFormat.join(a, b, space = false).first.map { it.listMarker })
    }

    /** The first letter typed in a new last item gave it the marker of the item before it again. */
    @Test fun aNewLastItemKeepsItsNumberWhileItIsTyped() {
        var ps = listOf(p("a.", "one"), p("b.", "two"))
        for (t in listOf("one\ntwo\n", "one\ntwo\nx", "one\ntwo\nxy", "one\ntwo\nxy\n", "one\ntwo\nxy\nz")) ps = RichText.edit(ps, t)
        assertEquals(listOf("a.", "b.", "c.", "d."), ps.map { it.listMarker })
        // Typed elsewhere, the empty last item stays what it is.
        assertEquals(listOf("a.", ""), RichText.edit(listOf(p("a.", "one"), p("", "")), "ones\n").map { it.listMarker })
    }

    @Test fun theCursorSaysWhichLineEnterWasPressedIn() {
        val ps = listOf(p("1.", "one"), p("", ""))
        assertEquals(listOf("1.", "", ""), RichText.edit(ps, "one\n\n", cursor = 5).map { it.listMarker })
        assertEquals(listOf("1.", "2.", ""), RichText.edit(ps, "one\n\n", cursor = 4).map { it.listMarker })
        val items = listOf(p("1.", "one"), p("2.", ""))
        assertEquals(1, RichFormat.endedItem(items, "one\n\n", 5))
        assertNull(RichFormat.endedItem(items, "one\n\n", 4))
    }

    @Test fun enterInAnEmptyItemIsSeenAsTheEndOfTheList() {
        val ps = listOf(p("1.", "one"), p("2.", ""), p("3.", "three"))
        assertEquals(1, RichFormat.endedItem(ps, "one\n\n\nthree"))
        assertNull("a word typed", RichFormat.endedItem(ps, "one\nx\nthree"))
        assertNull("Enter elsewhere", RichFormat.endedItem(ps, "one\n\nthree\n"))
        assertEquals(listOf("1.", "", "2."), RichFormat.endList(ps, 1).map { it.listMarker })
    }
}
