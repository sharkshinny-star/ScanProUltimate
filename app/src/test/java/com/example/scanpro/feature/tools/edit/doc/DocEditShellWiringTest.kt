package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.EditSessionState
import com.example.scanpro.feature.tools.edit.EditorKind
import com.example.scanpro.feature.tools.edit.PendingEdits
import com.example.scanpro.feature.tools.edit.stepBackIntoEditor
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocR2FixturesBridge
import com.example.scanpro.imaging.doc.textBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** R3 wiring: Edit text is the document editor; leaving it writes the changes into a working copy; Undo steps back into it; the old line editor stays reachable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocEditShellWiringTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test fun editTextIsTheDocumentEditorAndTheOldLineEditorIsStillOpenable() {
        assertEquals(EditorKind.DOC, EditMode.EDIT_TEXT.editor)
        assertEquals(EditorKind.TEXT, EditMode.ADD_TEXT.editor)
        val s = EditSessionState("file:///a.pdf", EditMode.EDIT_TEXT)
        assertEquals(EditorKind.DOC, s.editor)
        assertEquals(EditorKind.TEXT, s.copy(lines = true).editor)
        assertTrue(EditSessionState.decode(s.copy(lines = true).encode())!!.lines)
        assertFalse(EditSessionState.decode(s.encode())!!.lines)
        // Sessions saved before this round have no such field.
        assertFalse(EditSessionState.decode(s.encode().replace("\"lines\":false,", ""))!!.lines)
    }

    @Test fun leavingTheModeWritesTheTextIntoAWorkingCopyAndUndoStepsBackIntoIt() {
        val dir = File(context.cacheDir, "docshell").apply { deleteRecursively(); mkdirs() }
        val input = DocR2FixturesBridge.article(dir)
        val original = PDDocument.load(input).use { DocExtractor.extract(it) }
        val doc = DocEditViewModel().also { it.begin(Uri.fromFile(input).toString()); it.loaded(original) }
        val block = original.pages[0].textBlocks.first { b -> b.paragraphs.any { "Bravo" in it.text } }
        doc.typed(0, block.id, block.text.replace("Bravo", "Delta"))
        val session = EditPdfSessionViewModel(context, SavedStateHandle())
        try {
            session.start(Uri.fromFile(input), EditMode.EDIT_TEXT)
            ShadowLooper.idleMainLooper()
            val pending = PendingEdits.Doc(doc.snapshot()!!, true) { doc.reported(it) }
            assertFalse(pending.isEmpty)
            session.switchMode(EditMode.IMAGE, pending) { doc.clear() }
            val until = System.currentTimeMillis() + 60_000
            while (session.state.value?.segments.isNullOrEmpty()) {
                check(session.failure.value == 0) { "apply failed" }
                check(System.currentTimeMillis() < until) { "timed out" }
                ShadowLooper.idleMainLooper(); Thread.sleep(20)
            }
            val state = session.state.value!!
            assertEquals(EditorKind.DOC, state.segments.single().kind)
            assertEquals(EditMode.IMAGE, state.mode)
            val text = PDDocument.load(File(Uri.parse(state.base).path!!)).use { PDFTextStripper().getText(it) }
            assertTrue(text, "Delta" in text && "Bravo" !in text)
            assertEquals(null, doc.model)
            // Undo with nothing left in Image mode steps back into the document editor, on the file before.
            stepBackIntoEditor(session, EditPdfTextViewModel(SavedStateHandle()), AnnotatePdfViewModel(context, SavedStateHandle()), doc)
            assertEquals(EditMode.EDIT_TEXT, session.state.value!!.mode)
            assertEquals(Uri.fromFile(input).toString(), session.state.value!!.base)
            assertEquals(Uri.fromFile(input).toString(), doc.source)
            doc.loaded(original)
            // The one change had its own step; stepping back undid it.
            assertEquals(block.text, doc.model!!.textBlock(0, block.id)!!.text)
            assertTrue(doc.canRedo)
        } finally {
            session.close()
        }
    }
}
