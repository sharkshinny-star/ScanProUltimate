package com.example.scanpro.feature.tools

import com.example.scanpro.core.plan.LocalPlan
import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import org.json.JSONObject
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.feature.tools.edit.resumeEditWork
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.kept.KeptQuestion
import com.example.scanpro.feature.tools.kept.rememberWorkKeeping
import com.example.scanpro.feature.tools.kept.rememberKeptIds
import com.example.scanpro.feature.tools.kept.organisedPages
import com.example.scanpro.feature.tools.kept.on
import com.example.scanpro.feature.tools.kept.formAnswers
import com.example.scanpro.feature.tools.kept.filledEntries
import com.example.scanpro.feature.tools.kept.arrangedImages
import com.example.scanpro.feature.tools.kept.WorkKeeping
import com.example.scanpro.feature.tools.kept.TooManyKeptSheet
import com.example.scanpro.feature.tools.kept.RemoveKeptSheet
import com.example.scanpro.feature.tools.kept.OriginalState
import com.example.scanpro.feature.tools.kept.OriginalMissingSheet
import com.example.scanpro.feature.tools.kept.LocalWorkKeeping
import com.example.scanpro.feature.tools.kept.KeptWorkViewModel
import com.example.scanpro.feature.tools.kept.KeptContinueRequest
import com.example.scanpro.feature.tools.kept.KeptWorkStore
import com.example.scanpro.feature.tools.kept.KeptWorkCard
import com.example.scanpro.feature.tools.kept.KeptWork
import com.example.scanpro.feature.tools.kept.KeptKind
import com.example.scanpro.core.designsystem.centredWidth
import com.example.scanpro.feature.tools.convert.ComparePdfsPage
import com.example.scanpro.feature.tools.convert.CompressPdfDialog
import com.example.scanpro.feature.tools.convert.ExtractImagesPage
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.convert.ImagesToPdfDialog
import com.example.scanpro.feature.tools.convert.OfficeToPdfPage
import com.example.scanpro.feature.tools.convert.PdfAExportPage
import com.example.scanpro.feature.tools.convert.TranslatePdfPage
import com.example.scanpro.feature.tools.convert.PdfToImagesDialog
import com.example.scanpro.feature.tools.convert.RepairPage
import com.example.scanpro.feature.tools.convert.SanitisePdfPage
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.PasswordPurpose
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.FlattenPage
import com.example.scanpro.feature.tools.edit.FormFillDialog
import com.example.scanpro.feature.tools.edit.HeaderFooterDialog
import com.example.scanpro.feature.tools.edit.OcrScriptDialog
import com.example.scanpro.feature.tools.edit.PdfToTextDialog
import com.example.scanpro.feature.tools.edit.RecolourPdfPage
import com.example.scanpro.feature.tools.edit.SignedSaveQuestion
import com.example.scanpro.feature.tools.edit.SourcePasswordDialog
import com.example.scanpro.feature.tools.edit.rememberSignatureState
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.tools.edit.flat
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.edit.target
import com.example.scanpro.feature.tools.image.CompressImageDialog
import com.example.scanpro.feature.tools.image.ConvertImageDialog
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.image.PassportPhotosPage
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
import com.example.scanpro.feature.tools.pages.AddScanPlacementScreen
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.feature.tools.pages.SplitDialog
import com.example.scanpro.feature.tools.pages.actions
import com.example.scanpro.feature.tools.redact.CropPdfDialog
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.tools.redact.RedactDialog
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.produceState
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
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
import com.example.scanpro.navigation.OnTabTappedAgain
import com.example.scanpro.navigation.ScanButtonRaise
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.core.ui.PreviewedBackHandler
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.openFile
import com.example.scanpro.core.util.queryDisplayName
import com.example.scanpro.core.ui.UnsavedWorkRegistry
import com.example.scanpro.core.ui.LocalUnsavedWork
import com.example.scanpro.core.ui.EditedFile
import com.example.scanpro.core.ui.LocalEditedFile
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.imaging.ImageExportFormat
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.data.prefs.ToolUiPrefs
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.feature.tools.pages.ReviewAndSave
import com.example.scanpro.navigation.TopOnTabTap
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.webkit.MimeTypeMap
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel
import com.example.scanpro.feature.tools.edit.EditPdfShell
import com.example.scanpro.feature.viewer.rememberPdfPermissionGate
import com.example.scanpro.imaging.BatchTools
import com.example.scanpro.imaging.HtmlToPdf
import com.example.scanpro.imaging.SIGNATURE_CHECK_TIMEOUT_MS
import com.example.scanpro.imaging.SignatureState
import com.example.scanpro.imaging.answerWithin
import com.example.scanpro.imaging.signatureState
import com.example.scanpro.navigation.isWideWindow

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
    /** Opens the QR code generator (its tile on the Tools page). */
    onOpenQrGenerator: () -> Unit = {},
    /** Back while a job runs in the background: leaves Tools without popping it, so the job's view model survives (R3-M1). */
    onBackWithBackgroundJob: () -> Unit = {},
    /**
     * Goes back to the screen a file was handed over from (Home, Files, the viewer): closing the tool ends there, not on
     * the tools list. Null when the tool was opened here.
     */
    returnTo: (() -> Unit)? = null,
    /** Another tool was opened from the list: the hand-over is over, so [returnTo] is forgotten. */
    onReturnDropped: () -> Unit = {},
    /** Counts the taps on the Tools tab from another tab: with a new number the list starts afresh; an open tool stays. */
    visit: Int = 0,
    viewModel: PdfToolsViewModel = hiltViewModel(),
    keptWork: KeptWorkViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    // Snackbar text read from a launcher callback: LocalResources follows configuration changes (lint LocalContextGetResourceValueCall).
    val resources = LocalResources.current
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
    // The editors on screen that hold unsaved work, so a file from another screen asks before it takes over.
    val unsavedWork = remember { UnsavedWorkRegistry() }
    // Which tool and page are open, for which file (C3): plain state, saved as the separate rememberSaveables were.
    val ui = rememberPdfToolsUiState().also { it.onScansGivenUp = viewModel::scansGivenUp }
    val pdfDocumentTitle = stringResource(R.string.tools_pdf_document)
    val currentReturnTo by rememberUpdatedState(returnTo)

    /**
     * Lets go of the protected PDF a tool was opened on, with its password. Not while a page waits behind its Save: it comes
     * back if that fails, and without the password nothing more could be saved from it.
     */
    fun forgetUnlocked() { if (ui.savingEditor == null) viewModel.forgetUnlockedSource() }

    /**
     * The one way out of a tool's page, editor or dialog, called with the change that closes it, so both happen in one
     * frame: back to the tool's first page if it started there, else to the screen that handed the file over, else the list.
     */
    fun leaveTool() {
        ui.opening = false
        forgetUnlocked()
        if (ui.returnToolPage != null) ui.backToStartPage()
        else currentReturnTo?.let { goBack -> ui.selectedTool = null; ui.leaving = true; goBack() }
    }
    /** Shows [uri] in the viewer; the tab stays plain while the viewer slides over it. */
    fun openInViewer(uri: Uri, title: String) { ui.leaving = true; onOpenPdfViewer(uri, title) }

    // Whether a tool is running is all this screen needs: reading the progress itself here made the whole screen (and
    // every dialog in it) recompose on each tick of every tool. The overlay below collects the ticks on its own.
    val toolRunning by viewModel.toolRunning.collectAsStateWithLifecycle()
    val currentJob by viewModel.currentJob.collectAsStateWithLifecycle()
    val lastResult by viewModel.result.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val failure by viewModel.failure.collectAsStateWithLifecycle()
    val ranTool by viewModel.ranTool.collectAsStateWithLifecycle()
    val unlockNotice by viewModel.unlockNotice.collectAsStateWithLifecycle()
    val passwordNeeded by viewModel.passwordNeeded.collectAsStateWithLifecycle()
    val wrongPassword by viewModel.wrongPassword.collectAsStateWithLifecycle()
    val permissionsNeeded by viewModel.permissionsNeeded.collectAsStateWithLifecycle()
    val mergePassword by viewModel.mergePassword.collectAsStateWithLifecycle()
    val sourcePassword by viewModel.sourcePassword.collectAsStateWithLifecycle()
    // The recent files a tool's pick step offers (tool results and opened PDFs, merged); the lists themselves live on
    // Home and in Files > Processed, not on this tab. Which tool's sheet is open is saved with the screen.
    val pickFiles by viewModel.pickFiles.collectAsStateWithLifecycle()
    var pickSheetTool by rememberSaveable { mutableStateOf<String?>(null) }
    val recentScope = rememberCoroutineScope()
    val formSession by viewModel.form.collectAsStateWithLifecycle()
    val formWithoutFields by viewModel.formWithoutFields.collectAsStateWithLifecycle()
    // Annotate PDF (F297) keeps its session in a view model with saved state, as Sign PDF does.
    val annotateViewModel: AnnotatePdfViewModel = hiltViewModel()
    // The one Edit PDF screen (P2-1): Edit PDF, Annotate PDF and Add image or stamp open it in their mode.
    val editSession: EditPdfSessionViewModel = hiltViewModel()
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
    val fillScanViewModel: FillScanViewModel = hiltViewModel()
    val fillScanState by fillScanViewModel.state.collectAsStateWithLifecycle()
    // Bookmarks editor (N5) keeps its list in a view model with saved state, as Annotate PDF does.
    val bookmarksViewModel: BookmarksEditorViewModel = hiltViewModel()
    val bookmarksState by bookmarksViewModel.state.collectAsStateWithLifecycle()
    // Edit PDF text (R107) is one of the editors held while their Save runs (ui.savingEditor): its changes, kept in
    // this view model, go only with a finished result.
    val editPdfChanges: EditPdfTextViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    // E11: "Same settings on another PDF" was chosen for this tool: the next file picked for it runs straight away
    // with the remembered choices instead of opening the options page.
    val repeatTool by viewModel.repeatTool.collectAsStateWithLifecycle()
    // Each options page keeps what was typed and chosen after it closes, so Try again after a failure reopens it as it
    // was instead of with the defaults (R94); forgotten once a tool finishes, so the next run starts fresh.
    val optionsMemory = rememberSaveableStateHolder()
    // Unfinished work kept on the phone while it is edited, for the "Continue editing" card after the app was closed.
    val keptStore = keptWork.store
    // What the person's plan includes, and the tool the Plus sheet is up for (F813; everything is free today).
    val plan = LocalPlan.current
    var plusFor by rememberSaveable { mutableStateOf<String?>(null) }
    val keptItems by keptStore.items.collectAsStateWithLifecycle()
    val keptIds = rememberKeptIds()
    val docEdit: DocEditViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    // What the editor opened by Continue starts with; only for its first composition.
    var resumed by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    // The form whose Save runs: its answers are kept until the result is there.
    var savingForm by rememberSaveable { mutableStateOf<String?>(null) }
    /** [kind]'s editor finished with a saved result: nothing is left to keep. */
    fun savedKept(kind: KeptKind, uri: String?) {
        val id = if (kind == KeptKind.EDIT) editSession.keptId else keptIds.idOf(kind, uri.orEmpty())
        keptIds.forget(kind)
        id?.let(keptStore::remove)
    }
    LaunchedEffect(toolRunning, lastResult, ui.savingEditor, failure, mergePassword, sourcePassword) {
        val editor = ui.savingEditor ?: return@LaunchedEffect
        // Read the view model's own values: the derived toolRunning can lag one frame behind a job that just started.
        // A failure's reason is shown first: the editor (a window of its own) would otherwise open on top of it. It
        // comes back when the failure is answered (Try again, another file, or closed).
        // A save that stopped to ask a password still runs, and Repair's own result is not the editor's.
        val asking = viewModel.mergePassword.value != null || viewModel.sourcePassword.value != null
        val repaired = viewModel.result.value != null && viewModel.ranTool.value?.tool == "repair"
        val outcome = saveOutcome(
            viewModel.progress.value != null || asking || repaired, viewModel.result.value != null, viewModel.failure.value != null
        )
        val settled = settleEditorSave(outcome) {
            when (editor) {
                EDITOR_FILL_SCAN -> { savedKept(KeptKind.FILL_SCAN, fillScanViewModel.state.value.uri?.toString()); fillScanViewModel.close() }
                EDITOR_BOOKMARKS -> bookmarksViewModel.close()
                EDITOR_EDIT_SESSION -> {
                    savedKept(KeptKind.EDIT, null)
                    // The document editor too (F787): its steps came back over the saved PDF, also when that replaced the original.
                    editPdfChanges.clear(); annotateViewModel.close(); docEdit.clear(); editSession.close()
                }
                else -> {
                    if (editor == PAGE_CROP_IMAGE) ui.activeCropSourcePath?.let { staged -> recentScope.launch(Dispatchers.IO) { File(staged).delete() } }
                    // Insert pages is done from Organise, whose arrangement went into the result too.
                    if (editor == PAGE_ORGANISE || editor == PAGE_INSERT) savedKept(KeptKind.ORGANISE, ui.pendingUri?.toString())
                    if (editor == PAGE_IMAGES) savedKept(KeptKind.IMAGES, "")
                    ui.closeHeld(editor)
                }
            }
        }
        if (settled) ui.savingEditor = null
    }

    /** Runs [start], the Save of [page], with the page hidden and its work kept until a result arrives. */
    fun saveFrom(page: String, start: () -> Unit) {
        // One job at a time: with another one running the page simply stays, and a window over it names that one. The editors'
        // Save too (F883): that job's result was taken for theirs, and their changes were dropped with it.
        if (viewModel.refusedWhileBusy()) return
        ui.holdWhileSaving(page)
        start()
    }
    /** [page] was left without saving: what was done on it is not brought back by the next file or a return to it. */
    fun leavePage(page: String) {
        ui.closeHeld(page)
        optionsMemory.removeState(page)
    }

    LaunchedEffect(ui.pendingUri) {
        // Another file: the kept settings belonged to the last one (page ranges, crops).
        if (ui.optionsNowFor(ui.pendingUri)) (OPTION_PAGES + PDF_WORK_PAGES).forEach(optionsMemory::removeState)
    }
    // A protected PDF is worked on from an unlocked copy in the cache, which a new view model clears after the app was
    // closed by the system; the restored page then failed with "couldn't open". Forgotten instead, so the page closes
    // and the file is picked again (F290).
    LaunchedEffect(Unit) {
        val restored = ui.pendingUri
        if (restored?.scheme == "file" && restored.path?.let { !File(it).exists() } == true) ui.pendingUri = null
    }
    val blankPagesFound by viewModel.blankPages.collectAsStateWithLifecycle()
    val fileInfo by viewModel.fileInfo.collectAsStateWithLifecycle()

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

    /** The page whose picture was sent to the crop editor, as it was: the crop was cancelled or could not be made. */
    fun reopenAfterCrop(target: String?) {
        when {
            target == CROP_RETURN_COMPRESS -> ui.showCompressImageDialog = true
            target == CROP_RETURN_RESIZE -> ui.showResizeImageDialog = true
            target?.startsWith(CROP_RETURN_CONVERT) == true -> ui.showConvertImageDialog = true
            else -> leaveTool()
        }
    }

    /** Hands a cropped picture back to whatever asked for the crop; see [PdfToolsUiState.cropReturn]. */
    fun deliverCrop(croppedUri: Uri, target: String) {
        when {
            target == CROP_RETURN_COMPRESS -> {
                ui.pendingUri?.let { deleteTempPrecrop(it) }
                ui.pendingUri = croppedUri
                ui.showCompressImageDialog = true
            }
            target == CROP_RETURN_RESIZE -> {
                ui.pendingUri?.let { deleteTempPrecrop(it) }
                ui.pendingUri = croppedUri
                ui.showResizeImageDialog = true
            }
            target.startsWith(CROP_RETURN_CONVERT) -> {
                val index = target.removePrefix(CROP_RETURN_CONVERT).toIntOrNull()
                val current = ui.pendingImageUris
                if (index != null && current != null && index in current.indices) {
                    deleteTempPrecrop(current[index])
                    ui.pendingImageUris = current.toMutableList().also { it[index] = croppedUri }
                }
                ui.showConvertImageDialog = true
            }
        }
    }

    // Read here, where it follows a language change, not with context.getString inside the launcher.
    val cropFailedMessage = stringResource(R.string.tools_err_crop_img)
    val noSpaceMessage = stringResource(R.string.err_no_space)
    fun launchCropForUri(targetUri: Uri, returnTo: String? = null) {
        ui.croppingInBackground = true
        viewModel.stageCrop(targetUri, returnTo)
    }
    val cropStage by viewModel.cropStage.collectAsStateWithLifecycle()
    LaunchedEffect(cropStage) {
        val staged = cropStage ?: return@LaunchedEffect
        viewModel.consumeCropStage()
        ui.croppingInBackground = false
        val path = staged.stagedPath
        if (path != null) {
            ui.cropStaged(staged.sourceUri, staged.returnTo, path)
        } else {
            reopenAfterCrop(staged.returnTo)
            snackbarHostState.showSnackbar(if (staged.noSpace) noSpaceMessage else cropFailedMessage)
        }
    }
    // A crop made by the view model for a dialog: hand it over (or report the failure) once, then clear it.
    val precrop by viewModel.precrop.collectAsStateWithLifecycle()
    LaunchedEffect(precrop) {
        val outcome = precrop ?: return@LaunchedEffect
        viewModel.consumePrecrop()
        ui.croppingInBackground = false
        val cropped = outcome.uri
        if (cropped != null) {
            deliverCrop(cropped, outcome.target)
        } else {
            reopenAfterCrop(outcome.target)
            snackbarHostState.showSnackbar(if (outcome.noSpace) noSpaceMessage else cropFailedMessage)
        }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        // A tool's first page is a window over the snackbar: a message that arrives while it is up is said inside it.
        if (ui.showOnStartPage(text)) {
            viewModel.clearMessage()
            return@LaunchedEffect
        }
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }
    LaunchedEffect(passwordNeeded) {
        passwordNeeded?.let {
            ui.askPassword(it, "unlock")
            viewModel.clearPasswordNeeded()
        }
    }

    fun saveTo(destUri: Uri?) {
        val file = ui.saveSourcePath?.let { File(it) } ?: return
        if (destUri == null) return
        viewModel.saveTo(file, destUri)
    }
    // "Save all" on a Split result of separate PDFs: one folder, every part written into it.
    val saveAllLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val parts = viewModel.result.value?.parts.orEmpty()
        if (tree != null && parts.isNotEmpty()) viewModel.saveAllTo(parts, tree)
    }
    val saveFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PDF)) { saveTo(it) }
    val saveZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.ZIP)) { saveTo(it) }
    val saveJpegLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.JPEG)) { saveTo(it) }
    val savePngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PNG)) { saveTo(it) }
    val saveWebpLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.WEBP)) { saveTo(it) }
    val saveTextLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.PLAIN_TEXT)) { saveTo(it) }

    val singleImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val tool = ui.selectedTool
        if (uri == null || tool == null) return@rememberLauncherForActivityResult
        ui.pendingUri = uri
        when (tool) {
            "crop_img" -> launchCropForUri(uri)
            "compress_img" -> ui.showCompressImageDialog = true
            "resize_img" -> ui.showResizeImageDialog = true
            "enhance_img" -> ui.showEnhanceImagePage = true
            PASSPORT_ID -> ui.showPassportPage = true
            "img2text" -> ui.showImageToTextPage = true
        }
    }
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty() && ui.selectedTool == "convert_img") {
            ui.pendingImageUris = uris
            ui.showConvertImageDialog = true
        }
    }
    val saveExcelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MimeTypes.XLSX)) { saveTo(it) }
    val saveWordLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MimeTypes.DOCX)
    ) { saveTo(it) }

    /** "Save" on a result: the system's save dialog for the file's own type, then a copy is written there. */
    fun saveCopy(file: File) {
        ui.saveSourcePath = file.absolutePath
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

    /** Opens [tool]'s options on [uri], a file that opens without a password (or an unlocked copy of one). */
    fun openTool(tool: String, uri: Uri) {
        ui.select(tool, uri)
        // Tools with an options page of their own; the rest open through a view model, a launcher or the camera.
        if (ui.showOptionsFor(tool, uri)) return
        when (tool) {
            "unlock" -> viewModel.inspectForUnlock(uri)
            // The name is a query to the file's provider, slow for a cloud file: asked off the main thread.
            "viewer" -> recentScope.launch {
                ui.choosing = true
                val name = withContext(Dispatchers.IO) { viewModel.displayName(uri) }
                openInViewer(uri, name)
                ui.choosing = false
            }
            "fill" -> { keptIds.forget(KeptKind.FORM); viewModel.openForm(uri) }
            "crop_img" -> launchCropForUri(uri)
            // E7: Sign PDF is the Edit PDF screen opened in its Sign mode (placement, Put on, dates, Match PDF).
            "sign" -> editSession.start(uri, EditMode.SIGN, locked = viewModel.isUnlockedCopy(uri))
            "blank_pages" -> viewModel.findBlankPages(uri)
            "edit_pdf" -> editSession.start(uri, EditMode.EDIT_TEXT, locked = viewModel.isUnlockedCopy(uri))
            "annotate" -> editSession.start(uri, EditMode.MARK_UP, locked = viewModel.isUnlockedCopy(uri))
            "fill_scan" -> fillScanViewModel.open(uri)
            "bookmarks" -> bookmarksViewModel.open(uri)
            STAMP_WATERMARK_ID -> editSession.start(uri, EditMode.IMAGE, locked = viewModel.isUnlockedCopy(uri))
            // The PDF stays in pendingUri while the camera is open; the pages come back through scannedPages below.
            ADD_SCAN_ID -> onScanForTool?.let { openCamera -> ui.leaving = true; openCamera() }
            "pdf_info" -> viewModel.openFileInfo(uri)
        }
    }
    /** Runs [tool] on [uri] with the last choices when the user asked for that (E11); false to open its options. */
    fun repeatIfPending(tool: String, uri: Uri): Boolean {
        val pending = ui.repeatPending ?: return false
        ui.repeatPending = null
        if (pending != tool) return false
        ui.selectedTool = tool
        ui.pendingUri = uri
        return viewModel.repeatOn(uri)
    }
    fun startTool(toolId: String, uri: Uri) {
        ui.opening = true
        // The old Add image and Watermark ids open the merged tool in their own half.
        val tool = canonicalToolId(toolId)
        val legacyHalf = stampModeForLegacyId(toolId)
        if (legacyHalf != null) ui.stampMode = legacyHalf
        else if (tool == STAMP_WATERMARK_ID) StampModeMemory.opening(ToolUiPrefs(context))?.let { ui.stampMode = it }
        // Tools that open the PDF's pages check for an open password first and ask for it, rather than failing later.
        // One that forbids what the tool does (changing or copying) needs its permissions password first, for Protect too.
        if (tool in OPENS_PAGES || tool == PROTECT_ID) {
            ui.selectedTool = tool
            viewModel.prepareTool(tool, uri)
        } else {
            // A tool that does not read an unlocked copy must not inherit its password.
            if (uri != ui.savingUri) ui.giveUpHeldPage()
            forgetUnlocked()
            if (!repeatIfPending(tool, uri)) openTool(tool, uri)
        }
    }
    // Add scan to PDF: the camera's pages go after the last page of the PDF picked before it opened. With no such PDF
    // left (another tool picked, or its unlocked copy gone after the app was closed) they are kept as an unsaved scan.
    LaunchedEffect(scannedPages) {
        val scan = scannedPages ?: return@LaunchedEffect
        onScannedPagesTaken()
        val base = ui.pendingUri?.takeIf { ui.selectedTool == ADD_SCAN_ID }
            ?.takeIf { it.scheme != "file" || it.path?.let { path -> File(path).exists() } == true }
        // The user places the new pages (and checks the result) before anything is written.
        if (base != null) ui.scanPlacement = scan
        // Images to PDF opened the camera for more pages: they join the pages waiting there.
        else if (ui.imagesToOrder != null) ui.imagesScan = scan
        else viewModel.keepScanUnsaved(scan)
    }
    // The viewer's Sign, Fill form and other menu items: the request is taken first, so a screen turn or a return to
    // this tab does not open the tool a second time. A file that can no longer be read (its grant from another app
    // gone after the app was closed) is reported by the tool's own read, the same as one picked here.
    // M3: a request while an editor holds work on another file asks first (Keep editing / Discard), as Back does. The
    // request waits here as strings, so a screen turn keeps the question.
    val editedUri = editSessionState?.source?.let(Uri::parse) ?: fillScanState.uri ?: formSession?.uri ?: bookmarksState.uri
        ?: ui.straightenUri ?: fileInfo?.uri ?: ui.activeCropUri ?: ui.pendingUri
    val editedFile by produceState<EditedFile?>(null, editedUri) {
        value = null
        val open = editedUri ?: return@produceState
        value = withContext(Dispatchers.IO) { EditedFile(editedFileName(context, open), canBeKept = !viewModel.isUnlockedCopy(open)) }
    }
    // ---- unfinished work kept on the phone -------------------------------------------------------------------------
    // An editor that closed gives its place up: the next one opened, on the same file too, is new work.
    LaunchedEffect(ui.showOrganizerSheet) { if (!ui.showOrganizerSheet) keptIds.forget(KeptKind.ORGANISE) }
    val imagesOpen = ui.imagesToOrder != null || ui.imagesToConvert != null
    LaunchedEffect(imagesOpen) { if (!imagesOpen) keptIds.forget(KeptKind.IMAGES) }
    LaunchedEffect(fillScanState.uri) { if (fillScanState.uri == null) keptIds.forget(KeptKind.FILL_SCAN) }
    LaunchedEffect(formSession == null, lastResult, toolRunning) {
        val id = savingForm ?: return@LaunchedEffect
        if (formSession != null) savingForm = null
        else if (!toolRunning && lastResult != null) { savingForm = null; keptIds.forget(KeptKind.FORM); keptStore.remove(id) }
    }
    /** Continue on the card, or Undo after leaving: the editor opens again with the work in it, on [uri] when the PDF was chosen again. */
    fun continueKept(work: KeptWork, uri: Uri? = null, useCopy: Boolean = false) {
        recentScope.launch {
            val source = work.on(uri)
            // Asked before the store takes the PDF as it is now for the one the work is on.
            val sameFile = work.mark != null && keptStore.original(work.copy(uri = source.toString())) == OriginalState.SAME
            val payload = keptStore.open(work.id, source.toString())
            val opened = payload != null && runCatching {
                ui.giveUpHeldPage()
                forgetUnlocked()
                ui.returnToolPage = null
                ui.toolPageId = null
                ui.repeatPending = null
                when (work.kind) {
                    KeptKind.EDIT -> {
                        ui.select(work.tool, source)
                        resumeEditWork(editSession, editPdfChanges, annotateViewModel, docEdit, keptStore.folder(work.id), payload, uri, useCopy, work.name, sameFile)
                    }
                    KeptKind.ORGANISE -> {
                        optionsMemory.removeState(PAGE_ORGANISE)
                        resumed = work.id to payload
                        keptIds.set(KeptKind.ORGANISE, source.toString(), work.id)
                        ui.optionsNowFor(source)
                        ui.select(work.tool, source)
                        ui.showOptionsFor(work.tool, source)
                        ui.organizerMode = payload.getString("mode")
                        true
                    }
                    KeptKind.FORM -> {
                        keptIds.set(KeptKind.FORM, source.toString(), work.id)
                        ui.select(work.tool, source)
                        viewModel.openForm(source, formAnswers(payload))
                        true
                    }
                    KeptKind.FILL_SCAN -> {
                        keptIds.set(KeptKind.FILL_SCAN, source.toString(), work.id)
                        ui.select(work.tool, source)
                        fillScanViewModel.openWith(source, filledEntries(payload))
                        true
                    }
                    KeptKind.IMAGES -> {
                        val images = withContext(Dispatchers.IO) { arrangedImages(payload) }
                        if (images.isEmpty()) false
                        else {
                            keptIds.set(KeptKind.IMAGES, "", work.id)
                            resumed = work.id to payload
                            ui.selectedTool = "img2pdf"
                            ui.imagesToOrder = images.map { Uri.fromFile(it.file) }
                            true
                        }
                    }
                }
            }.getOrDefault(false)
            if (!opened) { keptStore.detach(work.id); viewModel.showMessage(resources.getString(R.string.kept_err_restore)) }
        }
    }
    val leftMessage = stringResource(R.string.kept_left)
    val undoLabel = stringResource(R.string.common_undo)
    /**
     * An editor was left: with changes ("Leave without saving") they can be brought back while the message is up, and are
     * deleted after it. An editor that had not read its file yet leaves the work as it was kept.
     */
    fun leaveKept(keeping: WorkKeeping?, offerUndo: Boolean = true) {
        if (keeping == null) return
        val id = keeping.id
        if (!keeping.ready) { keptIds.forget(keeping.kind); keptStore.detach(id); return }
        val hadWork = keeping.flush()
        keptIds.forget(keeping.kind)
        if (!hadWork || !offerUndo) { keptStore.remove(id); return }
        keptStore.leave(id)
        recentScope.launch {
            var undone = false
            try {
                undone = snackbarHostState.showSnackbar(leftMessage, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
                if (undone) keptStore.back(id)?.let { continueKept(it) }
            } finally {
                if (!undone) keptStore.remove(id)
            }
        }
    }
    val editedName = editedFile?.name
    val editKeeping = remember(editSessionState?.source, editSession.keptId, editedName, ui.selectedTool) {
        editSessionState?.let { st -> editSession.keptId?.let { id -> WorkKeeping(keptStore, id, KeptKind.EDIT, ui.selectedTool ?: "edit_pdf", st.source, editedName) } }
    }
    val fillKeeping = fillScanState.uri?.let { rememberWorkKeeping(keptStore, keptIds, KeptKind.FILL_SCAN, "fill_scan", it.toString(), editedName) }
    val formKeeping = formSession?.uri?.let { rememberWorkKeeping(keptStore, keptIds, KeptKind.FORM, "fill", it.toString(), editedName) }
    val organiseKeeping = ui.pendingUri?.takeIf { ui.showOrganizerSheet }?.let {
        rememberWorkKeeping(keptStore, keptIds, KeptKind.ORGANISE, ui.selectedTool ?: "organize", it.toString(), editedName)
    }
    val imagesKeeping = if (imagesOpen) rememberWorkKeeping(keptStore, keptIds, KeptKind.IMAGES, "img2pdf", "", null) else null
    var handOverAsked by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var handOverResultSeen by rememberSaveable { mutableStateOf(false) }
    // Save was chosen in the question: the request is taken once the result has been seen, and dropped when the save is not made.
    var handOverAfterSave by rememberSaveable { mutableStateOf<List<String>?>(null) }
    // Which editor that Save was for, while others are open under it: they are asked about next.
    var savingOnTop by remember { mutableStateOf<SavingOnTop?>(null) }
    unsavedWork.onSaveCancelled = { handOverAfterSave = null; savingOnTop = null }
    /** Ends whatever is open, with its working copies: nothing stays under the tool that takes over. The person was asked. */
    fun closeOpenWork() {
        // An editor still reading its file could not say it holds work, so nobody was asked about it: it stays as a card (F787).
        fun end(kind: KeptKind, uri: String?, keeping: WorkKeeping?) {
            if (keeping == null || keeping.ready) savedKept(kind, uri)
            else { keptIds.forget(kind); keptStore.detach(keeping.id) }
        }
        end(KeptKind.EDIT, null, editKeeping)
        end(KeptKind.FILL_SCAN, fillScanViewModel.state.value.uri?.toString(), fillKeeping)
        end(KeptKind.FORM, viewModel.form.value?.uri?.toString(), formKeeping)
        end(KeptKind.ORGANISE, ui.pendingUri?.toString(), organiseKeeping)
        end(KeptKind.IMAGES, "", imagesKeeping)
        ui.savingEditor = null
        editPdfChanges.clear(); annotateViewModel.close(); docEdit.clear()
        editSession.close(keep = editKeeping?.ready == false)
        viewModel.closeForm()
        viewModel.closeFileInfo()
        fillScanViewModel.close()
        bookmarksViewModel.close()
        // The pages just scanned stay under "Unsaved scans".
        ui.scanPlacement?.let { viewModel.keepScanUnsaved(it) }
        ui.imagesScan?.let { viewModel.keepScanUnsaved(it) }
        ui.imagesScan = null
        // So do the ones already among the pictures of Images to PDF: held for its PDF until now, so not listed.
        ui.imagesScansUsed.forEach { viewModel.keepScanUnsaved(it) }
        ui.closeWorkPages()
        WORK_PAGES.forEach(optionsMemory::removeState)
    }
    fun takeHandOver(request: List<String>) {
        ui.returnToolPage = null
        handOverAfterSave = null
        val uris = request.drop(1).map(Uri::parse)
        // The open Edit PDF screen on the same file simply goes on (its session keeps the work).
        if (viewModel.progress.value == null && editSession.state.value?.source != uris.firstOrNull()?.toString()) closeOpenWork()
        when (request.first()) {
            HAND_MERGE -> { ui.selectedTool = "merge"; viewModel.rememberPdfs(uris); ui.arrangeMerge(uris) }
            HAND_IMAGES -> { ui.selectedTool = "img2pdf"; ui.imagesToOrder = uris }
            HAND_OFFICE -> { ui.selectedTool = "office"; ui.officeUri = uris.firstOrNull() }
            else -> startTool(request.first(), uris.first())
        }
    }
    /** A file from another screen ([request]: the tool, then its files): opened at once, or after the question while work is open here. */
    fun openOrAskFor(request: List<String>) {
        // A tool that needs Plus, handed a file from the viewer or a file's menu: the Plus sheet in its place (F813).
        if (!plan.allows(request[0])) { plusFor = request[0]; return }
        val ends = handOverEndsOpenWork(Uri.parse(request[1]), editSession.state.value?.source, unsavedWork.changed.isNotEmpty())
        if (ends) handOverAsked = request else takeHandOver(request)
    }
    fun openOrAsk(request: ToolOpenRequest) = openOrAskFor(listOf(request.toolId, request.uri.toString()))
    LaunchedEffect(lastResult) {
        // The saved work's result was closed: on to what the person was opening, unless another editor still holds changes.
        val made = lastResult?.outputFile
        if (made != null) {
            handOverResultSeen = true
            handOverAfterSave = handOverAfterSave?.let { handOverOn(it, Uri.fromFile(made)) }
        } else if (handOverResultSeen) {
            handOverResultSeen = false
            handOverAfterSave?.let { handOverAfterSave = null; openOrAskFor(it) }
        }
    }
    LaunchedEffect(failure) { if (failure != null) handOverAfterSave = null }
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        onOpenRequestTaken()
        openOrAsk(request)
    }
    handOverAsked?.let { request ->
        CompositionLocalProvider(LocalEditedFile provides editedFile) {
            HandOverQuestion(
                registry = unsavedWork,
                onSave = { top ->
                    handOverAsked = null
                    handOverAfterSave = request
                    savingOnTop = SavingOnTop(top, unsavedWork.open - top)
                    top.onSave?.invoke()
                },
                onDiscard = { handOverAsked = null; closeOpenWork(); takeHandOver(request) },
                // The open work stays as it was; the file from the other screen is not opened.
                onKeepEditing = { handOverAsked = null }
            )
        }
    }
    AskAboutTheRest(
        savingOnTop, unsavedWork, busy = { viewModel.progress.value != null || ui.savingEditor != null || viewModel.result.value != null },
        onAsk = { savingOnTop = null; handOverAfterSave?.let { handOverAfterSave = null; handOverAsked = it } }
    )
    val toolReady by viewModel.toolReady.collectAsStateWithLifecycle()
    LaunchedEffect(toolReady) {
        val target = toolReady ?: return@LaunchedEffect
        viewModel.clearToolReady()
        if (!repeatIfPending(target.tool, target.uri)) openTool(target.tool, target.uri)
    }
    val officePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ui.officeUri = uri
    }
    // File info and metadata (F243) takes any file, not only PDFs, and opens it straight away.
    val anyFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Retry and Repair after a failure act on pendingUri: without this they ran on the previous tool's file (F290).
        if (uri != null) { ui.toolPageId?.let(ui::startPageDone); ui.pendingUri = uri; forgetUnlocked(); viewModel.openFileInfo(uri) }
    }
    val printFallback by viewModel.printFallback.collectAsStateWithLifecycle()
    val activityContext = LocalContext.current
    LaunchedEffect(printFallback) {
        val (html, name, paper) = printFallback ?: return@LaunchedEffect
        viewModel.clearPrintFallback()
        if (!HtmlToPdf.printWithDialog(activityContext, html, name, paper)) {
            viewModel.showMessage(resources.getString(R.string.msg_tools_office_failed))
        }
    }
    val singlePdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val tool = ui.selectedTool
        if (uri == null) ui.repeatPending = null
        if (uri == null || tool == null) return@rememberLauncherForActivityResult
        // A file from the system picker (Browse files on a tool's first page) closes that page, as a recent file does.
        ui.toolPageId?.let(ui::startPageDone)
        viewModel.rememberPdfs(listOf(uri))
        startTool(tool, uri)
    }
    /** The files chosen for Merge, Compare or Batch, from the system picker or the pick sheet: the tool's own next step. */
    fun usePickedPdfs(tool: String?, uris: List<Uri>) {
        if (uris.isEmpty()) return
        when (tool) {
            "merge" -> {
                viewModel.rememberPdfs(uris)
                ui.arrangeMerge(uris)
            }
            "compare" -> {
                // The first two picked, in the order the picker gave them; Swap on the page sets which is which.
                viewModel.rememberPdfs(uris.take(2))
                ui.compareFiles = listOf(uris[0], uris.getOrNull(1))
            }
            "batch" -> {
                val kept = uris.take(BatchTools.MAX_FILES)
                viewModel.rememberPdfs(kept)
                ui.batchTrimmed = uris.size > kept.size
                ui.batchFiles = kept
            }
        }
    }
    val multiPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) ui.toolPageId?.let(ui::startPageDone)
        usePickedPdfs(ui.selectedTool, uris)
    }
    // "Add more" in Batch and Convert image: the new files go after the ones already there.
    val moreBatchFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        ui.addBatchFiles(uris)?.let(viewModel::rememberPdfs)
    }
    val moreImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> ui.addPendingImages(uris) }
    val compareSlotPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && ui.compareFiles != null) {
            viewModel.rememberPdfs(listOf(uri))
            ui.fillCompareSlot(uri)
        }
    }
    val imagesPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty() && ui.selectedTool == "img2pdf") {
            ui.imagesToOrder = uris
        }
    }
    // Convert to PDF (P3-2): one picker for pictures and Office files; the pick goes on to the existing tool for its type.
    val convertPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || ui.selectedTool != CONVERT_TO_PDF_ID) return@rememberLauncherForActivityResult
        recentScope.launch {
            // Each type is asked of the app that has the file, which can take long for a cloud app: off the main thread.
            val types = withContext(Dispatchers.IO) { uris.map { uri -> runCatching { context.contentResolver.getType(uri) }.getOrNull() } }
            if (ui.selectedTool != CONVERT_TO_PDF_ID) return@launch
            when (convertToPdfRoute(types)) {
                ConvertToPdfRoute.IMAGES -> { ui.selectedTool = "img2pdf"; ui.imagesToOrder = uris }
                ConvertToPdfRoute.OFFICE -> { ui.selectedTool = "office"; ui.officeUri = uris.first() }
                ConvertToPdfRoute.MIXED -> snackbarHostState.showSnackbar(resources.getString(R.string.tools_convert_pdf_mixed))
                ConvertToPdfRoute.MANY_OFFICE -> snackbarHostState.showSnackbar(resources.getString(R.string.tools_convert_pdf_one_office))
                null -> Unit
            }
        }
    }
    // Files on this phone handed files over (F168): the same flow as picking them here.
    val handoff by com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.pending.collectAsStateWithLifecycle()
    LaunchedEffect(handoff) {
        val request = handoff ?: return@LaunchedEffect
        ui.returnToolPage = null
        com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.pending.value = null
        val kind = when (request.tool) {
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.MERGE -> HAND_MERGE
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.IMAGES_TO_PDF -> HAND_IMAGES
            com.example.scanpro.feature.phonepdfs.PhoneFilesToTools.OFFICE_TO_PDF -> HAND_OFFICE
            else -> return@LaunchedEffect
        }
        if (request.uris.isNotEmpty()) openOrAskFor(listOf(kind) + request.uris.map(Uri::toString))
    }
    CompositionLocalProvider(LocalUnsavedWork provides unsavedWork) {
    ui.ordering?.takeIf { ui.savingEditor != PAGE_MERGE }?.let { picked ->
      optionsMemory.SaveableStateProvider(PAGE_MERGE) { key(picked) {
        MergeEditor(
            initialUris = picked,
            displayName = viewModel::displayName,
            onDismiss = { leavePage(PAGE_MERGE); leaveTool() },
            onConfirm = { inOrder, options ->
                saveFrom(PAGE_MERGE) {
                    ui.mergeConfirmed(inOrder, options)
                    // The arranger stays behind the job, as arranged, until the merge is done.
                    ui.ordering = picked
                    viewModel.merge(inOrder, options)
                }
            },
            onPicked = viewModel::rememberPdfs,
            initialOptions = ui.lastMergeOptions
        )
      } }
    }
    ui.batchFiles?.takeIf { ui.savingEditor != PAGE_BATCH }?.let { picked ->
      optionsMemory.SaveableStateProvider(PAGE_BATCH) {
        PickedFileNames(picked, viewModel::displayName) { names ->
            BatchDialog(
                fileNames = names,
                trimmed = ui.batchTrimmed,
                onAddFiles = { moreBatchFiles.launchOrExplain(context, arrayOf("application/pdf")) },
                onDismiss = { leavePage(PAGE_BATCH); leaveTool() },
                onConfirm = { steps, password ->
                    saveFrom(PAGE_BATCH) { viewModel.batch(picked, steps, password) }
                }
            )
        }
      }
    }
    ui.imagesToOrder?.let { picked ->
        CompositionLocalProvider(LocalWorkKeeping provides imagesKeeping) {
            ImagesToPdfEditor(
                initialUris = picked,
                displayName = viewModel::displayName,
                onDismiss = {
                    leaveKept(imagesKeeping)
                    ui.imagesToOrder = null
                    // Closed without a PDF: what the camera scanned here stays under "Unsaved scans", and the user is told.
                    ui.imagesScansUsed.forEach { viewModel.keepScanUnsaved(it) }
                    ui.imagesScansUsed = emptyList()
                    leaveTool()
                },
                startWith = resumed?.takeIf { it.first == imagesKeeping?.id }?.let { arrangedImages(it.second) },
                onConfirm = { inOrder -> ui.imagesArranged(inOrder) },
                onScan = onScanForTool,
                scanned = ui.imagesScan,
                drawScan = viewModel::prepareScanPlacement,
                onScannedAdded = { added ->
                    // Under "Unsaved scans" from now until the PDF is written, so neither a failed save nor a closed app loses them.
                    ui.imagesScan?.let { viewModel.keepScanUnsaved(it, tell = !added); if (added) ui.imagesScansUsed += it }
                    ui.imagesScan = null
                }
            )
            LaunchedEffect(Unit) { resumed = null }
        }
    }
    ui.imagesToConvert?.takeIf { ui.savingEditor != PAGE_IMAGES }?.let { images ->
        ImagesToPdfDialog(
            images = images,
            onDismiss = {
                // Back goes back one step, to the editor with the pages as arranged (crops, turns and filters are
                // already in these copies), instead of throwing that work away. The cache cleaner removes the copies.
                ui.backToImageOrder(images)
            },
            onConfirm = { size, quality, margin ->
                saveFrom(PAGE_IMAGES) { viewModel.imagesToPdf(images, size, quality, margin, scans = ui.imagesScansUsed) }
            }
        )
    }
    ui.officeUri?.let { picked ->
        OfficeToPdfPage(
            uri = picked,
            onDismiss = { ui.officeUri = null; leaveTool() },
            onConfirm = { size, landscape ->
                ui.officeUri = null
                viewModel.officeToPdf(picked, HtmlToPdf.paper(size, landscape))
            }
        )
    }
    }

    /** The system's picker for [tool], exactly as before the pick sheet (also what its Browse files button opens). */
    val browseFor: (PdfToolCard) -> Unit = { tool ->
        ui.selectedTool = tool.id
        when (tool.id) {
            QR_GENERATOR_ID -> { ui.selectedTool = null; onOpenQrGenerator() }
            "merge", "compare", "batch" -> multiPdfPicker.launchOrExplain(context, arrayOf("application/pdf"))
            "img2pdf" -> imagesPicker.launchOrExplain(context, "image/*")
            "office" -> officePicker.launchOrExplain(context, OFFICE_MIME_TYPES)
            CONVERT_TO_PDF_ID -> convertPicker.launchOrExplain(context, arrayOf("image/*") + OFFICE_MIME_TYPES)
            "pdf_info" -> anyFilePicker.launchOrExplain(context, arrayOf("*/*"))
            "crop_img", "compress_img", "resize_img", "enhance_img", PASSPORT_ID, "img2text" -> singleImagePicker.launchOrExplain(context, "image/*")
            "convert_img" -> multiImagePicker.launchOrExplain(context, "image/*")
            else -> singlePdfPicker.launchOrExplain(context, arrayOf(MimeTypes.PDF))
        }
    }
    // Tools that start from a PDF offer the recent ones first when there are any (see ToolPickSheet); with none, the
    // system picker opens at once, with no extra tap.
    val openTool: (PdfToolCard) -> Unit = { tool ->
        ui.selectedTool = tool.id
        if (pickKindFor(tool.id) != null && pickFiles.isNotEmpty()) pickSheetTool = tool.id else browseFor(tool)
    }
    val launchTool: (PdfToolCard) -> Unit = { tool ->
        // The one gate of a plan (F813): a tool the plan does not include shows the Plus sheet where it would have opened.
        // Today's only plan includes every tool, so this never happens.
        if (!plan.allows(tool.id)) plusFor = tool.id
        else {
            ui.giveUpHeldPage()
            ui.repeatPending = null
            ui.returnToolPage = null
            // W4-B: these tools open on a page of their own (description, file step, sticky button) instead of the chooser,
            // and the picker.
            if (usesToolPage(tool.id)) { ui.selectedTool = tool.id; ui.toolPageId = tool.id }
            else if (tool.id in TOOL_CHOOSERS) ui.chooserTileId = tool.id
            else openTool(tool)
        }
    }
    plusFor?.let { id ->
        val name = ALL_TOOLS.firstOrNull { it.id == id }?.let { stringResource(it.title) }.orEmpty()
        PlusSheet(toolName = name, plan = plan, onDismiss = { plusFor = null })
    }
    ui.chooserTileId?.let { id -> CHOOSER_TILES.firstOrNull { it.id == id } }?.let { tile ->
        ToolChooser(
            tile = tile,
            onPick = { picked -> ui.chooserTileId = null; launchTool(picked) },
            onDismiss = { ui.chooserTileId = null }
        )
    }
    val choosingFiles = remember { mutableStateOf<Job?>(null) }
    /** The files picked from the pick sheet or a tool page's file step: checked, then the tool's own next step. */
    fun useChosenFiles(id: String, kind: PickKind, chosen: List<PickFile>) {
        ui.choosing = true
        choosingFiles.value = recentScope.launch {
            // A file gone since the list was made is dropped from Recent with a message, as from the old list.
            val readable = chooseOnStartPage(ui, id, chosen) { viewModel.checkRecent(it) }
            ui.choosing = false
            if (readable.isEmpty()) return@launch
            val uris = readable.map { it.uri }
            if (kind == PickKind.SEVERAL) {
                usePickedPdfs(id, uris)
            } else {
                val uri = uris.first()
                viewModel.rememberPdfs(listOf(uri))
                if (id == "pdf_info") { ui.pendingUri = uri; forgetUnlocked(); viewModel.openFileInfo(uri) }
                else startTool(id, uri)
            }
        }
    }
    pickSheetTool?.let { id ->
        val tool = ALL_TOOLS.firstOrNull { it.id == id }
        val kind = pickKindFor(id)
        if (tool == null || kind == null) {
            pickSheetTool = null
        } else {
            ToolPickSheet(
                files = pickFiles,
                several = kind == PickKind.SEVERAL,
                maxPick = pickLimitFor(id),
                onBrowse = { pickSheetTool = null; browseFor(tool) },
                onUse = { chosen ->
                    pickSheetTool = null
                    useChosenFiles(id, kind, chosen)
                },
                onRemoveRecent = { pdf -> viewModel.forgetPdf(pdf.uri) },
                onClearRecent = viewModel::clearRecentPdfs,
                onDismiss = { pickSheetTool = null; ui.repeatPending = null },
                toolName = stringResource(tool.label)
            )
        }
    }
    // The first page of a tool that has one (W4-B). It gives way to the tool's options once a file is chosen and does
    // not come back when they are closed.
    val optionsUp = ui.pageToolOptionsOpen
    LaunchedEffect(optionsUp) { if (optionsUp) ui.toolPageId?.let(ui::startPageDone) }
    // The tool has finished: there is no first page to go back to any more. (Not as soon as a job starts: reading a form
    // or looking for blank pages is a job too, and Back on the page it opens belongs to the first page.)
    LaunchedEffect(lastResult) { if (lastResult != null) ui.returnToolPage = null }
    ui.toolPageId?.takeIf { !optionsUp }?.let { id ->
        val tool = ALL_TOOLS.firstOrNull { it.id == id }
        val kind = pickKindFor(id)
        if (tool == null || kind == null) {
            ui.toolPageId = null
        } else {
            ToolStartPage(
                tool = tool,
                kind = kind,
                files = pickFiles,
                onBrowse = { browseFor(tool) },
                onUse = { chosen -> useChosenFiles(id, kind, chosen) },
                onRemoveRecent = { pdf -> viewModel.forgetPdf(pdf.uri) },
                onClearRecent = viewModel::clearRecentPdfs,
                notice = ui.toolPageNotice,
                snackbar = snackbarHostState,
                onClose = {
                    choosingFiles.value?.cancel()
                    ui.choosing = false
                    ui.toolPageId = null; ui.toolPageNotice = null; ui.returnToolPage = null; ui.selectedTool = null
                    leaveTool()
                }
            )
        }
    }
    // "Use with a tool" from Home or Files > Processed: the file goes straight into the tool, as from the old lists here.
    val useRequest by ToolUseRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(useRequest) {
        val request = useRequest ?: return@LaunchedEffect
        ToolUseRequest.pending.value = null
        openOrAsk(ToolOpenRequest(request.toolId, request.uri))
    }

    // A tool picked in the app-wide search: started as a tap on its tile does. Taken once.
    val launchRequest by ToolLaunchRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(launchRequest) {
        val id = launchRequest ?: return@LaunchedEffect
        ToolLaunchRequest.pending.value = null
        // The first page of a tool left open here earlier makes way for the one asked for.
        ui.toolPageId = null
        ALL_TOOLS.firstOrNull { it.id == id }?.let(launchTool)
    }

    // While this screen is up a finished job shows its result here; elsewhere it says so in a message (U30).
    // Work that stays here under another screen (the camera Add scan opened, a PDF from another app): a waiting run must not
    // take its turn over it, or its Save is refused (F883).
    val staysOpen = remember { mutableStateOf(false) }
    DisposableEffect(viewModel) {
        viewModel.toolsScreenShown(true)
        viewModel.openedTool = { OpenedTool(ui.selectedTool, ui.pendingUri) }
        onDispose { viewModel.toolsScreenShown(false); viewModel.openedTool = { null }; viewModel.toolsTabFilled(staysOpen.value) }
    }

    // The work of an editor that is open now, or is being saved, needs no card.
    val openIds = listOfNotNull(
        editKeeping?.id, fillKeeping?.id, formKeeping?.id, organiseKeeping?.id, imagesKeeping?.id, savingForm
    )
    val keptMarked by keptWork.shown.collectAsStateWithLifecycle()
    val keptShown = keptMarked.filter { it.id !in openIds }
    // The question about one kept work: its id, and which.
    var keptAsked by rememberSaveable { mutableStateOf<Pair<String, KeptQuestion>?>(null) }
    var choosingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val keptFileMessage = stringResource(R.string.kept_err_file)
    val keptPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val work = keptItems.firstOrNull { it.id == choosingFor }
        choosingFor = null
        if (uri != null && work != null) recentScope.launch {
            // A protected PDF would need an unlocked copy, and work on one is never kept.
            val opens = withContext(Dispatchers.IO) { runCatching { PdfPreviewSession.open(context, uri).close() }.isSuccess }
            if (opens) { viewModel.rememberPdfs(listOf(uri)); continueKept(work, uri) } else viewModel.showMessage(keptFileMessage)
        }
    }
    /** The person let [work] go: with it the document editor's own copy of the words, which would bring them back (F787). */
    fun removeKept(work: KeptWork) {
        keptStore.remove(work.id)
        if (work.kind == KeptKind.EDIT) {
            val folder = Uri.fromFile(keptStore.folder(work.id)).toString() + "/"
            docEdit.forgetSteps(File(context.cacheDir, DocEditViewModel.STATE_PATH)) { it == work.uri || it.startsWith(folder) }
        }
    }
    fun askContinue(work: KeptWork) {
        recentScope.launch {
            when (keptStore.original(work)) {
                OriginalState.SAME -> continueKept(work)
                OriginalState.CHANGED -> keptAsked = work.id to KeptQuestion.CHANGED
                OriginalState.GONE -> keptAsked = work.id to KeptQuestion.GONE
            }
        }
    }
    // Home's line for unfinished work was tapped: this tab goes on with it, when nothing else is open here.
    val keptRequest by KeptContinueRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(keptRequest, keptShown.isEmpty()) {
        val work = keptShown.firstOrNull { it.id == keptRequest } ?: return@LaunchedEffect
        KeptContinueRequest.pending.value = null
        if (openIds.isEmpty() && ui.toolPageId == null && !toolRunning) { onReturnDropped(); askContinue(work) }
    }
    keptAsked?.let { (id, question) ->
        val work = keptShown.firstOrNull { it.id == id }
        when {
            work == null -> LaunchedEffect(keptShown) { keptAsked = null }
            question == KeptQuestion.REMOVE -> RemoveKeptSheet(work, onRemove = { keptAsked = null; removeKept(work) }, onDismiss = { keptAsked = null })
            else -> OriginalMissingSheet(
                work, if (question == KeptQuestion.CHANGED) OriginalState.CHANGED else OriginalState.GONE,
                onContinueAnyway = { keptAsked = null; continueKept(work) },
                // Edit PDF writes finished stretches of work into copies of the PDF: with one there is something to go on from.
                onUseCopy = if (work.hasCopy) ({ keptAsked = null; continueKept(work, useCopy = true) }) else null,
                onChooseAgain = { keptAsked = null; choosingFor = id; keptPicker.launchOrExplain(context, arrayOf(MimeTypes.PDF)) },
                onRemove = { keptAsked = id to KeptQuestion.REMOVE },
                onDismiss = { keptAsked = null }
            )
        }
    }
    // More unfinished files than are kept: said before the oldest goes, and it goes only when the person says so.
    var keptAllAt by rememberSaveable { mutableIntStateOf(0) }
    val nothingOpen = openIds.isEmpty() && ui.toolPageId == null && !toolRunning && lastResult == null
    if (keptShown.size > maxOf(KeptWorkStore.MAX_KEPT, keptAllAt) && nothingOpen && keptAsked == null) {
        val oldest = keptShown.last()
        TooManyKeptSheet(oldest, onRemoveOldest = { removeKept(oldest) }, onDismiss = { keptAllAt = keptShown.size })
    }

    val minimisedJob by viewModel.minimised.collectAsStateWithLifecycle()
    // Something fills this tab: a page, editor or dialog that is up...
    val pageUp = ui.pageUp || failure != null || lastResult != null || unlockNotice != null || mergePassword != null || sourcePassword != null ||
        formSession != null || formWithoutFields != null || blankPagesFound != null || fileInfo != null ||
        (editSessionState != null && ui.savingEditor != EDITOR_EDIT_SESSION) ||
        (fillScanState.uri != null && ui.savingEditor != EDITOR_FILL_SCAN) ||
        (bookmarksState.uri != null && ui.savingEditor != EDITOR_BOOKMARKS)
    // ...or something on its way to one: a request not taken yet, a file being checked, a job with its card (or too quick for one).
    val cardUp = toolRunning && !minimisedJob
    val busy = cardUp || (currentJob != null && !minimisedJob) || toolReady != null || passwordNeeded != null || ui.choosing ||
        ui.croppingInBackground || cropStage != null || precrop != null ||
        openRequest != null || useRequest != null || handoff != null || scannedPages != null
    // The list, the title and the bottom bar are away for as long as either holds, so no fade between two of a tool's
    // windows can show them, and an editor drawn in the tab has the whole screen. One value for every tool.
    val tabFilled = pageUp || busy || ui.opening || ui.leaving
    // An editor hidden while its Save runs is open work too: it comes back when that is stopped or fails.
    val worksOn = pageUp || ui.savingEditor != null || (ui.leaving && ui.selectedTool == ADD_SCAN_ID)
    SideEffect { staysOpen.value = worksOn; viewModel.toolsTabFilled(tabFilled || worksOn) }
    // A hand-over ends with its page. If nothing came of it (a job already running, a file that did not open), the list is
    // back a few frames later: never a blank tab.
    LaunchedEffect(ui.opening, pageUp, busy) {
        if (!ui.opening) return@LaunchedEffect
        if (!pageUp) {
            if (busy) return@LaunchedEffect
            repeat(OPENING_SETTLE_FRAMES) { withFrameNanos { } }
        }
        ui.opening = false
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ui.leaving) {
        if (!ui.leaving) return@LaunchedEffect
        // The screen that was asked for never came (a second tap while another opened): this one is still the one shown.
        delay(LEAVING_LIMIT_MS)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) ui.leaving = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { ui.leaving = false }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ui.leaving = false }
    // Back from the camera that Add scan to PDF opened, with nothing scanned: the tool's first page again.
    LaunchedEffect(Unit) {
        if (ui.selectedTool == ADD_SCAN_ID && ui.returnToolPage == ADD_SCAN_ID && scannedPages == null && !pageUp && !busy) leaveTool()
    }
    // Back on the list after a hand-over came to nothing goes to where the file was, as closing the tool does.
    PreviewedBackHandler(enabled = !tabFilled && returnTo != null) { leaveTool() }
    // Back while a file is being opened and nothing is on screen yet stops that, instead of leaving for Home.
    PreviewedBackHandler(enabled = tabFilled && !pageUp && !cardUp && !ui.leaving) {
        choosingFiles.value?.cancel()
        ui.choosing = false
        viewModel.cancel()
        viewModel.clearToolReady()
        leaveTool()
    }
    PdfToolsScreen(
        onLaunchTool = { tool -> onReturnDropped(); launchTool(tool) },
        statusBanner = { ToolTaskBanner(viewModel.progress, viewModel.minimised, viewModel.waiting, onStop = viewModel::cancel) },
        bottomBar = bottomBar,
        snackbarHostState = snackbarHostState,
        editorOpen = tabFilled,
        visit = visit,
        keptCount = keptShown.size,
        keptCard = { KeptWorkCard(keptShown, onContinue = { onReturnDropped(); askContinue(it) }, onRemove = { keptAsked = it.id to KeptQuestion.REMOVE }) },
        overlayContent = {
          // The pages of Compress, Split, Protect and Page numbers say what the tool does under its name (W4-B).
          // T22: "Will be saved as Invoice compressed.pdf" on the page of a tool with one PDF result, once it has its file.
          val outputTool = ui.selectedTool
          val outputUri = ui.pendingUri
          var outputRenames by remember { mutableIntStateOf(0) }
          val plannedOutput by produceState<String?>(null, outputTool, outputUri, outputRenames) {
              value = if (outputTool == null || outputUri == null) null
              else withContext(Dispatchers.IO) { runCatching { viewModel.plannedOutputName(outputUri, outputTool) }.getOrNull() }
          }
          val outputPreview = plannedOutput?.takeIf { outputTool != null && outputUri != null }?.let { name ->
              ToolOutputNamePreview(name) { typed -> viewModel.chooseOutputName(outputUri!!, outputTool!!, typed); outputRenames++ }
          }
          // Change on a tool's page: to its first page, also for a file that came from Home or Files without one (F789).
          // The tool that is open, not the one it was reached from: Crop pages opened from Organise changes its own file.
          val changeTool = ui.selectedTool?.takeIf { usesToolPage(it) && (ui.returnToolPage != null || returnTo == null) } ?: ui.returnToolPage
          val returnToFileStep: (() -> Unit)? = remember(changeTool) { changeTool?.let { id -> { ui.returnToolPage = id } } }
          CompositionLocalProvider(LocalUnsavedWork provides unsavedWork, LocalEditedFile provides editedFile, LocalReturnToFileStep provides returnToFileStep) {
          ProvideToolPageHeader(ui.selectedTool, outputPreview) {
            editSessionState?.let { session ->
                if (ui.savingEditor != EDITOR_EDIT_SESSION) {
                    // Looked up off the main thread: a slow provider (a cloud drive) froze the screen as the editor opened.
                    val sourceName by produceState("", session.source) {
                        value = withContext(Dispatchers.IO) { PdfToolsEngine.sourceBaseName(context, Uri.parse(session.source)) }
                    }
                    // Save to the original (PLAN-edit-3): offered only when the opened PDF can be written; a signed one warns first.
                    val original by produceState<Uri?>(null, session.source, session.locked) {
                        value = withContext(Dispatchers.IO) { if (session.copyOnly) null else viewModel.originalToOverwrite(Uri.parse(session.source), session.locked) }
                    }
                    // Null until the check has finished (m10): the Save dialog waits for it, so a fast tap cannot skip the
                    // warning. Keyed on the source only, and reset with it, so a new file never shows the last one's answer.
                    // Also when the original cannot be written: Save a copy warns that the copy's signature is not valid (W1-D).
                    // A check that takes longer than SIGNATURE_CHECK_TIMEOUT_MS (a slow provider), or a PDF that needs a
                    // password, answers UNKNOWN: Save is enabled and warns that the PDF might be signed (m-c).
                    var signedCheck by remember(session.source) { mutableStateOf<SignatureState?>(null) }
                    LaunchedEffect(session.source) {
                        signedCheck = answerWithin(SIGNATURE_CHECK_TIMEOUT_MS, SignatureState.UNKNOWN) {
                            signatureState(context, Uri.parse(session.source))
                        }
                    }
                    CompositionLocalProvider(LocalWorkKeeping provides editKeeping) { EditPdfShell(
                        session = editSession,
                        text = editPdfChanges,
                        annotate = annotateViewModel,
                        fileName = sourceName,
                        onSave = { state, pending, name ->
                            saveFrom(EDITOR_EDIT_SESSION) {
                                viewModel.saveEditSession(Uri.parse(state.base), pending, name, state.locked, state.notes, editSession::write,
                                    source = Uri.parse(session.source), limitsAtOpen = state.limits)
                            }
                        },
                        onClosed = { leaveKept(editKeeping); leaveTool() },
                        onSwitchToEveryPage = { leaveKept(editKeeping, offerUndo = false); ui.stampMode = StampMode.EVERY_PAGE; ui.showWatermarkDialog = true },
                        onSaveToOriginal = original?.let { target ->
                            { state, pending ->
                                saveFrom(EDITOR_EDIT_SESSION) {
                                    viewModel.saveEditSession(
                                        Uri.parse(state.base), pending, sourceName, state.locked, state.notes, editSession::write, overwrite = target
                                    )
                                }
                            }
                        },
                        originalSigned = signedCheck == SignatureState.SIGNED || signedCheck == SignatureState.UNKNOWN,
                        signedUnsure = signedCheck == SignatureState.UNKNOWN,
                        signedChecking = signedCheck == null,
                        limits = viewModel.forbiddenOn(Uri.parse(session.source)) ?: session.limits,
                        doc = docEdit
                    ) }
                }
            }

            if (fillScanState.uri != null && ui.savingEditor != EDITOR_FILL_SCAN) {
                var fillReview by remember { mutableStateOf<Pair<Uri, List<PdfFillScanTools.FillEntry>>?>(null) }
                CompositionLocalProvider(LocalWorkKeeping provides fillKeeping) {
                    FillScanEditor(
                        viewModel = fillScanViewModel,
                        onDismiss = { leaveKept(fillKeeping); fillScanViewModel.close(); leaveTool() },
                        onConfirm = { source, entries -> fillReview = source to entries }
                    )
                }
                fillReview?.let { (source, entries) ->
                    val original by produceState<Uri?>(null, source) {
                        value = withContext(Dispatchers.IO) { viewModel.formOriginalToOverwrite(source) }
                    }
                    val base by produceState("", source) {
                        value = withContext(Dispatchers.IO) { PdfToolsEngine.sourceBaseName(context, source) }
                    }
                    val signed = rememberSignatureState(source) { signatureState(context, it) }
                    // Chosen in the Save sheet, not saved yet: the review page stays until the signature check or its warning is answered.
                    var saveRequest by remember(source) { mutableStateOf<SaveRequest?>(null) }
                    ReviewAndSave(
                        before = source,
                        write = { out -> PdfFillScanTools.fillPdf(context, source, entries, out) },
                        family = "fill_scan",
                        suggestedName = OutputName.of(base.ifBlank { "PDF" }, "filled").removeSuffix(".pdf"),
                        canReplace = original != null,
                        onSave = { saveRequest = it },
                        onBack = { fillReview = null; unsavedWork.saveCancelled() },
                        onOpenPage = { page -> fillReview = null; fillScanViewModel.setPage(page) }
                    )
                    saveRequest?.let { request ->
                        SignedSaveQuestion(
                            request, signed,
                            onSave = {
                                // Answered: refused while another tool runs, the review page is still there to save from again.
                                saveRequest = null
                                saveFrom(EDITOR_FILL_SCAN) {
                                    fillReview = null
                                    viewModel.fillScannedForm(
                                        source, entries, request.fileName, original.takeIf { request.target == SaveTarget.REPLACE_ORIGINAL }
                                    )
                                }
                            },
                            // Back on the review page, as in Edit PDF.
                            onCancel = { saveRequest = null }
                        )
                    }
                }
            }

            ui.straightenUri?.takeIf { ui.savingEditor != PAGE_STRAIGHTEN }?.let { source ->
                optionsMemory.SaveableStateProvider(PAGE_STRAIGHTEN) {
                    StraightenPagesEditor(
                        uri = source,
                        onDismiss = { leavePage(PAGE_STRAIGHTEN); leaveTool() },
                        onConfirm = { angles -> saveFrom(PAGE_STRAIGHTEN) { viewModel.straightenPages(source, angles) } }
                    )
                }
            }
            if (bookmarksState.uri != null && ui.savingEditor != EDITOR_BOOKMARKS) {
                BookmarksEditorPage(
                    state = bookmarksState,
                    actions = bookmarksViewModel.actions(),
                    onDismiss = { bookmarksViewModel.close(); leaveTool() },
                    onSave = {
                        val source = bookmarksState.uri
                        if (source != null) saveFrom(EDITOR_BOOKMARKS) { viewModel.saveBookmarks(source, bookmarksState.bookmarks) }
                    }
                )
            }

            if (toolRunning) ToolProgressHost(
                viewModel.progress, onCancel = viewModel::cancel,
                minimised = viewModel.minimised, onKeepUsing = viewModel::keepUsingTheApp
            )

            ui.activeCropSourcePath?.takeIf { ui.savingEditor != PAGE_CROP_IMAGE }?.let { stagedPath ->
              optionsMemory.SaveableStateProvider(PAGE_CROP_IMAGE) {
                // A straight crop with aspect ratios, turn and mirror (F193), in the picture's own format.
                ImageCropEditor(
                    sourcePath = stagedPath,
                    onDismiss = {
                        cropScope.launch(Dispatchers.IO) { File(stagedPath).delete() }
                        val from = ui.cropReturn
                        leavePage(PAGE_CROP_IMAGE)
                        reopenAfterCrop(from)
                    },
                    onConfirm = { spec ->
                        val originalUri = ui.activeCropUri
                        val target = ui.cropReturn
                        if (originalUri != null && target == null) saveFrom(PAGE_CROP_IMAGE) { viewModel.cropImageRect(originalUri, spec) }
                        else {
                            leavePage(PAGE_CROP_IMAGE)
                            if (originalUri != null && target != null) {
                                // In the view model, which survives a screen turn; the result comes back through
                                // [precrop] below. A crop that fails says so instead of ending the app.
                                ui.croppingInBackground = true
                                viewModel.precropImage(stagedPath, spec, target)
                            } else {
                                cropScope.launch(Dispatchers.IO) { File(stagedPath).delete() }
                            }
                        }
                    }
                )
              }
            }

            failure?.let { reason ->
                val failedTool = ranTool?.tool ?: ui.selectedTool
                val failedUri = if (ranTool?.tool != null) ranTool?.uri else ui.pendingUri
                // It ran in the background and another tool's page is open now: that one makes way first, with its question.
                val pageOver = ui.pageUp && (failedTool != ui.selectedTool || failedUri != ui.pendingUri)
                val card = ALL_TOOLS.firstOrNull { it.id == failedTool }
                val held = !forgetsUnlockedCopyOnFailureDismiss(formSession != null, editSessionState != null, pageHeld = ui.savingEditor != null)
                val onUnlocked = failedUri != null && viewModel.isUnlockedCopy(failedUri)
                val offers = failureOffers(failedTool, hasFile = failedUri != null, hasCard = card != null, heldOnUnlocked = held && onUnlocked)
                ToolFailureDialog(
                    message = reason,
                    onRetry = if (offers.retry) {
                        {
                            viewModel.clearFailure()
                            if (pageOver) { ui.toolPageId = null; openOrAsk(ToolOpenRequest(failedTool!!, failedUri!!)) }
                            // Offered on a failed tool: its page would come up over the one held, and take the unlocked copy away.
                            else if (failedTool == "repair" && (held || onUnlocked)) viewModel.repair(failedUri!!)
                            else startTool(failedTool!!, failedUri!!)
                        }
                    } else null,
                    onChooseAnother = if (offers.chooseAnother && !pageOver) {
                        {
                            viewModel.clearFailure()
                            // Merge and Compare bring back the files as arranged; the others start again from the picker.
                            if (!ui.bringBackLastRun(failedTool)) launchTool(card!!)
                        }
                    } else null,
                    // A PDF that can't be read gets one more chance: Repair rewrites it with the forgiving parser and,
                    // failing that, keeps the pages the system renderer can still draw (owner's clean-up: no Repair tile).
                    onRepair = if (offers.repair) {
                        {
                            viewModel.clearFailure()
                            // Held behind its Save, the tool comes back after it: its next Save was taken for Repair's result.
                            if (!held) ui.selectedTool = "repair"
                            viewModel.repair(failedUri!!)
                        }
                    } else null,
                    onDismiss = {
                        viewModel.clearFailure()
                        // The Edit PDF screen is still open on the unlocked copy (a failed save shows the editor again): keep it and
                        // its password, or the next Save would write an open copy of a protected PDF.
                        if (!held) {
                            ui.returnToolPage = null
                            leaveTool()
                        }
                    }
                )
            }

            val finishedTool = ranTool?.tool ?: ui.selectedTool
            LaunchedEffect(lastResult) {
                if (lastResult != null) {
                    // A finished run counts towards Most used (on the Tools tab); the record stays on the phone.
                    finishedTool?.let { ToolUsageStore(context).record(it) }
                    if (finishedTool == STAMP_WATERMARK_ID) StampModeMemory.rememberRun(ToolUiPrefs(context), ui.stampMode)
                    ui.forgetLastRun()
                    (OPTION_PAGES + WORK_PAGES).forEach(optionsMemory::removeState)
                }
            }
            lastResult?.let { result ->
                ResultDialog(
                    result = result,
                    // With something waiting to be opened after this save, closing goes on to it, not back.
                    onDismiss = { viewModel.clearResult(); if (handOverAfterSave == null) leaveTool() },
                    onView = {
                        handOverAfterSave = null
                        val file = result.outputFile
                        viewModel.clearResult()
                        if (file.extension.equals("pdf", ignoreCase = true)) openInViewer(Uri.fromFile(file), file.name)
                        else openFile(context, file.absolutePath, mimeFor(file), file.name)
                    },
                    // A protected result would only ask for its password again, so nothing is offered after Protect.
                    nextTools = if (finishedTool == "protect" || result.parts.size > 1) emptyList() else {
                        val usual = nextToolsFor(result.outputFile.extension, finishedTool)
                        // E21: back to Redact text after Make searchable was started from it.
                        if (ui.redactAfterOcr && finishedTool == "ocr") ALL_TOOLS.filter { it.id == "redact" } + usual else usual
                    },
                    onContinue = { next ->
                        val file = result.outputFile
                        ui.redactAfterOcr = false
                        handOverAfterSave = null
                        viewModel.clearResult()
                        // A page opened while this ran in the background makes way first, with its question.
                        if (ui.pageUp) { ui.toolPageId = null; openOrAsk(ToolOpenRequest(next.id, Uri.fromFile(file))) }
                        else startTool(next.id, Uri.fromFile(file))
                    },
                    onSaveAs = { saveCopy(result.outputFile) },
                    onSaveAll = { saveAllLauncher.launchOrExplain(context, null) },
                    // The dialog stays, so the next part can be opened when the person comes back.
                    onOpenPart = { part -> onOpenPdfViewer(Uri.fromFile(part), part.name) },
                    offerSaveToPhotos = finishedTool == "pdf2img" || finishedTool == "extract_images",
                    onRepeat = ALL_TOOLS.firstOrNull { it.id == finishedTool }
                        ?.takeIf { card -> repeatTool != null && sameRepeatTool(repeatTool, card.id) }
                        ?.let { card -> { handOverAfterSave = null; viewModel.clearResult(); ui.repeatPending = card.id; openTool(card) } }
                )
            }

            val uri = ui.pendingUri
            if (ui.showCompressDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showCompressDialog") {
                    CompressPdfDialog(
                        context = context,
                        uri = uri,
                        onDismiss = { ui.showCompressDialog = false; leaveTool() },
                        onConfirm = { preset, customTargetBytes ->
                            ui.showCompressDialog = false
                            viewModel.compress(uri, preset, customTargetBytes)
                        }
                    )
                }
            }

            var stampReview by remember { mutableStateOf<StampReview?>(null) }
            if (ui.up(PAGE_WATERMARK, ui.showWatermarkDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showWatermarkDialog") {
                    WatermarkEditor(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_WATERMARK); leaveTool() },
                        // "Every page" shows the real result in the shared preview before anything is saved (Back returns here).
                        onConfirm = { config -> stampReview = StampReview.Text(config) },
                        onRemove = {
                            saveFrom(PAGE_WATERMARK) { viewModel.removeWatermark(uri) }
                        },
                        onConfirmPicture = { options -> stampReview = StampReview.Picture(options) },
                        onSwitchMode = { next ->
                            if (next == StampMode.ON_PAGE) {
                                ui.stampMode = StampMode.ON_PAGE
                                leavePage(PAGE_WATERMARK)
                                editSession.start(uri, EditMode.IMAGE, locked = viewModel.isUnlockedCopy(uri))
                            }
                        }
                    )
                }
                stampReview?.let { review ->
                    val base by produceState("", uri) { value = withContext(Dispatchers.IO) { PdfToolsEngine.sourceBaseName(context, uri) } }
                    ReviewAndSave(
                        before = uri,
                        write = { out ->
                            when (review) {
                                is StampReview.Text -> PdfToolsEngine.watermarkPdf(context, uri, review.config, out)
                                is StampReview.Picture -> PdfAddImageTools.addImage(context, uri, review.options, out)
                            }
                        },
                        family = "watermark",
                        suggestedName = OutputName.of(base.ifBlank { "PDF" }, "watermarked").removeSuffix(".pdf"),
                        canReplace = false,
                        onSave = { request ->
                            stampReview = null
                            saveFrom(PAGE_WATERMARK) {
                                viewModel.chooseOutputName(uri, STAMP_WATERMARK_ID, request.fileName.removeSuffix(".pdf"))
                                when (review) {
                                    is StampReview.Text -> viewModel.watermarkPdf(uri, review.config)
                                    is StampReview.Picture -> viewModel.addPictureToPages(uri, review.options)
                                }
                            }
                        },
                        onBack = { stampReview = null; unsavedWork.saveCancelled() },
                        onOpenPage = { stampReview = null }
                    )
                }
            }

            if (ui.up(PAGE_PAGE_NUMBERS, ui.showPageNumbersDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showPageNumbersDialog") {
                    PageNumbersPdfDialog(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_PAGE_NUMBERS); leaveTool() },
                        onConfirm = { config ->
                            saveFrom(PAGE_PAGE_NUMBERS) { viewModel.addPageNumbers(uri, config) }
                        },
                        onRemove = {
                            saveFrom(PAGE_PAGE_NUMBERS) { viewModel.removePageNumbers(uri) }
                        }
                    )
                }
            }

            if (ui.up(PAGE_COMPRESS_IMAGE, ui.showCompressImageDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showCompressImageDialog") {
                    CompressImageDialog(
                        context = context,
                        uri = uri,
                        onDismiss = { ui.showCompressImageDialog = false; leaveTool() },
                        onCrop = {
                            ui.showCompressImageDialog = false
                            launchCropForUri(uri, CROP_RETURN_COMPRESS)
                        },
                        onConfirm = { config ->
                            saveFrom(PAGE_COMPRESS_IMAGE) { viewModel.compressImage(uri, config) }
                        }
                    )
                }
            }

            ui.pendingImageUris?.let { uris ->
                if (ui.showConvertImageDialog && uris.isNotEmpty()) {
                    ConvertImageDialog(
                        uris = uris,
                        onDismiss = {
                            ui.showConvertImageDialog = false
                            deleteTempPrecrop(*uris.toTypedArray())
                            ui.pendingImageUris = null
                            leaveTool()
                        },
                        onAddImages = { moreImages.launchOrExplain(context, "image/*") },
                        onCropImage = { index ->
                            val targetUri = uris[index]
                            ui.showConvertImageDialog = false
                            launchCropForUri(targetUri, CROP_RETURN_CONVERT + index)
                        },
                        onConfirm = { format, quality ->
                            ui.showConvertImageDialog = false
                            val currentUris = ui.pendingImageUris ?: uris
                            ui.pendingImageUris = null
                            viewModel.convertImage(currentUris, format, quality)
                        },
                        onConvertToPdf = {
                            ui.showConvertImageDialog = false
                            val currentUris = ui.pendingImageUris ?: uris
                            ui.pendingImageUris = null
                            viewModel.imagesToPdf(currentUris, PdfPageSize.AUTO, PdfQuality.HIGH)
                        }
                    )
                }
            }

            if (ui.up(PAGE_RESIZE_IMAGE, ui.showResizeImageDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showResizeImageDialog") {
                    ResizeImageDialog(
                        context = context,
                        uri = uri,
                        onDismiss = {
                            ui.showResizeImageDialog = false
                            deleteTempPrecrop(uri)
                            leaveTool()
                        },
                        onCrop = {
                            ui.showResizeImageDialog = false
                            launchCropForUri(uri, CROP_RETURN_RESIZE)
                        },
                        onConfirm = { config ->
                            saveFrom(PAGE_RESIZE_IMAGE) { viewModel.resizeImage(uri, config) }
                        }
                    )
                }
            }

            if (ui.up(PAGE_ENHANCE, ui.showEnhanceImagePage) && uri != null) {
                optionsMemory.SaveableStateProvider("showEnhanceImagePage") {
                    EnhanceImagePage(
                        context = context,
                        uri = uri,
                        onDismiss = { leavePage(PAGE_ENHANCE); leaveTool() },
                        onConfirm = { config ->
                            saveFrom(PAGE_ENHANCE) { viewModel.enhanceImage(uri, config) }
                        }
                    )
                }
            }

            if (ui.up(PAGE_PASSPORT, ui.showPassportPage) && uri != null) {
                optionsMemory.SaveableStateProvider("showPassportPage") {
                    PassportPhotosPage(
                        context = context,
                        uri = uri,
                        onDismiss = { leavePage(PAGE_PASSPORT); leaveTool() },
                        onConfirm = { config ->
                            saveFrom(PAGE_PASSPORT) { viewModel.passportPhotos(uri, config) }
                        }
                    )
                }
            }

            if (ui.showImageToTextPage && uri != null) {
                optionsMemory.SaveableStateProvider("showImageToTextPage") {
                    ImageToTextPage(
                        context = context,
                        uri = uri,
                        onDismiss = { ui.showImageToTextPage = false; leaveTool() },
                        onConfirm = { script ->
                            ui.showImageToTextPage = false
                            viewModel.imageToText(uri, script)
                        }
                    )
                }
            }

            if (ui.showExtractImagesPage && uri != null) {
                ExtractImagesPage(
                    uri = uri,
                    onDismiss = { ui.showExtractImagesPage = false; leaveTool() },
                    onConfirm = { ui.showExtractImagesPage = false; viewModel.extractImages(uri) },
                    onConfirmChosen = { dir, chosen -> ui.showExtractImagesPage = false; viewModel.saveChosenImages(uri, dir, chosen) }
                )
            }

            if (ui.showRepairPage && uri != null) {
                RepairPage(
                    uri = uri,
                    onDismiss = { ui.showRepairPage = false; leaveTool() },
                    onConfirm = { ui.showRepairPage = false; viewModel.repair(uri) }
                )
            }

            if (ui.showPdfToImagesDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfToImagesDialog") {
                    PdfToImagesDialog(
                        uri = uri,
                        onDismiss = { ui.showPdfToImagesDialog = false; leaveTool() },
                        onConfirm = { format, pages, scale ->
                            ui.showPdfToImagesDialog = false
                            viewModel.pdfToImages(uri, format, pages, scale)
                        }
                    )
                }
            }

            unlockNotice?.let { (noticeUri, protection) ->
                val restricted = protection == PdfProtection.RESTRICTED_ONLY
                AlertDialog(
                    onDismissRequest = { viewModel.clearUnlockNotice(); leaveTool() },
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
                                ui.askPassword(noticeUri, "protect")
                            }
                        }) { Text(stringResource(if (restricted) R.string.tools_unlock_remove_restrictions else R.string.tools_unlock_set_password)) }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                viewModel.clearUnlockNotice()
                                openInViewer(noticeUri, pdfDocumentTitle)
                            }) { Text(stringResource(R.string.tools_view_pdf)) }
                            TextButton(onClick = { viewModel.clearUnlockNotice(); leaveTool() }) { Text(stringResource(R.string.common_cancel)) }
                        }
                    }
                )
            }

            if (ui.showPasswordDialog && uri != null && ui.selectedTool != null) {
                val isProtect = ui.selectedTool == "protect"
                PasswordDialog(
                    isProtect = isProtect,
                    fileUri = uri,
                    forPermissions = permissionsNeeded == uri,
                    initialError = if (!isProtect && wrongPassword) stringResource(R.string.tools_wrong_password_try_again) else null,
                    // The same file, now in Unlock: once unlocked, the copy can be protected with a new password.
                    onUnlockInstead = if (isProtect) ({ ui.selectedTool = "unlock" }) else null,
                    onDismiss = { ui.showPasswordDialog = false; viewModel.clearWrongPassword(); leaveTool() },
                    onConfirmProtect = if (isProtect) ({ request ->
                        ui.showPasswordDialog = false
                        viewModel.clearWrongPassword()
                        viewModel.protect(uri, request)
                    }) else null,
                    onConfirm = { pwd ->
                        ui.showPasswordDialog = false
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
                        onDismiss = { viewModel.cancelMergePassword(); if (ui.ordering == null) ui.ordering = request.uris },
                        onConfirm = { typed -> ui.opening = true; viewModel.submitMergePassword(typed) }
                    )
                }
            }

            // A tool or Insert pages reached a protected file. Keyed by the question, so a retry starts with an empty field.
            sourcePassword?.let { request ->
                key(request.attempt) {
                    SourcePasswordDialog(
                        request = request,
                        onDismiss = {
                            ui.repeatPending = null
                            viewModel.cancelSourcePassword()
                            // Insert pages comes back, over the arranged pages: only the PDF to take pages from is not opened.
                            if (request.purpose != PasswordPurpose.INSERT) leaveTool()
                        },
                        onConfirm = { typed -> ui.opening = true; viewModel.submitSourcePassword(typed) }
                    )
                }
            }

            if (ui.showPdfToTextDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfToTextDialog") {
                    PdfToTextDialog(
                        uri = uri,
                        initialFormat = ui.pdfTextFormat,
                        onDismiss = { ui.showPdfToTextDialog = false; leaveTool() },
                        onConfirm = { format, script, oneSheet, tablesOnly ->
                            ui.showPdfToTextDialog = false
                            viewModel.pdfToText(uri, format, script, oneSheet = oneSheet, tablesOnly = tablesOnly)
                        }
                    )
                }
            }

            if (ui.showOcrDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showOcrDialog") {
                    // An unlocked copy has lost the limits: they, and the password that lifts them, are the protected PDF's.
                    val (protectedPdf, openPassword) = remember(uri) { viewModel.protectedSource(uri) }
                    OcrScriptDialog(
                        uri = uri,
                        permissions = rememberPdfPermissionGate(protectedPdf, openPassword, viewModel.forbiddenOn(uri)),
                        onDismiss = { ui.showOcrDialog = false; leaveTool() },
                        onConfirm = { script, pages ->
                            ui.showOcrDialog = false
                            viewModel.makeSearchable(uri, script, pages)
                        }
                    )
                }
            }

            formWithoutFields?.let { uri ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissFormWithoutFields(); leaveTool() },
                    icon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                    title = { Text(stringResource(R.string.tools_fill_no_fields_title)) },
                    text = { Text(stringResource(R.string.tools_fill_no_fields_body_scan)) },
                    // A form with no fields is usually a scanned or printed one: Fill scanned form (N8) finds its lines
                    // and boxes; typing or signing anywhere stays on offer. Tapping outside or Back closes the dialog.
                    confirmButton = {
                        Button(onClick = {
                            // Keep the unlocked copy (F601): the tool opened next reads it, and it used to be deleted here,
                            // so a protected PDF without fields then failed with "couldn't open".
                            viewModel.dismissFormWithoutFields(keepWorkingCopy = true)
                            ui.selectedTool = "fill_scan"
                            fillScanViewModel.open(uri)
                        }) { Text(stringResource(R.string.tools_fill_no_fields_scan_action)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            viewModel.dismissFormWithoutFields(keepWorkingCopy = true)
                            ui.selectedTool = "sign"
                            editSession.start(uri, EditMode.SIGN, locked = viewModel.isUnlockedCopy(uri))
                        }) { Text(stringResource(R.string.tools_fill_no_fields_action)) }
                    }
                )
            }

            formSession?.let { session ->
                CompositionLocalProvider(LocalWorkKeeping provides formKeeping) { FormFillDialog(
                    session = session,
                    onValueChange = viewModel::updateFormValue,
                    onSave = { flatten, request, original ->
                        // As in saveFrom: a refused Save leaves the form open.
                        if (viewModel.progress.value != null) viewModel.sayStillWorking()
                        else {
                            viewModel.saveForm(flatten, request.fileName, original)
                            if (viewModel.form.value == null) savingForm = formKeeping?.id
                        }
                    },
                    canReplaceFor = { source -> viewModel.formOriginalToOverwrite(source) },
                    suggestedName = { source -> OutputName.of(PdfToolsEngine.sourceBaseName(context, source), "filled").removeSuffix(".pdf") },
                    signatureCheck = { source -> signatureState(context, source) },
                    onClose = { leaveKept(formKeeping); viewModel.closeForm(); leaveTool() }
                ) }
            }

            blankPagesFound?.let { found ->
                BlankPagesDialog(found = found, onDismiss = { viewModel.clearBlankPages(); leaveTool() }, onRemove = { ticked -> viewModel.removeBlankPages(found.copy(blankPages = ticked)) })
            }

            if (ui.showGreyscaleDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showGreyscaleDialog") {
                    RecolourPdfPage(
                        uri = uri,
                        invert = false,
                        onDismiss = { ui.showGreyscaleDialog = false; leaveTool() },
                        onConfirm = { pages -> ui.showGreyscaleDialog = false; viewModel.greyscale(uri, pages) }
                    )
                }
            }

            if (ui.up(PAGE_REDACT_BOXES, ui.showRedactBoxesEditor) && uri != null) {
                optionsMemory.SaveableStateProvider(PAGE_REDACT_BOXES) {
                    RedactBoxesEditor(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_REDACT_BOXES); leaveTool() },
                        onConfirm = { boxes, prepared -> saveFrom(PAGE_REDACT_BOXES) { viewModel.redactBoxes(uri, boxes, prepared) } }
                    )
                }
            }

            if (ui.showNupDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showNupDialog") {
                    NupDialog(
                        uri = uri,
                        onDismiss = { ui.showNupDialog = false; leaveTool() },
                        onConfirm = { grid -> ui.showNupDialog = false; viewModel.nup(uri, grid) }
                    )
                }
            }

            if (ui.showPdfADialog && uri != null) {
                optionsMemory.SaveableStateProvider("showPdfADialog") {
                    val name by produceState<String?>(null, uri) {
                        value = withContext(Dispatchers.IO) { runCatching { viewModel.displayName(uri) }.getOrNull() }
                    }
                    PdfAExportPage(
                        fileName = name,
                        uri = uri,
                        onDismiss = { ui.showPdfADialog = false; leaveTool() },
                        onConfirm = { ui.showPdfADialog = false; viewModel.exportPdfA(uri) }
                    )
                }
            }

            ui.compareFiles?.let { files ->
                optionsMemory.SaveableStateProvider("showCompareDialog") {
                    ComparePdfsPage(
                        files = files,
                        displayName = viewModel::displayName,
                        onPick = { slot -> ui.compareSlot = slot; compareSlotPicker.launchOrExplain(context, arrayOf("application/pdf")) },
                        onSwap = { ui.compareFiles = listOf(files.getOrNull(1), files.getOrNull(0)) },
                        onDismiss = { ui.compareFiles = null; leaveTool() },
                        onConfirm = { original, changed, ignoreCase ->
                            ui.compareConfirmed(original, changed)
                            viewModel.compare(original, changed, ignoreCase)
                        }
                    )
                }
            }

            if (ui.showTranslatePage && uri != null) {
                optionsMemory.SaveableStateProvider("showTranslatePage") {
                    TranslatePdfPage(
                        uri = uri,
                        onDismiss = { ui.showTranslatePage = false; leaveTool() },
                        onTranslate = { target, output, script ->
                            ui.showTranslatePage = false
                            viewModel.translatePdf(uri, target, output, script)
                        }
                    )
                }
            }

            if (ui.showSanitisePage && uri != null) {
                optionsMemory.SaveableStateProvider("showSanitisePage") {
                    SanitisePdfPage(
                        uri = uri,
                        onDismiss = { ui.showSanitisePage = false; leaveTool() },
                        onConfirm = { chosen -> ui.showSanitisePage = false; viewModel.sanitise(uri, chosen) }
                    )
                }
            }

            if (ui.up(PAGE_HEADER_FOOTER, ui.showHeaderFooterDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showHeaderFooterDialog") {
                    HeaderFooterDialog(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_HEADER_FOOTER); leaveTool() },
                        onConfirm = { config -> saveFrom(PAGE_HEADER_FOOTER) { viewModel.headerFooter(uri, config) } }
                    )
                }
            }

            if (ui.up(PAGE_CROP_PDF, ui.showCropPdfDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showCropPdfDialog") {
                    CropPdfDialog(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_CROP_PDF); leaveTool() },
                        onConfirm = { options -> saveFrom(PAGE_CROP_PDF) { viewModel.cropPdf(uri, options) } },
                        onConfirmPlan = { plan -> saveFrom(PAGE_CROP_PDF) { viewModel.cropPdfPlan(uri, plan) } }
                    )
                }
            }

            if (ui.up(PAGE_REDACT, ui.showRedactDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showRedactDialog") {
                    RedactDialog(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_REDACT); leaveTool() },
                        onConfirm = { terms, matchCase, wholeWords, kept -> saveFrom(PAGE_REDACT) { viewModel.redact(uri, terms, matchCase, wholeWords, kept) } },
                        // E21: Make searchable on this scan; its result then offers Redact text first, on the searchable copy.
                        onRunOcr = { ui.showRedactDialog = false; ui.redactAfterOcr = true; openTool("ocr", uri) }
                    )
                }
            }

            if (ui.showInvertDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showInvertDialog") {
                    RecolourPdfPage(
                        uri = uri,
                        invert = true,
                        onDismiss = { ui.showInvertDialog = false; leaveTool() },
                        onConfirm = { pages -> ui.showInvertDialog = false; viewModel.invertColors(uri, pages) }
                    )
                }
            }

            if (ui.showFlattenDialog && uri != null) {
                optionsMemory.SaveableStateProvider("showFlattenDialog") {
                    FlattenPage(
                        uri = uri,
                        onDismiss = { ui.showFlattenDialog = false; leaveTool() },
                        onConfirm = { pages -> ui.showFlattenDialog = false; viewModel.flatten(uri, pages) }
                    )
                }
            }

            fileInfo?.let { session ->
                // Keyed by the file, so pending edits never carry over to the next file.
                key(session.uri) {
                    optionsMemory.SaveableStateProvider(PAGE_FILE_INFO) {
                        FileInfoScreen(
                            session = session,
                            onDismiss = { viewModel.closeFileInfo(); optionsMemory.removeState(PAGE_FILE_INFO); leaveTool() },
                            onSave = { edit -> viewModel.saveFileInfo(session, edit) },
                            onExport = { json -> viewModel.exportFileInfo(session, json) },
                            onCheckSignatures = viewModel::checkSignaturesWithPassword
                        )
                    }
                }
            }

            if (ui.up(PAGE_SPLIT, ui.showSplitDialog) && uri != null) {
                optionsMemory.SaveableStateProvider("showSplitDialog") {
                    SplitDialog(
                        uri = uri,
                        onDismiss = { leavePage(PAGE_SPLIT); leaveTool() },
                        onPreview = { recentScope.launch { onOpenPdfViewer(uri, withContext(Dispatchers.IO) { viewModel.displayName(uri) }) } },
                        onConfirm = { mode, rangesText, everyN, maxBytes, output ->
                            saveFrom(PAGE_SPLIT) { viewModel.split(uri, mode, rangesText, everyN, maxBytes, output) }
                        }
                    )
                }
            }

            val placing = ui.scanPlacement
            if (placing != null && uri != null) {
                AddScanPlacementScreen(
                    baseUri = uri,
                    scan = placing,
                    prepare = viewModel::prepareScanPlacement,
                    onSave = { order -> if (!viewModel.refusedWhileBusy()) { ui.scanPlacement = null; viewModel.addScanToPdf(uri, placing, order) } },
                    // Leaving keeps the photos under "Unsaved scans": nothing is lost.
                    onCancel = { ui.scanPlacement = null; viewModel.keepScanUnsaved(placing); leaveTool() }
                )
            }
            val tool = ui.selectedTool
            if (ui.organiserOpen && uri != null && tool != null) {
                optionsMemory.SaveableStateProvider(PAGE_ORGANISE) { CompositionLocalProvider(LocalWorkKeeping provides organiseKeeping) {
                    PdfPageOrganizerSheet(
                        uri = uri,
                        mode = ui.organizerMode,
                        onModeChange = { ui.organizerMode = it },
                        onClose = { leaveKept(organiseKeeping); leavePage(PAGE_ORGANISE); leaveTool() },
                        onApply = { pageSpecs, extractedIndices, rotationsMap ->
                            saveFrom(PAGE_ORGANISE) { viewModel.organize(ui.organizerMode, uri, pageSpecs, extractedIndices, rotationsMap) }
                        },
                        onInsertPages = { kept -> ui.insertBase = kept.flatMap { listOf(it.originalIndex, it.rotationDegrees) } },
                        // Same PDF (an unlocked copy stays in use), so the unlocked source is not forgotten here.
                        onOpenTool = { other ->
                            leaveKept(organiseKeeping, offerUndo = false); leavePage(PAGE_ORGANISE)
                            // The PDF can allow arranging its pages and not what the other tool does: that one is asked about.
                            val allowed = viewModel.forbiddenOn(uri)?.let { changeRightOf(other)?.givenBy(it) } != false
                            if (allowed) openTool(other, uri) else startTool(other, uri)
                        },
                        // Save was chosen before going there: it opens on the saved PDF, once its result was seen.
                        onSaveThen = { next -> handOverAfterSave = listOf(next, ON_SAVED_RESULT) },
                        startWith = resumed?.takeIf { it.first == organiseKeeping?.id }?.let { organisedPages(it.second) }
                    )
                    LaunchedEffect(Unit) { resumed = null }
                }
                }
            }

            ui.insertBase?.takeIf { ui.savingEditor != PAGE_INSERT }?.let { flat ->
              optionsMemory.SaveableStateProvider(PAGE_INSERT) {
               // No "Change" on the row of the PDF being added: it would leave Organise's unsaved pages, not choose another
               // PDF. The page has its own button for that.
               CompositionLocalProvider(LocalReturnToFileStep provides null) {
                InsertPagesDialog(
                    baseUri = uri,
                    keptPages = flat.size / 2,
                    nameOf = viewModel::displayName,
                    onDismiss = { ui.insertBase = null; optionsMemory.removeState(PAGE_INSERT) },
                    onConfirm = { insertion ->
                        if (uri != null) saveFrom(PAGE_INSERT) {
                            viewModel.insertPages(uri, flat.chunked(2).map { (index, turn) -> PageSpec(index, turn) }, insertion)
                        }
                    }
                )
               }
              }
            }
          }
          }
        }
    )
    // Registered after everything above, so it is asked first: Back with a job in the background keeps the job (R3-M1).
    val waitingTool by viewModel.waiting.collectAsStateWithLifecycle()
    KeepBackgroundJobOnBack(
        minimised = minimisedJob || !tabFilled, running = (minimisedJob && toolRunning) || waitingTool != null, onBack = onBackWithBackgroundJob
    )
    val stillWorking by viewModel.stillWorking.collectAsStateWithLifecycle()
    stillWorking?.let { StillWorkingSheet(it, onDismiss = viewModel::clearStillWorking) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    onLaunchTool: (PdfToolCard) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    /**
     * A tool fills the tab, in whatever form: the title, the bottom bar and the list are away, leaving the plain page
     * background, and what [overlayContent] draws in place owns the whole screen (the system bars' insets are taken once, here).
     */
    editorOpen: Boolean = false,
    /** Which visit to the tab this is ([ToolsPlace]). */
    visit: Int = 0,
    /** The task banner of a job kept running in the background, above the list (bounded: it wraps its content). */
    statusBanner: @Composable () -> Unit = {},
    /** Unfinished work kept on the phone: [keptCard] is the first thing on the page while [keptCount] is not 0. */
    keptCount: Int = 0,
    keptCard: @Composable () -> Unit = {},
    overlayContent: @Composable () -> Unit = {}
) {
    val place = rememberSaveable(visit, saver = ToolsPlace.saver(visit)) { ToolsPlace(visit) }
    val query = place.query
    val category = place.category
    val toolsMemory = rememberToolsMemory()
    // R61: like Library and Settings, the bar takes the surfaceContainer tint once the list scrolls under it. The offset
    // is reset on a tab switch or a jump, where the list's own position changes without a scroll the bar saw.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(place, place.tab) { scrollBehavior.state.contentOffset = 0f }
    // The kept work is read a moment after the page is drawn: the list would hold the tabs where they are, with the card above them.
    LaunchedEffect(place, keptCount) { if (keptCount > 0 && place.list.firstVisibleItemIndex <= 1 && place.list.firstVisibleItemScrollOffset == 0) place.list.scrollToItem(0) }
    // Tools tapped again: the top of the list, then the list as a new visit starts.
    OnTabTappedAgain { !editorOpen && place.startAfresh() }
    if (!editorOpen) TopOnTabTap(place.list)
    // Back lets go of a search first, as the other lists do.
    PreviewedBackHandler(enabled = !editorOpen && query.isNotEmpty()) { place.query = "" }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!editorOpen) {
                TopAppBar(
                    title = { Text(stringResource(R.string.tools_screen_title)) },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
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
                .padding(padding)
                .consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (!editorOpen) {
            // Tools redesign (2026-11-16): three compact tiles to a row on a phone (six on a wide window), so a section
            // fits on one screen instead of three. Two wide cards with their descriptions remain for large text, where
            // three columns would cut the names.
            val largeText = LocalDensity.current.fontScale >= 1.3f
            val toolColumns = when {
                isWideWindow() -> if (largeText) 4 else 6
                largeText -> 2
                else -> 3
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.widthIn(max = 1100.dp)) { statusBanner() }
            LazyColumn(
                state = place.list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                modifier = Modifier.weight(1f).centredWidth(1100.dp).testTag("tools-list")
            ) {
                // PDF and Images tabs (2026-12-06). Search looks at every tool on both tabs, so the tabs stay as they are
                // while a query is typed.
                if (keptCount > 0) item(key = "kept") { Box(Modifier.padding(bottom = 8.dp)) { keptCard() } }
                item(key = "tabs") { ToolsTabs(place.tab, onSelect = { place.tab = it; place.category = ALL_CATEGORIES }) }
                item(key = "search") { ToolSearchField(query, onQueryChange = { place.query = it }, modifier = Modifier.padding(top = 4.dp)) }
                // Narrowing by category only makes sense while not searching (a search looks at every tool) and on the
                // PDF tab (the Images tab is one short group).
                if (query.isBlank() && place.tab == ToolsTab.PDF) {
                    item(key = "categories") { Box(Modifier.padding(top = 12.dp)) { ToolCategoryChips(category, onSelect = { place.category = it }) } }
                }
                toolsLanding(query, category, toolsMemory, perRow = toolColumns, tab = place.tab, onClearSearch = { place.query = "" }, onLaunch = onLaunchTool)
            }
            }
            }
            overlayContent()
        }
    }
}

