package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The one Edit PDF screen (P2-1 steps 1 and 3): old tiles open their mode; leaving a mode writes its changes into a
 * working copy without losing any; Undo steps back across modes one change at a time and a new change clears Redo;
 * the session comes back after the system ends the app; Back with changes asks Save, Discard or Keep editing; the mode
 * bar keeps a fixed, bounded size on the real screen in portrait and landscape. Engines run for real on PDFBox files.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class EditPdfShellTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sessions = mutableListOf<EditPdfSessionViewModel>()
    private val annotators = mutableListOf<AnnotatePdfViewModel>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() {
        sessions.forEach { it.close() }
        annotators.forEach { it.close() }
        ShadowLooper.idleMainLooper()
    }

    private fun session(handle: SavedStateHandle = SavedStateHandle()) = EditPdfSessionViewModel(context, handle).also { sessions += it }
    private fun annotator() = AnnotatePdfViewModel(context, SavedStateHandle()).also { annotators += it }

    private fun pdf(): File {
        val file = File(context.cacheDir, "editshell_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello brave new world"); cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    /** Runs the main looper until [done], while the engines write on their own threads. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 60_000
        while (!done()) {
            sessions.forEach { s -> s.failure.value.takeIf { it != 0 }?.let { error("$what failed: ${context.getString(it)}") } }
            check(System.currentTimeMillis() < until) { "timed out waiting for $what" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }
        ShadowLooper.idleMainLooper()
    }

    private fun added(text: String, id: Int) =
        PdfTextEditor.Edit(0, PdfTextEditor.NEW, text, bold = false, italic = false, size = 12.3f, x = 80.25f, y = 300.5f, id = id)

    private val box = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[0], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f))
    private val note = PageAnnotation(1, Kind.NOTE, ANNOTATE_COLOURS[1], 1f, listOf(0.5f, 0.25f), "Check; this, too")

    @Test fun oldTilesOpenTheScreenInTheirModeAndWatermarkStaysItsOwnTool() {
        assertEquals(EditMode.EDIT_TEXT, editModeForTool("edit_pdf"))
        assertEquals(EditMode.MARK_UP, editModeForTool("annotate"))
        assertEquals(EditMode.IMAGE, editModeForTool("add_image"))
        assertNull(editModeForTool("watermark"))
        assertEquals(EditorKind.TEXT, EditMode.ADD_TEXT.editor)
    }

    @Test fun sessionAndSnapshotsSurviveEncodingExactly() {
        val text = TextSnapshot(listOf(added("Paid", 1), added("in full", 2)), listOf(emptyList(), listOf(added("Paid", 1))))
        assertEquals(text, TextSnapshot.decode(text.encode()))
        val marks = MarkUpSnapshot(listOf(box, note), listOf(emptyList(), listOf(box)))
        assertEquals(marks, MarkUpSnapshot.decode(marks.encode()))
        val state = EditSessionState("content://x/y.pdf", EditMode.IMAGE)
            .afterApply(EditorKind.TEXT, "file:///a.pdf", text.encode())
            .afterApply(EditorKind.MARK_UP, "file:///b.pdf", marks.encode())
        assertEquals(state, EditSessionState.decode(state.encode()))
        assertEquals("file:///b.pdf", state.base)
    }

    @Test fun stepBackTakesTheNewestSegmentFirstAndEndsAtTheSource() {
        val start = EditSessionState("content://x/y.pdf", EditMode.EDIT_TEXT)
        assertNull(start.stepBack())
        val two = start.afterApply(EditorKind.TEXT, "file:///1.pdf", "t", EditMode.MARK_UP).afterApply(EditorKind.MARK_UP, "file:///2.pdf", "m", EditMode.IMAGE)
        val (one, last) = two.stepBack()!!
        assertEquals(EditorKind.MARK_UP, last.kind)
        assertEquals(EditMode.MARK_UP, one.mode)
        assertEquals("file:///1.pdf", one.base)
        val (none, first) = one.stepBack()!!
        assertEquals(EditorKind.TEXT, first.kind)
        assertEquals("content://x/y.pdf", none.base)
        assertFalse(none.applied)
    }

    @Test fun switchingModesKeepsEveryChangeAndUndoStepsBackAcrossModesOneChangeAtATime() {
        val source = pdf()
        val session = session()
        val text = EditPdfTextViewModel(SavedStateHandle())
        val annotate = annotator()
        session.start(Uri.fromFile(source), EditMode.MARK_UP)
        val firstBase = session.state.value!!.base
        annotate.open(Uri.parse(firstBase))
        annotate.add(box)
        annotate.add(note)

        // Mark up → Edit text: the two annotations go into a working copy; the source is untouched.
        session.switchMode(EditMode.EDIT_TEXT, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { session.state.value?.segments?.size == 1 }
        val afterMarkUp = session.state.value!!
        assertEquals(EditMode.EDIT_TEXT, afterMarkUp.mode)
        val copy = File(Uri.parse(afterMarkUp.base).path!!)
        assertTrue(copy.exists() && copy.parentFile!!.name.startsWith("pdfedit_session_"))
        PDDocument.load(copy).use { doc -> assertEquals(2, doc.pages.sumOf { it.annotations.size }) }
        PDDocument.load(source).use { doc -> assertEquals(0, doc.pages.sumOf { it.annotations.size }) }

        // Two text changes, then Image or stamp: they go into a second working copy.
        text.begin(afterMarkUp.base)
        text.commit(listOf(added("Paid", 1)))
        text.commit(listOf(added("Paid", 1), added("in full", 2)))
        session.switchMode(EditMode.IMAGE, PendingEdits.Text(text.snapshot())) { text.clear() }
        waitFor("the text to be applied") { session.state.value?.segments?.size == 2 }
        assertEquals(EditMode.IMAGE, session.state.value!!.mode)
        assertTrue(text.edits.isEmpty())

        // Undo in Image or stamp (nothing of its own): back into the text editor, the last text change undone.
        val textSegment = session.stepBack()!!
        assertEquals(EditorKind.TEXT, textSegment.kind)
        text.restore(textSegment.base, TextSnapshot.decode(textSegment.snapshot)!!)
        assertTrue(text.undo())
        assertEquals(listOf(added("Paid", 1)), text.edits)
        assertEquals(EditMode.EDIT_TEXT, session.state.value!!.mode)
        // A new change clears Redo.
        assertTrue(text.undone.isNotEmpty())
        text.commit(listOf(added("Paid", 1), added("Received", 3)))
        assertTrue(text.undone.isEmpty())
        assertTrue(text.undo())
        assertTrue(text.undo())
        assertFalse(text.undo())

        // Nothing left in the text editor: Undo steps back into Mark up, the newest annotation undone.
        val markSegment = session.stepBack()!!
        assertEquals(EditorKind.MARK_UP, markSegment.kind)
        annotate.openWith(Uri.parse(markSegment.base), MarkUpSnapshot.decode(markSegment.snapshot)!!)
        annotate.undo()
        assertEquals(listOf(box), annotate.state.value.annotations)
        assertEquals(firstBase, session.state.value!!.base)
        assertNull(session.stepBack())
        waitFor("the stepped-back copies to be deleted") { !copy.exists() }
    }

    @Test fun aLiveSessionIsKeptFromTheCacheSweep() {
        val session = session()
        val annotate = annotator()
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        annotate.open(Uri.parse(session.state.value!!.base))
        annotate.add(box)
        session.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { session.state.value?.segments?.size == 1 }
        val folder = File(Uri.parse(session.state.value!!.base).path!!).parentFile!!
        // As if the user had stayed in one mode for two hours: the folder looks unused to the sweep.
        val stale = folder.lastModified() - 2 * 60 * 60 * 1000L
        assertTrue(folder.setLastModified(stale))
        ShadowLooper.idleMainLooper(EditPdfSessionViewModel.KEEP_FRESH_MS + 1_000, java.util.concurrent.TimeUnit.MILLISECONDS)
        waitFor("the folder to be marked as used") { folder.lastModified() > stale + 60 * 60 * 1000L }
        com.example.scanpro.work.CacheCleaner.purgeFolders(context.cacheDir, context.filesDir, folder.lastModified() + 5 * 60 * 1000L)
        assertTrue("the session's folder survives the sweep", folder.isDirectory)
        assertTrue(File(Uri.parse(session.state.value!!.base).path!!).isFile)
    }

    @Test fun theSessionComesBackAfterTheSystemEndedTheApp() {
        val handle = SavedStateHandle()
        val first = session(handle)
        val annotate = annotator()
        first.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        annotate.open(Uri.parse(first.state.value!!.base))
        annotate.add(box)
        first.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { first.state.value?.segments?.size == 1 }
        val dir = File(handle.get<String>("pdfedit_session_dir")!!)
        waitFor("the session file") { File(dir, "session.json").exists() && File(dir, "session.json").readText().contains("IMAGE") }

        val restored = EditPdfSessionViewModel(context, SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals(first.state.value, restored.state.value)
        assertEquals(listOf(box), MarkUpSnapshot.decode(restored.state.value!!.segments.single().snapshot)!!.annotations)

        // A working copy the cache sweep took away: the session starts again rather than show a broken file.
        File(Uri.parse(first.state.value!!.base).path!!).delete()
        val swept = EditPdfSessionViewModel(context, SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertNull(swept.state.value)
    }

    private fun showShell(session: EditPdfSessionViewModel, annotate: AnnotatePdfViewModel, closed: () -> Unit = {}) {
        val textEditor = EditPdfTextViewModel(SavedStateHandle())
        rule.setContent {
            MaterialTheme {
                EditPdfShell(session, textEditor, annotate, "Letter", onSave = { _, _, _ -> }, onClosed = closed)
            }
        }
        rule.waitUntil(60_000) { annotate.state.value.pageSizes.isNotEmpty() }
        rule.waitForIdle()
    }

    private fun assertBarBounded(widthDp: Float) {
        val density = context.resources.displayMetrics.density
        val bar = rule.onNodeWithTag(EDIT_MODE_BAR_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(56f, bar.height / density, 0.5f)
        assertTrue("bar at $bar inside the screen", bar.left >= 0f && bar.right / density <= widthDp + 0.5f)
        val tools = rule.onNodeWithTag("annotate_tools").fetchSemanticsNode().boundsInRoot
        assertTrue("tools at $tools below the bar at $bar", tools.top >= bar.bottom - 0.5f)
        val save = rule.onNodeWithTag(EDIT_SAVE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Save at $save inside the bar", save.right <= bar.right + 0.5f && save.top >= bar.top - 0.5f && save.bottom <= bar.bottom + 0.5f)
        val undo = rule.onNodeWithContentDescription("Undo").fetchSemanticsNode().boundsInRoot
        assertTrue("Undo is a 48 dp target", undo.width / density >= 47.5f && undo.height / density >= 47.5f)
        rule.onNodeWithTag("edit_mode_MARK_UP").assertIsSelected()
        rule.onNodeWithTag("edit_mode_EDIT_TEXT").fetchSemanticsNode()
    }

    @Test fun theRealScreenKeepsTheModeBarBoundedInPortrait() {
        val session = session()
        val annotate = annotator()
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        showShell(session, annotate)
        assertBarBounded(360f)
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xxhdpi")
    fun theRealScreenKeepsTheModeBarBoundedInLandscape() {
        val session = session()
        val annotate = annotator()
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        showShell(session, annotate)
        assertBarBounded(740f)
    }

    @Test fun backWithChangesAsksSaveDiscardOrKeepEditing() {
        val session = session()
        val annotate = annotator()
        var closed = 0
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        showShell(session, annotate) { closed++ }
        // No change yet: Close just closes.
        annotate.add(box)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Save your changes?").assertExists()
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("Save your changes?").fetchSemantics().size)
        assertNotNull(session.state.value)
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Discard").performClick()
        rule.waitForIdle()
        assertNull(session.state.value)
        assertEquals(1, closed)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.fetchSemantics() = fetchSemanticsNodes()
