package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.CropEditorDialog
import com.example.scanpro.core.ui.EditedFile
import com.example.scanpro.core.ui.LocalEditedFile
import com.example.scanpro.feature.document.BookSplitEditor
import com.example.scanpro.feature.document.EraserDialog
import com.example.scanpro.feature.document.MarkupEditorDialog
import com.example.scanpro.feature.document.PenDialog
import com.example.scanpro.feature.document.SIGNATURE_PAGE_TAG
import com.example.scanpro.feature.document.SignaturePlacementDialog
import com.example.scanpro.feature.document.TextPlacementDialog
import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel
import com.example.scanpro.feature.tools.edit.EditPdfShell
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.FormFillDialog
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.BookmarksEditorActions
import com.example.scanpro.feature.tools.pages.BookmarksEditorPage
import com.example.scanpro.feature.tools.pages.BookmarksUiState
import com.example.scanpro.feature.tools.pages.FivePagePdfRenderer
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.ORGANIZER_CARD_TAG
import com.example.scanpro.feature.tools.pages.ORGANIZER_SAVE_BUTTON_TAG
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.imaging.FormField
import com.example.scanpro.imaging.FormFieldKind
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * Unsaved work is asked about in the same way in every editor: the system's Back and the arrow at the top bring the same
 * sheet (Save, Keep editing, Leave without saving) once something changed, and nothing when nothing did. Keep editing keeps
 * the work, Leave leaves, Save runs the editor's own save and does not leave by itself.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi", shadows = [FivePagePdfRenderer::class])
