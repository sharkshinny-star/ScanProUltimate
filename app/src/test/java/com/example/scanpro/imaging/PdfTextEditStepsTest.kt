package com.example.scanpro.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Edit PDF text, the steps an editor takes between the page and the save: putting a change into the list of changes
 * (so Undo stays in step), Find and replace over every page, a word broken across lines, and the size of a page's
 * picture. Plain Kotlin: no PDF is opened.
 */
class PdfTextEditStepsTest {
    private fun span(page: Int, index: Int, text: String) = PdfTextEditor.Span(
        page = page, index = index, text = text, left = 72f, top = 100f, right = 200f, bottom = 114f,
        fontName = "Helvetica", fontSize = 12f, bold = false, italic = false, colour = 0
    )

    private fun added(page: Int, id: Int, text: String) =
        PdfTextEditor.Edit(page, PdfTextEditor.NEW, text, bold = false, italic = false, size = 12f, x = 80f, y = 300f, id = id)

    @Test fun aChangeTakesThePlaceOfTheEarlierOneForItsLine() {
        val line = span(0, 2, "Total: 100")
        val first = PdfTextEditor.unchanged(line).copy(text = "Total: 200")
        val other = PdfTextEditor.unchanged(span(0, 5, "Thank you")).copy(text = "Thanks")
        val bold = first.copy(bold = true)
        assertEquals(listOf(bold, other), PdfTextEditor.withEdit(listOf(first, other), bold, PdfTextEditor.unchanged(line)))
    }

    @Test fun askingForWhatIsAlreadyThereChangesNothing() {
        // Apply on a sheet nothing was changed in: the list must come back equal, or Undo gains a step that does nothing.
        val line = span(0, 2, "Total: 100")
        val first = PdfTextEditor.unchanged(line).copy(text = "Total: 200")
        val other = PdfTextEditor.unchanged(span(0, 5, "Thank you")).copy(text = "Thanks")
        val edits = listOf(first, other)
        assertEquals(edits, PdfTextEditor.withEdit(edits, first.copy(), PdfTextEditor.unchanged(line)))
    }

    @Test fun aLinePutBackAsThePdfHasItIsNoChange() {
        val line = span(0, 2, "Total: 100")
        val original = PdfTextEditor.unchanged(line)
        val other = PdfTextEditor.unchanged(span(0, 5, "Thank you")).copy(text = "Thanks")
        assertEquals(listOf(other), PdfTextEditor.withEdit(listOf(original.copy(text = "Total: 200"), other), original, original))
        // A line with no change yet, asked to stay as it is.
        assertEquals(listOf(other), PdfTextEditor.withEdit(listOf(other), original, original))
    }

    @Test fun addedTextIsToldApartByItsNumberAndGoesWhenItsWordsDo() {
        val one = added(0, 1, "Paid")
        val two = added(0, 2, "Checked")
        assertEquals(listOf(one, two), PdfTextEditor.withEdit(listOf(one), two, null))
        assertEquals(listOf(one, two.copy(text = "Seen")), PdfTextEditor.withEdit(listOf(one, two), two.copy(text = "Seen"), null))
        assertEquals(listOf(one), PdfTextEditor.withEdit(listOf(one, two), two.copy(text = "  "), null))
        // The same number on another page is another piece of text.
        val elsewhere = added(1, 1, "Paid")
        assertEquals(listOf(one, elsewhere), PdfTextEditor.withEdit(listOf(one), elsewhere, null))
    }

    @Test fun replaceAllChangesEveryLineOnEveryPage() {
        val first = span(0, 1, "Invoice 100")
        val third = span(2, 0, "Paid 100 of 100")
        val (edits, count) = PdfTextEditor.replaceAll(emptyList(), listOf(first, third), "100", "200", matchCase = true)
        assertEquals(2, count)
        assertEquals(
            listOf(PdfTextEditor.unchanged(first).copy(text = "Invoice 200"), PdfTextEditor.unchanged(third).copy(text = "Paid 200 of 200")),
            edits
        )
    }

    @Test fun replaceAllSearchesAChangedLineAsItNowReadsAndKeepsItsLook() {
        val first = span(0, 1, "Invoice 100")
        val third = span(2, 0, "Paid 100")
        val reworded = PdfTextEditor.unchanged(first).copy(text = "Bill 100", bold = true)
        val (edits, count) = PdfTextEditor.replaceAll(listOf(reworded), listOf(first, third), "100", "200", matchCase = true)
        assertEquals(2, count)
        assertEquals(listOf(reworded.copy(text = "Bill 200"), PdfTextEditor.unchanged(third).copy(text = "Paid 200")), edits)
        // A line whose new words no longer hold the query is left alone, though the PDF's own text held it.
        val without = PdfTextEditor.unchanged(first).copy(text = "Bill")
        val (left, changed) = PdfTextEditor.replaceAll(listOf(without), listOf(first), "100", "200", matchCase = true)
        assertEquals(0, changed)
        assertEquals(listOf(without), left)
    }

