package com.example.scanpro.feature.tools

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.scanpro.imaging.TextExportFormat

/**
 * The UI state of [PdfToolsScreen] (C3): which tool is chosen, for which file, and which of its pages or dialogs is open.
 * Plain state with small transitions and no side effects: view-model calls, pickers and launchers stay in the screen.
 *
 * Everything here was a `rememberSaveable` in the screen before and is saved by [Saver] the same way (rotation and the
 * app being ended by the system), field for field; nothing that was not saved before is saved now.
 */
internal class PdfToolsUiState {
    // Which tool, for which file.
    var selectedTool by mutableStateOf<String?>(null)
    var pendingUri by mutableStateOf<Uri?>(null)
    /** Convert image: the pictures picked (or the one sent from a result). */
    var pendingImageUris by mutableStateOf<List<Uri>?>(null)
    /** Office to PDF, Extract images and Repair open their own pages first (F211), so the result is known before running. */
    var officeUri by mutableStateOf<Uri?>(null)
    /** Straighten pages (N9): the PDF being measured; the choices live in the editor. */
    var straightenUri by mutableStateOf<Uri?>(null)
    /**
     * E11: "Same settings on another PDF" was chosen for this tool: the next file picked for it runs straight away with
     * the remembered choices instead of opening the options page.
     */
    var repeatPending by mutableStateOf<String?>(null)
    /** The first time a tile is tapped (F146) its introduction comes before the picker; marked as seen on every way out. */
    var introToolId by mutableStateOf<String?>(null)
    /** A tile that stands for several tools: its chooser is open. */
    var chooserTileId by mutableStateOf<String?>(null)

    // The options page or dialog of the chosen tool.
    var showOcrDialog by mutableStateOf(false)
    var showCompressDialog by mutableStateOf(false)
    var showCompressImageDialog by mutableStateOf(false)
    var showConvertImageDialog by mutableStateOf(false)
    var showResizeImageDialog by mutableStateOf(false)
    var showEnhanceImagePage by mutableStateOf(false)
    var showImageToTextPage by mutableStateOf(false)
    var showPdfToImagesDialog by mutableStateOf(false)
    var showExtractImagesPage by mutableStateOf(false)
    var showRepairPage by mutableStateOf(false)
    var showPasswordDialog by mutableStateOf(false)
    var showSplitDialog by mutableStateOf(false)
    var showOrganizerSheet by mutableStateOf(false)
    /** Arrange, Rotate or Extract: one Organise screen, switched at its top. */
    var organizerMode by mutableStateOf("organize")
    var showWatermarkDialog by mutableStateOf(false)
    var showPageNumbersDialog by mutableStateOf(false)
    var showGreyscaleDialog by mutableStateOf(false)
    var showInvertDialog by mutableStateOf(false)
    var showFlattenDialog by mutableStateOf(false)
    var showCropPdfDialog by mutableStateOf(false)
    var showRedactDialog by mutableStateOf(false)
    var showNupDialog by mutableStateOf(false)
    var showPdfADialog by mutableStateOf(false)
    var showRedactBoxesEditor by mutableStateOf(false)
    var showHeaderFooterDialog by mutableStateOf(false)
    /** Remove hidden data (N7). */
    var showSanitisePage by mutableStateOf(false)
    var showPdfToTextDialog by mutableStateOf(false)
    /** The PDF to Excel tile opens the same dialog with Excel already chosen. */
    var pdfTextFormat by mutableStateOf(TextExportFormat.WORD)

    /** The organiser is drawn in the tab itself, so the landing's title and bottom bar make way while it is open. */
    val organiserOpen: Boolean get() = showOrganizerSheet && pendingUri != null && selectedTool != null

    /** [tool] is chosen for [uri]; its page is opened by [showOptionsFor] or by the screen. */
    fun select(tool: String, uri: Uri) {
        selectedTool = tool
        pendingUri = uri
    }

