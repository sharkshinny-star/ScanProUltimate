package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.document.PdfSettingsContent
import com.example.scanpro.feature.idshare.IdPreviewContent
import com.example.scanpro.feature.idshare.IdPreviewState
import com.example.scanpro.feature.settings.AppearancePage
import com.example.scanpro.feature.settings.BackupPage
import com.example.scanpro.feature.settings.NotificationSettings
import com.example.scanpro.feature.settings.ScanningPage
import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.convert.ExtractImagesPage
import com.example.scanpro.feature.tools.convert.ImagesToPdfDialog
import com.example.scanpro.feature.tools.convert.OfficeToPdfPage
import com.example.scanpro.feature.tools.convert.PdfAExportPage
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.convert.RepairPage
import com.example.scanpro.feature.tools.convert.SanitisePdfContent
import com.example.scanpro.feature.tools.convert.SanitiseScan
import com.example.scanpro.feature.tools.convert.TranslatePdfPage
import com.example.scanpro.feature.tools.edit.FlattenPage
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.OcrScriptDialogContent
import com.example.scanpro.feature.tools.edit.PdfToTextDialog
import com.example.scanpro.feature.tools.edit.RecolourPdfPage
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.image.AddImagePageContent
import com.example.scanpro.feature.tools.image.CompressImageDialog
import com.example.scanpro.feature.tools.image.ConvertImageDialog
import com.example.scanpro.feature.tools.image.EnhanceImagePage
import com.example.scanpro.feature.tools.image.PassportPhotosPage
import com.example.scanpro.feature.tools.image.ImageToTextPage
import com.example.scanpro.feature.tools.image.ResizeImageDialog
import com.example.scanpro.feature.tools.pages.BlankPagesDialog
import com.example.scanpro.feature.tools.pages.InsertPagesDialog
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.NupDialog
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.feature.tools.pages.ResultPreviewScreen
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.redact.CropPdfDialog
import com.example.scanpro.feature.tools.redact.RedactDialog
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.model.AccentPalette
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ReviewMode
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File