/** Tools that work on one picked file, so a failed run can be tried again with the same file. */
private val RETRYABLE_TOOLS = setOf(
    "compress", "pdf2img", "protect", "unlock", "repair", "split", "organize", DELETE_PAGES_ID, "extract", "rotate", "ocr", "page_numbers",
    STAMP_WATERMARK_ID, "crop_img", "compress_img", "resize_img", "enhance_img", PASSPORT_ID, "img2text", "pdf2text", "pdf2excel",
    "blank_pages", "greyscale", "invert_pdf", "edit_pdf", "flatten", "extract_images", "pdf_info", "crop_pdf", "redact", "redact_box", "annotate", "fill_scan", "straighten", "nup", "header_footer",
    ADD_SCAN_ID, "sanitise",
    "bookmarks", "pdfa", TRANSLATE_ID
)

/** Tools whose input is a picture, not a PDF: their failures are never offered Repair. */
private val IMAGE_INPUT_TOOLS = setOf("crop_img", "compress_img", "resize_img", "convert_img", "enhance_img", PASSPORT_ID, "img2text")

/** Tools that start from several files or from a document that is not a PDF: after a failure they can only be picked again. */
private val MULTI_FILE_TOOLS = setOf("merge", "compare", "img2pdf", "office", "convert_img", "batch")

