package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.convert.ExtractImagesPage
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.convert.ImagesToPdfDialog
import com.example.scanpro.feature.tools.convert.OfficeToPdfPage
import com.example.scanpro.feature.tools.convert.PdfAExportPage
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.convert.RepairPage
import com.example.scanpro.feature.tools.convert.SanitisePdfPage
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.FlattenPage
import com.example.scanpro.feature.tools.edit.FormFillDialog
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.OcrScriptDialog
import com.example.scanpro.feature.tools.edit.PdfToTextDialog
import com.example.scanpro.feature.tools.edit.RecolourPdfPage
import com.example.scanpro.feature.tools.edit.SourcePasswordDialog
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.edit.flat
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.image.CompressImageDialog
import com.example.scanpro.feature.tools.image.ConvertImageDialog
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.image.ResizeImageDialog
import com.example.scanpro.feature.tools.image.EnhanceImagePage
import com.example.scanpro.feature.tools.image.ImageToTextPage
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.BlankPagesDialog
import com.example.scanpro.feature.tools.pages.BookmarksEditorPage
import com.example.scanpro.feature.tools.pages.BookmarksEditorViewModel
import com.example.scanpro.feature.tools.pages.InsertPagesDialog
import com.example.scanpro.feature.tools.pages.MergeEditor
import com.example.scanpro.feature.tools.pages.NupDialog
import com.example.scanpro.feature.tools.pages.PageNumbersPdfDialog
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.pages.actions
import com.example.scanpro.feature.tools.redact.CropPdfDialog
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.tools.redact.RedactDialog
import com.example.scanpro.feature.tools.sign.SignPdfScreen
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import com.example.scanpro.navigation.ScanButtonRaise
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.scanpro.core.util.findActivity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.R
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfToolsEngine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the Office to PDF picker offers; the converter checks the file itself too. */
private val OFFICE_MIME_TYPES = arrayOf(
    MimeTypes.DOCX,
    "application/vnd.ms-word.document.macroenabled.12",
    "application/msword",
    MimeTypes.XLSX,
    "application/vnd.ms-excel.sheet.macroenabled.12",
    "application/vnd.ms-excel",
    MimeTypes.PPTX,
    "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
    "application/vnd.ms-powerpoint.presentation.macroenabled.12",
    MimeTypes.PLAIN_TEXT, "text/csv", "text/comma-separated-values", "application/csv",
    "text/markdown", "text/html", "application/xhtml+xml",
    "multipart/related", "message/rfc822", "application/x-mimearchive",
)

