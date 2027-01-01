package com.example.scanpro.feature.tools.kept

import com.example.scanpro.imaging.PdfAddImageTools
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.ArmedStamp
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel
import com.example.scanpro.feature.tools.edit.EditPdfShell
import com.example.scanpro.feature.tools.edit.EditSessionState
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.PendingEdits
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.edit.resumeEditWork
import com.example.scanpro.feature.tools.image.MarkPose
import com.example.scanpro.feature.tools.image.MarkSetup
import com.example.scanpro.feature.tools.pages.FivePagePdfRenderer
import com.example.scanpro.feature.tools.pages.ORGANIZER_CARD_TAG
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
 * Unfinished work kept on the phone: what is written, what comes back after the app was closed (a second store over the same
 * folder stands for the next start), what never reaches the disk (a protected PDF), and that nothing goes unless the person
 * saved, left or removed it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class KeptWorkStoreTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val home get() = File(context.filesDir, KeptWorkStore.KEPT_DIR)

    @Before fun setUp() { PDFBoxResourceLoader.init(context); home.deleteRecursively() }

    private fun store() = KeptWorkStore(context).also { it.settled() }
    private fun KeptWorkStore.settled() = runBlocking { settle() }
    private fun KeptWorkStore.ids() = items.value.map { it.id }

    private fun pdf(pages: Int = 2): File = File(context.cacheDir, "kept_${System.nanoTime()}.pdf").also { file ->
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
    }

    private val filled = listOf(FillEntry(0, 0.2f, 0.2f, 0.5f, 0.24f, "Ravi, Kumar"), FillEntry(1, 0.1f, 0.1f, 0.13f, 0.12f, tick = true))
    private fun draft(entries: List<FillEntry> = filled) = WorkDraft({ entries.map { it.page }.toSet().size }) { fillPayload(entries) }
    private fun KeptWorkStore.keep(id: String, uri: Uri, draft: WorkDraft? = draft()) { put(id, KeptKind.FILL_SCAN, "fill_scan", uri.toString(), "Form.pdf", draft); settled() }

    @Test fun keptWorkComesBackAfterTheAppWasClosed() {
        val uri = Uri.fromFile(pdf())
        store().keep("a", uri)
        val next = store()
        val work = next.items.value.single()
        assertEquals(listOf("Form.pdf", 2, KeptKind.FILL_SCAN, uri.toString()), listOf(work.name, work.pages, work.kind, work.uri))
        assertEquals(filled, filledEntries(runBlocking { next.open("a", uri.toString()) }!!))
        assertTrue("written whole: no half file is left", File(home, "a").list()!!.toList() == listOf("work.json"))
    }

    @Test fun changesTakenBackToTheStartKeepNothing() {
        val store = store(); val uri = Uri.fromFile(pdf())
        store.keep("a", uri)
        store.keep("a", uri, null)
        assertEquals(emptyList<KeptWork>(), store.items.value)
        assertEquals(emptyList<KeptWork>(), store().items.value)
    }

    @Test fun removedAndSavedWorkIsGoneAndALateWriteDoesNotBringItBack() {
        val store = store(); val uri = Uri.fromFile(pdf())
        store.keep("a", uri)
        store.remove("a")
        store.keep("a", uri)
        assertFalse(File(home, "a").exists())
        assertEquals(emptyList<KeptWork>(), store.items.value)
    }

    @Test fun workLeftWithoutSavingCanBeBroughtBackUntilItsMessageIsGone() {
        val store = store(); val uri = Uri.fromFile(pdf())
        store.keep("a", uri)
        store.leave("a"); store.settled()
        assertEquals("no card while Undo is on offer", emptyList<KeptWork>(), store.items.value)
        assertNotNull(runBlocking { store.back("a") })
        assertEquals(listOf("a"), store.ids())
        // The app is closed while Undo is on offer: the person had let the work go.
        store.leave("a"); store.settled()
        assertEquals(emptyList<KeptWork>(), store().items.value)
        assertFalse(File(home, "a").exists())
    }

    @Test fun nothingIsDeletedWhenMoreThanFiveAreKept() {
        val store = store()
        repeat(7) { store.keep("w$it", Uri.fromFile(pdf())) }
        assertEquals(7, store().items.value.size)
    }

    @Test fun theUnlockedCopyOfAProtectedPdfIsNeverKept() {
        val copy = File(context.cacheDir, "tool_input/abc/Payslip.pdf").apply { parentFile!!.mkdirs(); writeBytes(pdf().readBytes()) }
        val store = store()
        assertFalse(store.mayBeKept(Uri.fromFile(copy).toString()))
        assertFalse("nor by another way to the same place", store.mayBeKept("file://${context.cacheDir}/x/../tool_input/abc/Payslip.pdf"))
        assertTrue(store.mayBeKept("content://docs/1"))
        store.keep("a", Uri.fromFile(copy))
        assertEquals("nothing on disk", emptyList<File>(), home.walkTopDown().filter { it.isFile }.toList())
    }

    @Test fun aMovedOrChangedOriginalIsNoticed() {
        val store = store(); val file = pdf(); val uri = Uri.fromFile(file)
        store.keep("a", uri)
        val work = store.items.value.single()
        assertEquals(OriginalState.SAME, runBlocking { store.original(work) })
        file.appendText("more")
        assertEquals(OriginalState.CHANGED, runBlocking { store.original(work) })
        file.delete()
        assertEquals(OriginalState.GONE, runBlocking { store.original(work) })
        assertEquals("still kept", listOf("a"), store().ids())
    }

    @Test fun everyKindOfWorkSurvivesBeingWrittenDown() {
        val pages = listOf(com.example.scanpro.feature.tools.pages.ThumbnailPageModel(1, 90, true), com.example.scanpro.feature.tools.pages.ThumbnailPageModel(0, 0, false))
        assertEquals(pages, organisedPages(JSONObject(organisePayload("organize", pages).toString())))
        val answers = mapOf("name" to "சிவா\nline two", "agree" to "")
        assertEquals(answers, formAnswers(JSONObject(formPayload(answers).toString())))
        assertEquals(filled, filledEntries(JSONObject(fillPayload(filled).toString())))
        val photo = pdf()
        val image = com.example.scanpro.feature.tools.image.OrderedImage("i", photo, "a.jpg", photo, 90, com.example.scanpro.model.PageFilter.ORIGINAL, photo)
        assertEquals(listOf(image), arrangedImages(JSONObject(imagesPayload(listOf(image)).toString())))
        // F787: a styled picture's file can be gone while the picture it was made from is still there.
        val styled = pdf()
        val restyled = image.copy(file = styled, filter = com.example.scanpro.model.PageFilter.GRAY)
        styled.delete()
        assertEquals(listOf(photo), arrangedImages(imagesPayload(listOf(restyled))).map { it.file })
        photo.delete()
        assertEquals("a picture that is gone is left out", emptyList<Any>(), arrangedImages(imagesPayload(listOf(image))))
    }

    // ---- Edit PDF --------------------------------------------------------------------------------------------------

    private val box = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[0], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f))
    private val note = PageAnnotation(1, Kind.NOTE, ANNOTATE_COLOURS[1], 1f, listOf(0.5f, 0.25f), "Check; this, too")

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 60_000
        while (!done()) { check(System.currentTimeMillis() < until) { "timed out: $what" }; ShadowLooper.idleMainLooper(); Thread.sleep(15) }
        ShadowLooper.idleMainLooper()
    }

    /** A session with a box written into a working copy and a note still open, kept as the screen keeps it. */
    private fun keptEdit(store: KeptWorkStore, source: File): KeptWork {
        val session = EditPdfSessionViewModel(context, SavedStateHandle())
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle())
        session.start(Uri.fromFile(source), EditMode.MARK_UP)
        annotate.open(Uri.fromFile(source)); annotate.add(box)
        session.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(annotate.snapshot())) { annotate.close() }
        waitFor("the working copy") { session.state.value!!.segments.size == 1 }
        session.switchMode(EditMode.MARK_UP, null)
        annotate.open(Uri.parse(session.state.value!!.base)); annotate.add(note)
        val payload = session.keptPayload(session.folderName, session.state.value!!, PendingEdits.MarkUp(annotate.snapshot()))
        store.put(session.keptId!!, KeptKind.EDIT, "edit_pdf", Uri.fromFile(source).toString(), "Report.pdf", WorkDraft({ 2 }) { payload })
        store.settled()
        annotate.close()
        return store.items.value.single()
    }

    private fun resumed(work: KeptWork, source: Uri? = null, useCopy: Boolean = false, sameFile: Boolean = true): Pair<EditPdfSessionViewModel, AnnotatePdfViewModel> {
        val next = store()
        val session = EditPdfSessionViewModel(context, SavedStateHandle())
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle())
        val payload = runBlocking { next.open(work.id, (source ?: Uri.parse(work.uri)).toString()) }!!
        var done: Boolean? = null
        kotlinx.coroutines.MainScope().launch {
            done = resumeEditWork(session, EditPdfTextViewModel(SavedStateHandle()), annotate, DocEditViewModel(), next.folder(work.id), payload, source, useCopy, work.name, sameFile)
        }
        waitFor("the session to come back") { done != null }
        assertEquals(true, done)
        return session to annotate
    }

    @Test fun anEditSessionComesBackWithItsWorkingCopyAndOpenChanges() {
        val work = keptEdit(store(), pdf())
        assertTrue(work.hasCopy)
        val (session, annotate) = resumed(work)
        val st = session.state.value!!
        assertEquals(EditMode.MARK_UP, st.mode)
        assertEquals(1, st.segments.size)
        assertEquals(work.id, session.keptId)
        assertTrue(File(Uri.parse(st.base).path!!).isFile)
        assertEquals(listOf(note), annotate.state.value.annotations)
        // Undo still goes back through the open change and into the mode before.
        annotate.undo()
        assertEquals(emptyList<PageAnnotation>(), annotate.state.value.annotations)
        assertTrue(st.canStepBack)
    }

    private fun stamp() = File(context.cacheDir, "stamp_${System.nanoTime()}.png").also { file ->
        android.graphics.Bitmap.createBitmap(30, 10, android.graphics.Bitmap.Config.ARGB_8888).let { b -> file.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }

    /** Kept with [armed] or [mark] and nothing else, and brought back by the next start. */
    private fun keptAndBack(mode: EditMode, armed: ArmedStamp? = null, mark: String? = null): EditPdfSessionViewModel {
        val store = store(); val source = pdf()
        val session = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(Uri.fromFile(source), mode) }
        val payload = session.keptPayload(session.folderName, session.state.value!!, null, armed, mark)
        store.put(session.keptId!!, KeptKind.EDIT, "edit_pdf", Uri.fromFile(source).toString(), "Report.pdf", WorkDraft({ 0 }) { payload })
        store.settled()
        return resumed(store.items.value.single()).first
    }

    @Test fun aStampNotOnAPageYetComesBackWhileItsPictureIsThere() {
        val armed = ArmedStamp(stamp(), 0.3f, "22 Dec 2026", 0xFF0000AA.toInt(), true)
        assertEquals(armed, keptAndBack(EditMode.SIGN, armed).sign.state.value.armed)
        home.deleteRecursively()
        val gone = ArmedStamp(File(context.cacheDir, "gone.png"), 0.3f)
        assertNull("a picture that is gone is left out", keptAndBack(EditMode.SIGN, gone).sign.state.value.armed)
    }

    @Test fun aMarkBeingSetUpComesBack() {
        val picture = Uri.fromFile(stamp())
        val setup = MarkSetup(com.example.scanpro.feature.tools.image.MarkKind.PICTURE, -1, "Seen; by \"R\"", true, 0xFF1565C0.toInt(), false, false, picture, 0.6f, "choose", "1-2", MarkPose(0.3f, 0.4f, 0.5f, 90f), PdfAddImageTools.Mark.Border(0xFF1565C0.toInt(), 5f, 12f, true))
        assertEquals(setup, MarkSetup.decode(keptAndBack(EditMode.IMAGE, mark = setup.encode()).markSetup!!))
        File(picture.path!!).delete()
        assertNull(MarkSetup.decode(setup.encode())!!.pictureUri)
        assertNull(MarkSetup.decode("not one"))
    }

    @Test fun aMarksPictureIsCopiedNextToKeptWorkAndNeverForAProtectedPdf() {
        val session = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(Uri.fromFile(pdf()), EditMode.IMAGE) }
        val folder = session.markFolder()!!
        assertTrue(folder.path.startsWith(home.path))
        val picked = stamp(); val bytes = picked.readBytes()
        val copy = MarkSetup.copyInto(folder, Uri.fromFile(picked), context)
        picked.delete()
        assertEquals(folder, File(copy.path!!).parentFile)
        assertTrue(bytes.contentEquals(File(copy.path!!).readBytes()))
        val locked = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(Uri.fromFile(pdf()), EditMode.IMAGE, locked = true) }
        assertNull(locked.markFolder())
    }

    @Test fun withItsPdfGoneTheSessionGoesOnFromTheKeptCopy() {
        val source = pdf()
        val work = keptEdit(store(), source)
        source.delete()
        val (session, annotate) = resumed(work, useCopy = true)
        val st = session.state.value!!
        assertTrue("there is a PDF to compare and save with", File(Uri.parse(st.source).path!!).isFile)
        assertEquals("it keeps its name", "Report.pdf", Uri.parse(st.source).lastPathSegment)
        assertTrue(File(Uri.parse(st.base).path!!).isFile)
        assertTrue("still something to save", st.applied)
        assertFalse("the pages before the copy are gone", st.canStepBack)
        assertNull(session.stepBack())
        assertEquals(listOf(note), annotate.state.value.annotations)
    }

    @Test fun thePdfCanBeChosenAgain() {
        val source = pdf()
        val work = keptEdit(store(), source)
        val moved = pdf(); source.delete()
        val st = resumed(work, Uri.fromFile(moved)).first.state.value!!
        assertEquals(Uri.fromFile(moved).toString(), st.source)
        assertEquals(st.source, st.segments.first().base)
    }

    /** F787: the kept copy was made from an earlier version of the file, so writing it back would undo what changed since. */
    @Test fun keptWorkWhosePdfHasChangedCanOnlyBeSavedAsACopy() {
        val source = pdf()
        val work = keptEdit(store(), source)
        assertFalse(resumed(work).first.state.value!!.copyOnly)
        val state = resumed(work, sameFile = false).first.state.value!!
        assertTrue(state.copyOnly)
        assertTrue("remembered with the session", EditSessionState.decode(state.encode())!!.copyOnly)
    }

    @Test fun aSessionOnAProtectedPdfLeavesNothingBehind() {
        val handle = SavedStateHandle()
        val session = EditPdfSessionViewModel(context, handle)
        session.start(Uri.fromFile(pdf()), EditMode.MARK_UP, locked = true)
        assertNull("no place to keep it", session.keptId)
        session.switchMode(EditMode.IMAGE, PendingEdits.MarkUp(com.example.scanpro.feature.tools.edit.MarkUpSnapshot(listOf(note), emptyList())))
        waitFor("the working copy") { session.state.value!!.segments.size == 1 }
        val folder = File(handle.get<String>("pdfedit_session_dir")!!)
        waitFor("the state file") { File(folder, "session.json").isFile }
        Thread.sleep(200)
        assertFalse("its words are not written down", File(folder, "session.json").readText().contains("Check"))
        assertFalse(folder.path.startsWith(context.filesDir.path))
        assertFalse("nothing in the kept work", home.exists() && home.walkTopDown().any { it.isFile })
        // The app was ended without closing the session: the next start deletes what was left in the cache.
        folder.setLastModified(System.currentTimeMillis() - 60_000)
        store()
        assertFalse(folder.exists())
    }

    // ---- while an editor is open -------------------------------------------------------------------------------

    @Test fun theOpenEditorKeepsItsWorkAndAChangeOfPageLosesNothing() {
        val store = store(); val uri = Uri.fromFile(pdf())
        val session = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(uri, EditMode.MARK_UP) }
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle())
        val keeping = WorkKeeping(store, session.keptId!!, KeptKind.EDIT, "annotate", uri.toString(), "Report.pdf")
        val text = EditPdfTextViewModel(SavedStateHandle())
        var shown by mutableStateOf(true)
        rule.setContent {
            MaterialTheme { CompositionLocalProvider(LocalWorkKeeping provides keeping) {
                if (shown) EditPdfShell(session, text, annotate, "Report", onSave = { _, _, _ -> }, onClosed = {})
            } }
        }
        rule.waitUntil(60_000) { annotate.state.value.pageSizes.isNotEmpty() }
        annotate.add(box)
        annotate.setPage(1)
        rule.waitForIdle()
        assertTrue("no question for turning the page", rule.onAllNodes(hasTestTag("decision_keep")).fetchSemanticsNodes().isEmpty())
        assertEquals(listOf(box), annotate.state.value.annotations)
        rule.waitUntil(10_000) { store.items.value.isNotEmpty() }
        assertEquals(1, store.items.value.single().pages)
        // Another tab: the editor leaves the screen at once after a change, and that change is written too.
        annotate.add(note); rule.waitForIdle()
        shown = false; rule.waitForIdle()
        store.settled()
        assertEquals(2, store().items.value.single().pages)
        annotate.undo(); annotate.undo()
        shown = true; rule.waitForIdle()
        rule.waitUntil(10_000) { store.items.value.isEmpty() }
    }

    @Config(shadows = [com.example.scanpro.imaging.FakePdfRenderer::class, com.example.scanpro.imaging.FakePdfRendererPage::class])
    @Test fun wordsStillInTheLineEditorsSheetAreKeptAndTheCloseButtonDropsThem() {
        val store = store()
        com.example.scanpro.imaging.FakePdfRenderer.reset(1)
        val source = File(context.cacheDir, "words_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use {
                it.beginText(); it.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 14f); it.newLineAtOffset(72f, 700f); it.showText("Invoice 100"); it.endText()
            }
            doc.save(source)
        }
        val uri = Uri.fromFile(source)
        val session = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(uri, EditMode.ADD_TEXT) }
        val id = session.keptId!!
        val keeping = WorkKeeping(store, id, KeptKind.EDIT, "edit_pdf", uri.toString(), "Report.pdf")
        val text = EditPdfTextViewModel(SavedStateHandle())
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle())
        rule.setContent {
            MaterialTheme { CompositionLocalProvider(LocalWorkKeeping provides keeping) {
                EditPdfShell(session, text, annotate, "Report", onSave = { _, _, _ -> }, onClosed = {})
            } }
        }
        val line = SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and hasContentDescription("Invoice 100", substring = true)
        rule.waitUntil(60_000) { rule.onAllNodes(line).fetchSemanticsNodes().isNotEmpty() }
        rule.runOnUiThread { rule.onNode(line).fetchSemanticsNode().config[SemanticsActions.OnClick].action?.invoke() }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement("Invoice 250")
        rule.waitUntil(10_000) { store.items.value.isNotEmpty() }
        store.settled()
        val kept = runBlocking { store.open(id, uri.toString()) }!!
        assertTrue(kept.getString("snapshot").contains("Invoice 250"))
        assertTrue("not applied by being kept", text.edits.isEmpty())
        rule.onNode(hasContentDescription(context.getString(R.string.common_close)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertTrue("the sheet is closed", rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        rule.waitUntil(10_000) { store.items.value.isEmpty() }
        assertTrue(text.edits.isEmpty())
        // Apply makes the same change of the words that was kept.
        rule.runOnUiThread { rule.onNode(line).fetchSemanticsNode().config[SemanticsActions.OnClick].action?.invoke() }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement("Invoice 250")
        rule.onNode(hasText(context.getString(R.string.common_apply)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals("Invoice 250", text.edits.single().text)
        assertEquals(1, text.history.size)
    }

    @Test fun wordsStillBeingTypedAreKept() {
        val store = store(); val uri = Uri.fromFile(pdf())
        val vm = FillScanViewModel(context, SavedStateHandle()).apply { openWith(uri, filled) }
        val keeping = WorkKeeping(store, "f", KeptKind.FILL_SCAN, "fill_scan", uri.toString(), "Form.pdf")
        val page = AnnotatePageImages { _, w -> android.graphics.Bitmap.createBitmap(w, w * 14 / 10, android.graphics.Bitmap.Config.ARGB_8888) }
        rule.setContent { MaterialTheme { CompositionLocalProvider(LocalWorkKeeping provides keeping) { FillScanEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = page) } } }
        rule.waitUntil(30_000) { vm.state.value.pageCount > 0 }
        vm.setPage(1); rule.waitForIdle(); vm.setPage(0); rule.waitForIdle()
        assertEquals(filled, vm.state.value.entries)
        rule.waitUntil(10_000) { store.items.value.isNotEmpty() }
        assertEquals(filled, filledEntries(runBlocking { store.open("f", uri.toString()) }!!))
    }

    private fun turnAll() {
        rule.onNode(hasContentDescription(context.getString(R.string.common_more)) and hasClickAction() and hasAnyAncestor(hasTestTag(ORGANIZER_CARD_TAG)).not()).performClick()
        rule.onNode(hasText(context.getString(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    @Test @Config(shadows = [FivePagePdfRenderer::class]) fun theOrganiserComesBackAfterATabSwitchAndARecreationInTheSamePlace() {
        val store = store()
        val uri = Uri.fromFile(File(context.cacheDir, "five.pdf").apply { writeText("%PDF-1.4") })
        var tab by mutableStateOf("tools")
        var kept: String? = null
        val tester = StateRestorationTester(rule)
        tester.setContent {
            val holder = rememberSaveableStateHolder()
            MaterialTheme {
                holder.SaveableStateProvider(tab) {
                    if (tab == "tools") {
                        val ids = rememberKeptIds()
                        val keeping = rememberWorkKeeping(store, ids, KeptKind.ORGANISE, "organize", uri.toString(), "Five.pdf")
                        kept = keeping!!.id
                        CompositionLocalProvider(LocalWorkKeeping provides keeping) {
                            PdfPageOrganizerSheet(uri = uri, mode = "organize", onClose = {}, onApply = { _, _, _ -> })
                        }
                    }
                }
            }
        }
        fun ready() = rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(ORGANIZER_CARD_TAG)).fetchSemanticsNodes().isNotEmpty() }
        ready()
        turnAll()
        val first = kept
        tab = "files"; rule.waitForIdle()
        store.settled()
        assertEquals("kept while the other tab is open", 5, store.items.value.single().pages)
        tab = "tools"; rule.waitForIdle(); ready()
        tester.emulateSavedInstanceStateRestore(); ready()
        assertEquals("the same kept work goes on", first, kept)
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); store.settled()
        assertEquals(5, store.items.value.single().pages)
        assertTrue(organisedPages(runBlocking { store.open(first!!, uri.toString()) }!!).all { it.rotation == 90 })
    }

    @Test fun idsStayWithTheOpenEditorAndAreNewForTheNext() {
        val ids = KeptIds()
        val a = ids.idFor(KeptKind.FORM, "content://a")
        assertEquals(a, ids.idFor(KeptKind.FORM, "content://a"))
        assertTrue(a != ids.idFor(KeptKind.FORM, "content://b"))
        val b = ids.idFor(KeptKind.FORM, "content://b")
        ids.forget(KeptKind.FORM)
        assertTrue(b != ids.idFor(KeptKind.FORM, "content://b"))
        assertNotNull(UUID.fromString(b))
    }
}
