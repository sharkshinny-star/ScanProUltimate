package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.textBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F1031 to F1033 without a screen: text over several blocks and pages, find and replace, and the cursor going from block to block. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DocRangeTest {
    private val first = DocEditTestKit.FIRST
    private fun model(): DocModel = DocEditTestKit.model().let { m ->
        m.copy(pages = m.pages.map { p -> p.copy(blocks = p.blocks + DocEditTestKit.block(3, "Third one", 220f) + DocEditTestKit.block(4, "Page ${p.index + 1}", 800f).copy(kind = BlockKind.HEADER_FOOTER)) })
    }
    private fun vm(m: DocModel = model()) = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(m) }
    private fun DocEditViewModel.text(block: Int, page: Int = 0) = model!!.textBlock(page, block)!!.text
    private fun DocEditViewModel.select(a: DocPos, b: DocPos) = select(DocSelection(a, b))

    @Test fun whatIsSelectedIsReadInOrderWhicheverWayTheFingerWent() {
        val vm = vm()
        val a = DocPos(0, 1, 6); val b = DocPos(1, 2, 6)
        val words = "brave new world\nSecond block\nThird one\n$first\nSecond"
        vm.select(a, b); assertEquals(words, DocRange.text(vm.parts()))
        vm.select(b, a); assertEquals(words, DocRange.text(vm.parts()))
        assertNull(vm.focus)
        vm.selectAll()
        // All of both pages, without the page numbers at the foot.
        assertEquals(6, vm.parts().size)
        assertFalse("Page 1" in DocRange.text(vm.parts()))
    }

    @Test fun deletingJoinsWhatIsLeftAndUndoIsOneStep() {
        val vm = vm()
        vm.select(DocPos(0, 1, 6), DocPos(0, 3, 6))
        vm.deleteRange()
        assertEquals("Hello one", vm.text(1))
        assertEquals("", vm.text(2)); assertEquals("", vm.text(3))
        assertEquals(first, vm.text(1, page = 1))
        assertEquals(1 to 6, vm.focus!!.blockId to vm.focus!!.field.selection.start)
        assertNull(vm.range)
        vm.undo()
        assertEquals(listOf(first, "Second block", "Third one"), (1..3).map { vm.text(it) })
        assertFalse(vm.canUndo)
    }

    @Test fun deletingOverAPagesEndLeavesEachPageItsOwnText() {
        val vm = vm()
        vm.select(DocPos(0, 3, 5), DocPos(1, 1, 6))
        vm.deleteRange()
        assertEquals("Third", vm.text(3))
        assertEquals("brave new world", vm.text(1, page = 1))
        assertEquals("Second block", vm.text(2, page = 1))
    }

    @Test fun wholeBlocksGoWithoutAKeyboardComingUp() {
        val vm = vm()
        vm.selectAll(); vm.deleteRange()
        assertNull(vm.focus)
        assertEquals("", vm.text(1) + vm.text(2) + vm.text(3) + vm.text(1, 1))
        assertEquals("Page 1", vm.text(4))
    }

    @Test fun boldGoesOnAllOfItThenOffAgainAndItStaysSelected() {
        val vm = vm()
        val selection = DocSelection(DocPos(0, 1, 6), DocPos(1, 1, 5))
        vm.select(selection)
        vm.formatRange(FormatOp.Bold)
        assertSame(selection, vm.range)
        assertTrue(vm.rangeState()!!.bold)
        val runs = vm.model!!.textBlock(0, 1)!!.paragraphs.single().runs
        assertEquals(listOf("Hello " to false, "brave new world" to true), runs.map { it.text to it.style.bold })
        assertTrue(vm.model!!.textBlock(0, 2)!!.paragraphs.single().runs.single().style.bold)
        assertFalse("below the selection", vm.model!!.textBlock(1, 2)!!.dirty)
        vm.formatRange(FormatOp.Bold)
        assertFalse(vm.rangeState()!!.bold)
        vm.undo(); vm.undo()
        assertFalse(vm.hasChanges)
        assertNull("the places may be others now", vm.range)
    }

    @Test fun aNumberedListCountsOnOverTheBlocks() {
        val vm = vm()
        vm.select(DocPos(0, 1, 0), DocPos(0, 3, 9))
        vm.formatRange(FormatOp.ListOf(ListStyle.NUMBER))
        assertEquals(listOf("1.", "2.", "3."), (1..3).map { vm.model!!.textBlock(0, it)!!.paragraphs.single().listMarker })
    }

    @Test fun findsEveryPlaceAndReplacesAllInOneStep() {
        val vm = vm()
        val found = DocRange.find(vm.model!!, "ONE", matchCase = false)
        assertEquals(listOf(DocMatch(0, 3, 6, 9), DocMatch(1, 3, 6, 9)), found)
        assertEquals(0, DocRange.find(vm.model!!, "ONE", matchCase = true).size)
        assertEquals(2, DocRange.find(vm.model!!, "Page", matchCase = true).size)
        assertEquals(0, DocRange.find(vm.model!!, "  ", matchCase = false).size)
        assertEquals(1, DocRange.nextFrom(vm.model!!, found, DocPos(0, 4, 0)))
        assertEquals("round to the first again", 0, DocRange.nextFrom(vm.model!!, found, DocPos(1, 4, 0)))
        // Twice and more in one block, longer and shorter than it was.
        val letters = DocRange.find(vm.model!!, "o", false).filter { it.block == 1 }
        assertEquals(4, vm.replace(letters, "00"))
        assertEquals("Hell00 brave new w00rld", vm.text(1))
        vm.undo()
        assertFalse(vm.hasChanges)
        assertEquals(2, vm.replace(found, "page"))
        assertEquals("Third page", vm.text(3, 1))
        vm.undo()
        assertEquals("Third one", vm.text(3))
    }

    @Test fun whatIsReplacedKeepsTheLookOfTheWordItTakesThePlaceOf() {
        val vm = vm()
        vm.select(DocPos(0, 1, 6), DocPos(0, 1, 11)); vm.formatRange(FormatOp.Bold)
        vm.replace(DocRange.find(vm.model!!, "brave", true).take(1), "bold")
        assertEquals(listOf("Hello " to false, "bold" to true, " new world" to false), vm.model!!.textBlock(0, 1)!!.paragraphs.single().runs.map { it.text to it.style.bold })
    }

    @Test fun theCursorGoesOnFromBlockToBlockAndOverThePagesEnd() {
        val vm = vm()
        vm.focusBlock(0, 3, 9)
        assertTrue(vm.step(0, 3, 1))
        assertEquals(Triple(1, 1, 0), vm.focus!!.let { Triple(it.page, it.blockId, it.field.selection.start) })
        assertTrue("Backspace at a page's start goes up to the page before", vm.backspaceAtStart(1, 1))
        assertEquals(Triple(0, 3, 9), vm.focus!!.let { Triple(it.page, it.blockId, it.field.selection.start) })
        assertFalse(vm.hasChanges)
        assertFalse("nothing before the first", vm.step(0, 1, -1))
        assertTrue(vm.deleteAtEnd(0, 2))
        assertEquals("Second blockThird one", vm.text(2))
    }

    /** Many steps over a long document: what they have alike is written once, and comes back as it was. */
    @Test fun manyStepsAfterAChangeAllOverAreKeptSmall() {
        val m = model().let { one -> DocModel((0 until 60).map { one.pages[0].copy(index = it) }) }
        val vm = vm(m)
        vm.replace(DocRange.find(m, "o", false), "0")
        val once = vm.snapshot()!!.encode().length
        repeat(40) { vm.typed(0, 1, "word $it ") }
        val kept = vm.snapshot()!!
        val json = kept.encode()
        assertTrue("${json.length} letters for 41 steps, $once for one", json.length < once * 2)
        val back = DocSnapshot.decode(json, m)
        assertNotNull(back)
        assertEquals(kept.models.size, back!!.models.size)
        assertEquals(kept.current.pages.map { p -> p.editBlocks.map { it.text } }, back.current.pages.map { p -> p.editBlocks.map { it.text } })
        assertEquals(kept.models[1].textBlock(59, 3)!!.text, back.models[1].textBlock(59, 3)!!.text)
    }
}