@Composable
fun PdfToolsScreen(
    onOpenPdfViewer: (Uri, String) -> Unit,
    bottomBar: @Composable () -> Unit = {},
    /** Opens the camera for Add scan to PDF; its pages come back as [scannedPages]. Null where there is no camera. */
    onScanForTool: (() -> Unit)? = null,
    /** Pages the camera handed back for Add scan to PDF, until [onScannedPagesTaken] is called. */
    scannedPages: ToolScanPages? = null,
    onScannedPagesTaken: () -> Unit = {},
    /** A PDF the viewer asked to open in one tool, until [onOpenRequestTaken] is called. */
    openRequest: ToolOpenRequest? = null,
    onOpenRequestTaken: () -> Unit = {},
    viewModel: PdfToolsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
) {
    val context = LocalContext.current
    // Snackbar text read from a launcher callback: LocalResources follows configuration changes (lint LocalContextGetResourceValueCall).
    val resources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            // Only leftovers from earlier sessions: a recent folder may belong to an editor that survived a screen turn
            // or tab switch (its photo list is restored) or to a conversion still running.
            val cutoff = System.currentTimeMillis() - STALE_STAGING_MS
            context.cacheDir.listFiles { file ->
                file.lastModified() < cutoff && (
                    (file.isDirectory && file.name.startsWith("img2pdf_")) ||
                        (file.isFile && (file.name.startsWith("precrop_") || file.name.startsWith("crop_staged_")))
                    )
            }?.forEach { it.deleteRecursively() }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val pdfDocumentTitle = stringResource(R.string.tools_pdf_document)

    // Whether a tool is running is all this screen needs: reading the progress itself here made the whole screen (and
    // every dialog in it) recompose on each tick of every tool. The overlay below collects the ticks on its own.
    val toolRunning by viewModel.toolRunning.collectAsStateWithLifecycle()
    val lastResult by viewModel.result.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val failure by viewModel.failure.collectAsStateWithLifecycle()
    val unlockNotice by viewModel.unlockNotice.collectAsStateWithLifecycle()
    val passwordNeeded by viewModel.passwordNeeded.collectAsStateWithLifecycle()
    val wrongPassword by viewModel.wrongPassword.collectAsStateWithLifecycle()
    val mergePassword by viewModel.mergePassword.collectAsStateWithLifecycle()
    val recentPdfs by viewModel.recentPdfs.collectAsStateWithLifecycle()
    val toolResults by viewModel.toolResults.collectAsStateWithLifecycle()
    val recentScope = rememberCoroutineScope()
    // Undo for a deleted result (F433, R214): the ViewModel holds the pending file, so the message comes back after the
    // phone is turned; leaving the screen for good settles it (deleted), a rotation does not.
    val pendingResultDelete by viewModel.pendingResultDelete.collectAsStateWithLifecycle()
    val hostActivity = LocalContext.current.findActivity()
    val resultDeletedLabel = stringResource(R.string.tools_results_deleted)
    val undoLabel = stringResource(R.string.common_undo)
    LaunchedEffect(pendingResultDelete) {
        val file = pendingResultDelete ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val answer = snackbarHostState.showSnackbar(resultDeletedLabel, actionLabel = undoLabel, duration = androidx.compose.material3.SnackbarDuration.Long)
        if (answer == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.undoResultDelete(file) else viewModel.settleResultDelete(file)
    }
    androidx.compose.runtime.DisposableEffect(viewModel) {
        onDispose { if (hostActivity?.isChangingConfigurations != true) viewModel.settleResultDelete() }
    }
    val formSession by viewModel.form.collectAsStateWithLifecycle()
    val formWithoutFields by viewModel.formWithoutFields.collectAsStateWithLifecycle()
    val signViewModel: SignPdfViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    // Only whether Sign PDF is open: its state changes on every frame of a stamp drag, and reading all of it here
    // recomposed this whole screen each time.
    // Read through derivedStateOf, so only a change of "visible" recomposes the readers of signOpen.
    val signStateHolder = signViewModel.state.collectAsStateWithLifecycle()
    val signOpen by remember(signViewModel) { derivedStateOf { signStateHolder.value.visible } }
    // Annotate PDF (F297) keeps its session in a view model with saved state, as Sign PDF does.
    val annotateViewModel: AnnotatePdfViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    // The one Edit PDF screen (P2-1): Edit PDF, Annotate PDF and Add image or stamp open it in their mode.
    val editSession: com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val editSessionState by editSession.state.collectAsStateWithLifecycle()
    // A session that could not be kept after the app was ended (a protected PDF, or working copies the sweep removed):
    // said once as a message, since the editor it belonged to is not on screen.
    val editSessionNotice by editSession.notice.collectAsStateWithLifecycle()
    val editSessionNoticeText = if (editSessionNotice != 0) stringResource(editSessionNotice) else null
    LaunchedEffect(editSessionNoticeText) {
        if (editSessionNoticeText != null) {
            viewModel.showMessage(editSessionNoticeText)
            editSession.clearNotice()
        }
    }
    // Fill scanned forms (N8) keeps what was typed in a view model with saved state too.
    val fillScanViewModel: FillScanViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val fillScanState by fillScanViewModel.state.collectAsStateWithLifecycle()
    // Straighten pages (N9): the PDF being measured; the choices live in the editor.
    var straightenUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // Bookmarks editor (N5) keeps its list in a view model with saved state, as Annotate PDF does.
    val bookmarksViewModel: BookmarksEditorViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val bookmarksState by bookmarksViewModel.state.collectAsStateWithLifecycle()
    // An editor whose Save is running (Annotate, Fill scanned form, Bookmarks): hidden meanwhile, its work kept in its
    // view model until the result arrives. A save that fails, is refused or is cancelled shows the editor again with
    // everything still drawn or typed; only a finished result closes it (review of F297-F306: the editors used to be
    // cleared before the save started).
    var savingEditor by rememberSaveable { mutableStateOf<String?>(null) }
    // Edit PDF text (R107) is one of them: its changes, kept in this view model, go only with a finished result.
    val editPdfChanges: EditPdfTextViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    // E11: "Same settings on another PDF" was chosen for this tool: the next file picked for it runs straight away
    // with the remembered choices instead of opening the options page.
    val repeatTool by viewModel.repeatTool.collectAsStateWithLifecycle()
    var repeatPending by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(toolRunning, lastResult, savingEditor, failure) {
        val editor = savingEditor ?: return@LaunchedEffect
        // Read the view model's own values: the derived toolRunning can lag one frame behind a job that just started.
        // A failure's reason is shown first: the editor (a window of its own) would otherwise open on top of it. It
        // comes back when the failure is answered (Try again, another file, or closed).
        val outcome = saveOutcome(viewModel.progress.value != null, viewModel.result.value != null, viewModel.failure.value != null)
        val settled = settleEditorSave(outcome) {
            when (editor) {
                EDITOR_FILL_SCAN -> fillScanViewModel.close()
                EDITOR_BOOKMARKS -> bookmarksViewModel.close()
                EDITOR_EDIT_SESSION -> { editPdfChanges.clear(); annotateViewModel.close(); editSession.close() }
            }
        }
        if (settled) savingEditor = null
    }
    var showOcrDialog by rememberSaveable { mutableStateOf(false) }

    var selectedTool by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // Each options page keeps what was typed and chosen after it closes, so Try again after a failure reopens it as it
    // was instead of with the defaults (R94); forgotten once a tool finishes, so the next run starts fresh.
    val optionsMemory = rememberSaveableStateHolder()
    var optionsFor by rememberSaveable { mutableStateOf<Uri?>(null) }
    LaunchedEffect(pendingUri) {
        // Another file: the kept settings belonged to the last one (page ranges, crops).
        val current = pendingUri
        if (current != null && current != optionsFor) {
            if (optionsFor != null) OPTION_PAGES.forEach(optionsMemory::removeState)
            optionsFor = current
        }
    }
    // A protected PDF is worked on from an unlocked copy in the cache, which a new view model clears after the app was
    // closed by the system; the restored page then failed with "couldn't open". Forgotten instead, so the page closes
    // and the file is picked again (F290).
    LaunchedEffect(Unit) {
        val restored = pendingUri
        if (restored?.scheme == "file" && restored.path?.let { !java.io.File(it).exists() } == true) pendingUri = null
    }
    var pendingImageUris by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    var showCompressDialog by rememberSaveable { mutableStateOf(false) }
    var showCompressImageDialog by rememberSaveable { mutableStateOf(false) }
    var showConvertImageDialog by rememberSaveable { mutableStateOf(false) }
    var showResizeImageDialog by rememberSaveable { mutableStateOf(false) }
    var showEnhanceImagePage by rememberSaveable { mutableStateOf(false) }
    var showImageToTextPage by rememberSaveable { mutableStateOf(false) }
    var showPdfToImagesDialog by rememberSaveable { mutableStateOf(false) }
    // Office to PDF, Extract images and Repair open their own pages first (F211), so the result is known before running.
    var officeUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var showExtractImagesPage by rememberSaveable { mutableStateOf(false) }
    var showRepairPage by rememberSaveable { mutableStateOf(false) }
    var showPasswordDialog by rememberSaveable { mutableStateOf(false) }
    var showSplitDialog by rememberSaveable { mutableStateOf(false) }
    var showOrganizerSheet by rememberSaveable { mutableStateOf(false) }
    // Arrange, Rotate or Extract: one Organise screen, switched at its top.
    var organizerMode by rememberSaveable { mutableStateOf("organize") }
    var showWatermarkDialog by rememberSaveable { mutableStateOf(false) }
    var showPageNumbersDialog by rememberSaveable { mutableStateOf(false) }
    var showGreyscaleDialog by rememberSaveable { mutableStateOf(false) }
    var showInvertDialog by rememberSaveable { mutableStateOf(false) }
    var showFlattenDialog by rememberSaveable { mutableStateOf(false) }
    var showCropPdfDialog by rememberSaveable { mutableStateOf(false) }
    var showRedactDialog by rememberSaveable { mutableStateOf(false) }
    var showNupDialog by rememberSaveable { mutableStateOf(false) }
    var showPdfADialog by rememberSaveable { mutableStateOf(false) }
    // Compare PDFs (F296): the original and the changed file (either still missing while picked one at a time), the
    // slot the single picker fills, and the pair last compared, which a failure brings back instead of the picker.
    var compareFiles by rememberSaveable(stateSaver = SlotUriListSaver) { mutableStateOf<List<Uri?>?>(null) }
    var compareSlot by rememberSaveable { mutableIntStateOf(0) }
    var lastCompare by rememberSaveable(stateSaver = SlotUriListSaver) { mutableStateOf<List<Uri?>?>(null) }
    // Batch processing (F298): the picked files, at most BatchTools.MAX_FILES, and whether more were left out.
    var batchFiles by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    var batchTrimmed by rememberSaveable { mutableStateOf(false) }
    var showRedactBoxesEditor by rememberSaveable { mutableStateOf(false) }
    var showHeaderFooterDialog by rememberSaveable { mutableStateOf(false) }
    // Add image or stamp (N4) and Remove hidden data (N7): one options page each.
    var showSanitisePage by rememberSaveable { mutableStateOf(false) }
    val blankPagesFound by viewModel.blankPages.collectAsStateWithLifecycle()
    val fileInfo by viewModel.fileInfo.collectAsStateWithLifecycle()

    var activeCropSourcePath by rememberSaveable { mutableStateOf<String?>(null) }
    var activeCropUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // Where a finished crop goes back to (a dialog, or a picture in the Images to PDF list), as saved state rather than a
    // lambda: a rotation during the crop used to lose the lambda, so the crop could not reach its page (R48).
    var cropReturn by rememberSaveable { mutableStateOf<String?>(null) }
    val cropScope = rememberCoroutineScope()

    fun deleteTempPrecrop(vararg uris: Uri) {
        cropScope.launch(Dispatchers.IO) {
            for (u in uris) {
                if (u.scheme != "file") continue
                val file = u.path?.let(::File) ?: continue
                if (file.parentFile == context.cacheDir && file.name.startsWith("precrop_")) file.delete()
            }
        }
    }

    /** Hands a cropped picture back to whatever asked for the crop; see [cropReturn]. */
    fun deliverCrop(croppedUri: Uri, target: String) {
        when {
            target == CROP_RETURN_COMPRESS -> {
                pendingUri?.let { deleteTempPrecrop(it) }
                pendingUri = croppedUri
                showCompressImageDialog = true
            }
            target == CROP_RETURN_RESIZE -> {
                pendingUri?.let { deleteTempPrecrop(it) }
                pendingUri = croppedUri
                showResizeImageDialog = true
            }
            target.startsWith(CROP_RETURN_CONVERT) -> {
                val index = target.removePrefix(CROP_RETURN_CONVERT).toIntOrNull()
                val current = pendingImageUris
                if (index != null && current != null && index in current.indices) {
                    deleteTempPrecrop(current[index])
                    pendingImageUris = current.toMutableList().also { it[index] = croppedUri }
                }
                showConvertImageDialog = true
            }
        }
    }

    // Read here, where it follows a language change, not with context.getString inside the launcher.
    val cropFailedMessage = stringResource(R.string.tools_err_crop_img)
    val noSpaceMessage = stringResource(R.string.err_no_space)
    fun launchCropForUri(targetUri: Uri, returnTo: String? = null) {
        viewModel.stageCrop(targetUri, returnTo)
    }
    val cropStage by viewModel.cropStage.collectAsStateWithLifecycle()
    LaunchedEffect(cropStage) {
        val staged = cropStage ?: return@LaunchedEffect
        viewModel.consumeCropStage()
        val path = staged.stagedPath
        if (path != null) {
            activeCropUri = staged.sourceUri
            cropReturn = staged.returnTo
            activeCropSourcePath = path
        } else {
            snackbarHostState.showSnackbar(if (staged.noSpace) noSpaceMessage else cropFailedMessage)
        }
    }
    // A crop made by the view model for a dialog: hand it over (or report the failure) once, then clear it.
    val precrop by viewModel.precrop.collectAsStateWithLifecycle()
    LaunchedEffect(precrop) {
        val outcome = precrop ?: return@LaunchedEffect
        val cropped = outcome.uri
        if (cropped != null) deliverCrop(cropped, outcome.target)
        else snackbarHostState.showSnackbar(if (outcome.noSpace) noSpaceMessage else cropFailedMessage)
        viewModel.consumePrecrop()
    }
    var showPdfToTextDialog by rememberSaveable { mutableStateOf(false) }
    // The PDF to Excel tile opens the same dialog with Excel already chosen.
    var pdfTextFormat by rememberSaveable { mutableStateOf(TextExportFormat.WORD) }
    // The pages kept in Organise when "Insert pages" was chosen, as index and rotation pairs (survives rotation of the phone).
    var insertBase by rememberSaveable { mutableStateOf<List<Int>?>(null) }
    val sourcePassword by viewModel.sourcePassword.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }
    LaunchedEffect(passwordNeeded) {
        passwordNeeded?.let {
            pendingUri = it
            selectedTool = "unlock"
            showPasswordDialog = true
            viewModel.clearPasswordNeeded()
        }
    }

    var saveSourcePath by rememberSaveable { mutableStateOf<String?>(null) }
    fun saveTo(destUri: Uri?) {
        val file = saveSourcePath?.let { File(it) } ?: return
        if (destUri == null) return
        viewModel.saveTo(file, destUri)
    }
    val saveFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PDF)) { saveTo(it) }
    val saveZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.ZIP)) { saveTo(it) }
    val saveJpegLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.JPEG)) { saveTo(it) }
    val savePngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PNG)) { saveTo(it) }
    val saveWebpLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.WEBP)) { saveTo(it) }
    val saveTextLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PLAIN_TEXT)) { saveTo(it) }

    val singleImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val tool = selectedTool
        if (uri == null || tool == null) return@rememberLauncherForActivityResult
        pendingUri = uri
        when (tool) {
            "crop_img" -> launchCropForUri(uri)
            "compress_img" -> showCompressImageDialog = true
            "resize_img" -> showResizeImageDialog = true
            "enhance_img" -> showEnhanceImagePage = true
            "img2text" -> showImageToTextPage = true
        }
    }
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty() && selectedTool == "convert_img") {
            pendingImageUris = uris
            showConvertImageDialog = true
        }
    }
    val saveExcelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.XLSX)) { saveTo(it) }
    val saveWordLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MimeTypes.DOCX)
    ) { saveTo(it) }

    /** "Save" on a result: the system's save dialog for the file's own type, then a copy is written there. */
    fun saveCopy(file: File) {
        saveSourcePath = file.absolutePath
        val name = file.name
        when (mimeFor(file)) {
            MimeTypes.ZIP -> saveZipLauncher.launchOrExplain(context, name)
            MimeTypes.PDF -> saveFileLauncher.launchOrExplain(context, name)
            MimeTypes.PNG -> savePngLauncher.launchOrExplain(context, name)
            MimeTypes.WEBP -> saveWebpLauncher.launchOrExplain(context, name)
            MimeTypes.PLAIN_TEXT -> saveTextLauncher.launchOrExplain(context, name)
            MimeTypes.DOCX -> saveWordLauncher.launchOrExplain(context, name)
            MimeTypes.XLSX -> saveExcelLauncher.launchOrExplain(context, name)
            else -> saveJpegLauncher.launchOrExplain(context, name)
        }
    }

    /** Opens a kept result: PDFs in ScanPro's viewer, anything else in an app the user picks. */
    fun openResultFile(file: File) {
        if (file.extension.equals("pdf", ignoreCase = true)) onOpenPdfViewer(Uri.fromFile(file), file.name)
        else openFile(context, file.absolutePath, mimeFor(file), file.name)
    }

    /** Opens [tool]'s options on [uri], a file that opens without a password (or an unlocked copy of one). */
    fun openTool(tool: String, uri: Uri) {
        selectedTool = tool
        pendingUri = uri
        when (tool) {
            "compress" -> showCompressDialog = true
            "pdf2img" -> showPdfToImagesDialog = true
            "protect" -> showPasswordDialog = true
            "unlock" -> viewModel.inspectForUnlock(uri)
            "repair" -> showRepairPage = true
            "split" -> showSplitDialog = true
            "organize", "extract", "rotate", DELETE_PAGES_ID -> { organizerMode = organiserModeFor(tool) ?: tool; showOrganizerSheet = true }
            // The name is a query to the file's provider, slow for a cloud file: asked off the main thread.
            "viewer" -> recentScope.launch { onOpenPdfViewer(uri, withContext(Dispatchers.IO) { viewModel.displayName(uri) }) }
            "fill" -> viewModel.openForm(uri)
            "ocr" -> showOcrDialog = true
            "page_numbers" -> showPageNumbersDialog = true
            "watermark" -> showWatermarkDialog = true
            "crop_img" -> launchCropForUri(uri)
            "compress_img" -> showCompressImageDialog = true
            "convert_img" -> {
                pendingImageUris = listOf(uri)
                showConvertImageDialog = true
            }
            "resize_img" -> showResizeImageDialog = true
            "enhance_img" -> showEnhanceImagePage = true
            "img2text" -> showImageToTextPage = true
            "sign" -> signViewModel.open(uri)
            "pdf2text" -> { pdfTextFormat = TextExportFormat.WORD; showPdfToTextDialog = true }
            "pdf2excel" -> { pdfTextFormat = TextExportFormat.EXCEL; showPdfToTextDialog = true }
            "blank_pages" -> viewModel.findBlankPages(uri)
            "greyscale" -> showGreyscaleDialog = true
            "invert_pdf" -> showInvertDialog = true
            "edit_pdf" -> editSession.start(uri, com.example.scanpro.feature.tools.edit.EditMode.EDIT_TEXT, locked = viewModel.isUnlockedCopy(uri))
            "flatten" -> showFlattenDialog = true
            "crop_pdf" -> showCropPdfDialog = true
            "redact" -> showRedactDialog = true
            "redact_box" -> showRedactBoxesEditor = true
            "annotate" -> editSession.start(uri, com.example.scanpro.feature.tools.edit.EditMode.MARK_UP, locked = viewModel.isUnlockedCopy(uri))
            "fill_scan" -> fillScanViewModel.open(uri)
            "straighten" -> straightenUri = uri
            "nup" -> showNupDialog = true
            "bookmarks" -> bookmarksViewModel.open(uri)
            "pdfa" -> showPdfADialog = true
            // From "Use with a tool": this file is the original; the changed one is picked on the page.
            "compare" -> compareFiles = listOf(uri, null)
            // One PDF sent here from a recent file or a result: a batch of one.
            "batch" -> { batchTrimmed = false; batchFiles = listOf(uri) }
            "header_footer" -> showHeaderFooterDialog = true
            "add_image" -> editSession.start(uri, com.example.scanpro.feature.tools.edit.EditMode.IMAGE, locked = viewModel.isUnlockedCopy(uri))
            // The PDF stays in pendingUri while the camera is open; the pages come back through scannedPages below.
            ADD_SCAN_ID -> onScanForTool?.invoke()
            "sanitise" -> showSanitisePage = true
            "extract_images" -> showExtractImagesPage = true
            "pdf_info" -> viewModel.openFileInfo(uri)
        }
    }
    /** Runs [tool] on [uri] with the last choices when the user asked for that (E11); false to open its options. */
    fun repeatIfPending(tool: String, uri: Uri): Boolean {
        val pending = repeatPending ?: return false
        repeatPending = null
        if (pending != tool) return false
        selectedTool = tool
        pendingUri = uri
        return viewModel.repeatOn(uri)
    }
    fun startTool(tool: String, uri: Uri) {
        // Tools that open the PDF's pages check for an open password first and ask for it, rather than failing later.
        if (tool in OPENS_PAGES) {
            selectedTool = tool
            viewModel.prepareTool(tool, uri)
        } else {
            // A tool that does not read an unlocked copy must not inherit its password.
            viewModel.forgetUnlockedSource()
            if (!repeatIfPending(tool, uri)) openTool(tool, uri)
        }
    }
    // Add scan to PDF: the camera's pages go after the last page of the PDF picked before it opened. With no such PDF
    // left (another tool picked, or its unlocked copy gone after the app was closed) they are kept as an unsaved scan.
    LaunchedEffect(scannedPages) {
        val scan = scannedPages ?: return@LaunchedEffect
        onScannedPagesTaken()
        val base = pendingUri?.takeIf { selectedTool == ADD_SCAN_ID }
            ?.takeIf { it.scheme != "file" || it.path?.let { path -> java.io.File(path).exists() } == true }
        if (base != null) viewModel.addScanToPdf(base, scan) else viewModel.keepScanUnsaved(scan)
    }
    // The viewer's Sign, Fill form and other menu items: the request is taken first, so a screen turn or a return to
    // this tab does not open the tool a second time. A file that can no longer be read (its grant from another app
    // gone after the app was closed) is reported by the tool's own read, the same as one picked here.
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        onOpenRequestTaken()
        startTool(request.toolId, request.uri)
    }
    val toolReady by viewModel.toolReady.collectAsStateWithLifecycle()
    LaunchedEffect(toolReady) {
        val target = toolReady ?: return@LaunchedEffect
        viewModel.clearToolReady()
        if (!repeatIfPending(target.tool, target.uri)) openTool(target.tool, target.uri)
    }
    val officePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) officeUri = uri
    }
    // File info and metadata (F243) takes any file, not only PDFs, and opens it straight away.
    val anyFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Retry and Repair after a failure act on pendingUri: without this they ran on the previous tool's file (F290).
        if (uri != null) { pendingUri = uri; viewModel.forgetUnlockedSource(); viewModel.openFileInfo(uri) }
    }
    val printFallback by viewModel.printFallback.collectAsStateWithLifecycle()
    val activityContext = LocalContext.current
    LaunchedEffect(printFallback) {
        val (html, name) = printFallback ?: return@LaunchedEffect
        viewModel.clearPrintFallback()
        com.example.scanpro.imaging.HtmlToPdf.printWithDialog(activityContext, html, name)
    }
    val singlePdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val tool = selectedTool
        if (uri == null) repeatPending = null
        if (uri == null || tool == null) return@rememberLauncherForActivityResult
        viewModel.rememberPdfs(listOf(uri))
        startTool(tool, uri)
    }
    var ordering by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    // The files in the order they were merged, until the merge finishes: a cancelled password prompt or a failure
    // brings the arranged list back instead of starting again from the picker (F290).
    var lastMergeOrder by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    // The page order chosen with it (N10), so the editor that comes back keeps "Alternate pages".
    var lastMergeInterleave by rememberSaveable { mutableStateOf(false) }
    var lastMergeReverse by rememberSaveable { mutableStateOf(true) }
    var imagesToOrder by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    var imagesToConvert by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>?>(null) }
    val multiPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && selectedTool == "merge") {
            viewModel.rememberPdfs(uris)
            lastMergeInterleave = false // a new set of files starts file after file
            ordering = uris
        } else if (uris.isNotEmpty() && selectedTool == "compare") {
            // The first two picked, in the order the picker gave them; Swap on the page sets which is which.
            viewModel.rememberPdfs(uris.take(2))
            compareFiles = listOf(uris[0], uris.getOrNull(1))
        } else if (uris.isNotEmpty() && selectedTool == "batch") {
            val kept = uris.take(com.example.scanpro.imaging.BatchTools.MAX_FILES)
            viewModel.rememberPdfs(kept)
            batchTrimmed = uris.size > kept.size
            batchFiles = kept
        }
    }
    val compareSlotPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val files = compareFiles
        if (uri != null && files != null) {
            viewModel.rememberPdfs(listOf(uri))
            compareFiles = files.toMutableList().also { while (it.size < 2) it += null }.also { it[compareSlot.coerceIn(0, 1)] = uri }
        }
    }
    val imagesPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty() && selectedTool == "img2pdf") {
            imagesToOrder = uris
        }
    }
    // Convert to PDF (P3-2): one picker for pictures and Office files; the pick goes on to the existing tool for its type.
    val convertPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || selectedTool != CONVERT_TO_PDF_ID) return@rememberLauncherForActivityResult
        when (convertToPdfRoute(uris.map { context.contentResolver.getType(it) })) {
            ConvertToPdfRoute.IMAGES -> { selectedTool = "img2pdf"; imagesToOrder = uris }
            ConvertToPdfRoute.OFFICE -> { selectedTool = "office"; officeUri = uris.first() }
            ConvertToPdfRoute.MIXED -> recentScope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.tools_convert_pdf_mixed)) }
            ConvertToPdfRoute.MANY_OFFICE -> recentScope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.tools_convert_pdf_one_office)) }
            null -> Unit
        }
    }
    // Files on this phone handed files over (F168): the same flow as picking them here.
    val handoff by com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.pending.collectAsStateWithLifecycle()
    LaunchedEffect(handoff) {
        val request = handoff ?: return@LaunchedEffect
        com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.pending.value = null
        selectedTool = request.tool
        when (request.tool) {
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.MERGE -> {
                viewModel.rememberPdfs(request.uris)
                lastMergeInterleave = false
                ordering = request.uris
            }
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.IMAGES_TO_PDF -> imagesToOrder = request.uris
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.OFFICE_TO_PDF -> request.uris.firstOrNull()?.let { officeUri = it }
        }
    }
    ordering?.let { picked ->
        MergeEditor(
            initialUris = picked,
            displayName = viewModel::displayName,
            onDismiss = { ordering = null },
            onConfirm = { inOrder, options ->
                ordering = null
                lastMergeOrder = inOrder
                // A tool that does not read an unlocked copy must not inherit its password (as in startTool).
                viewModel.forgetUnlockedSource()
                lastMergeInterleave = options.interleave
                if (options.interleave) lastMergeReverse = options.reverseSecond
                viewModel.merge(inOrder, options)
            },
            onPicked = viewModel::rememberPdfs,
            initialOptions = com.example.scanpro.imaging.MergeOptions(interleave = lastMergeInterleave, reverseSecond = lastMergeReverse)
        )
    }
    batchFiles?.let { picked ->
        PickedFileNames(picked, viewModel::displayName) { names ->
            BatchDialog(
                fileNames = names,
                trimmed = batchTrimmed,
                onDismiss = { batchFiles = null },
                onConfirm = { steps, password ->
                    batchFiles = null
                    viewModel.forgetUnlockedSource()
                    viewModel.batch(picked, steps, password)
                }
            )
        }
    }
    imagesToOrder?.let { picked ->
        ImagesToPdfEditor(
            initialUris = picked,
            displayName = viewModel::displayName,
            onDismiss = { imagesToOrder = null },
            onConfirm = { inOrder ->
                imagesToOrder = null
                imagesToConvert = inOrder
            }
        )
    }
    imagesToConvert?.let { images ->
        ImagesToPdfDialog(
            images = images,
            onDismiss = {
                // Back goes back one step, to the editor with the pages as arranged (crops, turns and filters are
                // already in these copies), instead of throwing that work away. The cache cleaner removes the copies.
                imagesToConvert = null
                imagesToOrder = images
            },
            onConfirm = { size, quality, margin ->
                imagesToConvert = null
                viewModel.forgetUnlockedSource()
                viewModel.imagesToPdf(images, size, quality, margin)
            }
        )
    }
    officeUri?.let { picked ->
        OfficeToPdfPage(
            uri = picked,
            onDismiss = { officeUri = null },
            onConfirm = {
                officeUri = null
                viewModel.forgetUnlockedSource()
                viewModel.officeToPdf(picked)
            }
        )
    }

    val openTool: (PdfToolCard) -> Unit = { tool ->
        selectedTool = tool.id
        when (tool.id) {
            "merge", "compare", "batch" -> multiPdfPicker.launchOrExplain(context, arrayOf("application/pdf"))
            "img2pdf" -> imagesPicker.launchOrExplain(context, "image/*")
            "office" -> officePicker.launchOrExplain(context, OFFICE_MIME_TYPES)
            CONVERT_TO_PDF_ID -> convertPicker.launchOrExplain(context, arrayOf("image/*") + OFFICE_MIME_TYPES)
            "pdf_info" -> anyFilePicker.launchOrExplain(context, arrayOf("*/*"))
            "crop_img", "compress_img", "resize_img", "enhance_img", "img2text" -> singleImagePicker.launchOrExplain(context, "image/*")
            "convert_img" -> multiImagePicker.launchOrExplain(context, "image/*")
            else -> singlePdfPicker.launchOrExplain(context, arrayOf(MimeTypes.PDF))
        }
    }
    // The first time a tile is tapped (F146), its introduction comes before the picker. Marked as seen on every way
    // out, so it never shows twice. Saveable, so turning the phone keeps it up.
    var introToolId by rememberSaveable { mutableStateOf<String?>(null) }
    var chooserTileId by rememberSaveable { mutableStateOf<String?>(null) }
    val launchTool: (PdfToolCard) -> Unit = { tool ->
        repeatPending = null
        if (tool.id in TOOL_CHOOSERS) chooserTileId = tool.id
        else if (toolIntro(tool.id) != null && FirstRunHints.isDue(context, FirstRunHints.toolKey(tool.id))) introToolId = tool.id
        else openTool(tool)
    }
    chooserTileId?.let { id -> CHOOSER_TILES.firstOrNull { it.id == id } }?.let { tile ->
        ToolChooser(
            tile = tile,
            onPick = { picked -> chooserTileId = null; launchTool(picked) },
            onDismiss = { chooserTileId = null }
        )
    }
    introToolId?.let { id ->
        val tool = ALL_TOOLS.firstOrNull { it.id == id }
        val intro = toolIntro(id)
        if (tool == null || intro == null) {
            introToolId = null
        } else {
            ToolIntroDialog(
                tool = tool,
                intro = intro,
                onContinue = {
                    FirstRunHints.markSeen(context, FirstRunHints.toolKey(id))
                    introToolId = null
                    openTool(tool)
                },
                onCancel = {
                    FirstRunHints.markSeen(context, FirstRunHints.toolKey(id))
                    introToolId = null
                }
            )
        }
    }

    PdfToolsScreen(
        recentPdfs = recentPdfs,
        onOpenPdfViewer = { uri, name ->
            recentScope.launch { if (viewModel.checkRecent(uri)) onOpenPdfViewer(uri, name) }
        },
        onLaunchTool = launchTool,
        onClearRecentPdfs = viewModel::clearRecentPdfs,
        onRemoveRecentPdf = { pdf -> viewModel.forgetPdf(pdf.uri) },
        onUseRecentPdfWithTool = { pdf, tool ->
            recentScope.launch { if (viewModel.checkRecent(pdf.uri)) startTool(tool, pdf.uri) }
        },
        toolResults = toolResults,
        onOpenResult = { openResultFile(it.file) },
        onShareResult = { item ->
            val mime = mimeFor(item.file)
            if (mime != MimeTypes.ZIP) {
                shareFile(context, item.file.absolutePath, mime, item.name)
            } else {
                recentScope.launch {
                    val parts = withContext(Dispatchers.IO) { unpackForSharing(context.cacheDir, item.file) }
                    if (parts == null) shareFile(context, item.file.absolutePath, mime, item.name)
                    else shareFile(context, parts.first().absolutePath, sharedMimeFor(parts), item.name, parts.drop(1).map { it.absolutePath })
                }
            }
        },
        onSaveResult = { saveCopy(it.file) },
        onUseResultWithTool = { item, tool -> startTool(tool.id, Uri.fromFile(item.file)) },
        onDeleteResult = { item -> viewModel.deleteResultWithUndo(item.file) },
        bottomBar = bottomBar,
        snackbarHostState = snackbarHostState,
        // The organiser and Sign PDF are drawn in this tab rather than in a window of their own, so while one is open
        // the landing's title and the bottom bar make way for it (they showed above and below the editor).
        editorOpen = (showOrganizerSheet && pendingUri != null && selectedTool != null) || signOpen,
        overlayContent = {
            // Sign PDF fills the screen; the progress and result dialogs below are drawn over it.
            SignPdfScreen(
                viewModel = signViewModel,
                busy = toolRunning,
                onSign = { source, placements, name -> viewModel.signPdf(source, placements, name) },
                onClosed = viewModel::forgetUnlockedSource
            )

            editSessionState?.let { session ->
                if (savingEditor != EDITOR_EDIT_SESSION) {
                    // Looked up off the main thread: a slow provider (a cloud drive) froze the screen as the editor opened.
                    val sourceName by produceState("", session.source) {
                        value = withContext(Dispatchers.IO) { PdfToolsEngine.sourceBaseName(context, Uri.parse(session.source)) }
                    }
                    // Save to the original (PLAN-edit-3): offered only when the opened PDF can be written; a signed one warns first.
                    val original by produceState<Uri?>(null, session.source, session.locked) {
                        value = withContext(Dispatchers.IO) { viewModel.originalToOverwrite(Uri.parse(session.source), session.locked) }
                    }
                    val originalSigned by produceState(false, session.source, original) {
                        value = original != null &&
                            withContext(Dispatchers.IO) { com.example.scanpro.imaging.isDigitallySigned(context, Uri.parse(session.source)) }
                    }
                    com.example.scanpro.feature.tools.edit.EditPdfShell(
                        session = editSession,
                        text = editPdfChanges,
                        annotate = annotateViewModel,
                        fileName = sourceName,
                        onSave = { state, pending, name ->
                            savingEditor = EDITOR_EDIT_SESSION
                            viewModel.saveEditSession(Uri.parse(state.base), pending, name, state.locked, state.notes, editSession::write)
                        },
                        onClosed = viewModel::forgetUnlockedSource,
                        onSaveToOriginal = original?.let { target ->
                            { state, pending ->
                                savingEditor = EDITOR_EDIT_SESSION
                                viewModel.saveEditSession(
                                    Uri.parse(state.base), pending, sourceName, state.locked, state.notes, editSession::write, overwrite = target
                                )
                            }
                        },
                        originalSigned = originalSigned
                    )
                }
            }

            if (fillScanState.uri != null && savingEditor != EDITOR_FILL_SCAN) {
                FillScanEditor(
                    viewModel = fillScanViewModel,
                    onDismiss = fillScanViewModel::close,
                    onConfirm = { source, entries -> savingEditor = EDITOR_FILL_SCAN; viewModel.fillScannedForm(source, entries) }
                )
            }

            straightenUri?.let { source ->
                StraightenPagesEditor(
                    uri = source,
                    onDismiss = { straightenUri = null },
                    onConfirm = { angles -> straightenUri = null; viewModel.straightenPages(source, angles) }
                )
            }
            if (bookmarksState.uri != null && savingEditor != EDITOR_BOOKMARKS) {
                BookmarksEditorPage(
                    state = bookmarksState,
                    actions = bookmarksViewModel.actions(),
                    onDismiss = bookmarksViewModel::close,
                    onSave = {
                        val source = bookmarksState.uri
                        if (source != null) {
                            savingEditor = EDITOR_BOOKMARKS
                            viewModel.saveBookmarks(source, bookmarksState.bookmarks)
                        }
                    }
                )
            }

            if (toolRunning) ToolProgressHost(viewModel.progress, onCancel = viewModel::cancel)

            activeCropSourcePath?.let { stagedPath ->
                // A straight crop with aspect ratios, turn and mirror (F193), in the picture's own format.
                ImageCropEditor(
                    sourcePath = stagedPath,
                    onDismiss = {
                        cropScope.launch(Dispatchers.IO) { File(stagedPath).delete() }
                        activeCropSourcePath = null
                        activeCropUri = null
                        cropReturn = null
                    },
                    onConfirm = { spec ->
                        val originalUri = activeCropUri
                        val target = cropReturn
                        activeCropSourcePath = null
                        activeCropUri = null
                        cropReturn = null
                        if (originalUri != null) {
                            if (target != null) {
                                // In the view model, which survives a screen turn; the result comes back through
                                // [precrop] below. A crop that fails says so instead of ending the app.
                                viewModel.precropImage(stagedPath, spec, target)
                            } else {
                                cropScope.launch(Dispatchers.IO) { File(stagedPath).delete() }
                                viewModel.cropImageRect(originalUri, spec)
                            }
                        } else {
                            cropScope.launch(Dispatchers.IO) { File(stagedPath).delete() }
                        }
                    }
                )
            }

            failure?.let { reason ->
                val failedTool = selectedTool
                val failedUri = pendingUri
                val card = ALL_TOOLS.firstOrNull { it.id == failedTool }
                ToolFailureDialog(
                    message = reason,
                    onRetry = if (failedTool in RETRYABLE_TOOLS && failedUri != null) {
                        { viewModel.clearFailure(); startTool(failedTool!!, failedUri) }
                    } else null,
                    onChooseAnother = if (card != null && (failedTool in RETRYABLE_TOOLS || failedTool in MULTI_FILE_TOOLS)) {
                        {
                            viewModel.clearFailure()
                            val arranged = lastMergeOrder
                            val compared = lastCompare
                            if (failedTool == "merge" && arranged != null) ordering = arranged
                            else if (failedTool == "compare" && compared != null) compareFiles = compared
                            else launchTool(card)
                        }
                    } else null,
                    // A PDF that can't be read gets one more chance: Repair rewrites it with the forgiving parser and,
                    // failing that, keeps the pages the system renderer can still draw (owner's clean-up: no Repair tile).
                    onRepair = if (failedTool in RETRYABLE_TOOLS && failedTool !in IMAGE_INPUT_TOOLS && failedTool != "repair" && failedUri != null) {
                        { viewModel.clearFailure(); selectedTool = "repair"; viewModel.repair(failedUri) }
                    } else null,
                    onDismiss = {
                        viewModel.clearFailure()
                        // The Edit PDF screen is still open on the unlocked copy (a failed save shows the editor again): keep it and
                        // its password, or the next Save would write an open copy of a protected PDF.
                        if (formSession == null && !signOpen && editSessionState == null) viewModel.forgetUnlockedSource()
                    }
                )
            }

            LaunchedEffect(lastResult) {
                if (lastResult != null) {
                    lastMergeOrder = null
                    lastMergeInterleave = false
                    lastCompare = null
                    OPTION_PAGES.forEach(optionsMemory::removeState)
                }
            }
            lastResult?.let { result ->
                ResultDialog(
                    result = result,
                    onDismiss = viewModel::clearResult,
                    onView = {
                        val file = result.outputFile
                        viewModel.clearResult()
                        if (file.extension.equals("pdf", ignoreCase = true)) onOpenPdfViewer(Uri.fromFile(file), file.name)
                        else openFile(context, file.absolutePath, mimeFor(file), file.name)
                    },
                    // A protected result would only ask for its password again, so nothing is offered after Protect.
                    nextTools = if (selectedTool == "protect") emptyList() else nextToolsFor(result.outputFile.extension, selectedTool),
                    onContinue = { next ->
                        val file = result.outputFile
                        viewModel.clearResult()
                        startTool(next.id, Uri.fromFile(file))
                    },
                    onSaveAs = { saveCopy(result.outputFile) },
                    offerSaveToPhotos = selectedTool == "pdf2img" || selectedTool == "extract_images",
                    onRepeat = ALL_TOOLS.firstOrNull { it.id == selectedTool }
                        ?.takeIf { card -> repeatTool != null && sameRepeatTool(repeatTool, card.id) }
                        ?.let { card -> { viewModel.clearResult(); repeatPending = card.id; openTool(card) } }
                )
            }

            val uri = pendingUri
            if (showCompressDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showCompressDialog") {
                    CompressPdfDialog(
                        context = context,
                        uri = uri,
                        onDismiss = { showCompressDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { preset, customTargetBytes ->
                            showCompressDialog = false
                            viewModel.compress(uri, preset, customTargetBytes)
                        }
                    )
                }
            }

            if (showWatermarkDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showWatermarkDialog") {
                    WatermarkEditor(
                        uri = uri,
                        onDismiss = { showWatermarkDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { config ->
                            showWatermarkDialog = false
                            viewModel.watermarkPdf(uri, config)
                        },
                        onRemove = {
                            showWatermarkDialog = false
                            viewModel.removeWatermark(uri)
                        }
                    )
                }
            }

            if (showPageNumbersDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPageNumbersDialog") {
                    PageNumbersPdfDialog(
                        uri = uri,
                        onDismiss = { showPageNumbersDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { config ->
                            showPageNumbersDialog = false
                            viewModel.addPageNumbers(uri, config)
                        },
                        onRemove = {
                            showPageNumbersDialog = false
                            viewModel.removePageNumbers(uri)
                        }
                    )
                }
            }

            if (showCompressImageDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showCompressImageDialog") {
                    CompressImageDialog(
                        context = context,
                        uri = uri,
                        onDismiss = { showCompressImageDialog = false },
                        onCrop = {
                            showCompressImageDialog = false
                            launchCropForUri(uri, CROP_RETURN_COMPRESS)
                        },
                        onConfirm = { config ->
                            showCompressImageDialog = false
                            viewModel.compressImage(uri, config)
                        }
                    )
                }
            }

            pendingImageUris?.let { uris ->
                if (showConvertImageDialog && uris.isNotEmpty()) {
                    ConvertImageDialog(
                        uris = uris,
                        onDismiss = {
                            showConvertImageDialog = false
                            deleteTempPrecrop(*uris.toTypedArray())
                            pendingImageUris = null
                        },
                        onCropImage = { index ->
                            val targetUri = uris[index]
                            showConvertImageDialog = false
                            launchCropForUri(targetUri, CROP_RETURN_CONVERT + index)
                        },
                        onConfirm = { format, quality ->
                            showConvertImageDialog = false
                            val currentUris = pendingImageUris ?: uris
                            pendingImageUris = null
                            viewModel.convertImage(currentUris, format, quality)
                        },
                        onConvertToPdf = {
                            showConvertImageDialog = false
                            val currentUris = pendingImageUris ?: uris
                            pendingImageUris = null
                            viewModel.forgetUnlockedSource()
                            viewModel.imagesToPdf(currentUris, PdfPageSize.AUTO, PdfQuality.HIGH)
                        }
                    )
                }
            }

            if (showResizeImageDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showResizeImageDialog") {
                    ResizeImageDialog(
                        context = context,
                        uri = uri,
                        onDismiss = {
                            showResizeImageDialog = false
                            deleteTempPrecrop(uri)
                        },
                        onCrop = {
                            showResizeImageDialog = false
                            launchCropForUri(uri, CROP_RETURN_RESIZE)
                        },
                        onConfirm = { config ->
                            showResizeImageDialog = false
                            viewModel.resizeImage(uri, config)
                        }
                    )
                }
            }

            if (showEnhanceImagePage && uri != null) {
                optionsMemory.SaveableStateProvider("showEnhanceImagePage") {
                    EnhanceImagePage(
                        context = context,
                        uri = uri,
                        onDismiss = { showEnhanceImagePage = false },
                        onConfirm = { config ->
                            showEnhanceImagePage = false
                            viewModel.enhanceImage(uri, config)
                        }
                    )
                }
            }

            if (showImageToTextPage && uri != null) {
                optionsMemory.SaveableStateProvider("showImageToTextPage") {
                    ImageToTextPage(
                        context = context,
                        uri = uri,
                        onDismiss = { showImageToTextPage = false },
                        onConfirm = { script ->
                            showImageToTextPage = false
                            viewModel.imageToText(uri, script)
                        }
                    )
                }
            }

            if (showExtractImagesPage && uri != null) {
                ExtractImagesPage(
                    uri = uri,
                    onDismiss = { showExtractImagesPage = false; viewModel.forgetUnlockedSource() },
                    onConfirm = { showExtractImagesPage = false; viewModel.extractImages(uri) },
                    onConfirmChosen = { dir, chosen -> showExtractImagesPage = false; viewModel.saveChosenImages(uri, dir, chosen) }
                )
            }

            if (showRepairPage && uri != null) {
                RepairPage(
                    uri = uri,
                    onDismiss = { showRepairPage = false },
                    onConfirm = { showRepairPage = false; viewModel.repair(uri) }
                )
            }

            if (showPdfToImagesDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfToImagesDialog") {
                    PdfToImagesDialog(
                        uri = uri,
                        onDismiss = { showPdfToImagesDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { format, pages, scale ->
                            showPdfToImagesDialog = false
                            viewModel.pdfToImages(uri, format, pages, scale)
                        }
                    )
                }
            }

            unlockNotice?.let { (noticeUri, protection) ->
                val restricted = protection == PdfProtection.RESTRICTED_ONLY
                AlertDialog(
                    onDismissRequest = viewModel::clearUnlockNotice,
                    icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = { Text(stringResource(if (restricted) R.string.tools_unlock_no_open_password_title else R.string.tools_unlock_no_password_title)) },
                    text = {
                        Text(
                            stringResource(if (restricted) R.string.tools_unlock_restricted_body else R.string.tools_unlock_nothing_body)
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.clearUnlockNotice()
                            if (restricted) {
                                viewModel.unlock(noticeUri, "")
                            } else {
                                pendingUri = noticeUri
                                selectedTool = "protect"
                                showPasswordDialog = true
                            }
                        }) { Text(stringResource(if (restricted) R.string.tools_unlock_remove_restrictions else R.string.tools_unlock_set_password)) }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                viewModel.clearUnlockNotice()
                                onOpenPdfViewer(noticeUri, pdfDocumentTitle)
                            }) { Text(stringResource(R.string.tools_view_pdf)) }
                            TextButton(onClick = viewModel::clearUnlockNotice) { Text(stringResource(R.string.common_cancel)) }
                        }
                    }
                )
            }

            if (showPasswordDialog && uri != null && selectedTool != null) {
                val isProtect = selectedTool == "protect"
                PasswordDialog(
                    isProtect = isProtect,
                    fileUri = uri,
                    initialError = if (!isProtect && wrongPassword) stringResource(R.string.tools_wrong_password_try_again) else null,
                    // The same file, now in Unlock: once unlocked, the copy can be protected with a new password.
                    onUnlockInstead = if (isProtect) ({ selectedTool = "unlock" }) else null,
                    onDismiss = { showPasswordDialog = false; viewModel.clearWrongPassword() },
                    onConfirm = { pwd ->
                        showPasswordDialog = false
                        viewModel.clearWrongPassword()
                        if (isProtect) viewModel.protect(uri, pwd) else viewModel.unlock(uri, pwd)
                    }
                )
            }

            mergePassword?.let { request ->
                key(request.attempt) {
                    PasswordDialog(
                        isProtect = false,
                        mergeFileName = request.fileName,
                        initialError = if (request.wrongPassword) stringResource(R.string.tools_wrong_password_try_again) else null,
                        onDismiss = { viewModel.cancelMergePassword(); ordering = request.uris },
                        onConfirm = viewModel::submitMergePassword
                    )
                }
            }

            // PDF to text or Insert pages reached a protected file. Keyed by the question, so a retry starts with an empty field.
            sourcePassword?.let { request ->
                key(request.attempt) {
                    SourcePasswordDialog(
                        request = request,
                        onDismiss = { repeatPending = null; viewModel.cancelSourcePassword() },
                        onConfirm = viewModel::submitSourcePassword
                    )
                }
            }

            if (showPdfToTextDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfToTextDialog") {
                    PdfToTextDialog(
                        uri = uri,
                        initialFormat = pdfTextFormat,
                        onDismiss = { showPdfToTextDialog = false },
                        onConfirm = { format, script, oneSheet ->
                            showPdfToTextDialog = false
                            viewModel.pdfToText(uri, format, script, oneSheet = oneSheet)
                        }
                    )
                }
            }

            if (showOcrDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showOcrDialog") {
                    OcrScriptDialog(
                        uri = uri,
                        onDismiss = { showOcrDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { script ->
                            showOcrDialog = false
                            viewModel.makeSearchable(uri, script)
                        }
                    )
                }
            }

            formWithoutFields?.let { uri ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissFormWithoutFields() },
                    icon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                    title = { Text(stringResource(R.string.tools_fill_no_fields_title)) },
                    text = { Text(stringResource(R.string.tools_fill_no_fields_body_scan)) },
                    // A form with no fields is usually a scanned or printed one: Fill scanned form (N8) finds its lines
                    // and boxes; typing or signing anywhere stays on offer. Tapping outside or Back closes the dialog.
                    confirmButton = {
                        Button(onClick = {
                            // Keep the unlocked copy (F599): the tool opened next reads it, and it used to be deleted here,
                            // so a protected PDF without fields then failed with "couldn't open".
                            viewModel.dismissFormWithoutFields(keepWorkingCopy = true)
                            selectedTool = "fill_scan"
                            fillScanViewModel.open(uri)
                        }) { Text(stringResource(R.string.tools_fill_no_fields_scan_action)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            viewModel.dismissFormWithoutFields(keepWorkingCopy = true)
                            selectedTool = "sign"
                            signViewModel.open(uri)
                        }) { Text(stringResource(R.string.tools_fill_no_fields_action)) }
                    }
                )
            }

            formSession?.let { session ->
                FormFillDialog(
                    session = session,
                    onValueChange = viewModel::updateFormValue,
                    onSave = viewModel::saveForm,
                    onClose = viewModel::closeForm
                )
            }

            blankPagesFound?.let { found ->
                BlankPagesDialog(found = found, onDismiss = viewModel::clearBlankPages, onRemove = { ticked -> viewModel.removeBlankPages(found.copy(blankPages = ticked)) })
            }

            if (showGreyscaleDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showGreyscaleDialog") {
                    RecolourPdfPage(
                        uri = uri,
                        invert = false,
                        onDismiss = { showGreyscaleDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { showGreyscaleDialog = false; viewModel.greyscale(uri) }
                    )
                }
            }

            if (showRedactBoxesEditor && uri != null) {
                RedactBoxesEditor(
                    uri = uri,
                    onDismiss = { showRedactBoxesEditor = false; viewModel.forgetUnlockedSource() },
                    onConfirm = { boxes -> showRedactBoxesEditor = false; viewModel.redactBoxes(uri, boxes) }
                )
            }

            if (showNupDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showNupDialog") {
                    NupDialog(
                        uri = uri,
                        onDismiss = { showNupDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { perSheet -> showNupDialog = false; viewModel.nup(uri, perSheet) }
                    )
                }
            }

            if (showPdfADialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfADialog") {
                    val name by produceState<String?>(null, uri) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { viewModel.displayName(uri) }.getOrNull() }
                    }
                    PdfAExportPage(
                        fileName = name,
                        onDismiss = { showPdfADialog = false },
                        onConfirm = { showPdfADialog = false; viewModel.exportPdfA(uri) }
                    )
                }
            }

            compareFiles?.let { files ->
                optionsMemory.SaveableStateProvider("showCompareDialog") {
                    ComparePdfsPage(
                        files = files,
                        displayName = viewModel::displayName,
                        onPick = { slot -> compareSlot = slot; compareSlotPicker.launchOrExplain(context, arrayOf("application/pdf")) },
                        onSwap = { compareFiles = listOf(files.getOrNull(1), files.getOrNull(0)) },
                        onDismiss = { compareFiles = null },
                        onConfirm = { original, changed, ignoreCase ->
                            compareFiles = null
                            lastCompare = listOf(original, changed)
                            selectedTool = "compare"
                            viewModel.forgetUnlockedSource()
                            viewModel.compare(original, changed, ignoreCase)
                        }
                    )
                }
            }

            if (showSanitisePage && uri != null) {
                optionsMemory.SaveableStateProvider("showSanitisePage") {
                    SanitisePdfPage(
                        uri = uri,
                        onDismiss = { showSanitisePage = false },
                        onConfirm = { chosen -> showSanitisePage = false; viewModel.sanitise(uri, chosen) }
                    )
                }
            }

            if (showHeaderFooterDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showHeaderFooterDialog") {
                    HeaderFooterDialog(
                        uri = uri,
                        onDismiss = { showHeaderFooterDialog = false },
                        onConfirm = { config -> showHeaderFooterDialog = false; viewModel.headerFooter(uri, config) }
                    )
                }
            }

            if (showCropPdfDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showCropPdfDialog") {
                    CropPdfDialog(
                        uri = uri,
                        onDismiss = { showCropPdfDialog = false },
                        onConfirm = { options -> showCropPdfDialog = false; viewModel.cropPdf(uri, options) },
                        onConfirmPlan = { plan -> showCropPdfDialog = false; viewModel.cropPdfPlan(uri, plan) }
                    )
                }
            }

            if (showRedactDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showRedactDialog") {
                    RedactDialog(
                        uri = uri,
                        onDismiss = { showRedactDialog = false },
                        onConfirm = { terms, matchCase, wholeWords -> showRedactDialog = false; viewModel.redact(uri, terms, matchCase, wholeWords) }
                    )
                }
            }

            if (showInvertDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showInvertDialog") {
                    RecolourPdfPage(
                        uri = uri,
                        invert = true,
                        onDismiss = { showInvertDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { showInvertDialog = false; viewModel.invertColors(uri) }
                    )
                }
            }

            if (showFlattenDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showFlattenDialog") {
                    FlattenPage(
                        uri = uri,
                        onDismiss = { showFlattenDialog = false },
                        onConfirm = { showFlattenDialog = false; viewModel.flatten(uri) }
                    )
                }
            }

            fileInfo?.let { session ->
                // Keyed by the file, so pending edits never carry over to the next file.
                key(session.uri) {
                    FileInfoScreen(
                        session = session,
                        onDismiss = viewModel::closeFileInfo,
                        onSave = { edit -> viewModel.saveFileInfo(session, edit) },
                        onExport = { json -> viewModel.exportFileInfo(session, json) },
                        onCheckSignatures = viewModel::checkSignaturesWithPassword
                    )
                }
            }

            if (showSplitDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showSplitDialog") {
                    SplitDialog(
                        uri = uri,
                        onDismiss = { showSplitDialog = false; viewModel.forgetUnlockedSource() },
                        onConfirm = { mode, rangesText, everyN, maxBytes ->
                            showSplitDialog = false
                            viewModel.split(uri, mode, rangesText, everyN, maxBytes)
                        }
                    )
                }
            }

            val tool = selectedTool
            if (showOrganizerSheet && uri != null && tool != null) {
                PdfPageOrganizerSheet(
                    uri = uri,
                    mode = organizerMode,
                    onModeChange = { organizerMode = it },
                    onClose = { showOrganizerSheet = false; viewModel.forgetUnlockedSource() },
                    onApply = { pageSpecs, extractedIndices, rotationsMap ->
                        showOrganizerSheet = false
                        viewModel.organize(organizerMode, uri, pageSpecs, extractedIndices, rotationsMap)
                    },
                    onInsertPages = { kept -> insertBase = kept.flatMap { listOf(it.originalIndex, it.rotationDegrees) } },
                    // Same PDF (an unlocked copy stays in use), so the unlocked source is not forgotten here.
                    onOpenTool = { other -> showOrganizerSheet = false; openTool(other, uri) }
                )
            }

            insertBase?.let { flat ->
                InsertPagesDialog(
                    baseUri = uri,
                    keptPages = flat.size / 2,
                    nameOf = viewModel::displayName,
                    onDismiss = { insertBase = null },
                    onConfirm = { insertion ->
                        insertBase = null
                        showOrganizerSheet = false
                        if (uri != null) viewModel.insertPages(uri, flat.chunked(2).map { (index, turn) -> PageSpec(index, turn) }, insertion)
                    }
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    recentPdfs: List<RecentPdf>,
    onOpenPdfViewer: (Uri, String) -> Unit = { _, _ -> },
    onLaunchTool: (PdfToolCard) -> Unit = {},
    onClearRecentPdfs: () -> Unit = {},
    onRemoveRecentPdf: (RecentPdf) -> Unit = {},
    onUseRecentPdfWithTool: (RecentPdf, String) -> Unit = { _, _ -> },
    toolResults: List<ToolResultFile> = emptyList(),
    onOpenResult: (ToolResultFile) -> Unit = {},
    onShareResult: (ToolResultFile) -> Unit = {},
    onSaveResult: (ToolResultFile) -> Unit = {},
    onUseResultWithTool: (ToolResultFile, PdfToolCard) -> Unit = { _, _ -> },
    onDeleteResult: (ToolResultFile) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    /** A full-screen editor drawn by [overlayContent] owns the screen: no title bar or bottom bar around it. */
    editorOpen: Boolean = false,
    overlayContent: @Composable () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(ALL_CATEGORIES) }
    val toolsMemory = rememberToolsMemory()
    var showAllResults by rememberSaveable { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // F140: Home's "See all" for opened PDFs or tool results opens this tab at that list. The request waits until the list
    // it points at has loaded, then is taken once.
    val focus by ToolsFocusRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(focus, toolResults.isNotEmpty(), recentPdfs.isNotEmpty()) {
        val target = focus ?: return@LaunchedEffect
        val ready = if (target == ToolsFocus.RESULTS) toolResults.isNotEmpty() else recentPdfs.isNotEmpty()
        if (!ready) return@LaunchedEffect
        ToolsFocusRequest.pending.value = null
        query = ""
        if (target == ToolsFocus.RESULTS) showAllResults = true
        listState.scrollToKey(target.key)
    }
    // R61: like Library and Settings, the bar takes the surfaceContainer tint once the list scrolls under it. The offset
    // is reset on a tab switch or a jump, where the list's own position changes without a scroll the bar saw.
    val scrollBehavior = androidx.compose.material3.TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(toolsMemory.tab, focus) { scrollBehavior.state.contentOffset = 0f }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!editorOpen) {
                TopAppBar(
                    title = { Text(stringResource(R.string.tools_screen_title)) },
                    scrollBehavior = scrollBehavior,
                    colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            }
        },
        bottomBar = { if (!editorOpen) bottomBar() },
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = if (!editorOpen) ScanButtonRaise else 0.dp)) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            // Tools redesign (2026-11-16): three compact tiles to a row on a phone (six on a wide window), so a section
            // fits on one screen instead of three. Two wide cards with their descriptions remain for large text, where
            // three columns would cut the names.
            val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
            val toolColumns = when {
                com.example.scanpro.navigation.isWideWindow() -> if (largeText) 4 else 6
                largeText -> 2
                else -> 3
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                modifier = Modifier.fillMaxSize().widthIn(max = 1100.dp).testTag("tools-list")
            ) {
                // PDF and Images tabs (2026-12-06). Search looks at every tool on both tabs, so the tabs stay as they are
                // while a query is typed.
                item(key = "tabs") { ToolsTabs(toolsMemory.tab, onSelect = { toolsMemory.selectTab(it); category = ALL_CATEGORIES }) }
                item(key = "search") { ToolSearchField(query, onQueryChange = { query = it }, modifier = Modifier.padding(top = 4.dp)) }
                // Narrowing by category only makes sense while not searching (a search looks at every tool) and on the
                // PDF tab (the Images tab is one short group).
                if (query.isBlank() && toolsMemory.tab == ToolsTab.PDF) {
                    item(key = "categories") { Box(Modifier.padding(top = 12.dp)) { ToolCategoryChips(category, onSelect = { category = it }) } }
                }
                toolsLanding(query, category, toolsMemory, perRow = toolColumns, tab = toolsMemory.tab, onClearSearch = { query = "" }, onLaunch = onLaunchTool)
                // Everything the tools made, kept until deleted (iLovePDF's "Processed files"); hidden while searching tools.
                if (toolResults.isNotEmpty() && query.isBlank()) {
                    item(key = "results-header") {
                        val more = toolResults.size > RESULTS_SHOWN
                        FileSectionHeader(
                            title = stringResource(R.string.tools_results_title),
                            action = when {
                                !more -> null
                                showAllResults -> stringResource(R.string.tools_results_show_less)
                                else -> stringResource(R.string.tools_results_show_all, toolResults.size)
                            },
                            onAction = { showAllResults = !showAllResults }
                        )
                    }
                    val shown = if (showAllResults) toolResults else toolResults.take(RESULTS_SHOWN)
                    items(shown, key = { "result:" + it.file.path }, contentType = { "tool_result" }) { item ->
                        // A new result fades in at the top and a deleted one fades out while the rest glide up (F146).
                        Box(Modifier.animateItem()) {
                            ToolResultRow(
                                item = item,
                                onOpen = { onOpenResult(item) },
                                onShare = { onShareResult(item) },
                                onSave = { onSaveResult(item) },
                                onUseWith = { tool -> onUseResultWithTool(item, tool) },
                                onDelete = { onDeleteResult(item) }
                            )
                        }
                    }
                }
                if (recentPdfs.isNotEmpty()) {
                    item(key = "recent-header") {
                        RecentPdfsHeader(onClear = onClearRecentPdfs)
                    }
                    items(recentPdfs, key = { it.uri.toString() }, contentType = { "recent_pdf" }) { pdf ->
                        Box(Modifier.animateItem()) {
                            RecentPdfRow(
                                pdf = pdf,
                                onOpen = { onOpenPdfViewer(pdf.uri, pdf.name) },
                                onUseWith = { tool -> onUseRecentPdfWithTool(pdf, tool) },
                                onRemove = { onRemoveRecentPdf(pdf) }
                            )
                        }
                    }
                }
            }
            overlayContent()
        }
    }
}

