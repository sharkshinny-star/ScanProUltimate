package com.example.scanpro.feature.tools

import android.net.Uri
import com.example.scanpro.imaging.BatchTools
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.scanpro.imaging.MergeOptions
import com.example.scanpro.imaging.TextExportFormat

/**
 * The UI state of [PdfToolsScreen] (C3): which tool is chosen, for which file, and which of its pages or dialogs is open;
 * the files picked for the tools that take several (Merge, Images to PDF, Compare, Batch, Insert pages); a picture being
 * cropped, an editor whose Save runs, and the file a result is being saved from.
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
    /** A tile that stands for several tools: its chooser is open. */
    var chooserTileId by mutableStateOf<String?>(null)
    /** W4-B: a tool in [PAGE_TOOL_IDS] is open on its first page (header, file step), before a file is chosen. */
    var toolPageId by mutableStateOf<String?>(null)
    /**
     * The tool whose first page gave way to its options, the unlock prompt or the Merge arranger because a file was
     * chosen on it: Cancel there goes back to that page ([backToStartPage]), not to the Tools grid (m7, round 5).
     * Cleared when another way into a tool starts or a job runs.
     */
    var returnToolPage by mutableStateOf<String?>(null)
    /** A message for the person on the first page (a recent file that is gone): the page is a window over the screen's own snackbar. */
    var toolPageNotice by mutableStateOf<String?>(null)

    // What is under way with nothing of its own on screen yet; not saved, so a restored screen starts from its list.
    /** A file was handed to a tool and the tool's page is not up yet: the tab stays a plain page meanwhile ([PdfToolsScreen]). */
    var opening by mutableStateOf(false)
    /** The files tapped on a first page or the pick sheet are being checked. */
    var choosing by mutableStateOf(false)
    /** A picture is being copied for the crop editor, or cropped for the page that asked for it. */
    var croppingInBackground by mutableStateOf(false)
    /** This tab is being left for another screen (the viewer, the camera, the place the file came from). */
    var leaving by mutableStateOf(false)

    // The options page or dialog of the chosen tool.
    var showOcrDialog by mutableStateOf(false)
    var showCompressDialog by mutableStateOf(false)
    var showCompressImageDialog by mutableStateOf(false)
    var showConvertImageDialog by mutableStateOf(false)
    var showResizeImageDialog by mutableStateOf(false)
    var showEnhanceImagePage by mutableStateOf(false)
    var showPassportPage by mutableStateOf(false)
    var showImageToTextPage by mutableStateOf(false)
    var showPdfToImagesDialog by mutableStateOf(false)
    var showExtractImagesPage by mutableStateOf(false)
    var showRepairPage by mutableStateOf(false)
    var showPasswordDialog by mutableStateOf(false)
    var showSplitDialog by mutableStateOf(false)
    var showOrganizerSheet by mutableStateOf(false)
    /** Add scan to PDF: the pages just scanned, while the user chooses where they go (the photos are kept as an unsaved scan meanwhile). */
    var scanPlacement by mutableStateOf<ToolScanPages?>(null)
    /** Arrange, Rotate or Extract: one Organise screen, switched at its top. */
    var organizerMode by mutableStateOf("organize")
    var showWatermarkDialog by mutableStateOf(false)
    /** Which half of the merged Stamp & watermark tool opens: set by an old tool id, or by the switch at the top of either half. */
    var stampMode by mutableStateOf(StampMode.ON_PAGE)
    var showPageNumbersDialog by mutableStateOf(false)
    var showGreyscaleDialog by mutableStateOf(false)
    var showInvertDialog by mutableStateOf(false)
    var showFlattenDialog by mutableStateOf(false)
    var showCropPdfDialog by mutableStateOf(false)
    var showRedactDialog by mutableStateOf(false)
    /** E21: Make searchable was opened from Redact text, so its result offers Redact text first. */
    var redactAfterOcr by mutableStateOf(false)
    var showNupDialog by mutableStateOf(false)
    var showPdfADialog by mutableStateOf(false)
    var showRedactBoxesEditor by mutableStateOf(false)
    var showHeaderFooterDialog by mutableStateOf(false)
    /** Remove hidden data (N7). */
    var showSanitisePage by mutableStateOf(false)
    var showPdfToTextDialog by mutableStateOf(false)
    /** Translate PDF. */
    var showTranslatePage by mutableStateOf(false)
    /** The PDF to Excel tile opens the same dialog with Excel already chosen. */
    var pdfTextFormat by mutableStateOf(TextExportFormat.WORD)

    // Tools that take several files.
    /** Merge: the files being arranged in the editor. */
    var ordering by mutableStateOf<List<Uri>?>(null)
    /**
     * The files in the order they were merged, until the merge finishes: a cancelled password prompt or a failure brings
     * the arranged list back instead of starting again from the picker (F290).
     */
    var lastMergeOrder by mutableStateOf<List<Uri>?>(null)
    /** The page order chosen with it (N10), so the editor that comes back keeps "Alternate pages". */
    var lastMergeInterleave by mutableStateOf(false)
    var lastMergeReverse by mutableStateOf(true)
    /** Images to PDF: the pictures being arranged, then the arranged pictures on the options page. */
    var imagesToOrder by mutableStateOf<List<Uri>?>(null)
    var imagesToConvert by mutableStateOf<List<Uri>?>(null)
    /** Images to PDF: pages the camera just scanned for it, until the editor has them (kept as an unsaved scan meanwhile). */
    var imagesScan by mutableStateOf<ToolScanPages?>(null)
    /** The scans among its pages: removed from "Unsaved scans" once the PDF is written. */
    var imagesScansUsed by mutableStateOf<List<ToolScanPages>>(emptyList())
    /**
     * Compare PDFs (F296): the original and the changed file (either still missing while picked one at a time), the slot
     * the single picker fills, and the pair last compared, which a failure brings back instead of the picker.
     */
    var compareFiles by mutableStateOf<List<Uri?>?>(null)
    var compareSlot by mutableIntStateOf(0)
    var lastCompare by mutableStateOf<List<Uri?>?>(null)
    /** Batch processing (F298): the picked files, at most BatchTools.MAX_FILES, and whether more were left out. */
    var batchFiles by mutableStateOf<List<Uri>?>(null)
    var batchTrimmed by mutableStateOf(false)
    /** The pages kept in Organise when "Insert pages" was chosen, as index and rotation pairs. */
    var insertBase by mutableStateOf<List<Int>?>(null)

    // Crops, saves and the options pages' memory.
    /** The picture copy being cropped (in the cache), the picture it came from, and where the crop goes back to. */
    var activeCropSourcePath by mutableStateOf<String?>(null)
    var activeCropUri by mutableStateOf<Uri?>(null)
    /**
     * Where a finished crop goes back to (a dialog, or a picture in the Images to PDF list), as saved state rather than a
     * lambda: a rotation during the crop used to lose the lambda, so the crop could not reach its page (R48).
     */
    var cropReturn by mutableStateOf<String?>(null)
    /**
     * An editor whose Save is running (Edit PDF, Fill scanned form, Bookmarks): hidden meanwhile, its work kept in its
     * view model until the result arrives. A save that fails, is refused or is cancelled shows the editor again with
     * everything still drawn or typed; only a finished result closes it (review of F297-F306).
     */
    var savingEditor by mutableStateOf<String?>(null)
    /** The file [savingEditor]'s page works on, to give the page up when another file is opened meanwhile. */
    var savingUri by mutableStateOf<Uri?>(null)
    /** The result file that "Save" copies once the system's save dialog answers. */
    var saveSourcePath by mutableStateOf<String?>(null)
    /** The file the options pages' kept settings (R94) belong to. */
    var optionsFor by mutableStateOf<Uri?>(null)

    /** The page order of the last merge, for the editor that opens next. */
    val lastMergeOptions: MergeOptions get() = MergeOptions(interleave = lastMergeInterleave, reverseSecond = lastMergeReverse)

    /**
     * Whether an options page of a tool in [PAGE_TOOL_IDS] (or Merge's arranging page) is up: the tool page's first
     * step gives way to it, and does not come back when it closes.
     */
    val pageToolOptionsOpen: Boolean
        get() = showCompressDialog || showPasswordDialog || up(PAGE_SPLIT, showSplitDialog) || up(PAGE_WATERMARK, showWatermarkDialog) ||
            up(PAGE_PAGE_NUMBERS, showPageNumbersDialog) || up(PAGE_MERGE, ordering != null)

    /** Whether [page] is on screen: open, and not hidden while its Save runs. */
    fun up(page: String, open: Boolean): Boolean = open && savingEditor != page

    /** [page]'s Save starts: it is hidden with its work kept, and comes back unless a result arrives. */
    fun holdWhileSaving(page: String) {
        savingEditor = page
        savingUri = pendingUri
    }

    /** Closes [page] (its save finished, or its work is given up). The Edit PDF, Fill scan and Bookmarks editors close in the screen. */
    fun closeHeld(page: String) {
        when (page) {
            PAGE_WATERMARK -> showWatermarkDialog = false
            PAGE_PAGE_NUMBERS -> showPageNumbersDialog = false
            PAGE_HEADER_FOOTER -> showHeaderFooterDialog = false
            PAGE_CROP_PDF -> showCropPdfDialog = false
            PAGE_REDACT -> showRedactDialog = false
            PAGE_REDACT_BOXES -> showRedactBoxesEditor = false
            PAGE_SPLIT -> showSplitDialog = false
            PAGE_ENHANCE -> showEnhanceImagePage = false
            PAGE_PASSPORT -> showPassportPage = false
            PAGE_COMPRESS_IMAGE -> showCompressImageDialog = false
            PAGE_RESIZE_IMAGE -> showResizeImageDialog = false
            PAGE_ORGANISE -> showOrganizerSheet = false
            // The organiser's own arrangement went into the inserted result too.
            PAGE_INSERT -> { insertBase = null; showOrganizerSheet = false }
            PAGE_STRAIGHTEN -> straightenUri = null
            PAGE_MERGE -> ordering = null
            PAGE_BATCH -> batchFiles = null
            // The camera's pages among the pictures: in the PDF by now, or still under "Unsaved scans".
            PAGE_IMAGES -> { imagesToConvert = null; imagesScansUsed = emptyList() }
            PAGE_CROP_IMAGE -> cropClosed()
        }
    }

    /** Told which camera scans a page that is given up had among its pictures: no page holds them any more. Not saved. */
    var onScansGivenUp: (List<ToolScanPages>) -> Unit = {}

    /** Another tool or file is opened while a page is hidden for its Save: the page does not come back over it. */
    fun giveUpHeldPage() {
        val page = savingEditor?.takeIf { it in WORK_PAGES } ?: return
        savingEditor = null
        if (page == PAGE_IMAGES && imagesScansUsed.isNotEmpty()) onScansGivenUp(imagesScansUsed)
        closeHeld(page)
    }

    /** Closes every page and arranger that works on a picked file: another tool takes over. */
    fun closeWorkPages() {
        WORK_PAGES.forEach(::closeHeld)
        imagesToOrder = null
        officeUri = null
        compareFiles = null
        scanPlacement = null
        showConvertImageDialog = false
        showCompressDialog = false
        showPasswordDialog = false
    }

    /**
     * Whether a page, editor or dialog kept here is on screen: the tab behind it is then a plain page, not the tools list.
     * One list for every tool, and each condition is the one the screen draws the page on, so a page that is not drawn
     * (its file is gone, or it is hidden while its Save runs) never leaves the tab blank. The bottom sheets that open over the list are not here.
     * `PdfToolsUiStateTest` sets every `show…` flag in turn, so a new page cannot be left out.
     */
    val pageUp: Boolean
        get() = toolPageId != null || onFilePages || organiserOpen ||
            (showPasswordDialog && pendingUri != null && selectedTool != null) ||
            (showConvertImageDialog && !pendingImageUris.isNullOrEmpty()) || (scanPlacement != null && pendingUri != null) ||
            officeUri != null || up(PAGE_STRAIGHTEN, straightenUri != null) || up(PAGE_INSERT, insertBase != null) ||
            up(PAGE_CROP_IMAGE, activeCropSourcePath != null) || up(PAGE_MERGE, ordering != null) || up(PAGE_BATCH, batchFiles != null) ||
            imagesToOrder != null || up(PAGE_IMAGES, imagesToConvert != null) || compareFiles != null

    /** An options page drawn for [pendingUri] is up. */
    private val onFilePages: Boolean
        get() = pendingUri != null && (
            showOcrDialog || showCompressDialog || up(PAGE_COMPRESS_IMAGE, showCompressImageDialog) || up(PAGE_RESIZE_IMAGE, showResizeImageDialog) || up(PAGE_ENHANCE, showEnhanceImagePage) || up(PAGE_PASSPORT, showPassportPage) ||
                showImageToTextPage || showPdfToImagesDialog || showExtractImagesPage || showRepairPage || up(PAGE_SPLIT, showSplitDialog) ||
                up(PAGE_WATERMARK, showWatermarkDialog) || up(PAGE_PAGE_NUMBERS, showPageNumbersDialog) || showGreyscaleDialog || showInvertDialog || showFlattenDialog ||
                up(PAGE_CROP_PDF, showCropPdfDialog) || up(PAGE_REDACT, showRedactDialog) || showNupDialog || showPdfADialog || up(PAGE_REDACT_BOXES, showRedactBoxesEditor) ||
                up(PAGE_HEADER_FOOTER, showHeaderFooterDialog) || showSanitisePage || showPdfToTextDialog || showTranslatePage
            )

    /** A file was chosen on [id]'s first page: the page closes (so the screen's messages and progress show) and is remembered for Cancel. */
    fun startPageDone(id: String) {
        toolPageNotice = null
        returnToolPage = id
        toolPageId = null
        opening = true
    }

    /** Cancel on an options page or prompt of a tool that started from its first page: back to that page, if it was used. */
    fun backToStartPage() {
        val id = returnToolPage ?: return
        returnToolPage = null
        opening = false
        selectedTool = id
        toolPageId = id
    }

    /**
     * Shows [text] on the first page when one is up (it is a window over the screen's snackbar, which would be hidden
     * behind it); false when the screen's own snackbar is the place for it.
     */
    fun showOnStartPage(text: String): Boolean {
        if (toolPageId == null || pageToolOptionsOpen) return false
        toolPageNotice = text
        return true
    }

    /** The organiser is drawn in the tab itself, so the landing's title and bottom bar make way while it is open. */
    val organiserOpen: Boolean
        get() = up(PAGE_ORGANISE, showOrganizerSheet) && savingEditor != PAGE_INSERT && pendingUri != null && selectedTool != null

    /** [tool] is chosen for [uri]; its page is opened by [showOptionsFor] or by the screen. */
    fun select(tool: String, uri: Uri) {
        if (uri != savingUri) giveUpHeldPage()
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
            STAMP_WATERMARK_ID -> if (stampMode == StampMode.EVERY_PAGE) showWatermarkDialog = true else return false
            "compress_img" -> showCompressImageDialog = true
            "convert_img" -> {
                pendingImageUris = listOf(uri)
                showConvertImageDialog = true
            }
            "resize_img" -> showResizeImageDialog = true
            "enhance_img" -> showEnhanceImagePage = true
            PASSPORT_ID -> showPassportPage = true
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
            TRANSLATE_ID -> showTranslatePage = true
            "extract_images" -> showExtractImagesPage = true
            // From "Use with a tool": this file is the original; the changed one is picked on the page.
            "compare" -> compareFiles = listOf(uri, null)
            // One PDF sent here from a recent file or a result: a batch of one.
            "batch" -> { batchTrimmed = false; batchFiles = listOf(uri) }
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

    /** Merge: a new set of files to arrange; it starts file after file. */
    fun arrangeMerge(uris: List<Uri>) {
        lastMergeInterleave = false
        ordering = uris
    }

    /** Merge started on [inOrder]: kept, with its page order, until the merge finishes (see [lastMergeOrder]). */
    fun mergeConfirmed(inOrder: List<Uri>, options: MergeOptions) {
        ordering = null
        lastMergeOrder = inOrder
        lastMergeInterleave = options.interleave
        if (options.interleave) lastMergeReverse = options.reverseSecond
    }

    /** "Add more" in Batch: [uris] go after the files already there, up to the limit. Returns those that were added. */
    fun addBatchFiles(uris: List<Uri>): List<Uri>? {
        val before = batchFiles ?: return null
        val all = (before + uris).distinct()
        val kept = all.take(BatchTools.MAX_FILES)
        batchTrimmed = all.size > kept.size
        batchFiles = kept
        return kept.drop(before.size)
    }

    /** "Add more" in Convert image: the pictures picked go after the ones already there. */
    fun addPendingImages(uris: List<Uri>) {
        val before = pendingImageUris ?: return
        pendingImageUris = before + uris.filter { it !in before }
    }

    /** Images to PDF: the arranged pictures go on to the options page. */
    fun imagesArranged(inOrder: List<Uri>) {
        imagesToOrder = null
        imagesToConvert = inOrder
    }

    /** Back from the Images to PDF options goes back one step, to the editor with the pictures as arranged. */
    fun backToImageOrder(images: List<Uri>) {
        imagesToConvert = null
        imagesToOrder = images
    }

    /** Compare PDFs: [uri] fills the slot the single picker was opened for, while the page is open. */
    fun fillCompareSlot(uri: Uri) {
        val files = compareFiles ?: return
        compareFiles = files.toMutableList().also { while (it.size < 2) it += null }.also { it[compareSlot.coerceIn(0, 1)] = uri }
    }

    /** Compare PDFs started: the pair is kept so a failure can bring it back. */
    fun compareConfirmed(original: Uri, changed: Uri) {
        compareFiles = null
        lastCompare = listOf(original, changed)
        selectedTool = "compare"
    }

    /**
     * "Choose another file" after [failedTool] failed: Merge and Compare bring back the files as arranged. False when
     * there is nothing to bring back, and the tool starts again from its picker.
     */
    fun bringBackLastRun(failedTool: String?): Boolean {
        val arranged = lastMergeOrder
        val compared = lastCompare
        if (failedTool == "merge" && arranged != null) { if (ordering == null) ordering = arranged }
        else if (failedTool == "compare" && compared != null) compareFiles = compared
        else return false
        return true
    }

    /** A tool finished: the next run of Merge or Compare starts afresh. */
    fun forgetLastRun() {
        lastMergeOrder = null
        lastMergeInterleave = false
        lastCompare = null
    }

    /** A copy of [source] is ready to crop at [stagedPath]; the crop goes back to [returnTo] (null: saved as a result). */
    fun cropStaged(source: Uri, returnTo: String?, stagedPath: String) {
        activeCropUri = source
        cropReturn = returnTo
        activeCropSourcePath = stagedPath
    }

    /** The crop editor closed, with or without a crop. */
    fun cropClosed() {
        activeCropSourcePath = null
        activeCropUri = null
        cropReturn = null
    }

    /**
     * The options pages are now for [uri]. True when they were for another file before, so the settings kept for it
     * (page ranges, crops) must be forgotten; null or the same file changes nothing.
     */
    fun optionsNowFor(uri: Uri?): Boolean {
        if (uri == null || uri == optionsFor) return false
        val hadOther = optionsFor != null
        optionsFor = uri
        return hadOther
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
                    "chooserTileId" to s.chooserTileId,
                    "toolPageId" to s.toolPageId,
                    "returnToolPage" to s.returnToolPage,
                    "showOcrDialog" to s.showOcrDialog,
                    "showCompressDialog" to s.showCompressDialog,
                    "showCompressImageDialog" to s.showCompressImageDialog,
                    "showConvertImageDialog" to s.showConvertImageDialog,
                    "showResizeImageDialog" to s.showResizeImageDialog,
                    "showEnhanceImagePage" to s.showEnhanceImagePage,
                    "showPassportPage" to s.showPassportPage,
                    "showImageToTextPage" to s.showImageToTextPage,
                    "showPdfToImagesDialog" to s.showPdfToImagesDialog,
                    "showExtractImagesPage" to s.showExtractImagesPage,
                    "showRepairPage" to s.showRepairPage,
                    "showPasswordDialog" to s.showPasswordDialog,
                    "showSplitDialog" to s.showSplitDialog,
                    "showOrganizerSheet" to s.showOrganizerSheet,
                    "scanPlacement" to s.scanPlacement?.toBundle(),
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
                    "showTranslatePage" to s.showTranslatePage,
                    "showPdfToTextDialog" to s.showPdfToTextDialog,
                    "pdfTextFormat" to s.pdfTextFormat,
                    "ordering" to saveUris(s.ordering),
                    "lastMergeOrder" to saveUris(s.lastMergeOrder),
                    "lastMergeInterleave" to s.lastMergeInterleave,
                    "lastMergeReverse" to s.lastMergeReverse,
                    "imagesToOrder" to saveUris(s.imagesToOrder),
                    "imagesToConvert" to saveUris(s.imagesToConvert),
                    "imagesScansUsed" to ArrayList(s.imagesScansUsed.map { it.toBundle() }),
                    "compareFiles" to saveSlots(s.compareFiles),
                    "compareSlot" to s.compareSlot,
                    "lastCompare" to saveSlots(s.lastCompare),
                    "batchFiles" to saveUris(s.batchFiles),
                    "batchTrimmed" to s.batchTrimmed,
                    "insertBase" to s.insertBase?.let { ArrayList(it) },
                    "activeCropSourcePath" to s.activeCropSourcePath,
                    "activeCropUri" to s.activeCropUri,
                    "cropReturn" to s.cropReturn,
                    "savingEditor" to s.savingEditor,
                    "savingUri" to s.savingUri,
                    "saveSourcePath" to s.saveSourcePath,
                    "optionsFor" to s.optionsFor,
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
                    chooserTileId = m["chooserTileId"] as String?
                    toolPageId = m["toolPageId"] as String?
                    returnToolPage = m["returnToolPage"] as String?
                    showOcrDialog = m.flag("showOcrDialog")
                    showCompressDialog = m.flag("showCompressDialog")
                    showCompressImageDialog = m.flag("showCompressImageDialog")
                    showConvertImageDialog = m.flag("showConvertImageDialog")
                    showResizeImageDialog = m.flag("showResizeImageDialog")
                    showEnhanceImagePage = m.flag("showEnhanceImagePage")
                    showPassportPage = m.flag("showPassportPage")
                    showImageToTextPage = m.flag("showImageToTextPage")
                    showPdfToImagesDialog = m.flag("showPdfToImagesDialog")
                    showExtractImagesPage = m.flag("showExtractImagesPage")
                    showRepairPage = m.flag("showRepairPage")
                    showPasswordDialog = m.flag("showPasswordDialog")
                    showSplitDialog = m.flag("showSplitDialog")
                    showOrganizerSheet = m.flag("showOrganizerSheet")
                    scanPlacement = ToolScanPages.fromBundle(m["scanPlacement"] as? android.os.Bundle)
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
                    showTranslatePage = m.flag("showTranslatePage")
                    showPdfToTextDialog = m.flag("showPdfToTextDialog")
                    pdfTextFormat = m["pdfTextFormat"] as TextExportFormat? ?: TextExportFormat.WORD
                    ordering = restoreUris(m["ordering"])
                    lastMergeOrder = restoreUris(m["lastMergeOrder"])
                    lastMergeInterleave = m.flag("lastMergeInterleave")
                    lastMergeReverse = m["lastMergeReverse"] as Boolean? ?: true
                    imagesToOrder = restoreUris(m["imagesToOrder"])
                    imagesToConvert = restoreUris(m["imagesToConvert"])
                    imagesScansUsed = (m["imagesScansUsed"] as? List<*>).orEmpty().mapNotNull { ToolScanPages.fromBundle(it as? android.os.Bundle) }
                    compareFiles = restoreSlots(m["compareFiles"])
                    compareSlot = m["compareSlot"] as Int? ?: 0
                    lastCompare = restoreSlots(m["lastCompare"])
                    batchFiles = restoreUris(m["batchFiles"])
                    batchTrimmed = m.flag("batchTrimmed")
                    insertBase = (m["insertBase"] as List<*>?)?.map { it as Int }
                    activeCropSourcePath = m["activeCropSourcePath"] as String?
                    activeCropUri = m["activeCropUri"] as Uri?
                    cropReturn = m["cropReturn"] as String?
                    savingEditor = m["savingEditor"] as String?
                    savingUri = m["savingUri"] as Uri?
                    saveSourcePath = m["saveSourcePath"] as String?
                    optionsFor = m["optionsFor"] as Uri?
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

/** The two Compare PDFs slots; an empty slot is saved as an empty string, as the screen's slot saver did. */
private fun saveSlots(list: List<Uri?>?): ArrayList<String>? = list?.let { ArrayList(it.map { uri -> uri?.toString().orEmpty() }) }

private fun restoreSlots(saved: Any?): List<Uri?>? =
    (saved as List<*>?)?.map { s -> (s as String).takeIf { it.isNotEmpty() }?.let(Uri::parse) }
