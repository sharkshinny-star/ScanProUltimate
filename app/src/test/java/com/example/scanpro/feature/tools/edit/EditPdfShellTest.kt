package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfLimits
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.util.concurrent.CountDownLatch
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
import org.robolectric.Shadows.shadowOf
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

    /** A new view model over a copy of [handle]'s saved values: what the system hands back after it ended the app. */
    private fun restoredFrom(handle: SavedStateHandle) =
        EditPdfSessionViewModel(context, SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })).also {
            sessions += it
            // The session file is read off the main thread: wait until the restore has either brought the session back or been refused.
            waitFor("the restore to finish") { it.state.value != null || it.notice.value != 0 }
        }

    private fun session(handle: SavedStateHandle = SavedStateHandle()) = EditPdfSessionViewModel(context, handle).also { sessions += it }
    private fun annotator() = AnnotatePdfViewModel(context, SavedStateHandle()).also { annotators += it }

    private fun pdf(pages: Int = 2): File {
        val file = File(context.cacheDir, "editshell_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(pages) {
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
        assertEquals(EditMode.SIGN, editModeForTool("sign"))
        assertEquals(EditMode.IMAGE, editModeForTool("stamp_watermark"))
        assertNull(editModeForTool("watermark"))
        assertEquals(EditorKind.TEXT, EditMode.ADD_TEXT.editor)
    }

    @Test fun sessionAndSnapshotsSurviveEncodingExactly() {
        val text = TextSnapshot(listOf(added("Paid", 1), added("in full", 2)), listOf(emptyList(), listOf(added("Paid", 1))))
        assertEquals(text, TextSnapshot.decode(text.encode()))
        // A paragraph edited as one block keeps its other lines; a snapshot saved before that field existed still reads.
        val block = TextSnapshot(listOf(added("Para", 3).copy(index = 4, joined = listOf(5, 7))), emptyList())
        assertEquals(block, TextSnapshot.decode(block.encode()))
        assertEquals(text, TextSnapshot.decode(text.encode().replace(Regex(",\"\"\\]"), "]")))
        val marks = MarkUpSnapshot(listOf(box, note), listOf(emptyList(), listOf(box)))
        assertEquals(marks, MarkUpSnapshot.decode(marks.encode()))
        val state = EditSessionState("content://x/y.pdf", EditMode.IMAGE)
            .afterApply(EditorKind.TEXT, "file:///a.pdf", text.encode())
            .afterApply(EditorKind.MARK_UP, "file:///b.pdf", marks.encode())
        assertEquals(state, EditSessionState.decode(state.encode()))
        assertEquals("file:///b.pdf", state.base)
        // R222: a session on a protected PDF's unlocked copy says so, and what each mode's engine warned about is kept.
        val locked = EditSessionState("file:///open.pdf", EditMode.EDIT_TEXT, locked = true)
            .afterApply(EditorKind.TEXT, "file:///1.pdf", text.encode(), EditMode.MARK_UP, "1 change was left out.")
            .afterApply(EditorKind.MARK_UP, "file:///2.pdf", marks.encode(), EditMode.IMAGE)
            .afterApply(EditorKind.TEXT, "file:///3.pdf", text.encode(), EditMode.IMAGE, "1 change was left out.")
        assertEquals(locked, EditSessionState.decode(locked.encode()))
        assertTrue(EditSessionState.decode(locked.encode())!!.locked)
        assertEquals("1 change was left out.", locked.notes)
        assertFalse(EditSessionState.decode(state.encode())!!.locked)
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
        stepBackIntoEditor(session, text, annotate)
        assertEquals(listOf(added("Paid", 1)), text.edits)
        assertEquals(EditMode.EDIT_TEXT, session.state.value!!.mode)
        // A new change clears Redo.
        assertTrue(text.undone.isNotEmpty())
        text.commit(listOf(added("Paid", 1), added("Received", 3)))
        assertTrue(text.undone.isEmpty())
        assertTrue(text.undo())
        assertTrue(text.undo())
        assertFalse(text.undo())
        assertEquals(EditMode.EDIT_TEXT, session.state.value!!.mode)

        // Nothing left in the text editor: Undo steps back into Mark up, the newest annotation undone.
        stepBackIntoEditor(session, text, annotate)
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

        // The sweep runs on another thread at start-up: a restored session is marked as used at once, not minutes later.
        val stale = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
        assertTrue(dir.setLastModified(stale))
        val restored = restoredFrom(handle)
        assertTrue("a restored session's folder is marked as used", dir.lastModified() > stale + 60 * 60 * 1000L)
        assertEquals(0, restored.notice.value)
        assertEquals(first.state.value, restored.state.value)
        assertEquals(listOf(box), MarkUpSnapshot.decode(restored.state.value!!.segments.single().snapshot)!!.annotations)

        // A working copy the cache sweep took away: the session starts again rather than show a broken file.
        File(Uri.parse(first.state.value!!.base).path!!).delete()
        val swept = restoredFrom(handle)
        assertNull(swept.state.value)
        // ...and the person is told, not left with an editor that vanished (R222).
        assertEquals(R.string.edit_session_err_restore, swept.notice.value)
        swept.clearNotice()
        assertEquals(0, swept.notice.value)
    }

    /**
     * R222, the blocker: a session on the unlocked copy of a protected PDF does not come back after the app was ended,
     * because its password was kept in memory only and a copy saved from it could not be locked again.
     */
    @Test fun aProtectedPdfsSessionIsNotRestoredAfterTheAppWasEnded() {
        val handle = SavedStateHandle()
        val first = session(handle)
        val annotate = annotator()
        first.start(Uri.fromFile(pdf()), EditMode.MARK_UP, locked = true)
        annotate.open(Uri.parse(first.state.value!!.base))
        annotate.add(box)
        first.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { first.state.value?.segments?.size == 1 }
        val dir = File(handle.get<String>("pdfedit_session_dir")!!)
        waitFor("the session file") { File(dir, "session.json").let { it.exists() && it.readText().contains("IMAGE") } }
        assertTrue(first.state.value!!.locked)

        val restored = restoredFrom(handle)
        sessions += restored
        assertNull("no session on an unlocked copy comes back", restored.state.value)
        assertEquals(R.string.edit_session_err_restore, restored.notice.value)
        waitFor("the unlocked copies to be deleted") { !dir.exists() }
    }

    /** R222: when its view model goes for good, a protected PDF's session has nothing to come back to, so its copies go. */
    @Test fun aProtectedPdfsCopiesAreDeletedWhenItsViewModelIsCleared() {
        val locked = session()
        locked.start(Uri.fromFile(pdf()), EditMode.MARK_UP, locked = true)
        val annotate = annotator()
        annotate.open(Uri.parse(locked.state.value!!.base))
        annotate.add(box)
        locked.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { locked.state.value?.segments?.size == 1 }
        val lockedDir = File(Uri.parse(locked.state.value!!.base).path!!).parentFile!!
        val open = session()
        open.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        open.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(MarkUpSnapshot(listOf(box), emptyList())))
        waitFor("the second mark-up to be applied") { open.state.value?.segments?.size == 1 }
        val openDir = File(Uri.parse(open.state.value!!.base).path!!).parentFile!!

        val cleared = EditPdfSessionViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }
        cleared.invoke(locked)
        cleared.invoke(open)
        waitFor("the protected PDF's copies to be deleted") { !lockedDir.exists() }
        // An ordinary session stays: the system may end only the screen, and the sweep removes it an hour later.
        assertTrue(openDir.isDirectory)
    }

    /** R222: Undo with changes in the open editor that have no Undo step of their own must not throw them away. */
    @Test fun undoDoesNotThrowAwayChangesThatHaveNoUndoStepOfTheirOwn() {
        val session = session()
        val annotate = annotator()
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        annotate.open(Uri.parse(session.state.value!!.base))
        annotate.add(box)
        session.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the mark-up to be applied") { session.state.value?.segments?.size == 1 }
        // Back in Mark up the way the app comes back after being ended: the notes are there, their Undo steps are not.
        session.switchMode(EditMode.MARK_UP, null)
        annotate.openWith(Uri.parse(session.state.value!!.base), MarkUpSnapshot(listOf(note), emptyList()))
        showShell(session, annotate)
        rule.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Undo").performClick()
        rule.waitForIdle()
        assertEquals("the unsaved note is still there", listOf(note), annotate.state.value.annotations)
        assertEquals(1, session.state.value!!.segments.size)
        // With nothing pending, Undo goes back a mode as before.
        annotate.close()
        annotate.openWith(Uri.parse(session.state.value!!.base), MarkUpSnapshot(emptyList(), emptyList()))
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Undo").assertIsEnabled()
    }

    /** R224: many quick changes leave the newest state in session.json, not one that finished later. */
    @Test fun theSessionFileEndsAsTheLastChangeLeftIt() {
        val handle = SavedStateHandle()
        val session = session(handle)
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        val modes = listOf(EditMode.IMAGE, EditMode.MARK_UP, EditMode.IMAGE, EditMode.MARK_UP, EditMode.IMAGE, EditMode.MARK_UP)
        modes.forEach { session.switchMode(it, null) }
        val file = File(File(handle.get<String>("pdfedit_session_dir")!!), "session.json")
        // The PDF's limits are read in the background and are a change of their own: the last one, whenever they arrive.
        waitFor("the limits") { session.state.value!!.limits != null }
        val last = session.state.value!!
        assertEquals(EditMode.MARK_UP, last.mode)
        waitFor("the file to hold the last state") { file.exists() && runCatching { EditSessionState.decode(file.readText()) == last }.getOrDefault(false) }
    }


    /** R224: going from Add text to Edit text stops waiting for the tap that places new text. */
    @Test fun leavingAddTextForEditTextClearsThePlacementWait() {
        val session = session()
        session.start(Uri.fromFile(pdf()), EditMode.ADD_TEXT)
        showShell(session, annotator(), waitForAnnotate = false)
        val hint = context.getString(R.string.tools_edit_add_hint)
        rule.waitUntil(60_000) { rule.onAllNodesWithText(hint).fetchSemantics().isNotEmpty() }
        rule.onNodeWithText(context.getString(R.string.edit_session_mode_edit_text)).performClick()
        rule.waitForIdle()
        assertEquals(EditMode.EDIT_TEXT, session.state.value!!.mode)
        rule.waitUntil(10_000) { rule.onAllNodesWithText(hint).fetchSemantics().isEmpty() }
    }

    /** R224: the name typed in the editor's own Save panel is the one the Save dialog offers; blank falls back to the suggestion. */
    @Test fun theSaveDialogOffersTheNameTypedInThePanel() {
        assertEquals("Lease signed", saveNameOffered("Lease signed", "Letter edited"))
        assertEquals("Letter edited", saveNameOffered("", "Letter edited"))
        assertEquals("Letter edited", saveNameOffered("   ", "Letter edited"))
    }

    @Test fun aSignedPdfWarnsBeforeSavingToTheOriginal() {
        var saved = 0
        var dismissed = 0
        rule.setContent { MaterialTheme { SignedOriginalWarning(onConfirm = { saved++ }, onDismiss = { dismissed++ }) } }
        rule.onNodeWithText("Signature will stop being valid").fetchSemanticsNode()
        rule.onNodeWithText("Save anyway").performClick()
        assertEquals(1, saved)
        assertEquals(0, dismissed)
    }

    // The Save dialog itself holds a text field, and a Material dialog with one never goes idle in Robolectric (see
    // DialogKeyboardLayoutTest): its wiring (Save a copy asks first when the PDF is signed) is for a phone check.
    @Test fun aSignedPdfWarnsBeforeSavingACopyToo() {
        var saved = 0
        var dismissed = 0
        rule.setContent { MaterialTheme { SignedCopyWarning(onConfirm = { saved++ }, onDismiss = { dismissed++ }) } }
        rule.onNodeWithText("Signature will stop being valid").fetchSemanticsNode()
        rule.onNodeWithText(context.getString(R.string.ep1_signed_copy_body)).fetchSemanticsNode()
        rule.onNodeWithText("Save copy anyway").performClick()
        assertEquals(1, saved)
        assertEquals(0, dismissed)
    }

    @Test fun theSaveNoteDoesNotSayTheOriginalIsUntouchedWhereSavingToItIsOffered() {
        val note = context.getString(R.string.tools_edit_save_note)
        assertTrue(note, !note.contains("is not changed", ignoreCase = true))
        assertTrue(note, note.contains("replace the original"))
    }

    /** protect-2: a PDF that allows marks but no other change was opened in Mark up: Edit text is not a way round that. */
    @Test fun aModeThePdfForbidsIsNotSwitchedTo() {
        val limits = PdfLimits(AccessPermission().apply { setCanModify(false) }.permissionBytes)
        val session = session()
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP)
        val annotate = annotator()
        val textEditor = EditPdfTextViewModel(SavedStateHandle())
        rule.setContent {
            MaterialTheme {
                EditPdfShell(session, textEditor, annotate, "Letter", onSave = { _, _, _ -> }, onClosed = {}, limits = limits)
            }
        }
        rule.waitUntil(60_000) { annotate.state.value.pageSizes.isNotEmpty() }
        rule.onNodeWithTag("edit_mode_EDIT_TEXT").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(EditMode.MARK_UP, session.state.value!!.mode)
        assertEquals(context.getString(R.string.tools_edit_mode_not_allowed), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        tapMode(EditMode.SIGN)
    }

    /** F915: changes kept from before are still being put back: a change of mode or a save now would go on without them. */
    @Test fun theModesAndSaveWaitWhileKeptChangesArePutBack() {
        val session = session()
        session.start(Uri.fromFile(pdf()), EditMode.EDIT_TEXT)
        val doc = DocEditViewModel()
        showShell(session, annotator(), waitForAnnotate = false, doc = doc)
        rule.waitUntil(60_000) { doc.stack != null }
        val model = doc.model!!
        val block = model.pages[0].textBlocks.first()
        rule.runOnIdle { doc.typed(0, block.id, "Changed") }
        val kept = doc.snapshot()!!.encode()
        rule.runOnIdle { doc.resume(session.state.value!!.base, kept) }
        rule.waitForIdle()
        rule.onNodeWithTag("edit_mode_MARK_UP").assertIsNotEnabled()
        rule.onNodeWithTag(EDIT_SAVE_TAG).assertIsNotEnabled()
        rule.runOnIdle { doc.loaded(model) }
        rule.waitForIdle()
        assertEquals("Changed", doc.model!!.pages[0].textBlocks.first().text)
        rule.onNodeWithTag("edit_mode_MARK_UP").assertIsEnabled()
        rule.onNodeWithTag(EDIT_SAVE_TAG).assertIsEnabled()
    }

    private fun showShell(
        session: EditPdfSessionViewModel, annotate: AnnotatePdfViewModel,
        textEditor: EditPdfTextViewModel = EditPdfTextViewModel(SavedStateHandle()), waitForAnnotate: Boolean = true,
        doc: DocEditViewModel = DocEditViewModel(), closed: () -> Unit = {}
    ) {
        rule.setContent {
            MaterialTheme {
                EditPdfShell(session, textEditor, annotate, "Letter", onSave = { _, _, _ -> }, onClosed = closed, doc = doc)
            }
        }
        if (waitForAnnotate) rule.waitUntil(60_000) { annotate.state.value.pageSizes.isNotEmpty() }
        rule.waitForIdle()
    }

    /** Taps [mode] in the bar by action, not by touch: its chip may be scrolled partly off the edge. */
    private fun tapMode(mode: EditMode) {
        rule.onNodeWithTag("edit_mode_$mode").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(10_000) { mode == sessions.last().state.value!!.mode }
        rule.waitForIdle()
    }

    /** Waits for the page counter in the bar, then checks that it says page 3 of 3. */
    private fun assertPageThreeShown() {
        rule.waitUntil(60_000) { rule.onAllNodes(hasTestTag(EDIT_PAGE_COUNTER_TAG)).fetchSemantics().isNotEmpty() }
        rule.waitForIdle()
        rule.onNode(hasTestTag(EDIT_PAGE_COUNTER_TAG)).assert(hasContentDescription(context.getString(R.string.scan_a11y_page_of, 3, 3)))
    }

    /** The real screen in Mark up on page 3 of a 3-page PDF. */
    private fun showMarkUpOnPageThree(): AnnotatePdfViewModel {
        val session = session()
        val annotate = annotator()
        session.start(Uri.fromFile(pdf(pages = 3)), EditMode.MARK_UP)
        showShell(session, annotate)
        annotate.setPage(2)
        assertPageThreeShown()
        return annotate
    }

    @Test fun addTextOpensOnThePageTheModeBeforeShowed() {
        showMarkUpOnPageThree()
        tapMode(EditMode.ADD_TEXT)
        assertPageThreeShown()
    }

    @Test fun editTextOpensOnThePageTheModeBeforeShowed() {
        showMarkUpOnPageThree()
        tapMode(EditMode.EDIT_TEXT)
        assertPageThreeShown()
    }

    @Test fun markUpOpensOnThePageTheModeBeforeShowed() {
        val annotate = showMarkUpOnPageThree()
        // No page counter to check here: Sign opens the PDF with PdfRenderer, which does not work under Robolectric.
        tapMode(EditMode.SIGN)
        tapMode(EditMode.MARK_UP)
        rule.waitUntil(60_000) { annotate.state.value.pageCount == 3 }
        assertEquals(2, annotate.state.value.page)
        assertPageThreeShown()
    }

    /** Undo back into Mark up undoes one step before the PDF has been read: the page of that change is still the one shown. */
    @Test fun undoBeforeThePdfIsReadShowsThePageOfTheChange() {
        val annotate = annotator()
        val mark = box.copy(page = 2)
        // The file is held back until Undo has run: on a busy machine it was sometimes read before openWith returned.
        val file = pdf(pages = 3)
        val uri = Uri.parse("content://editshell.test/${file.name}")
        val release = CountDownLatch(1)
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { release.await(); file.inputStream() }
        try {
            annotate.openWith(uri, MarkUpSnapshot(listOf(mark), listOf(emptyList())))
            annotate.undo()
            assertEquals(0, annotate.state.value.pageCount)
        } finally {
            release.countDown()
        }
        waitFor("the PDF to be read") { annotate.state.value.pageCount == 3 }
        assertEquals(2, annotate.state.value.page)
    }

    @Test fun markUpOpenedPastTheEndShowsTheLastPage() {
        val annotate = annotator()
        annotate.open(Uri.fromFile(pdf(pages = 3)), 99)
        waitFor("the PDF to be read") { annotate.state.value.pageCount == 3 || annotate.state.value.failed }
        assertFalse(annotate.state.value.failed)
        assertEquals(2, annotate.state.value.page)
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
        // One step at a time: the first Back lets go of the box just drawn, the next one leaves and asks.
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("Save your changes?").fetchSemantics().size)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Save your changes?").assertExists()
        rule.onNodeWithContentDescription("Close sheet").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("Save your changes?").fetchSemantics().size)
        assertNotNull(session.state.value)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Leave without saving").performClick()
        rule.waitForIdle()
        assertNull(session.state.value)
        assertEquals(1, closed)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.fetchSemantics() = fetchSemanticsNodes()