/**
 * M3: whether opening a tool on [requestUri] (handed over from another screen) would end work open here
 * ([workChanged]: an editor on screen holds changes). The Edit PDF session on the same file simply goes on.
 */
internal fun handOverEndsOpenWork(requestUri: Uri, editSessionSource: String?, workChanged: Boolean): Boolean =
    workChanged && editSessionSource != requestUri.toString()

/**
 * Tools that open one PDF's pages and so need it unlocked: a protected file is asked about once and an unlocked working
 * copy is used, and a PDF made from it is locked again with the same password. Unlock, Protect and Repair deal with
 * protection. Sign is Edit PDF in its Sign mode (E7), so it is asked about here too (M5).
 */
internal val OPENS_PAGES = setOf(
    "sign", "compress", "pdf2img", "split", "organize", DELETE_PAGES_ID, "extract", "rotate", "fill", "ocr", "page_numbers", STAMP_WATERMARK_ID,
    "blank_pages", "greyscale", "invert_pdf", "edit_pdf", "flatten", "extract_images", "pdf_info", "crop_pdf", "redact", "redact_box", "annotate", "fill_scan", "straighten", "nup", "header_footer",
    ADD_SCAN_ID, "sanitise",
    "bookmarks", "pdfa", TRANSLATE_ID
) + PDF_TO_TEXT_IDS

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
    else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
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

