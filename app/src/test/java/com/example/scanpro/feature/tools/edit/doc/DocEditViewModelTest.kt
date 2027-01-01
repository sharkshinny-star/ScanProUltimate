package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import com.example.scanpro.imaging.doc.textBlock
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** R3: typing writes into the model, Undo and Redo step through snapshots, typing is coalesced, the steps survive a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DocEditViewModelTest {
    private var now = 0L
    private fun vm(): DocEditViewModel = DocEditViewModel().also { it.clock = { now }; it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }
    private fun DocEditViewModel.text(block: Int = 1) = model!!.textBlock(0, block)!!.text

    @Before fun setUp() { now = 0L }

    @Test fun typingUpdatesTheModelAndMarksTheBlockDirty() {
        val vm = vm()
        assertFalse(vm.hasChanges)
        vm.focusBlock(0, 1, 5)
        vm.typed(0, 1, DocEditTestKit.FIRST.replaceFirst("Hello", "Hello,"))
        assertEquals("Hello, brave new world", vm.text())
        assertTrue(vm.model!!.textBlock(0, 1)!!.dirty)
        assertTrue(vm.hasChanges)
        // The other block and the other page are untouched.
        assertFalse(vm.model!!.textBlock(0, 2)!!.dirty)
        assertFalse(vm.model!!.textBlock(1, 1)!!.dirty)
    }

    @Test fun focusPutsTheCursorWhereTheTapWas() {
        val vm = vm()
        vm.focusBlock(0, 1, 7)
        assertEquals(7, vm.focus!!.field.selection.start)
        vm.focusBlock(0, 1, 3)
        assertEquals(3, vm.focus!!.field.selection.start)
        vm.focusBlock(0, 2, 99)
        assertEquals(2, vm.focus!!.blockId)
        assertEquals("Second block".length, vm.focus!!.field.selection.start)
    }

    @Test fun undoRestoresAndRedoReapplies() {
        val vm = vm()
        val before = vm.model
        vm.typed(0, 1, "Changed")
        assertTrue(vm.canUndo)
        vm.undo()
        assertEquals(before, vm.model)
        assertTrue(vm.canRedo)
        vm.redo()
        assertEquals("Changed", vm.text())
    }

    @Test fun typingWithinASecondIsOneStepAndAWordBoundaryOrAPauseStartsAnother() {
        val vm = vm()
        vm.typed(0, 1, "H"); now = 100
        vm.typed(0, 1, "He"); now = 200
        vm.typed(0, 1, "Hel")
        assertEquals(1, vm.stack!!.undoSteps)
        now = 300
        vm.typed(0, 1, "Hel ")     // a space: a new step
        assertEquals(2, vm.stack!!.undoSteps)
        now = 400
        vm.typed(0, 1, "Hel w")   // the first letter after the space joins that step
        assertEquals(2, vm.stack!!.undoSteps)
        now = 2000
        vm.typed(0, 1, "Hel wo")  // a pause of more than a second
        assertEquals(3, vm.stack!!.undoSteps)
        vm.undo()
        assertEquals("Hel w", vm.text())
        vm.undo(); assertEquals("Hel", vm.text())
        vm.undo(); assertEquals(DocEditTestKit.FIRST, vm.text())
    }

    @Test fun anEmptyNewBlockIsNotAChangeAndGoesAwayOnBlur() {
        val vm = vm()
        val id = vm.newBlock(0, 72f, 400f, 300f, DocEditTestKit.body)!!
        assertEquals(id, vm.focus!!.blockId)
        assertFalse(vm.hasChanges)
        vm.blur()
        assertNull(vm.model!!.textBlock(0, id))
        val again = vm.newBlock(0, 72f, 400f, 300f, DocEditTestKit.body)!!
        vm.typed(0, again, "Typed")
        vm.blur()
        assertNotNull(vm.model!!.textBlock(0, again))
        assertTrue(vm.hasChanges)
        vm.undo()
        assertFalse(vm.hasChanges)
    }

    @Test fun deleteCutsAnExtractedBlockAndDropsANewOne() {
        val vm = vm()
        vm.delete(0, 2)
        assertEquals("", vm.text(2))
        assertTrue(vm.hasChanges)
        vm.undo()
        assertEquals("Second block", vm.text(2))
    }

    @Test fun theStepsComeBackAfterTheAppWasEnded() {
        val file = File.createTempFile("docstate", ".json")
        val first = DocEditViewModel().also { it.clock = { now }; it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }
        first.typed(0, 1, "One"); now = 5000
        first.typed(0, 1, "One two")
        first.undo()
        // The writer runs on its own thread: wait for the file of the last state (after the undo: a step ahead to redo), not an
        // earlier write that also stands at index 1.
        val until = System.currentTimeMillis() + 10_000
        while (!(file.length() > 0 && runCatching { DocSnapshot.decode(org.json.JSONObject(file.readText()).getString("snapshot"), DocEditTestKit.model())?.let { it.index == 1 && it.models.size > it.index + 1 } == true }.getOrDefault(false))) {
            check(System.currentTimeMillis() < until) { "state file not written" }
            ShadowLooper.idleMainLooper(); Thread.sleep(20)
        }
        val second = DocEditViewModel().also { it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }
        assertEquals("One", second.text())
        assertTrue(second.canUndo)
        assertTrue(second.canRedo)
        second.redo()
        assertEquals("One two", second.text())
        // A different PDF does not pick them up.
        val other = DocEditViewModel().also { it.begin("file:///b.pdf", file); it.loaded(DocEditTestKit.model()) }
        assertEquals(DocEditTestKit.FIRST, other.text())
        file.delete()
    }

    /** F887: a letter typed no longer writes all the steps there are to undo; what was typed within half a second goes at once. */
    @Test fun lettersTypedOneAfterTheOtherAreWrittenTogether() {
        val file = File.createTempFile("docstate", ".json").also { it.delete() }
        val vm = DocEditViewModel().also { it.clock = { now }; it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }
        val began = System.currentTimeMillis()
        for (text in listOf("O", "On", "One")) { vm.typed(0, 1, text); ShadowLooper.idleMainLooper() }
        if (System.currentTimeMillis() - began < 400) assertFalse("not after each letter", file.exists())
        val until = System.currentTimeMillis() + 10_000
        while (!file.exists()) { check(System.currentTimeMillis() < until) { "never written" }; ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertEquals("One", restored(file))
        file.delete()
    }

    /** Android let the screen go within that half second: the last letters are written all the same. */
    @Test fun lettersStillToBeWrittenAreWrittenWhenTheScreenGoes() {
        val file = File.createTempFile("docstate", ".json").also { it.delete() }
        val vm = DocEditViewModel().also { it.clock = { now }; it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }
        val store = androidx.lifecycle.ViewModelStore().also { it.put("doc", vm) }
        vm.typed(0, 1, "Last words")
        store.clear()
        val until = System.currentTimeMillis() + 10_000
        while (!file.exists()) { check(System.currentTimeMillis() < until) { "lost" }; ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertEquals("Last words", restored(file))
        file.delete()
    }

    private fun restored(file: File) = DocEditViewModel().also { it.begin("file:///a.pdf", file); it.loaded(DocEditTestKit.model()) }.text()

    /** F787: kept work that is removed takes its editor steps with it, and nobody else's. */
    @Test fun removedWorkLeavesNoSteps() {
        val file = File.createTempFile("docstate", ".json").apply { writeText("""{"source":"file:///a.pdf"}""") }
        val vm = DocEditViewModel()
        vm.forgetSteps(file) { it == "file:///b.pdf" }
        ShadowLooper.idleMainLooper(); Thread.sleep(300)
        assertTrue("another PDF's steps stay", file.exists())
        vm.forgetSteps(file) { it == "file:///a.pdf" }
        val until = System.currentTimeMillis() + 10_000
        while (file.exists()) { check(System.currentTimeMillis() < until) { "steps not deleted" }; ShadowLooper.idleMainLooper(); Thread.sleep(20) }
    }

    /** F915: until the PDF was read again the kept steps are not there yet, and the editor says so. */
    @Test fun keptStepsAreWaitedForUntilThePdfIsRead() {
        val json = vm().also { it.typed(0, 1, "One") }.snapshot()!!.encode()
        val vm = DocEditViewModel()
        vm.begin("file:///a.pdf")
        assertFalse("nothing was kept", vm.restoring)
        vm.resume("file:///a.pdf", json)
        assertTrue(vm.restoring)
        vm.loaded(DocEditTestKit.model())
        assertFalse(vm.restoring)
        assertEquals("One", vm.text())
        vm.resume("file:///a.pdf", json)
        vm.loadFailed()
        assertFalse(vm.restoring)
        val file = File.createTempFile("docstate", ".json").apply { writeText("{}") }
        vm.begin("file:///b.pdf", file)
        assertTrue(vm.restoring)
        vm.clear()
        assertFalse(vm.restoring)
    }

    @Test fun steppingBackIntoTheEditorUndoesTheLastChange() {
        val first = vm()
        first.typed(0, 1, "One"); now = 5000
        first.typed(0, 1, "One two")
        val json = first.snapshot()!!.encode()
        val second = DocEditViewModel()
        second.stepInto("file:///a.pdf", json)
        second.begin("file:///a.pdf")
        second.loaded(DocEditTestKit.model())
        assertEquals("One", second.text())
    }

    /** F1038: words past a page's foot move on once, when the cursor is put away after typing; not while typing and not after Undo. */
    @Test fun textGoesOnToTheNextPageWhenTypingEnds() {
        val file = java.io.File.createTempFile("flow", ".pdf")
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>())
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            repeat(2) { n ->
                val page = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(595f, 842f)).also(doc::addPage)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    for (k in 0 until 48) { cs.beginText(); cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(72f, 762f - k * 14f); cs.showText("Page $n line $k of a letter that fills the whole width of its page and goes on"); cs.endText() }
                }
            }
            doc.save(file)
        }
        val model = com.tom_roush.pdfbox.pdmodel.PDDocument.load(file).use { com.example.scanpro.imaging.doc.DocExtractor.extract(it) }
        val vm = DocEditViewModel().also { it.clock = { now }; it.begin("file:///b.pdf"); it.loaded(model) }
        val id = model.pages[0].textBlocks.first().id
        vm.focusBlock(0, id)
        vm.typed(0, id, model.textBlock(0, id)!!.text + " and more")
        vm.overflows(0, true)
        assertEquals("not while typing", 0, vm.flowsOn)
        vm.blur()
        assertEquals(1, vm.flowsOn)
        vm.focusBlock(0, id); vm.blur()
        assertEquals("nothing typed since", 1, vm.flowsOn)
        vm.undo(); vm.redo()
        vm.focusBlock(0, id); vm.blur()
        assertEquals("not after Undo and Redo", 1, vm.flowsOn)
        vm.overflows(0, false)
        vm.focusBlock(0, id); vm.typed(0, id, "Short"); vm.blur()
        assertEquals("it fits", 1, vm.flowsOn)
    }
}
