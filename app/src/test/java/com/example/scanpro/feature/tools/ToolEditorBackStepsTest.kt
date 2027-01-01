package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.ui.pressSystemBack
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.convert.FILE_INFO_STAGE_PERSONAL_TAG
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.edit.ANNOTATE_COLOURS
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditToolBar
import com.example.scanpro.feature.tools.edit.EditPdfTextEditor
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.EditSignDraft
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.SignModePage
import com.example.scanpro.feature.tools.edit.SignPageSource
import com.example.scanpro.feature.tools.edit.doc.DocEditScreen
import com.example.scanpro.feature.tools.edit.doc.DocEditTestKit
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.redact.ManualCropSection
import com.example.scanpro.imaging.CropPlan
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.metadata.DetectedFormat
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileMetadata
import com.example.scanpro.imaging.metadata.MetaField
import com.example.scanpro.imaging.metadata.MetaGroup
import com.example.scanpro.imaging.metadata.MetadataAbilities
import com.example.scanpro.imaging.metadata.Sensitivity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Back is one step in every tool's editor: out of what is open or selected inside it, then the question about unsaved
 * work, and only then out of the tool. The system Back goes to the window on top, as on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ToolEditorBackStepsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ending = ArrayList<() -> Unit>()
    private var left = 0

    @Before fun setUp() = PDFBoxResourceLoader.init(context)
    @After fun tearDown() { ending.forEach { it() }; scope.cancel() }

    private fun text(@StringRes id: Int) = context.getString(id)
    private fun back() { rule.runOnUiThread { pressSystemBack(rule.activity) }; rule.waitForIdle() }
    private fun arrow(@StringRes label: Int = R.string.common_close) {
        rule.onNode(hasContentDescription(text(label)) and hasClickAction()).performClick(); rule.waitForIdle()
    }
    private fun asking() = rule.onAllNodes(hasText(text(R.string.decision_discard_changes))).fetchSemanticsNodes().isNotEmpty()
    private fun show(content: @Composable () -> Unit) { rule.setContent { MaterialTheme { content() } }; rule.waitForIdle() }

    private fun pdf(pages: Int = 2): Uri = File(context.cacheDir, "steps_${System.nanoTime()}.pdf").let { file ->
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        Uri.fromFile(file)
    }

    private val white = AnnotatePageImages { _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    @Test fun editTextLeavesTheTypingThenAsksTheEditorToClose() {
        val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }
        val before = DocEditTestKit.closes
        show { DocEditScreen(Uri.parse("file:///a.pdf"), vm, DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages()) }
        rule.onNodeWithTag("doc_page_0").performTouch(73f, 107f)
        rule.waitForIdle()
        assertTrue("typing", vm.focus != null)
        back()
        assertNull(vm.focus)
        assertEquals(before, DocEditTestKit.closes)
        // Nothing left inside: Back is the editor's own, not the Tools tab's (which went Home).
        back()
        assertEquals(before + 1, DocEditTestKit.closes)
        arrow(R.string.common_back)
        assertEquals(before + 2, DocEditTestKit.closes)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performTouch(xPt: Float, yPt: Float) {
        val scale = 411f * rule.density.density / 595f
        performTouchInput { click(Offset(xPt * scale, yPt * scale)) }
    }

    @Test fun addTextStopsWaitingForItsTapBeforeItLeaves() {
        var stopped = 0
        val host = EditHost(bar = {}, onClose = { left++ }, onStopAdding = { stopped++ })
        val changes = EditPdfTextViewModel(SavedStateHandle())
        show {
            EditPdfTextEditor(pdf(), "Letter", onDismiss = {}, onSave = { _, _ -> }, changes = changes, host = host, startAdding = true)
        }
        back()
        assertEquals("Back goes to Edit text, as its chip does", 1, stopped)
        assertEquals(0, left)
    }

    @Test fun markUpLetsGoOfTheSelectedMarkThenAsks() {
        val vm = AnnotatePdfViewModel(context, SavedStateHandle()).also { m -> ending += { m.close() } }
        vm.open(pdf())
        show { AnnotatePdfEditor(vm, onDismiss = { left++ }, onConfirm = { _, _ -> }, images = white) }
        rule.waitUntil(60_000) { vm.state.value.pageSizes.isNotEmpty() }
        vm.add(PageAnnotation(0, Kind.RECTANGLE, ANNOTATE_COLOURS[0], 2f, listOf(0.2f, 0.4f, 0.6f, 0.6f)))
        vm.tap(0.2f, 0.5f)
        rule.waitForIdle()
        assertTrue(vm.state.value.selectedAnnotation != null)
        back()
        assertNull(vm.state.value.selectedAnnotation)
        assertFalse(asking())
        back()
        assertTrue(asking())
        assertEquals(0, left)
    }

    @Test fun fillScanLetsGoOfTheSelectedStampThenAsks() {
        val vm = FillScanViewModel(context, SavedStateHandle()).also { m -> ending += { m.close() } }
        vm.open(pdf())
        show { FillScanEditor(vm, onDismiss = { left++ }, onConfirm = { _, _ -> }, images = white) }
        rule.waitUntil(60_000) { vm.state.value.pageSizes.isNotEmpty() && vm.state.value.fields[0] != null }
        rule.waitForIdle()
        rule.onNodeWithTag("fill_scan_stamp_cross").performScrollTo().performClick()
        rule.onNodeWithTag("fill_scan_page").performTouchInput { click(center) }
        rule.waitForIdle()
        assertTrue("a stamp is selected", vm.state.value.entries.getOrNull(vm.state.value.selected)?.isStamp == true)
        back()
        assertEquals(-1, vm.state.value.selected)
        assertEquals(1, vm.state.value.entries.size)
        assertEquals(0, left)
        back()
        assertEquals("asked, not left", 0, left)
        assertEquals(1, vm.state.value.entries.size)
    }

    @Test fun signLetsGoOfTheSelectedStampThenLeaves() {
        val stamps = File(context.cacheDir, "steps_stamps_${System.nanoTime()}")
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
        draft.addDate()
        val until = System.currentTimeMillis() + 30_000
        while (draft.state.value.armed == null) { check(System.currentTimeMillis() < until); ShadowLooper.idleMainLooper(); Thread.sleep(15) }
        draft.place(0, 0.62f, 0.5f, 842f / 595f)
        val page = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        // The arrow is in the shared bar, which the Edit PDF screen draws.
        val host = EditHost(bar = { undo -> EditToolBar("Sign", undo.lead!!, undo.canUndo, undo.canRedo, {}, {}) }, onClose = {})
        show { SignModePage(pdf(), draft, 0, onClose = { left++ }, host = host, pages = SignPageSource(1, render = { _, _ -> page })) }
        assertTrue("selected", draft.state.value.selected >= 0)
        back()
        assertEquals(-1, draft.state.value.selected)
        assertEquals(0, left)
        arrow(R.string.common_back)
        assertEquals(1, left)
    }

    @Test fun mergeFoldsAnOpenFileThenLeaves() {
        val files = listOf(pdf(3), pdf(2))
        show { MergeEditor(files, displayName = { it.lastPathSegment.orEmpty() }, onDismiss = { left++ }, onConfirm = { _, _ -> }) }
        val choose = SemanticsMatcher("opens the file's pages") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.tools_merge_choose_pages)
        }
        rule.onAllNodes(choose).onFirst().performClick()
        rule.waitForIdle()
        back()
        assertEquals("Back folds the pages first", 0, left)
        assertFalse(asking())
        back()
        assertEquals(1, left)
    }

    @Test fun cropGoesFromThePreviewToTheFrame() {
        var gone = 0
        show {
            androidx.activity.compose.BackHandler { gone++ }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ManualCropSection(pdf(), 1, CropPlan(), onPlanChange = {}, allPages = true, onAllPagesChange = {}, pageIndex = 0, onPageChange = {})
            }
        }
        rule.onNode(hasText(text(R.string.edit_crop_preview)) and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle()
        back()
        assertEquals(0, gone)
        rule.onNode(hasText(text(R.string.edit_crop_adjust)) and hasClickAction()).assertIsSelected()
        back()
        assertEquals(1, gone)
    }

    @Test fun batchAsksBeforeUnsavedStepsAreLost() {
        context.getSharedPreferences("batch_chains", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        show { BatchDialog(listOf("Invoice"), onDismiss = { left++ }, onConfirm = { _, _ -> }) }
        back()
        assertEquals("nothing to lose", 1, left)
        rule.onNode(hasText("Shrink and number pages") and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle()
        back()
        assertTrue(asking())
        assertEquals(1, left)
    }

    @Test fun addImageAsksBeforeTheUsersOwnStampIsLost() {
        val page = Bitmap.createBitmap(600, 848, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        show { AddImagePageContent(Uri.parse("file:///nowhere/invoice.pdf"), PdfFacts(3, 120_000, page, 595, 842), onDismiss = { left++ }, onConfirm = {}) }
        back()
        assertEquals("nothing to lose", 1, left)
        rule.onNode(hasText("Your own") and hasClickAction()).performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("CHECKED")
        rule.waitForIdle()
        back()
        assertTrue(asking())
        assertEquals(1, left)
    }

    @Test fun fileInfoClearsItsSearchThenAsksAboutChanges() {
        val fields = listOf(
            MetaField("file.name", MetaGroup.FILE, "Name", "report.pdf"),
            MetaField("pdf.author", MetaGroup.DOCUMENT, "Author", "J. Smith", editable = true, sensitivity = Sensitivity.PERSONAL, source = "PDF")
        )
        val meta = FileMetadata(
            "report.pdf", DetectedFormat(FileFamily.PDF, "PDF", "pdf", "application/pdf"), 1000, fields,
            MetadataAbilities(canEdit = true, canRemovePersonal = true, canRemoveAll = true)
        )
        show { FileInfoScreen(FileInfoSession(Uri.parse("file:///report.pdf"), meta), onDismiss = { left++ }, onSave = {}, onExport = {}) }
        rule.onNodeWithTag(FILE_INFO_STAGE_PERSONAL_TAG).performScrollTo().performClick()
        val search = rule.onAllNodes(hasSetTextAction() and hasText(text(R.string.meta_search_hint))).onFirst()
        search.performScrollTo().performTextInput("zzz")
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodes(hasSetTextAction() and hasText("zzz")).fetchSemanticsNodes().size)
        back()
        assertEquals("the search is cleared", 0, rule.onAllNodes(hasSetTextAction() and hasText("zzz")).fetchSemanticsNodes().size)
        assertFalse(asking())
        back()
        assertTrue("the staged changes are asked about", asking())
        assertEquals(0, left)
    }
}