    /**
     * Opens [tool]'s own options page or dialog on [uri], for the tools that only need one. False for a tool whose
     * opening goes through a view model or a launcher (Sign, Fill form, Edit PDF ...): the screen opens those.
     */
    fun showOptionsFor(tool: String, uri: Uri): Boolean {
        when (tool) {
            "compress" -> showCompressDialog = true
            "pdf2img" -> showPdfToImagesDialog = true
            "protect" -> showPasswordDialog = true
            "repair" -> showRepairPage = true
            "split" -> showSplitDialog = true
            "organize", "extract", "rotate", DELETE_PAGES_ID -> { organizerMode = organiserModeFor(tool) ?: tool; showOrganizerSheet = true }
            "ocr" -> showOcrDialog = true
            "page_numbers" -> showPageNumbersDialog = true
            "watermark" -> showWatermarkDialog = true
            "compress_img" -> showCompressImageDialog = true
            "convert_img" -> {
                pendingImageUris = listOf(uri)
                showConvertImageDialog = true
            }
            "resize_img" -> showResizeImageDialog = true
            "enhance_img" -> showEnhanceImagePage = true
            "img2text" -> showImageToTextPage = true
            "pdf2text" -> { pdfTextFormat = TextExportFormat.WORD; showPdfToTextDialog = true }
            "pdf2excel" -> { pdfTextFormat = TextExportFormat.EXCEL; showPdfToTextDialog = true }
            "greyscale" -> showGreyscaleDialog = true
            "invert_pdf" -> showInvertDialog = true
            "flatten" -> showFlattenDialog = true
            "crop_pdf" -> showCropPdfDialog = true
            "redact" -> showRedactDialog = true
            "redact_box" -> showRedactBoxesEditor = true
            "straighten" -> straightenUri = uri
            "nup" -> showNupDialog = true
            "pdfa" -> showPdfADialog = true
            "header_footer" -> showHeaderFooterDialog = true
            "sanitise" -> showSanitisePage = true
            "extract_images" -> showExtractImagesPage = true
            else -> return false
        }
        return true
    }

    /** The password dialog for [tool] ("unlock" or "protect") on [uri]. */
    fun askPassword(uri: Uri, tool: String) {
        pendingUri = uri
        selectedTool = tool
        showPasswordDialog = true
    }