@Preview(name = "PDF Tools Screen Light")
@Composable
fun PdfToolsScreenPreview() {
    ScanProTheme(themeMode = ThemeMode.LIGHT) {
        PdfToolsScreen()
    }
}

@Preview(name = "PDF Tools Screen Dark")
@Composable
fun PdfToolsScreenDarkPreview() {
    ScanProTheme(themeMode = ThemeMode.DARK) {
        PdfToolsScreen()
    }
}

/** Values of the saved crop target in [PdfToolsScreen]: which dialog, or which Images to PDF picture, gets the crop. */
private const val CROP_RETURN_COMPRESS = "compress"
private const val CROP_RETURN_RESIZE = "resize"
private const val CROP_RETURN_CONVERT = "convert:"

/** Frames a hand-over may show nothing for before the list is back: long enough for a view model's answer to be drawn. */
private const val OPENING_SETTLE_FRAMES = 4

/** How long the tab waits for the screen it was left for before it shows its list again. */
private const val LEAVING_LIMIT_MS = 1_000L

/** Staged Images to PDF folders older than this (six hours) are swept; newer ones may still be in use. */
private const val STALE_STAGING_MS = 6L * 60 * 60 * 1000

/** The option pages whose settings are kept for Try again (keys of the screen's SaveableStateHolder). */
/** The files another screen hands over for a tool that starts from several (see openOrAskFor). */
private const val HAND_MERGE = "hand_merge"
private const val HAND_IMAGES = "hand_images"
private const val HAND_OFFICE = "hand_office"