/** How many results the Tools screen lists before "Show all". */
private const val RESULTS_SHOWN = 5

/** Tools that work on one picked file, so a failed run can be tried again with the same file. */
private val RETRYABLE_TOOLS = setOf(
    "compress", "pdf2img", "protect", "unlock", "repair", "split", "organize", DELETE_PAGES_ID, "extract", "rotate", "ocr", "page_numbers",
    "watermark", "crop_img", "compress_img", "resize_img", "enhance_img", "img2text", "pdf2text", "pdf2excel",
    "blank_pages", "greyscale", "invert_pdf", "edit_pdf", "flatten", "extract_images", "pdf_info", "crop_pdf", "redact", "redact_box", "annotate", "fill_scan", "straighten", "nup", "header_footer",
    "add_image", ADD_SCAN_ID, "sanitise",
    "bookmarks", "pdfa"
)

/** Tools whose input is a picture, not a PDF: their failures are never offered Repair. */
private val IMAGE_INPUT_TOOLS = setOf("crop_img", "compress_img", "resize_img", "convert_img", "enhance_img", "img2text")

/** Tools that start from several files or from a document that is not a PDF: after a failure they can only be picked again. */
private val MULTI_FILE_TOOLS = setOf("merge", "compare", "img2pdf", "office", "convert_img", "batch")