    companion object {
        /** Saves the same fields the screen's `rememberSaveable`s did; lists of files as strings, as before. */
        val Saver: Saver<PdfToolsUiState, Any> = mapSaver(
            save = { s ->
                mapOf(
                    "selectedTool" to s.selectedTool,
                    "pendingUri" to s.pendingUri,
                    "pendingImageUris" to saveUris(s.pendingImageUris),
                    "officeUri" to s.officeUri,
                    "straightenUri" to s.straightenUri,
                    "repeatPending" to s.repeatPending,
                    "introToolId" to s.introToolId,
                    "chooserTileId" to s.chooserTileId,
                    "showOcrDialog" to s.showOcrDialog,
                    "showCompressDialog" to s.showCompressDialog,
                    "showCompressImageDialog" to s.showCompressImageDialog,
                    "showConvertImageDialog" to s.showConvertImageDialog,
                    "showResizeImageDialog" to s.showResizeImageDialog,
                    "showEnhanceImagePage" to s.showEnhanceImagePage,
                    "showImageToTextPage" to s.showImageToTextPage,
                    "showPdfToImagesDialog" to s.showPdfToImagesDialog,
                    "showExtractImagesPage" to s.showExtractImagesPage,
                    "showRepairPage" to s.showRepairPage,
                    "showPasswordDialog" to s.showPasswordDialog,
                    "showSplitDialog" to s.showSplitDialog,
                    "showOrganizerSheet" to s.showOrganizerSheet,
                    "organizerMode" to s.organizerMode,
                    "showWatermarkDialog" to s.showWatermarkDialog,
                    "showPageNumbersDialog" to s.showPageNumbersDialog,
                    "showGreyscaleDialog" to s.showGreyscaleDialog,
                    "showInvertDialog" to s.showInvertDialog,
                    "showFlattenDialog" to s.showFlattenDialog,
                    "showCropPdfDialog" to s.showCropPdfDialog,
                    "showRedactDialog" to s.showRedactDialog,
                    "showNupDialog" to s.showNupDialog,
                    "showPdfADialog" to s.showPdfADialog,
                    "showRedactBoxesEditor" to s.showRedactBoxesEditor,
                    "showHeaderFooterDialog" to s.showHeaderFooterDialog,
                    "showSanitisePage" to s.showSanitisePage,
                    "showPdfToTextDialog" to s.showPdfToTextDialog,
                    "pdfTextFormat" to s.pdfTextFormat,
                )
            },
            restore = { m ->
                PdfToolsUiState().apply {
                    selectedTool = m["selectedTool"] as String?
                    pendingUri = m["pendingUri"] as Uri?
                    pendingImageUris = restoreUris(m["pendingImageUris"])
                    officeUri = m["officeUri"] as Uri?
                    straightenUri = m["straightenUri"] as Uri?
                    repeatPending = m["repeatPending"] as String?
                    introToolId = m["introToolId"] as String?
                    chooserTileId = m["chooserTileId"] as String?
                    showOcrDialog = m.flag("showOcrDialog")
                    showCompressDialog = m.flag("showCompressDialog")
                    showCompressImageDialog = m.flag("showCompressImageDialog")
                    showConvertImageDialog = m.flag("showConvertImageDialog")
                    showResizeImageDialog = m.flag("showResizeImageDialog")
                    showEnhanceImagePage = m.flag("showEnhanceImagePage")
                    showImageToTextPage = m.flag("showImageToTextPage")
                    showPdfToImagesDialog = m.flag("showPdfToImagesDialog")
                    showExtractImagesPage = m.flag("showExtractImagesPage")
                    showRepairPage = m.flag("showRepairPage")
                    showPasswordDialog = m.flag("showPasswordDialog")
                    showSplitDialog = m.flag("showSplitDialog")
                    showOrganizerSheet = m.flag("showOrganizerSheet")
                    organizerMode = m["organizerMode"] as String? ?: "organize"
                    showWatermarkDialog = m.flag("showWatermarkDialog")
                    showPageNumbersDialog = m.flag("showPageNumbersDialog")
                    showGreyscaleDialog = m.flag("showGreyscaleDialog")
                    showInvertDialog = m.flag("showInvertDialog")
                    showFlattenDialog = m.flag("showFlattenDialog")
                    showCropPdfDialog = m.flag("showCropPdfDialog")
                    showRedactDialog = m.flag("showRedactDialog")
                    showNupDialog = m.flag("showNupDialog")
                    showPdfADialog = m.flag("showPdfADialog")
                    showRedactBoxesEditor = m.flag("showRedactBoxesEditor")
                    showHeaderFooterDialog = m.flag("showHeaderFooterDialog")
                    showSanitisePage = m.flag("showSanitisePage")
                    showPdfToTextDialog = m.flag("showPdfToTextDialog")
                    pdfTextFormat = m["pdfTextFormat"] as TextExportFormat? ?: TextExportFormat.WORD
                }
            }
        )
    }
}

/** The screen's [PdfToolsUiState], kept through a rotation and after the app was ended by the system. */
@Composable
internal fun rememberPdfToolsUiState(): PdfToolsUiState = rememberSaveable(saver = PdfToolsUiState.Saver) { PdfToolsUiState() }

private fun Map<String, Any?>.flag(key: String): Boolean = this[key] as Boolean? ?: false

/** Files picked for a tool, saved as strings (null when nothing is picked), as the screen's list saver did. */
private fun saveUris(list: List<Uri>?): ArrayList<String>? = list?.let { ArrayList(it.map(Uri::toString)) }

private fun restoreUris(saved: Any?): List<Uri>? = (saved as List<*>?)?.map { Uri.parse(it as String) }