/** The [WORK_PAGES] that belong to the one picked file, and so start afresh with another. */
private val PDF_WORK_PAGES = listOf(PAGE_ORGANISE, PAGE_INSERT, PAGE_REDACT_BOXES)

private val OPTION_PAGES = listOf(
    "showCompressDialog",
    "showWatermarkDialog",
    "showPageNumbersDialog",
    "showCompressImageDialog",
    "showResizeImageDialog",
    "showEnhanceImagePage",
    "showPassportPage",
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
    "showTranslatePage",
    "showCropPdfDialog",
    "showRedactDialog",
    "showInvertDialog",
    "showFlattenDialog",
    "showSplitDialog",
)


/** The ways on that the failure dialog offers after a tool failed (C3: taken out of the screen so it can be tested). */
internal data class FailureOffers(val retry: Boolean, val chooseAnother: Boolean, val repair: Boolean)

/**
 * Try again needs a tool that works on one picked file, and the file; Choose another file needs the tool's tile and a
 * tool that starts from a picker; Repair is for a PDF that could not be read (not a picture, not Repair itself; Translate mostly fails over the language). Not on the
 * unlocked copy a form, editor or page still works on ([heldOnUnlocked]): the copy goes with Repair's result, and what was
 * done on it could never be saved (F959).
 */