/**
 * Tools that open one PDF's pages and so need it unlocked: a protected file is asked about once and an unlocked working
 * copy is used. Sign and PDF to Word/Excel/text ask for themselves; Unlock, Protect and Repair deal with protection.
 */
private val OPENS_PAGES = setOf(
    "compress", "pdf2img", "split", "organize", DELETE_PAGES_ID, "extract", "rotate", "fill", "ocr", "page_numbers", "watermark",
    "blank_pages", "greyscale", "invert_pdf", "edit_pdf", "flatten", "extract_images", "pdf_info", "crop_pdf", "redact", "redact_box", "annotate", "fill_scan", "straighten", "nup", "header_footer",
    "add_image", ADD_SCAN_ID, "sanitise",
    "bookmarks", "pdfa"
)

internal fun mimeFor(file: File): String = when (file.extension.lowercase()) {
    "png" -> MimeTypes.PNG
    "jpg", "jpeg" -> MimeTypes.JPEG
    "webp" -> MimeTypes.WEBP
    "zip" -> MimeTypes.ZIP
    "txt" -> MimeTypes.PLAIN_TEXT
    "docx" -> MimeTypes.DOCX
    "xlsx" -> MimeTypes.XLSX
    "pptx" -> MimeTypes.PPTX
    "pdf" -> MimeTypes.PDF
    "json" -> "application/json"
    "csv" -> "text/csv"
    // Any other file a tool hands back (File info saves copies of every kind): its own type, never "PDF" by default.
    else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
}