class EveryEditorAsksBeforeLeavingTest(private val editor: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun editors() = listOf(
            "pen", "eraser", "markup", "text", "signature", "crop", "imageCrop", "straighten", "redactBoxes", "headerFooter",
            "watermark", "form", "fillScan", "annotate", "editPdf", "organise", "merge", "bookmarks", "imagesToPdf",
            "bookSplit"
        ).map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** One editor: how it is drawn, when it can be used, one change, and the same change taken back where it has an Undo. */
    private class Case(
        val ready: () -> Boolean = { true }, val change: () -> Unit, val undo: (() -> Unit)? = null,
        /** Save opens the editor's own save step instead of finishing at once. */
        val stepAfterSave: Boolean = false, val content: @Composable () -> Unit
    )

    private var left = 0
    private var saved = 0
    private val leave: () -> Unit = { left++ }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun text(id: Int) = context.getString(id)

    private fun picture(name: String = "every.png"): File = File(context.cacheDir, "${System.nanoTime()}_$name").also { file ->
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pdf(pages: Int = 2): Uri = Uri.fromFile(File(context.cacheDir, "every_${System.nanoTime()}.pdf").also { file ->
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
    })

    private val tilted = AnnotatePageImages { _, _ -> com.example.scanpro.imaging.SyntheticPages.textPage().rotated(3.0).bitmap() }
    private val white = AnnotatePageImages { _, width -> Bitmap.createBitmap(width, width * 14 / 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
    private fun there(tag: String): () -> Boolean = { rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    private fun described(id: Int): () -> Boolean = { rule.onAllNodes(hasContentDescription(text(id))).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(description: Int) = rule.onAllNodes(hasContentDescription(text(description)) and hasClickAction()).onFirst().performClick()
    private fun drag(from: Offset, to: Offset, description: Int) =
        rule.onAllNodes(hasContentDescription(text(description))).onFirst().performTouchInput { swipe(from, to, 300) }
    /** A mark just drawn is selected, and the first Back lets go of it: it is let go here, so Back is the editor's own. */
    private fun draw(vm: AnnotatePdfViewModel) { vm.add(mark); vm.deselect() }
    private fun undoButton() { rule.onAllNodes(hasContentDescription(text(R.string.common_undo), substring = true) and hasClickAction()).onFirst().performClick() }
    private fun idle() = rule.waitForIdle()

    private fun case(): Case = when (editor) {
        "pen" -> picture().path.let { path ->
            Case(described(R.string.a11y_page_preview), { drag(Offset(100f, 100f), Offset(300f, 300f), R.string.a11y_page_preview) }, { tap(R.string.doc_undo_last_stroke) }) {
                PenDialog(path, onDismiss = leave, onApply = { saved++ })
            }
        }
        "eraser" -> picture().path.let { path ->
            Case(described(R.string.a11y_page_preview), { drag(Offset(100f, 100f), Offset(300f, 300f), R.string.a11y_page_preview) }, { tap(R.string.doc_undo_last_stroke) }) {
                EraserDialog(path, onDismiss = leave, onApply = { saved++ })
            }
        }
        "markup" -> picture().let { file ->
            val box = com.example.scanpro.model.PageAnnotation(id = "t", type = AnnotationType.HIGHLIGHT, x = 0.3f, y = 0.3f, width = 0.4f, height = 0.2f)
            Case(there(com.example.scanpro.feature.document.MARKUP_PAGE_TAG), {
                rule.onNodeWithTag(com.example.scanpro.feature.document.MARKUP_PAGE_TAG).performTouchInput {
                    swipe(Offset(width / 2f, height * 0.42f), Offset(width / 2f + 60f, height * 0.42f + 60f), 300)
                }
            }, { rule.onNodeWithTag(com.example.scanpro.core.ui.UNDO_ACTION_TAG).performClick() }) {
                MarkupEditorDialog(initial = listOf(box), loadBase = { file }, onDismiss = leave, onApply = { saved++ })
            }
        }
        "text" -> picture().let { file ->
            Case(there(com.example.scanpro.feature.document.TEXT_PLACE_BOX_TAG), { rule.onNodeWithTag(com.example.scanpro.feature.document.TEXT_PLACE_FIELD_TAG).performTextInput("Paid") }) {
                TextPlacementDialog(loadPage = { file }, words = emptyList(), annotations = emptyList(), onDismiss = leave, onAdd = { _, _ -> saved++ })
            }
        }
        "signature" -> picture().let { file ->
            Case(there(SIGNATURE_PAGE_TAG), { rule.onNodeWithTag(SIGNATURE_PAGE_TAG).performTouchInput { swipe(center, center - Offset(120f, 160f), 300) } }) {
                SignaturePlacementDialog(loadPage = { file }, loadSignature = { Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888) }, onDismiss = leave, onSave = { saved++ })
            }
        }
        "crop" -> picture().path.let { path ->
            val noCrop = hasText(text(R.string.doc_no_crop), substring = true) and hasClickAction()
            val done = hasText(text(R.string.common_done), substring = true) and hasClickAction() and isEnabled()
            val start = CropQuad.DEFAULT.copy(topLeft = com.example.scanpro.model.NormalizedPoint(0.1f, 0.1f))
            Case({ rule.onAllNodes(done).fetchSemanticsNodes().isNotEmpty() }, { rule.onNode(noCrop).performClick() }) {
                CropEditorDialog(sourcePath = path, initial = start, onDismiss = leave, onConfirm = { saved++ })
            }
        }
        "imageCrop" -> picture().path.let { path ->
            val square = hasText(text(R.string.img_crop_square)) and hasClickAction()
            Case({ rule.onAllNodes(square and isEnabled()).fetchSemanticsNodes().isNotEmpty() }, { rule.onNode(square).performClick() }) {
                ImageCropEditor(path, onDismiss = leave, onConfirm = { saved++ })
            }
        }
        "straighten" -> pdf().let { uri ->
            val toggle = { rule.onAllNodes(isToggleable().and(hasAnyAncestor(hasTestTag("straighten_row_1"))))[0].performClick(); Unit }
            Case({ rule.onAllNodes(isToggleable() and hasAnyAncestor(hasTestTag("straighten_row_1")) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }, toggle, toggle) { StraightenPagesEditor(uri, onDismiss = leave, onConfirm = { saved++ }, images = tilted) }
        }
        "redactBoxes" -> pdf().let { uri ->
            Case(there("redact_box_page"), { rule.onNodeWithTag("redact_box_page").performTouchInput { swipe(Offset(width * 0.2f, height * 0.2f), Offset(width * 0.7f, height * 0.4f), 300) } }) {
                RedactBoxesEditor(uri, onDismiss = leave, onConfirm = { _, _ -> saved++ }, images = white, imagePageCount = 2)
            }
        }
        "headerFooter" -> pdf().let { uri ->
            fun type(words: String) = rule.onAllNodes(hasSetTextAction() and hasText(text(R.string.tools_hf_header_label))).onFirst().performTextReplacement(words)
            Case(change = { type("Invoice") }, undo = { type("") }) { HeaderFooterDialog(uri, onDismiss = leave, onConfirm = { saved++ }) }
        }
        "watermark" -> pdf().let { uri ->
            fun type(from: String, to: String) = rule.onNode(hasSetTextAction() and hasText(from)).performTextReplacement(to)
            Case(change = { type("CONFIDENTIAL", "DRAFT") }, undo = { type("DRAFT", "CONFIDENTIAL") }) { WatermarkEditor(uri, onDismiss = leave, onConfirm = { saved++ }) }
        }
        "form" -> {
            var form by mutableStateOf(FormSession(pdf(), listOf(FormField("agree", "I agree", FormFieldKind.CHECKBOX, "")), mapOf("agree" to "")))
            fun answer(value: String) { form = form.copy(values = mapOf("agree" to value)) }
            Case(change = { answer("on") }, undo = { answer("") }, stepAfterSave = true) {
                FormFillDialog(form, onValueChange = { _, _ -> }, onSave = { _, _, _ -> saved++ }, onClose = leave)
            }
        }
        "fillScan" -> {
            val vm = FillScanViewModel(context, SavedStateHandle()).apply { open(pdf()) }
            Case({ vm.state.value.pageCount > 0 }, { vm.add(FillEntry(0, 0.2f, 0.2f, 0.5f, 0.24f, "Ravi")) }, ::undoButton) {
                FillScanEditor(vm, onDismiss = leave, onConfirm = { _, _ -> saved++ }, images = white)
            }
        }
        "annotate" -> {
            val vm = AnnotatePdfViewModel(context, SavedStateHandle()).apply { open(pdf()) }
            Case({ vm.state.value.pageSizes.isNotEmpty() }, { draw(vm) }, { vm.undo() }) {
                AnnotatePdfEditor(vm, onDismiss = leave, onConfirm = { _, _ -> saved++ }, images = white)
            }
        }
        "editPdf" -> {
            val vm = AnnotatePdfViewModel(context, SavedStateHandle())
            val session = EditPdfSessionViewModel(context, SavedStateHandle()).apply { start(pdf(), EditMode.MARK_UP) }
            val words = EditPdfTextViewModel(SavedStateHandle())
            Case({ vm.state.value.pageSizes.isNotEmpty() }, { draw(vm) }, { vm.undo() }, stepAfterSave = true) {
                EditPdfShell(session, words, vm, "Letter", onSave = { _, _, _ -> saved++ }, onClosed = leave)
            }
        }
        "organise" -> File(context.cacheDir, "five.pdf").apply { writeText("%PDF-1.4") }.let { file ->
            Case({ rule.onAllNodes(hasTestTag(ORGANIZER_CARD_TAG)).fetchSemanticsNodes().isNotEmpty() }, {
                rule.onNode(hasContentDescription(text(R.string.common_more)) and hasClickAction() and hasAnyAncestor(hasTestTag(ORGANIZER_CARD_TAG)).not()).performClick()
                rule.onNode(hasText(text(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
            }, ::undoButton, stepAfterSave = true) {
                PdfPageOrganizerSheet(uri = Uri.fromFile(file), mode = "organize", onClose = leave, onApply = { _, _, _ -> saved++ })
            }
        }
        "merge" -> listOf(pdf(), pdf(), pdf()).let { files ->
            Case(change = { rule.onAllNodes(hasContentDescription(context.getString(R.string.tools_merge_remove, "").trim(), substring = true) and hasClickAction()).onFirst().performClick() }) {
                MergeEditor(files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = leave, onConfirm = { _, _ -> saved++ })
            }
        }
        "bookmarks" -> {
            var state by mutableStateOf(BookmarksUiState(uri = Uri.parse("file:///x.pdf"), pageCount = 4, bookmarks = listOf(com.example.scanpro.imaging.PdfBookmarkTools.Bookmark("One", 0, 0))))
            Case(change = { state = state.copy(edited = true) }, undo = { state = state.copy(edited = false) }) {
                BookmarksEditorPage(state, BookmarksEditorActions(), onDismiss = leave, onSave = { saved++ })
            }
        }
        "imagesToPdf" -> listOf(picture("a.png"), picture("b.png")).map { Uri.fromFile(it) }.let { photos ->
            Case({ rule.onAllNodes(hasText(text(R.string.tools_img2pdf_next)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }, {
                rule.onAllNodes(hasContentDescription(text(R.string.common_more)) and hasClickAction()).onFirst().performClick()
                rule.onNode(hasText(text(R.string.tools_img2pdf_rotate_all)) and hasClickAction()).performClick()
                rule.waitUntil(30_000) { rule.onAllNodes(hasText(text(R.string.tools_img2pdf_next)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            }) { ImagesToPdfEditor(photos, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = leave, onConfirm = { saved++ }) }
        }
        "bookSplit" -> Bitmap.createBitmap(600, 420, Bitmap.Config.ARGB_8888).let { spread ->
            fun move(to: Float) = rule.onNode(hasContentDescription(text(R.string.doc_split_position))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(to) }
            Case(change = { move(0.7f) }, undo = { move(0.42f) }) { BookSplitEditor(spread, false, 0.42f, onDismiss = leave, onConfirm = { saved++ }) }
        }
        else -> error(editor)
    }

    private val mark = PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[0], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f))

    private fun open(): Case = case().also { c ->
        rule.setContent { MaterialTheme { androidx.compose.runtime.CompositionLocalProvider(LocalEditedFile provides EditedFile("Report.pdf")) { c.content() } } }
        rule.waitUntil(60_000) { runCatching(c.ready).getOrDefault(false) }
        idle()
    }

    /** The system's Back, sent to the window on top. */
    private fun back() {
        rule.runOnUiThread {
            val dialog = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing } as? ComponentDialog
            (dialog?.onBackPressedDispatcher ?: rule.activity.onBackPressedDispatcher).onBackPressed()
        }
        idle()
    }

    private fun arrow() {
        val names = listOf(R.string.common_close, R.string.common_back, R.string.common_cancel).map(::text)
        val name = names.first { rule.onAllNodes(hasContentDescription(it) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        idle()
    }

    private fun asked() = rule.onAllNodes(hasTestTag("decision_keep")).fetchSemanticsNodes().isNotEmpty()
    private fun choose(tag: String) { rule.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); idle() }

    @Test fun nothingChangedLeavesWithoutAQuestion() {
        open()
        // The organiser is part of the Tools tab, not a window: with nothing to ask, Back is the tab's own.
        if (editor == "organise") arrow() else back()
        assertTrue("no question", !asked())
        assertEquals(1, left)
    }

    @Test fun backAndTheArrowAskTheSameAndKeepEditingKeepsEverything() {
        val case = open()
        case.change(); idle()
        back()
        assertTrue("Back asks", asked())
        assertTrue(rule.onAllNodes(hasText(text(R.string.doc_discard_edits_title))).fetchSemanticsNodes().isNotEmpty())
        assertTrue("the file is named", rule.onAllNodes(hasText("Report.pdf", substring = true)).fetchSemanticsNodes().isNotEmpty())
        rule.waitUntil("Save is offered", 30_000) { rule.onAllNodes(hasTestTag("decision_save")).fetchSemanticsNodes().isNotEmpty() }
        choose("decision_keep")
        assertTrue(!asked())
        assertEquals(0, left)
        // Still changed, so the arrow asks too; Leave then leaves.
        arrow()
        assertTrue("the arrow asks", asked())
        choose("decision_discard")
        assertEquals(1, left)
        assertEquals(0, saved)
    }

    @Test fun saveSavesAndDoesNotLeaveOnItsOwn() {
        val case = open()
        case.change(); idle()
        back()
        // An editor still reading its file offers Save as soon as it can.
        rule.waitUntil(30_000) { rule.onAllNodes(hasTestTag("decision_save")).fetchSemanticsNodes().isNotEmpty() }
        choose("decision_save")
        assertTrue(!asked())
        assertEquals("the editor closes only once the save has finished", 0, left)
        assertEquals(if (case.stepAfterSave) 0 else 1, saved)
    }

    @Test fun takingTheChangeBackAsksNothing() {
        val case = open()
        val undo = case.undo ?: return
        case.change(); idle()
        undo(); idle()
        arrow()
        assertTrue("no question", !asked())
        assertEquals(1, left)
    }
}