internal fun failureOffers(failedTool: String?, hasFile: Boolean, hasCard: Boolean, heldOnUnlocked: Boolean = false): FailureOffers = FailureOffers(
    retry = failedTool in RETRYABLE_TOOLS && hasFile,
    chooseAnother = hasCard && (failedTool in RETRYABLE_TOOLS || failedTool in MULTI_FILE_TOOLS),
    repair = failedTool in RETRYABLE_TOOLS && failedTool !in IMAGE_INPUT_TOOLS && failedTool !in setOf("repair", "translate") && hasFile && !heldOnUnlocked,
)

/**
 * Whether closing the failure dialog forgets the unlocked copy of a protected PDF: not while a form, Sign PDF or the
 * Edit PDF screen is still open on it (a failed save shows the editor again), nor a page kept behind its save
 * ([pageHeld]), or the next Save would write an open copy.
 */
internal fun forgetsUnlockedCopyOnFailureDismiss(formOpen: Boolean, editorOpen: Boolean, pageHeld: Boolean = false): Boolean =
    !formOpen && !editorOpen && !pageHeld

/** True when a run of [repeated] can be offered again from [tool]'s result (PDF to Word/text and to Excel are one run). */
private fun sameRepeatTool(repeated: String?, tool: String): Boolean =
    repeated == tool || (repeated == "pdf2text" && tool == "pdf2excel")

/** The name in the "Save your changes?" question, with its ending when the provider gives one. Asks the provider: off the main thread. */
private fun editedFileName(context: Context, uri: Uri): String? =
    if (uri.scheme == "file") uri.lastPathSegment else queryDisplayName(context, uri)