/**
 * Hands [content] the names of [files]. Each name is a query to the file's provider, slow for a cloud file and made for
 * up to BatchTools.MAX_FILES files, so they are read off the main thread one at a time (read in composition, they froze
 * the screen), with [provisionalName] until each arrives. Read here rather than in the Tools screen's body, so each
 * name that arrives recomposes only [content].
 */
@Composable
private fun PickedFileNames(files: List<Uri>, displayName: (Uri) -> String, content: @Composable (List<String>) -> Unit) {
    val fallback = stringResource(R.string.tools_file_fallback_name)
    var names by remember(files) { mutableStateOf(files.map { provisionalName(it, fallback) }) }
    LaunchedEffect(files) {
        files.forEachIndexed { index, uri ->
            val name = withContext(Dispatchers.IO) { displayName(uri) }
            names = names.toMutableList().also { it[index] = name }
        }
    }
    content(names)
}

/**
 * A picked file's name to show until its provider answers: the end of its address when that looks like a file name (a
 * file on the phone), else [fallback], since an id such as "msf:24" means nothing to a person.
 */
private fun provisionalName(uri: Uri, fallback: String): String =
    uri.lastPathSegment.orEmpty().substringAfterLast('/').substringBeforeLast('.', "").trim().ifBlank { fallback }