/** The files a page under test works on, and the taps that bring it into its other states. */
internal class ToolScreenFixture(val rule: ComposeTestRule) {
    val app: Application = ApplicationProvider.getApplicationContext()
    val page: Bitmap by lazy { Bitmap.createBitmap(300, 424, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) } }
    val cards by lazy { List(2) { Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).asImageBitmap() } }
    val idState = IdPreviewState()
    val picture by lazy { image("Garden", 900, 1200) }
    val wide by lazy { image("Beach", 1600, 900) }
    val pdf by lazy { document("Lease", 3) }
    val pdf2 by lazy { document("Annex", 2) }
    val office: Uri by lazy { Uri.fromFile(File(app.cacheDir, "Minutes.txt").apply { writeText("Minutes of the meeting\n\nPresent: all.") }) }

    private fun image(name: String, w: Int, h: Int): Uri {
        val file = File(app.cacheDir, "$name.jpg")
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(90, 140, 110)) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun document(name: String, pages: Int): Uri {
        val file = File(app.cacheDir, "$name.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return Uri.fromFile(file)
    }

    fun has(label: Int) = rule.onAllNodes(hasText(app.getString(label), substring = true, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty()

    fun tap(label: Int) {
        val node = rule.onAllNodes(hasText(app.getString(label)) and hasClickAction()).onLast()
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }

    fun tapTag(tag: String) {
        val node = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }
}

/** A page to check: what must be on screen before it is looked at, and further states to check one after the other. */
internal class ToolScreen(val ready: Int? = null, val steps: List<ToolScreenFixture.() -> Unit> = emptyList(), val content: @Composable ToolScreenFixture.() -> Unit)

/**
 * Every tool page and options page with choices, for the layout tests ([ToolPagesLayoutSweepTest]). A new page with
 * choices belongs here.
 */
internal val TOOL_SCREENS: Map<String, ToolScreen> = linkedMapOf(
    "imagesToPdf" to ToolScreen(R.string.tools_img2pdf_page_size) { ImagesToPdfDialog(listOf(picture, wide), onDismiss = {}, onConfirm = { _, _, _ -> }) },
    "compress" to ToolScreen(R.string.tools_compress_preset_custom, listOf { tap(R.string.tools_compress_preset_custom) }) {
        CompressPdfDialog(app, pdf, onDismiss = {}, onConfirm = { _, _ -> })
    },
    "pageNumbers" to ToolScreen(R.string.pages_numbers_edge_top) { PageNumbersPdfDialog(pdf, onDismiss = {}, onConfirm = {}) },
    "nup" to ToolScreen(R.string.pages_nup_custom, listOf { tap(R.string.pages_nup_custom) }) { NupDialog(pdf, onDismiss = {}, onConfirm = {}) },
    "split" to ToolScreen(R.string.pages_split_how, SplitMode.entries.map { mode -> { tap(mode.labelRes) } }) { SplitDialog(pdf, onDismiss = {}, onConfirm = { _, _, _, _, _ -> }) },
    "crop" to ToolScreen(R.string.edit_crop_mode_manual, listOf({ tap(R.string.edit_crop_mode_manual); rule.waitUntil(10_000) { has(R.string.edit_crop_shape) } }, { tap(R.string.data_page_size_a4) }, { tap(R.string.edit_crop_scope_page) })) {
        CropPdfDialog(pdf, onDismiss = {}, onConfirm = {}, onConfirmPlan = {})
    },
    "headerFooter" to ToolScreen { HeaderFooterDialog(pdf, onDismiss = {}, onConfirm = {}) },
    "watermark" to ToolScreen(R.string.stamp_mode_every_page) { WatermarkEditor(pdf, onDismiss = {}, onConfirm = {}, onSwitchMode = {}) },
    "stampOnPage" to ToolScreen(R.string.stamp_mode_every_page) {
        AddImagePageContent(pdf, PdfFacts(3, 1_000, page, 595, 842), onDismiss = {}, onConfirm = {}, onSwitchMode = {})
    },
    "insertPages" to ToolScreen(R.string.tools_insert_which_pages, listOf({ tap(R.string.tools_insert_page_range) }, { tap(R.string.tools_insert_after_page) })) {
        InsertPagesDialog(pdf, 3, { "Lease.pdf" }, onDismiss = {}, onConfirm = {})
    },
    "merge" to ToolScreen { MergeEditor(listOf(pdf, pdf2), { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = { _, _ -> }) },
    "batch" to ToolScreen(null, listOf({ tap(R.string.tools_batch_chain_shrink) })) { BatchDialog(listOf("Invoice March", "Receipt"), onDismiss = {}, onConfirm = { _, _ -> }, onAddFiles = {}) },
    "pdfToImages" to ToolScreen { PdfToImagesDialog(pdf, onDismiss = {}, onConfirm = { _, _, _ -> }) },
    "pdfToText" to ToolScreen(R.string.tools_pdf2text_word, listOf { tap(R.string.tools_pdf2text_plain) }) { PdfToTextDialog(pdf, onDismiss = {}, onConfirm = { _, _, _, _ -> }) },
    "pdfToExcel" to ToolScreen(R.string.tools_pdf2text_word) { PdfToTextDialog(pdf, onDismiss = {}, onConfirm = { _, _, _, _ -> }, initialFormat = TextExportFormat.EXCEL) },
    "searchable" to ToolScreen { OcrScriptDialogContent(pdf, onDismiss = {}, onConfirm = { _, _ -> }, reader = { _, _ -> emptyList() }, pageBitmap = page) },
    "officeToPdf" to ToolScreen { OfficeToPdfPage(office, onDismiss = {}, onConfirm = { _, _ -> }) },
    "extractImages" to ToolScreen { ExtractImagesPage(pdf, onDismiss = {}, onConfirm = {}, onConfirmChosen = { _, _ -> }) },
    "repair" to ToolScreen { RepairPage(pdf, onDismiss = {}, onConfirm = {}) },
    "pdfa" to ToolScreen { PdfAExportPage("Lease agreement.pdf", onDismiss = {}, onConfirm = {}) },
    "sanitise" to ToolScreen {
        SanitisePdfContent(
            pdf, SanitiseScan.Found(PdfSanitiseTools.Findings(mapOf(PdfSanitiseTools.Category.METADATA to 4, PdfSanitiseTools.Category.LINKS to 2), 0, 1)),
            onDismiss = {}, onConfirm = {}
        )
    },
    "translate" to ToolScreen { TranslatePdfPage(pdf, onDismiss = {}, onTranslate = { _, _, _ -> }) },
    "compare" to ToolScreen { ComparePdfsPage(listOf(pdf, pdf2), { "Lease" }, onPick = {}, onSwap = {}, onDismiss = {}, onConfirm = { _, _, _ -> }) },
    "greyscale" to ToolScreen { RecolourPdfPage(pdf, invert = false, onDismiss = {}, onConfirm = {}) },
    "flatten" to ToolScreen { FlattenPage(pdf, onDismiss = {}, onConfirm = {}) },
    "blankPages" to ToolScreen { BlankPagesDialog(BlankPagesFound(pdf, 3, listOf(0, 2)), onDismiss = {}, onRemove = {}) },
    "redact" to ToolScreen { RedactDialog(pdf, onDismiss = {}, onConfirm = { _, _, _, _ -> }) },
    "protect" to ToolScreen { PasswordDialog(isProtect = true, onDismiss = {}, onConfirmProtect = {}, onConfirm = {}) },
    "unlock" to ToolScreen { PasswordDialog(isProtect = false, onDismiss = {}, onConfirm = {}) },
    "compressImage" to ToolScreen { CompressImageDialog(app, picture, onDismiss = {}, onCrop = {}, onConfirm = {}) },
    "convertImage" to ToolScreen { ConvertImageDialog(listOf(picture), onDismiss = {}, onCropImage = {}, onConfirm = { _, _ -> }, onConvertToPdf = {}, onAddImages = {}) },
    "resizeImage" to ToolScreen { ResizeImageDialog(app, picture, onDismiss = {}, onCrop = {}, onConfirm = {}) },
    "enhanceImage" to ToolScreen { EnhanceImagePage(app, picture, onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) },
    "passportPhotos" to ToolScreen { PassportPhotosPage(app, picture, onDismiss = {}, onConfirm = {}, lookFn = { b, _, _, _ -> b.copy(Bitmap.Config.ARGB_8888, true) }) },
    "imageToText" to ToolScreen { ImageToTextPage(app, picture, onDismiss = {}, onConfirm = {}) },
    "organiseReview" to ToolScreen {
        ResultPreviewScreen(
            title = app.getString(R.string.tools_card_stamp_watermark), pageCount = 3, render = { _, w -> Bitmap.createBitmap(w, w * 4 / 3, Bitmap.Config.ARGB_8888) },
            confirmLabel = app.getString(R.string.review_save_button), onConfirm = {}, onBack = {},
            originalRender = { _, w -> Bitmap.createBitmap(w, w * 4 / 3, Bitmap.Config.ARGB_8888) }
        )
    },
    "saveSheet" to ToolScreen(R.string.save_sheet_title) {
        SaveSheetContent(family = "sweep", suggestedName = "Lease", canReplace = true, onSave = {}, folders = listOf("Receipts", "Work"), initialFolder = "Work", formOptions = true)
    },
    "pdfSettings" to ToolScreen(R.string.doc_page_size) { PdfSettingsContent(PdfQuality.BALANCED, PdfPageSize.A4, ScanMode.DOCUMENT, true, false, false, {}, {}, {}, {}, {}, {}) },
    "idPreview" to ToolScreen(R.string.id_preview_size) { IdPreviewContent(cards, idState, true, app.getString(R.string.id_preview_share), {}, {}) },
    "settingsAppearance" to ToolScreen { SettingsFrame { AppearancePage(ThemeMode.LIGHT, {}, AccentPalette.entries.first(), {}, false, {}, true, {}) } },
    "settingsBackup" to ToolScreen {
        SettingsFrame {
            BackupPage(
                busy = false, lastBackupAt = 0L, documentCount = 3, snackbarHostState = SnackbarHostState(), onBackupAll = { _, _ -> },
                onRestoreBackup = { _, _ -> }, onRecoverLibrary = {}, unfinishedImports = null, onDeleteUnfinishedImports = {}, notifications = NotificationSettings(canPost = true)
            )
        }
    },
    "settingsScanning" to ToolScreen(R.string.settings_pdf_quality_title, listOf { tap(R.string.settings_pdf_quality_title) }) {
        SettingsFrame {
            ScanningPage(
                defaultScanMode = "DOCUMENT", onDefaultScanModeChange = {}, defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                reviewMode = ReviewMode.WHEN_NEEDED, onReviewModeChange = {}, pdfQuality = PdfQuality.BALANCED, onPdfQualityChange = {},
                autoTitle = true, onAutoTitleChange = {}, namePattern = "", onNamePatternChange = {}, defaultOcrScript = OcrScript.LATIN, onDefaultOcrScriptChange = {}
            )
        }
    }
)

/** Stands for the settings screen's own scrolling page. */
@Composable
private fun SettingsFrame(content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.moreBelowFade(scroll, androidx.compose.ui.graphics.Color.White).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
}
