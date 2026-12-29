package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import androidx.compose.ui.text.TextRange
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R4: formatting at the cursor and on a selection, Enter and Backspace, lists, split and join, all through Undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DocFormatTest {
    private fun vm() = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }
    private fun vm(blocks: List<TextBlock>) = DocEditViewModel().also {
        it.begin("file:///a.pdf")
        it.loaded(DocEditTestKit.model().let { m -> m.copy(pages = listOf(m.pages[0].copy(blocks = blocks))) })
    }
    private fun DocEditViewModel.block(id: Int = 1) = model!!.textBlock(0, id)!!
    private fun DocEditViewModel.select(from: Int, to: Int, id: Int = 1) { focusBlock(0, id, selection = TextRange(from, to)) }
    private fun DocEditViewModel.runs(id: Int = 1) = block(id).paragraphs.flatMap { it.runs }.map { it.text to it.style }

    @Test fun boldOnASelectionStylesOnlyThoseLetters() {
        val vm = vm()
        vm.select(6, 11) // "brave"
        vm.format(FormatOp.Bold)
        assertEquals(listOf("Hello " to false, "brave" to true, " new world" to false), vm.runs().map { it.first to it.second.bold })
        // The bar now shows Bold on for that selection, and a second press turns it off again.
        val state = RichFormat.stateOf(vm.block().paragraphs, vm.focus!!.field.selection, null)
        assertTrue(state.bold)
        vm.format(FormatOp.Bold)
        assertEquals(1, vm.runs().size)
        assertFalse(vm.runs().single().second.bold)
    }

    @Test fun sizeColourItalicUnderlineApplyToTheSelection() {
        val vm = vm()
        vm.select(0, 5)
        vm.format(FormatOp.SizeBy(2f)); vm.format(FormatOp.Colour(0xC62828)); vm.format(FormatOp.Italic); vm.format(FormatOp.Underline)
        val s = vm.runs().first().second
        assertEquals(14f, s.size, 0f); assertEquals(0xC62828, s.colour); assertTrue(s.italic); assertTrue(s.underline)
        assertEquals(12f, vm.runs().last().second.size, 0f)
    }

    @Test fun sizeToSetsExactSizeAndClampsToRange() {
        val vm = vm()
        vm.select(0, 5)
        vm.format(FormatOp.SizeTo(50.7f))
        assertEquals(50.7f, vm.runs().first().second.size, 0f)
        vm.format(FormatOp.SizeTo(120f))
        assertEquals(RichFormat.MAX_SIZE, vm.runs().first().second.size, 0f)
        vm.format(FormatOp.SizeTo(2f))
        assertEquals(RichFormat.MIN_SIZE, vm.runs().first().second.size, 0f)
        vm.undo()
        assertEquals(12f, vm.runs().single().second.size, 0f)

        vm.focusBlock(0, 1, 5)
        vm.format(FormatOp.SizeTo(24.5f))
        assertEquals(24.5f, vm.focus!!.pendingAtCursor()!!.size, 0f)
    }

    @Test fun aFontWithNothingSelectedChangesTheWholeParagraphAndSameAsPdfPutsItsOwnBack() {
        val vm = vm()
        val own = vm.runs()
        vm.select(3, 3)
        vm.format(FormatOp.Font(PdfTextEditor.Family.ROBOTO, vm.ownStyles(0, 1)))
        assertEquals(setOf(PdfTextEditor.Family.ROBOTO to ""), vm.runs().map { it.second.family to it.second.fontRef }.toSet())
        assertEquals(PdfTextEditor.Family.ROBOTO, RichFormat.stateOf(vm.block().paragraphs, TextRange(3), null, vm.ownStyles(0, 1)).family)
        vm.format(FormatOp.Font(PdfTextEditor.Family.ORIGINAL, vm.ownStyles(0, 1)))
        assertEquals(own, vm.runs())
        assertEquals(PdfTextEditor.Family.ORIGINAL, RichFormat.stateOf(vm.block().paragraphs, TextRange(3), null, vm.ownStyles(0, 1)).family)
        vm.undo(); vm.undo()
        assertEquals(own, vm.runs())
    }

    @Test fun aFontOnASelectionChangesOnlyThoseLettersAndKeepsTheirWeight() {
        val vm = vm()
        vm.select(0, 5)
        vm.format(FormatOp.Bold)
        vm.format(FormatOp.Font(PdfTextEditor.Family.SERIF, vm.ownStyles(0, 1)))
        val runs = vm.runs()
        assertEquals(5, runs.first().first.length)
        assertTrue(runs.first().second.bold && runs.first().second.family == PdfTextEditor.Family.SERIF)
        assertTrue(runs.drop(1).none { it.second.family == PdfTextEditor.Family.SERIF })
    }

    @Test fun boldWithNothingSelectedStylesWhatIsTypedNext() {
        val vm = vm()
        vm.focusBlock(0, 1, 5)
        vm.format(FormatOp.Bold)
        assertTrue(RichFormat.stateOf(vm.block().paragraphs, vm.focus!!.field.selection, vm.focus!!.pendingAtCursor()).bold)
        assertFalse("not an Undo step", vm.canUndo)
        vm.typed(0, 1, "Hello!!! brave new world")
        assertEquals(listOf("Hello" to false, "!!!" to true, " brave new world" to false), vm.runs().map { it.first to it.second.bold })
        // The chosen style is used up; letters after bold ones are bold only because of the letter before them.
        assertNull(vm.focus!!.pending)
    }

    @Test fun anEmptyNewBlockKeepsTheChosenStyle() {
        val vm = vm()
        vm.newBlock(0, 72f, 400f, 300f, DocEditTestKit.body)
        val id = vm.focus!!.blockId
        vm.format(FormatOp.Bold)
        vm.typed(0, id, "Title")
        assertTrue(vm.block(id).paragraphs.single().runs.single().style.bold)
    }

    @Test fun enterKeepsTheStyleAndBackspaceJoinsParagraphs() {
        val vm = vm()
        vm.select(0, 5); vm.format(FormatOp.Bold)
        vm.typed(0, 1, "Hello\n brave new world")
        val paragraphs = vm.block().paragraphs
        assertEquals(listOf("Hello", " brave new world"), paragraphs.map { it.text })
        assertTrue(paragraphs[0].runs.single().style.bold)
        // Enter at the end of a bold word: the new paragraph's empty start keeps bold for typing.
        vm.typed(0, 1, "Hello brave new world")
        assertEquals(1, vm.block().paragraphs.size)
        assertEquals(listOf("Hello" to true, " brave new world" to false), vm.runs().map { it.first to it.second.bold })
    }

    @Test fun anEnterAtTheEndOfABoldRunStartsABoldParagraph() {
        val vm = vm()
        vm.select(0, DocEditTestKit.FIRST.length); vm.format(FormatOp.Bold)
        vm.typed(0, 1, DocEditTestKit.FIRST + "\nMore")
        val paragraphs = vm.block().paragraphs
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[1].runs.all { it.style.bold })
    }

    @Test fun listsAreParagraphPropertiesAndRenumber() {
        val vm = vm()
        vm.typed(0, 1, "one\ntwo\nthree")
        vm.select(0, 13)
        vm.format(FormatOp.ListOf(ListStyle.NUMBER))
        assertEquals(listOf("one", "two", "three"), vm.block().paragraphs.map { it.text })
        assertEquals(listOf("1.", "2.", "3."), vm.block().paragraphs.map { it.listMarker })
        // A new item in the middle renumbers, and the text still holds no marker.
        vm.typed(0, 1, "one\nnew\ntwo\nthree")
        assertEquals(listOf("1.", "2.", "3.", "4."), vm.block().paragraphs.map { it.listMarker })
        assertFalse("1." in vm.block().text)
        // Deleting an item closes the gap.
        vm.typed(0, 1, "one\ntwo\nthree")
        assertEquals(listOf("1.", "2.", "3."), vm.block().paragraphs.map { it.listMarker })
        // Bullets on the first item only; the numbers after it count from 1 again.
        vm.select(0, 0)
        vm.format(FormatOp.ListOf(ListStyle.BULLET))
        assertEquals(listOf(ListStyle.BULLET, ListStyle.NUMBER, ListStyle.NUMBER), vm.block().paragraphs.map { it.list })
        assertEquals(listOf("•", "1.", "2."), vm.block().paragraphs.map { it.listMarker })
        // The same button again turns the list off.
        vm.format(FormatOp.ListOf(ListStyle.BULLET))
        assertEquals(ListStyle.NONE, vm.block().paragraphs[0].list)
    }

    /** F950: a second Enter ends the list, and the field and the page agree on the text. */
    @Test fun enterInAnEmptyItemEndsTheList() {
        val vm = vm()
        vm.typed(0, 1, "one\ntwo")
        vm.select(0, 7)
        vm.format(FormatOp.ListOf(ListStyle.NUMBER))
        fun type(text: String) { vm.focus!!.field.edit { replace(0, length, text) }; vm.typed(0, 1, text) }
        type("one\ntwo\n")
        assertEquals(listOf("1.", "2.", "3."), vm.block().paragraphs.map { it.listMarker })
        type("one\ntwo\n\n")
        assertEquals("one\ntwo\n", vm.block().text)
        assertEquals("one\ntwo\n", vm.focus!!.field.text.toString())
        assertEquals(8, vm.focus!!.field.selection.start)
        assertEquals(listOf("1.", "2.", ""), vm.block().paragraphs.map { it.listMarker })
        assertEquals(ListStyle.NONE, vm.block().paragraphs[2].list)
        // Plain text from here: the next Enter is an ordinary one.
        type("one\ntwo\nthree\n")
        assertEquals(listOf("1.", "2.", "", ""), vm.block().paragraphs.map { it.listMarker })
        // One Undo step gives the item back.
        vm.undo(); vm.undo()
        assertEquals(listOf("1.", "2.", "3."), vm.block().paragraphs.map { it.listMarker })
    }

    @Test fun alignmentIsPerParagraph() {
        val vm = vm()
        vm.typed(0, 1, "one\ntwo")
        vm.select(5, 5)
        vm.format(FormatOp.Align(DocAlign.CENTRE))
        assertEquals(listOf(DocAlign.LEFT, DocAlign.CENTRE), vm.block().paragraphs.map { it.align })
    }

    @Test fun splitCutsABlockInTwoAndUndoPutsItBack() {
        val vm = vm()
        vm.select(0, 0)
        vm.select(5, 5)
        assertTrue(vm.split(0, 1, 5))
        assertEquals("Hello", vm.block(1).text)
        val second = vm.focus!!.blockId
        assertEquals(" brave new world", vm.block(second).text)
        assertEquals(0, vm.focus!!.field.selection.start)
        vm.undo()
        assertEquals(DocEditTestKit.FIRST, vm.block(1).text)
        assertNull(vm.model!!.textBlock(0, second))
        assertNull(vm.focus)
    }

    @Test fun splitAtTheStartOrEndDoesNothing() {
        val vm = vm()
        assertFalse(vm.split(0, 1, 0))
        assertFalse(vm.split(0, 1, DocEditTestKit.FIRST.length))
    }

    @Test fun joinWithNextTakesTheNextBlockInAndUndoRestoresBoth() {
        val vm = vm()
        assertTrue(vm.hasNext(0, 1))
        assertFalse(vm.hasNext(0, 2))
        assertTrue(vm.joinWithNext(0, 1))
        assertEquals("${DocEditTestKit.FIRST} Second block", vm.block(1).text)
        assertEquals(DocEditTestKit.FIRST.length, vm.focus!!.field.selection.start)
        assertTrue(vm.block(2).paragraphs.isEmpty())
        vm.undo()
        assertEquals(DocEditTestKit.FIRST, vm.block(1).text)
        assertEquals("Second block", vm.block(2).text)
    }

    @Test fun backspaceAtTheStartJoinsWithThePreviousBlockButFirstDropsABullet() {
        val vm = vm()
        vm.focusBlock(0, 2, 0)
        vm.format(FormatOp.ListOf(ListStyle.BULLET))
        assertTrue(vm.backspaceAtStart(0, 2))
        assertEquals(ListStyle.NONE, vm.block(2).paragraphs.single().list)
        assertEquals("Second block", vm.block(2).text)
        assertTrue(vm.backspaceAtStart(0, 2))
        assertEquals("${DocEditTestKit.FIRST}Second block", vm.block(1).text)
        assertEquals(DocEditTestKit.FIRST.length, vm.focus!!.field.selection.start)
        // Nothing before the first block.
        assertFalse(vm.backspaceAtStart(0, 1))
    }

    /** F917, F920: the second half comes right after the first, for Join and for Backspace too. */
    @Test fun aSplitBlockIsJoinedAgainWithItsOwnOtherHalf() {
        val vm = vm()
        vm.split(0, 1, 5)
        val second = vm.focus!!.blockId
        assertTrue(vm.backspaceAtStart(0, second))
        assertEquals(DocEditTestKit.FIRST, vm.block(1).text)
        vm.undo()
        assertTrue(vm.joinWithNext(0, 1))
        assertEquals(DocEditTestKit.FIRST, vm.block(1).text)
        assertEquals("Second block", vm.block(2).text)
    }

    /** F919: the block joined first is empty and stays in the model: the next Join must pass over it. */
    @Test fun joinWithNextWorksASecondTime() {
        val vm = vm(listOf(DocEditTestKit.block(1, "One", 100f), DocEditTestKit.block(2, "two", 130f), DocEditTestKit.block(3, "three", 160f)))
        assertTrue(vm.joinWithNext(0, 1))
        assertTrue(vm.hasNext(0, 1))
        assertTrue(vm.joinWithNext(0, 1))
        assertEquals("One two three", vm.block(1).text)
        assertFalse(vm.hasNext(0, 1))
    }

    /** F914: the words of the page and of its running head are saved in different ways, so they are not made one block. */
    @Test fun aHeaderIsNotJoinedWithTheTextBelowIt() {
        val header = DocEditTestKit.block(5, "Header", 30f).copy(kind = BlockKind.HEADER_FOOTER, atTop = true, order = 0)
        val vm = vm(listOf(header, DocEditTestKit.block(1, "One", 100f)))
        assertFalse(vm.hasNext(0, 5))
        assertFalse(vm.joinWithNext(0, 5))
        assertFalse(vm.backspaceAtStart(0, 1))
        assertEquals("One", vm.block(1).text)
    }

    /** F920: text added by a tap is not joined into the last block of the page, wherever that is. */
    @Test fun backspaceAtTheStartOfAddedTextLeavesItWhereItIs() {
        val vm = vm()
        val id = vm.newBlock(0, 72f, 60f, 300f, DocEditTestKit.body)!!
        vm.typed(0, id, "Added")
        vm.focusBlock(0, id, 0)
        assertFalse(vm.backspaceAtStart(0, id))
        assertEquals("Added", vm.block(id).text)
        assertEquals("Second block", vm.block(2).text)
    }

    @Test fun anEmptyAddedBlockDoesNotComeBackWithTheNextOne() {
        val vm = vm()
        val first = vm.newBlock(0, 72f, 300f, 300f, DocEditTestKit.body)!!
        val second = vm.newBlock(0, 72f, 400f, 300f, DocEditTestKit.body)!!
        assertEquals(listOf(400f), vm.model!!.pages[0].textBlocks.filter { it.text.isEmpty() }.map { it.region.top })
        assertEquals(second, vm.focus!!.blockId)
        assertEquals("the number of the block that went away is free again", first, second)
    }

    /** F921. */
    @Test fun typingWhereAParagraphWasDeletedKeepsItsStyle() {
        val style = DocEditTestKit.body.copy(size = 20f, bold = true, colour = 0x112233)
        val base = DocEditTestKit.block(1, "Title", 100f)
        val vm = vm(listOf(base.copy(paragraphs = listOf(DocEditTestKit.paragraph("Title", base.region, base.baseline, style)))))
        vm.delete(0, 1)
        vm.focusBlock(0, 1)
        vm.typed(0, 1, "New")
        assertEquals(listOf("New" to style), vm.runs())
        assertEquals(base.baseline, vm.block(1).paragraphs.single().baseline, 0f)
    }

    /** F923: A+ three times in a row on the same letters is one Undo step; other letters, another button or a pause start a new one. */
    @Test fun severalSizeStepsInARowAreOneUndoStep() {
        var now = 0L
        val vm = vm().also { it.clock = { now } }
        vm.select(0, 5)
        repeat(3) { vm.format(FormatOp.SizeBy(1f)); now += 200 }
        assertEquals(15f, vm.runs().first().second.size, 0f)
        assertEquals(1, vm.stack!!.undoSteps)
        now += 2000
        vm.format(FormatOp.SizeBy(1f))
        vm.format(FormatOp.Bold)
        vm.format(FormatOp.SizeBy(1f))
        assertEquals(4, vm.stack!!.undoSteps)
        vm.select(6, 11)
        vm.format(FormatOp.SizeBy(1f))
        assertEquals(5, vm.stack!!.undoSteps)
        repeat(5) { vm.undo() }
        assertEquals(12f, vm.runs().single().second.size, 0f)
    }

    /** F922. */
    @Test fun newTextTakesTheUsualStyleOfTheTextBesideItWithoutItsMarks() {
        val body = DocEditTestKit.body
        fun page(vararg runs: DocRun) = DocEditTestKit.model().pages[0].let { p ->
            val b = DocEditTestKit.block(1, "x", 100f)
            p.copy(blocks = listOf(b.copy(paragraphs = listOf(b.paragraphs.single().copy(runs = runs.toList())))))
        }
        val link = body.copy(colour = 0x0000FF, underline = true, bold = true)
        assertEquals(body, styleNear(page(DocRun("A long sentence with a ", body), DocRun("link", link)), 80f, 130f))
        assertEquals(link.copy(underline = false), styleNear(page(DocRun("link", link)), 80f, 130f))
        assertEquals(0, styleNear(page(DocRun("White on a box", body.copy(colour = 0xFFFFFF, highlight = 0xFFFF00))), 80f, 130f).colour)
    }

    @Test fun deletingAWholeBlockAndUndoKeepTheStyles() {
        val vm = vm()
        vm.select(0, 5); vm.format(FormatOp.Bold)
        vm.delete(0, 1)
        assertTrue(vm.block(1).paragraphs.isEmpty())
        vm.undo()
        assertTrue(vm.runs().first().second.bold)
        assertNotNull(vm.model)
    }

    @Test fun undoOfAFormatRestoresTheStylesAndSurvivesASnapshotRoundTrip() {
        val vm = vm()
        vm.select(0, 5); vm.format(FormatOp.Bold); vm.format(FormatOp.Align(DocAlign.RIGHT))
        val json = vm.snapshot()!!.encode()
        val back = DocSnapshot.decode(json, vm.original!!)!!
        assertTrue(back.current.textBlock(0, 1)!!.paragraphs.first().runs.first().style.bold)
        assertEquals(DocAlign.RIGHT, back.current.textBlock(0, 1)!!.paragraphs.first().align)
        vm.undo(); vm.undo()
        assertFalse(vm.hasChanges)
        assertEquals(DocAlign.LEFT, vm.block().paragraphs.first().align)
    }
}