/** Keeps the two Compare PDFs slots through a rotation; an empty slot is saved as an empty string. */
private val SlotUriListSaver = androidx.compose.runtime.saveable.Saver<List<Uri?>?, java.util.ArrayList<String>>(
    save = { list -> list?.let { java.util.ArrayList(it.map { uri -> uri?.toString().orEmpty() }) } },
    restore = { saved -> saved.map { s -> s.takeIf { it.isNotEmpty() }?.let(Uri::parse) } }
)

/** Keeps the files picked for Merge or Images to PDF through a rotation (null when nothing is picked). */
private val UriListSaver = androidx.compose.runtime.saveable.Saver<List<Uri>?, java.util.ArrayList<String>>(
    save = { list -> list?.let { java.util.ArrayList(it.map(Uri::toString)) } },
    restore = { saved -> saved.map(Uri::parse) }
)

@Preview(name = "PDF Tools Screen Light")
@Composable
fun PdfToolsScreenPreview() {
    ScanProTheme(themeMode = ThemeMode.LIGHT) {
        PdfToolsScreen(
            recentPdfs = listOf(
                RecentPdf(Uri.parse("content://media/external/file/1"), "Invoice_2025_03.pdf", System.currentTimeMillis()),
                RecentPdf(Uri.parse("content://media/external/file/2"), "Project_Specification_Draft.pdf", System.currentTimeMillis() - 86400000L)
            )
        )
    }
}