    @Test fun replacingBackLeavesNoChangeBehind() {
        val first = span(0, 1, "Invoice 100")
        val (there, _) = PdfTextEditor.replaceAll(emptyList(), listOf(first), "100", "200", matchCase = true)
        // The PDF's text holds no "200": the line is among those looked at because it was changed.
        val (back, count) = PdfTextEditor.replaceAll(there, listOf(first), "200", "100", matchCase = true)
        assertEquals(1, count)
        assertTrue(back.isEmpty())
    }

    @Test fun replaceAllReachesWordsTypedInThisSession() {
        val note = added(1, 1, "Ref 100")
        val gone = added(1, 2, "100")
        val (edits, count) = PdfTextEditor.replaceAll(listOf(note, gone), emptyList(), "100", "", matchCase = true)
        assertEquals(2, count)
        // Added text left with no words is taken out rather than saved as nothing.
        assertEquals(listOf(note.copy(text = "Ref ")), edits)
    }

    /** R236 (b): a paragraph changed as one block holds its lines' words; its second line was counted and changed again. */
    @Test fun replaceAllCountsALineJoinedIntoAParagraphOnce() {
        val first = span(0, 1, "Invoice 100 for")
        val second = span(0, 2, "a total of 100")
        val block = PdfTextEditor.unchanged(first).copy(text = "Invoice 100 for a total of 100", joined = listOf(1, 2))
        val (edits, count) = PdfTextEditor.replaceAll(listOf(block), listOf(first, second), "100", "200", matchCase = true)
        assertEquals(1, count)
        assertEquals(listOf(block.copy(text = "Invoice 200 for a total of 200")), edits)
        // The same line number on another page is another line.
        val elsewhere = span(1, 2, "Paid 100")
        assertEquals(2, PdfTextEditor.replaceAll(listOf(block), listOf(first, second, elsewhere), "100", "200", matchCase = true).second)
    }

    @Test fun replaceAllMindsCapitalsOnlyWhenAsked() {
        val line = span(0, 0, "Dear mr Rao")
        assertEquals(0, PdfTextEditor.replaceAll(emptyList(), listOf(line), "MR", "Ms", matchCase = true).second)
        val (edits, count) = PdfTextEditor.replaceAll(emptyList(), listOf(line), "MR", "Ms", matchCase = false)
        assertEquals(1, count)
        assertEquals("Dear Ms Rao", edits.single().text)
        // Nothing to look for: nothing changes.
        val standing = listOf(added(0, 1, "note"))
        assertEquals(standing to 0, PdfTextEditor.replaceAll(standing, listOf(line), "", "x", matchCase = false))
    }

    @Test fun aWordBrokenAcrossLinesKeepsEachCharacterWhole() {
        val width: (String) -> Float = { it.length * 10f }
        // The smiling face takes two places in a string; a break between them left half a character on each line.
        val face = "😀"
        val lines = PdfTextEditor.layout("ab${face}cd", 30f, width)
        assertEquals(listOf("ab", "${face}c", "d"), lines)
        for (line in lines) {
            assertFalse(line.first().isLowSurrogate())
            assertFalse(line.last().isHighSurrogate())
        }
        // One such character on a line too narrow for it stays whole, and the loop ends.
        assertEquals(listOf(face), PdfTextEditor.layout(face, 5f, width))
        assertEquals(listOf(face, "a"), PdfTextEditor.layout("${face}a", 5f, width))
    }

    @Test fun anOrdinaryPageIsDrawnAtTheWidthAskedFor() {
        val (wide, high) = previewSize(595, 842, 1600)
        assertEquals(1600, wide)
        assertTrue(high in 2263..2265)
    }

    @Test fun aVeryLongPageIsDrawnSmallerInTheSameShape() {
        // A till receipt: 80 mm wide, nearly three metres long. At 1,600 pixels wide it would be 56,000 pixels long.
        val (wide, high) = previewSize(226, 8000, 1600)
        assertTrue(wide in 1..8192 && high in 1..8192)
        assertTrue(wide.toLong() * high <= 10_000_000L)
        assertEquals(8000f / 226f, high.toFloat() / wide.toFloat(), 8000f / 226f * 0.05f)
        // A page whose size cannot be read still gives a picture that can be made.
        val (w, h) = previewSize(0, 0, 1600)
        assertTrue(w >= 1 && h >= 1)
    }
}
