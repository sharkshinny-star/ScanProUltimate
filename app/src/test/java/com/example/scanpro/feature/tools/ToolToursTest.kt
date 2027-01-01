package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.CoachChecks
import com.example.scanpro.core.ui.CoachHost
import com.example.scanpro.core.ui.ScreenSetup
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditModeBar
import com.example.scanpro.feature.tools.edit.EditSignDraft
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.SignModePage
import com.example.scanpro.feature.tools.edit.SignPageSource
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.edit.doc.DocEditScreen
import com.example.scanpro.feature.tools.edit.doc.DocEditTestKit
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.image.EnhanceImagePage
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.pages.BlankPagesDialog
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.redact.CropPdfDialog
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.tools.redact.RedactDialog
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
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
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Opens every tool's real screen with its first-visit tour and walks through it: each card must sit against the button it
 * talks about, wholly on the screen, with nothing covered. The owner's picture had a card that pointed at nothing; a tour
 * whose target is missing, cut off or moved fails here. New tours are covered as soon as they are in [TOOL_TOURS].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class ToolToursTest(private val id: String, private val size: String, private val fontScale: Float, private val language: String) {
    @get:Rule(order = 0) val screen = ScreenSetup("$language-$size-xhdpi", fontScale)
    @get:Rule(order = 1) val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val coach = CoachChecks(rule)
    private val room = StorageSpace.availableBytes
    private val closers = mutableListOf<() -> Unit>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 } // Robolectric says the phone is full
        FakePdfRenderer.reset(PAGES)
        FirstRunHints.reset(context)
        context.getSharedPreferences(TOOL_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() {
        closers.forEach { it() }
        StorageSpace.availableBytes = room
        ShadowLooper.idleMainLooper()
    }

    private fun pdf(name: String = "tour"): Uri {
        val file = File(context.cacheDir, "${name}_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(PAGES) { n ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { s ->
                    s.beginText(); s.setFont(PDType1Font.HELVETICA, 14f); s.newLineAtOffset(72f, 700f)
                    s.showText("Page ${n + 1}. Write to sample@example.com today."); s.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun picture(width: Int = 300, height: Int = 400): Uri {
        val file = File(context.cacheDir, "tour_${System.nanoTime()}.jpg")
        file.outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun white(width: Int) = Bitmap.createBitmap(width.coerceAtLeast(1), (width * 842f / 595f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    private val whitePages = AnnotatePageImages { _, width -> white(width) }

    private fun ui(content: @Composable () -> Unit): @Composable () -> Unit = content

    /** The tool's own screen, as the app shows it right after a file was picked. */
    private fun screenOf(id: String): @Composable () -> Unit = when (id) {
        "img2pdf" -> { val pictures = List(3) { picture() }; ui { ImagesToPdfEditor(pictures, { "Photo" }, onDismiss = {}, onConfirm = {}, onScan = {}) } }
        "merge" -> { val files = List(3) { pdf("file$it") }; ui { MergeEditor(files, { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> }) } }
        "split" -> { val f = pdf(); ui { SplitDialog(f, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) } }
        "organize", "rotate", "extract", "delete_pages" -> {
            val f = pdf()
            ui { PdfPageOrganizerSheet(f, if (id == "delete_pages") "delete" else id, onClose = {}, onApply = { _, _, _ -> }, onInsertPages = {}) }
        }
        "compress" -> {
            val f = pdf()
            ui {
                CompositionLocalProvider(LocalToolOutputName provides ToolOutputNamePreview("Invoice compressed.pdf") {}) {
                    CompressPdfDialog(context, f, onDismiss = {}, onConfirm = { _, _ -> })
                }
            }
        }
        "edit_pdf" -> {
            val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }
            val host = EditHost(
                bar = { undo -> EditModeBar(EditMode.EDIT_TEXT, {}, undo.canUndo, undo.canRedo, undo.undo, undo.redo, canSave = false, onSave = {}, lead = undo.lead) },
                onClose = {}
            )
            ui { DocEditScreen(Uri.parse("file:///a.pdf"), vm, host, onMoveLine = {}, source = DocEditTestKit.FakePages()) }
        }
        "annotate" -> {
            val vm = AnnotatePdfViewModel(context, SavedStateHandle()).also { it.open(pdf()); closers += it::close }
            ui { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages) }
        }
        "sign" -> {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { s -> closers += { s.cancel() } }
            val stamps = File(context.cacheDir, "tour_stamps_${System.nanoTime()}")
            val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
            val pages = SignPageSource(PAGES, render = { _, w -> white(w) }, aspect = { 842f / 595f })
            ui { SignModePage(Uri.parse("file:///none.pdf"), draft, 0, onClose = {}, host = EditHost(bar = {}, onClose = {}), pages = pages) }
        }
        "stamp_watermark" -> { val f = pdf(); ui { WatermarkEditor(f, onDismiss = {}, onConfirm = {}) } }
        "page_numbers" -> { val f = pdf(); ui { PageNumbersPdfDialog(f, onDismiss = {}, onConfirm = {}) } }
        "header_footer" -> { val f = pdf(); ui { HeaderFooterDialog(f, onDismiss = {}, onConfirm = {}) } }
        "redact" -> { val f = pdf(); ui { RedactDialog(f, onDismiss = {}, onConfirm = { _, _, _, _ -> }) } }
        "redact_box" -> { val f = pdf(); ui { RedactBoxesEditor(f, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages, imagePageCount = PAGES) } }
        "crop_pdf" -> { val f = pdf(); ui { CropPdfDialog(f, onDismiss = {}, onConfirm = {}, onConfirmPlan = {}) } }
        "fill_scan" -> {
            val vm = FillScanViewModel(context, SavedStateHandle()).also { it.open(pdf()); closers += it::close }
            ui { FillScanEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = whitePages) }
        }
        "pdf2img" -> { val f = pdf(); ui { PdfToImagesDialog(f, onDismiss = {}, onConfirm = { _, _, _ -> }) } }
        "compare" -> { val a = pdf("a"); val b = pdf("b"); ui { ComparePdfsPage(listOf(a, b), { it.lastPathSegment.orEmpty() }, onPick = {}, onSwap = {}, onDismiss = {}, onConfirm = { _, _, _ -> }) } }
        "batch" -> { ui { BatchDialog(listOf("Invoice March", "Invoice April", "Receipt"), onDismiss = {}, onConfirm = { _, _ -> }, onAddFiles = {}) } }
        "blank_pages" -> { val f = pdf(); ui { BlankPagesDialog(BlankPagesFound(f, PAGES, listOf(1, 3)), onDismiss = {}, onRemove = {}) } }
        "protect" -> { ui { PasswordDialog(isProtect = true, onDismiss = {}, onConfirmProtect = {}, onConfirm = {}) } }
        "enhance_img" -> { val p = picture(); ui { EnhanceImagePage(context, p, onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) } }
        "pdf_info" -> {
            val fields = listOf(
                MetaField("file.name", MetaGroup.FILE, "Name", "report.pdf"),
                MetaField("pdf.author", MetaGroup.DOCUMENT, "Author", "Sample Name", editable = true, sensitivity = Sensitivity.PERSONAL, source = "PDF")
            )
            val meta = FileMetadata("report.pdf", DetectedFormat(FileFamily.PDF, "PDF", "pdf", "application/pdf"), 1000, fields, MetadataAbilities(canEdit = true, canRemovePersonal = true, canRemoveAll = true))
            val f = pdf()
            ui { FileInfoScreen(FileInfoSession(f, meta), onDismiss = {}, onSave = {}, onExport = {}) }
        }
        else -> error("ToolToursTest does not know how to open $id: add its screen here")
    }

    private fun unseen() = FirstRunHints.isUnseen(context, FirstRunHints.tourKey(id))

    @Test fun everyCardPointsAtItsRealButton() {
        val steps = TOOL_TOURS.getValue(id).filter { PAGES_ON_SCREEN in it.items }
        assertTrue("$id: at most three cards", steps.size <= 3)
        val content = screenOf(id)
        rule.setContent { CoachHost { ScanProTheme { content() } } }
        val began = runCatching { rule.waitUntil(10_000) { coach.cardShown } }.isSuccess
        if (!began && fontScale > 1f && id in NO_ROOM_WITH_LARGE_TEXT) {
            assertTrue("$id: a tour that showed nothing is not seen", unseen())
            return
        }
        assertTrue("$id: no card. ${if (began) "" else coach.explain()}", began)
        val shown = mutableListOf<Int>()
        while (coach.overlayShown) {
            rule.waitForIdle()
            val words = coach.words()
            val at = steps.indexOfFirst { context.getString(it.title) == words[0] && context.getString(it.body) == words[1] }
            assertTrue("$id: unknown card $words", at >= 0 && at > (shown.lastOrNull() ?: -1))
            coach.assertPointsAt(steps[at].other?.takeIf { coach.lights(it) } ?: steps[at].target)
            coach.picture("${id}_${at + 1}_${size}_${fontScale}_$language")
            shown += at
            assertTrue("$id is not seen before its end", unseen())
            coach.next()
            rule.waitUntil(10_000) { !coach.overlayShown || (coach.cardShown && coach.words() != words) }
        }
        // At normal text size every card has room; at double size a card with no room is left out, never drawn badly.
        if (fontScale == 1f) assertEquals("$id: every card is shown", steps.indices.toList(), shown)
        assertFalse(unseen())
    }

    companion object {
        private const val PAGES = 6

        /** The one button is itself about half a small screen high at double text size: the tour then stays away rather than cut its words. */
        private val NO_ROOM_WITH_LARGE_TEXT = setOf("protect", "redact")
        private const val PAGES_ON_SCREEN = 3

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} text {2} {3}")
        fun tours(): List<Array<Any>> = TOOL_TOURS.keys.flatMap { id ->
            listOf(
                arrayOf<Any>(id, "w360dp-h640dp", 1f, "en"),
                arrayOf<Any>(id, "w360dp-h640dp", 2f, "ta"),
                arrayOf<Any>(id, "w412dp-h915dp", 1f, "ta")
            )
        }
    }
}