@Preview(name = "PDF Tools Screen Dark")
@Composable
fun PdfToolsScreenDarkPreview() {
    ScanProTheme(themeMode = ThemeMode.DARK) {
        PdfToolsScreen(
            recentPdfs = listOf(
                RecentPdf(Uri.parse("content://media/external/file/1"), "Invoice_2025_03.pdf", System.currentTimeMillis()),
                RecentPdf(Uri.parse("content://media/external/file/2"), "Project_Specification_Draft.pdf", System.currentTimeMillis() - 86400000L)
            )
        )
    }
}

/** Values of the saved crop target in [PdfToolsScreen]: which dialog, or which Images to PDF picture, gets the crop. */
private const val CROP_RETURN_COMPRESS = "compress"
private const val CROP_RETURN_RESIZE = "resize"
private const val CROP_RETURN_CONVERT = "convert:"

/** Staged Images to PDF folders older than this (six hours) are swept; newer ones may still be in use. */
private const val STALE_STAGING_MS = 6L * 60 * 60 * 1000

/** The option pages whose settings are kept for Try again (keys of the screen's SaveableStateHolder). */
private val OPTION_PAGES = listOf(
    "showCompressDialog",
    "showWatermarkDialog",
    "showPageNumbersDialog",
    "showCompressImageDialog",
    "showResizeImageDialog",
    "showEnhanceImagePage",
    "showImageToTextPage",
    "showPdfToImagesDialog",
    "showPdfToTextDialog",
    "showOcrDialog",
    "showGreyscaleDialog",
    "showNupDialog",
    "showPdfADialog",
    "showCompareDialog",
    "showHeaderFooterDialog",
    "showSanitisePage",
    "showCropPdfDialog",
    "showRedactDialog",
    "showInvertDialog",
    "showFlattenDialog",
    "showSplitDialog",
)


/** True when a run of [repeated] can be offered again from [tool]'s result (PDF to Word/text and to Excel are one run). */
private fun sameRepeatTool(repeated: String?, tool: String): Boolean =
    repeated == tool || (repeated == "pdf2text" && tool == "pdf2excel")
