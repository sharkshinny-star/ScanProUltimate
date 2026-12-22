@file:Suppress("SpellCheckingInspection")

package com.example.scanpro.feature.document

import androidx.compose.runtime.CompositionLocalProvider
import com.example.scanpro.core.ui.EditedFile
import com.example.scanpro.core.ui.LocalEditedFile
import com.example.scanpro.core.security.moveAfterUnlock
import com.example.scanpro.core.security.LocalDeviceUnlock
import com.example.scanpro.core.designsystem.sideBarsPadding
import com.example.scanpro.feature.feedback.ScanFix
import com.example.scanpro.core.ui.PreviewedBackHandler
import androidx.compose.ui.layout.onSizeChanged
import com.example.scanpro.model.SignaturePlacement
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import com.example.scanpro.core.ui.rememberAppHaptics
import com.example.scanpro.core.ui.SignaturePadDialog
import com.example.scanpro.core.ui.CropEditorDialog
import com.example.scanpro.core.ui.launchOrExplain
import com.example.scanpro.core.text.takeWhole
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import android.graphics.Bitmap
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoFixOff
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.ui.FolderPickerDialog
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.designsystem.ConfirmDialog
import com.example.scanpro.core.designsystem.favouriteStarColour
import com.example.scanpro.core.designsystem.Eyebrow
import com.example.scanpro.core.designsystem.PasswordInputDialog
import com.example.scanpro.core.designsystem.TextInputDialog
import com.example.scanpro.core.designsystem.TopBarWithProgress
import com.example.scanpro.core.ui.ContactDraft
import com.example.scanpro.core.ui.FilterStrip
import com.example.scanpro.core.ui.copyText
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.core.ui.openNewContactForm
import com.example.scanpro.core.ui.openPdf
import com.example.scanpro.core.ui.printPdf
import com.example.scanpro.core.ui.saveToGoogleDrive
import com.example.scanpro.core.ui.shareFile
import com.example.scanpro.core.ui.shareImages
import com.example.scanpro.core.ui.shareOcrText
import com.example.scanpro.core.ui.sharePdf
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.data.UndoState
import com.example.scanpro.core.ui.UndoRedoActions
import com.example.scanpro.model.WatermarkStyle
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.intelligence.BusinessCard
import com.example.scanpro.intelligence.BusinessCardParser
import com.example.scanpro.intelligence.DocumentInsights
import com.example.scanpro.intelligence.DocumentIntelligenceEngine
import com.example.scanpro.feature.tools.convert.TranslateTargetMenu
import com.example.scanpro.feature.tools.toolFailureText
import androidx.compose.ui.platform.LocalConfiguration
import com.example.scanpro.intelligence.TranslationEngine
import com.example.scanpro.intelligence.TranslationFeature
import com.example.scanpro.navigation.isWideWindow
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.designsystem.SheetHeader
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.text.outOfSpaceMessageRes
import com.example.scanpro.core.ui.FilterPreviewMemory
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.data.newMarkup
import com.example.scanpro.imaging.PageTextSource
import com.example.scanpro.imaging.PdfTextPage
import com.example.scanpro.imaging.PdfToTextEngine
import com.example.scanpro.imaging.TextExportFormat

/** Rotation is a physical direction, so this icon must not flip in right-to-left layouts (the AutoMirrored one would). */
@Suppress("DEPRECATION")
private val RotateRightIcon: ImageVector = Icons.Filled.RotateRight

/** The tabs under the top bar, in order. */
internal enum class DocumentTab(@StringRes val labelRes: Int) {
    PAGES(R.string.doc_tab_pages),
    TEXT(R.string.doc_tab_text),
    INSIGHTS(R.string.doc_tab_insights)
}

@Composable
fun DocumentRoute(
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    /** Opens the camera to shoot the page again: document id, page id and the page's position. */
    onRetakePage: (String, String, Int) -> Unit = { _, _, _ -> },
    /** Opens the camera to add pages to the document (its id). */
    onAddPagesWithCamera: (String) -> Unit = {},
    /** Opens the camera for a new document (the "scan saved" sheet's Scan another). */
    onScanAnother: () -> Unit = {},
    /** Opens the Tools tab (audit row 24). */
    onOpenTools: (() -> Unit)? = null,
    viewModel: DocumentViewModel = hiltViewModel()
) {
    val document by viewModel.document.collectAsStateWithLifecycle()
    val duplicatePages by viewModel.duplicatePages.collectAsStateWithLifecycle()
    val missing by viewModel.missing.collectAsStateWithLifecycle()
    val otherDocuments by viewModel.otherDocuments.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()
    val scanSaved by viewModel.scanSaved.collectAsStateWithLifecycle()
    val readingText by viewModel.readingText.collectAsStateWithLifecycle()
    val savedSignatures by viewModel.savedSignatures.collectAsStateWithLifecycle()
    val undoState by viewModel.undoState.collectAsStateWithLifecycle()
    // R95 (5): a PDF rebuilt while the phone turned is handed to the screen showing now, not the one that asked.
    val hostContext = LocalContext.current
    DisposableEffect(hostContext) {
        viewModel.attachHost(hostContext)
        onDispose { viewModel.detachHost(hostContext) }
    }

    // If the open document disappears (trashed or deleted elsewhere), leave instead of stranding the
    // user on an "unavailable" screen with no way back.
    var hadDocument by remember { mutableStateOf(false) }
    LaunchedEffect(document != null, missing) {
        if (document != null) hadDocument = true else if (missing && hadDocument) onBack()
    }

    val preview by viewModel.preview.collectAsStateWithLifecycle()

    val hiddenFolders by viewModel.hiddenFolders.collectAsStateWithLifecycle()
    val deviceUnlock = LocalDeviceUnlock.current
    // Holds the detail screen's saved state while the gate below replaces it: a folder re-locking while the user was
    // away used to throw away an open dialog and its unsaved work (pen strokes, crop outline, text being edited).
    val detailState = rememberSaveableStateHolder()
    val lockedDoc = document?.takeIf { d -> FolderLock.hides(hiddenFolders, d.folderName) }
    if (lockedDoc != null) {
        // Opened from a notification, a share, search or a link while its folder is locked.
        LockedFolderGate(folder = lockedDoc.folderName, onBack = onBack, onUnlocked = { viewModel.unlockFolder(lockedDoc.folderName) })
        return
    }
    val current = document
    if (current == null) {
        // Pages are read from the database after the screen opens; only a document the library no
        // longer lists is really unavailable. Until then the screen is already laid out, with the title
        // and cover Home had, so it slides in looking ready rather than as a blank page.
        DocumentLoadingScreen(
            // Nothing of a locked folder's document shows while its pages load.
            title = preview?.takeUnless { FolderLock.hides(hiddenFolders, it.folderName) }?.title,
            coverPath = preview?.takeUnless { FolderLock.hides(hiddenFolders, it.folderName) }?.coverPath,
            coverVersion = preview?.updatedAt,
            unavailable = missing && !busy,
            onBack = onBack
        )
        return
    }

    detailState.SaveableStateProvider(current.id) {
    CompositionLocalProvider(LocalEditedFile provides EditedFile(current.title)) {
    DocumentDetailScreen(
        document = current,
        otherDocuments = otherDocuments,
        busy = busy,
        busyLabel = busyLabel,
        snackbarHostState = snackbarHostState,
        actions = DocumentActions(
            onBack = onBack,
            onRename = viewModel::rename,
            onTags = viewModel::setTags,
            // A closed locked folder takes nothing until the phone's own unlock, as in Files.
            onFolder = { folder -> moveAfterUnlock(folder, hiddenFolders, deviceUnlock, viewModel::unlockFolder) { viewModel.setFolder(folder) } },
            onToggleFavorite = viewModel::toggleFavorite,
            onPdfQuality = viewModel::setPdfQuality,
            onEstimatePdfSizes = viewModel::estimatePdfSizes,
            onSharePdfSelection = viewModel::sharePdfSelection,
            onPdfPageSize = viewModel::setPdfPageSize,
            onSearchablePdf = viewModel::setSearchablePdf,
            onPageNumbers = viewModel::setPageNumbers,
            onScanMode = viewModel::setScanMode,
            onApplyFilter = viewModel::applyFilter,
            onApplyFilterToAll = viewModel::applyFilterToAll,
            onRotate = viewModel::rotatePage,
            onCrop = viewModel::applyCrop,
            onAdjustments = viewModel::applyAdjustments,
            onResetPage = viewModel::resetPage,
            onMove = viewModel::movePage,
            onDuplicatePage = viewModel::duplicatePage,
            onExtractPage = viewModel::extractPage,
            onSplitBook = viewModel::splitBookSpread,
            onDeletePage = viewModel::deletePage,
            onSign = viewModel::stampSignature,
            onSignSaved = viewModel::stampSavedSignature,
            onDeleteSignature = viewModel::deleteSavedSignature,
            onTextAnnotation = { pageId, text -> viewModel.addTextAnnotation(pageId, text) },
            onPlaceText = viewModel::addTextAnnotation,
            onHighlight = viewModel::addHighlight,
            onRedact = viewModel::addRedaction,
            onUndoAnnotation = viewModel::undoLastAnnotation,
            onWatermark = viewModel::addWatermark,
            onLoadMarkupBase = viewModel::markupBase,
            onApplyMarkup = viewModel::applyMarkup,
            onAppendImages = viewModel::appendImages,
            onMergeWith = { viewModel.mergeWith(it) },
            onMergeAtStart = { viewModel.mergeWith(it, true) },
            onReOcr = { viewModel.reOcr() },
            onStop = viewModel::stopCurrent,
            onUpdateOcrText = viewModel::updatePageOcrText,
            onOcrScript = { script -> viewModel.reOcr(script) },
            onExportIdCopy = viewModel::exportIdCopy,
            onShareIdCopy = viewModel::shareIdCopy,
            onFindIdWords = viewModel::idSideWords,
            onExportLongImage = viewModel::exportLongImage,
            onExportPng = viewModel::exportPng,
            onDuplicateDocument = viewModel::duplicateDocument,
            onRetakePage = { pageId, position -> onRetakePage(current.id, pageId, position) },
            onAddPagesWithCamera = { onAddPagesWithCamera(current.id) },
            onScanAnother = onScanAnother,
            onExportOcrTextFile = viewModel::exportOcrTextFile,
            onExportWord = viewModel::exportWordFile,
            onExportExcel = viewModel::exportExcelFile,
            onReplaceText = viewModel::replaceText,
            onErase = viewModel::erase,
            onSplitDocument = viewModel::splitDocument,
            onExportProtectedPdf = viewModel::exportPasswordProtectedPdf,
            onExportEncryptedBackup = viewModel::exportEncryptedBackup,
            onWithFreshPdf = { onFailed, onReady -> viewModel.withFreshPdf(hostContext, onFailed, onReady) },
            onSavePdfTo = viewModel::savePdfTo,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onDismissScanSaved = viewModel::dismissScanSaved,
            onOpenTools = onOpenTools,
            onDeleteDocument = {
                // The move is queued, never dropped, so the screen can close straight away.
                viewModel.moveToTrash(); onBack()
            }
        ),
        libraryTags = viewModel.libraryTags.collectAsStateWithLifecycle().value,
        pdfSizeEstimates = viewModel.pdfSizeEstimates.collectAsStateWithLifecycle().value,
        savedSignatures = savedSignatures,
        canStop = viewModel.stoppable.collectAsStateWithLifecycle().value,
        scanSaved = scanSaved,
        scanImagesFolder = viewModel.scanSavedImagesFolder.collectAsStateWithLifecycle().value,
        readingText = readingText,
        undoState = undoState,
        folders = viewModel.saveFolders.collectAsStateWithLifecycle().value,
        duplicatePages = duplicatePages
    )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentDetailScreen(
    document: ScanDocument,
    otherDocuments: List<DocumentSummary>,
    busy: Boolean,
    busyLabel: String?,
    snackbarHostState: SnackbarHostState,
    /** Tags in use across the library, offered as chips in the Tags sheet (R35). */
    libraryTags: List<String> = emptyList(),
    /** Share PDF card (R28): estimates for a page choice, how to ask for them, and the share itself. */
    pdfSizeEstimates: Pair<Set<String>, Map<PdfQuality, Long>>? = null,
    savedSignatures: List<java.io.File> = emptyList(),
    duplicatePages: List<List<Int>> = emptyList(),
    /** False while the running work cannot be stopped (a scan being saved): the banner shows without Stop. */
    canStop: Boolean = true,
    /** True right after this document was scanned: offer share, save and rename straight away. */
    scanSaved: Boolean = false,
    /** The device folder this just-saved scan also went to as pictures (blank: no name); null when it is a PDF only. */
    scanImagesFolder: String? = null,
    /** The text of this just-saved scan is still being read in the background. */
    readingText: Boolean = false,
    undoState: UndoState = UndoState(),
    /** Folders the document can be moved into from the "Scan saved" sheet (closed locked folders left out). */
    folders: List<String> = emptyList(),
    actions: DocumentActions
) {
    val onBack = actions.onBack
    val onRename = actions.onRename
    val onTags = actions.onTags
    val onFolder = actions.onFolder
    val onToggleFavorite = actions.onToggleFavorite
    val onPdfQuality = actions.onPdfQuality
    val onEstimatePdfSizes = actions.onEstimatePdfSizes
    val onSharePdfSelection = actions.onSharePdfSelection
    val onPdfPageSize = actions.onPdfPageSize
    val onSearchablePdf = actions.onSearchablePdf
    val onPageNumbers = actions.onPageNumbers
    val onScanMode = actions.onScanMode
    val onApplyFilter = actions.onApplyFilter
    val onApplyFilterToAll = actions.onApplyFilterToAll
    val onRotate = actions.onRotate
    val onCrop = actions.onCrop
    val onAdjustments = actions.onAdjustments
    val onResetPage = actions.onResetPage
    val onMove = actions.onMove
    val onDuplicatePage = actions.onDuplicatePage
    val onExtractPage = actions.onExtractPage
    val onSplitBook = actions.onSplitBook
    val haptics = rememberAppHaptics()
    val onDeletePage = actions.onDeletePage
    val onExportPng = actions.onExportPng
    val onDuplicateDocument = actions.onDuplicateDocument
    val onRetakePage = actions.onRetakePage
    val onAddPagesWithCamera = actions.onAddPagesWithCamera
    val onScanAnother = actions.onScanAnother
    val onSign = actions.onSign
    val onSignSaved = actions.onSignSaved
    val onDeleteSignature = actions.onDeleteSignature
    val onTextAnnotation = actions.onTextAnnotation
    val onPlaceText = actions.onPlaceText ?: { pageId, text, _ -> onTextAnnotation(pageId, text) }
    val onHighlight = actions.onHighlight
    val onRedact = actions.onRedact
    val onUndoAnnotation = actions.onUndoAnnotation
    val onWatermark = actions.onWatermark
    val onLoadMarkupBase = actions.onLoadMarkupBase
    val onApplyMarkup = actions.onApplyMarkup
    val onAppendImages = actions.onAppendImages
    val onMergeWith = actions.onMergeWith
    val onMergeAtStart = actions.onMergeAtStart
    val onReOcr = actions.onReOcr
    val onStop = actions.onStop
    val onUpdateOcrText = actions.onUpdateOcrText
    val onOcrScript = actions.onOcrScript
    val onExportIdCopy = actions.onExportIdCopy
    val onShareIdCopy = actions.onShareIdCopy
    val onFindIdWords = actions.onFindIdWords
    val onExportLongImage = actions.onExportLongImage
    val onExportOcrTextFile = actions.onExportOcrTextFile
    val onExportWord = actions.onExportWord
    val exportExcelDirect = actions.onExportExcel
    val onReplaceText = actions.onReplaceText
    val onErase = actions.onErase
    val onSplitDocument = actions.onSplitDocument
    val onExportProtectedPdf = actions.onExportProtectedPdf
    val onExportEncryptedBackup = actions.onExportEncryptedBackup
    val onWithFreshPdf = actions.onWithFreshPdf
    val onSavePdfTo = actions.onSavePdfTo
    val onUndo = actions.onUndo
    val onRedo = actions.onRedo
    val onDismissScanSaved = actions.onDismissScanSaved
    val onOpenTools = actions.onOpenTools
    val onDeleteDocument = actions.onDeleteDocument
    val context = LocalContext.current
    val resources = LocalResources.current
    val pages = remember(document.pages) { document.pages.sortedBy { it.position } }
    // The selected page and which dialogs and sheets are open (C3): see DocumentScreenState.
    val ui = rememberDocumentScreenState(document.id) { pages.firstOrNull()?.id }
    val dialogs = ui.dialogs
    // S18/D4: the ID copy preview (layout, hide numbers, watermark) before sharing.
    var idPreviewOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val currentPage = pages.firstOrNull { it.id == ui.selectedPageId } ?: pages.firstOrNull()
    val currentIndex = pages.indexOfFirst { it.id == currentPage?.id }.coerceAtLeast(0)
    // Joined once per page set: the document's text is built from every page on each read, which ran several times a
    // redraw on the main thread and was compared whole as a key (F293).
    val ocrText = remember(document.pages) { document.ocrText }
    val hasText = ocrText.isNotBlank()
    // ~40 regex passes over the whole OCR text; off the main thread so long documents don't jank.
    val insights: DocumentInsights by produceState(initialValue = remember { DocumentIntelligenceEngine.analyze("") }, ocrText) {
        value = withContext(Dispatchers.Default) { DocumentIntelligenceEngine.analyze(ocrText) }
    }
    // Only read as a business card when the text has contact details; parsing runs off the main thread.
    val businessCard: BusinessCard? by produceState<BusinessCard?>(initialValue = null, ocrText) {
        value = withContext(Dispatchers.Default) {
            BusinessCardParser.parse(ocrText).takeIf { it.isUseful }
        }
    }
    // Offered as a business card ("Add to contacts") only when the scan is one: shaped like a card, short, with two ways
    // to reach someone (BusinessCardParser.isCardScan). The first page's size is read from its file header only.
    val firstPageImage = document.pages.firstOrNull()?.imagePath
    val cardScan: BusinessCard? by produceState<BusinessCard?>(initialValue = null, businessCard, firstPageImage, document.pages.size, document.scanMode) {
        val card = businessCard
        value = if (card == null) null else withContext(Dispatchers.IO) {
            val aspect = firstPageImage?.let { path ->
                runCatching {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(path, bounds)
                    BusinessCardParser.aspectOf(bounds.outWidth, bounds.outHeight)
                }.getOrNull()
            }
            card.takeIf { BusinessCardParser.isCardScan(it, ocrText, document.pages.size, aspect, document.scanMode) }
        }
    }
    val addContact: (BusinessCard) -> Unit = { card ->
        openNewContactForm(
            context,
            ContactDraft(
                name = card.name,
                company = card.company,
                jobTitle = card.jobTitle,
                phones = card.phones,
                emails = card.emails,
                website = card.website,
                address = card.address
            )
        )
    }
    var assistantQuestion by rememberSaveable(document.id) { mutableStateOf("") }
    var assistantAnswer by rememberSaveable(document.id) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // Date reminders (W8-D): read when the menu opens, so a reminder set a moment ago on the sheet shows up.
    val reminders = remember(context) { com.example.scanpro.work.DateReminders(context) }
    var hasReminder by remember(document.id) { mutableStateOf(false) }
    LaunchedEffect(document.id, dialogs.menuOpen) { if (dialogs.menuOpen) hasReminder = runCatching { reminders.hasReminder(document.id) }.getOrDefault(false) }
    val detailScope = rememberCoroutineScope()
    // W8-C: a table on a page is shown as a grid before the Excel export; with none, the export runs as it always did.
    // A plain remember: the grids are not worth saving, and after a turn of the phone the question is simply asked again.
    var tablePreview by remember(document.id) { mutableStateOf<List<PageTable>?>(null) }
    val onExportExcel: () -> Unit = {
        scope.launch {
            val found = withContext(Dispatchers.Default) { pageTables(pages) }
            if (found.isEmpty()) exportExcelDirect() else tablePreview = found
        }
    }
    var translationTarget by rememberSaveable(document.id) { mutableStateOf("en") }
    // Plain remember: a whole translated document in saved state can exceed the Binder limit and crash.
    var translationResult by remember(document.id) { mutableStateOf("") }
    var translating by remember { mutableStateOf(false) }
    // Set while the on-demand translation module is being fetched from Google Play.
    var translationProgress by remember { mutableStateOf<TranslationFeature.Progress?>(null) }

    // A scan made in Text mode was taken for its words: it opens on the Text tab, where the copied text can be checked
    // (Lens, ACE Scanner and OKEN show the recognised text straight after such a scan).
    var tab by rememberSaveable(document.id) {
        mutableIntStateOf(if (document.scanMode == ScanMode.TEXT) DocumentTab.TEXT.ordinal else DocumentTab.PAGES.ordinal)
    }
    // Back from another tab goes to the one the document opened on, then out of the document; the bar's arrow too.
    val firstTab = if (document.scanMode == ScanMode.TEXT) DocumentTab.TEXT.ordinal else DocumentTab.PAGES.ordinal
    val stepBack = { if (tab != firstTab) tab = firstTab else onBack() }
    PreviewedBackHandler(enabled = tab != firstTab) { stepBack() }
    // The translate controls unfold under the Text tab's chips only when asked for.
    var translateOpen by rememberSaveable(document.id) { mutableStateOf(false) }
    // Saved (a drawn one through a small file in the cache): turning the phone during placement lost it (F293).
    val signatureScratch = remember(context) { context.cacheDir }
    val signatureSaver = remember(signatureScratch) { pendingSignatureSaver(signatureScratch) }
    var pendingSignature by rememberSaveable(stateSaver = signatureSaver) { mutableStateOf<PendingSignature?>(null) }

    val appendLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(com.example.scanpro.model.MAX_IMPORT_IMAGES)) { uris ->
        if (uris.isNotEmpty()) onAppendImages(uris)
    }
    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        // Rebuilt if an edit made it stale, then copied, all in the view model: this screen may be gone by then.
        if (uri != null) onSavePdfTo(uri)
    }

    /** Google Drive's own "Save to Drive" screen; without Drive, the system picker, which lists other cloud apps too. */
    val saveToDrive: (String) -> Unit = { title ->
        onWithFreshPdf({}) { fresh, host ->
            if (!saveToGoogleDrive(host, fresh.pdfPath, "application/pdf", "$title.pdf")) {
                Toast.makeText(host, host.getString(R.string.doc_drive_not_installed), Toast.LENGTH_SHORT).show()
                // The picker belongs to this screen; after a turn of the phone it is gone, so only offer it here.
                if (host === context) savePdfLauncher.launchOrExplain(context, "${fileSafeName(title)}.pdf")
            }
        }
    }
    val sharePdfNow: () -> Unit = { onWithFreshPdf({}) { fresh, host -> sharePdf(host, fresh) } }

    val wordScope = rememberCoroutineScope()
    var savedFolderOpen by rememberSaveable(document.id) { mutableStateOf(false) }
    if (scanSaved) {
        ScanSavedSheet(
            document = document,
            busy = busy,
            onRename = onRename,
            onSharePdf = { title -> onWithFreshPdf({}) { fresh, host -> sharePdf(host, fresh.copy(title = title)) } },
            // The name typed in the sheet: the rename may not have reached [document] yet.
            onShareJpg = { title -> shareImages(context, document, title) },
            onShareWord = { title ->
                wordScope.launch {
                    // Caught here: an error escaping this screen's own scope (a full phone, say) closed the app.
                    val file = try { withContext(Dispatchers.IO) {
                        val pagesText = document.pages.sortedBy { it.position }.map {
                            PdfTextPage(it.ocrText, if (it.ocrText.isBlank()) PageTextSource.NONE else PageTextSource.OCR)
                        }
                        java.io.File(java.io.File(context.cacheDir, "exports").apply { mkdirs() }, "${fileSafeName(title)}.docx").also {
                            PdfToTextEngine.write(title, pagesText, TextExportFormat.WORD, it)
                        }
                    } } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        val message = outOfSpaceMessageRes(error) ?: R.string.common_something_went_wrong
                        Toast.makeText(context, resources.getString(message), Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    shareFile(context, file.absolutePath, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", title)
                }
            },
            onSaveToDevice = { title -> savePdfLauncher.launchOrExplain(context, "${fileSafeName(title)}.pdf") },
            onSaveToDrive = saveToDrive,
            onPrint = { title -> onWithFreshPdf({}) { fresh, host -> printPdf(host, fresh.copy(title = title)) } },
            onDismiss = onDismissScanSaved,
            highlight = scanHighlight(insights, cardScan, ocrText),
            onAddContact = { cardScan?.let(addContact) },
            onCopy = { copyText(context, it) },
            onAddPages = onAddPagesWithCamera,
            onScanAnother = onScanAnother,
            readingText = readingText,
            onChooseFolder = { savedFolderOpen = true },
            savedAsImages = scanImagesFolder != null,
            imagesFolder = scanImagesFolder.orEmpty(),
            // The page under the sheet is the one signed; without a page there is nothing to sign.
            onSign = if (currentPage != null) ({ dialogs.signatureOpen = true }) else null,
            onFix = currentPage?.let { page ->
                { fix ->
                    when (fix) {
                        ScanFix.RETAKE -> onRetakePage(page.id, currentIndex)
                        ScanFix.CROP -> dialogs.cropOpen = true
                        ScanFix.CLEAN_UP -> dialogs.adjustmentsOpen = true
                        // The filters are on the document's own page, which the closed sheet shows.
                        ScanFix.FILTER -> Unit
                    }
                }
            }
        )
        // Over the sheet, which stays: the same picker the scan review uses before saving.
        if (savedFolderOpen) {
            FolderPickerDialog(
                title = stringResource(R.string.doc_move_to_folder),
                confirmLabel = stringResource(R.string.common_done),
                folders = folders,
                initial = document.folderName,
                onDismiss = { savedFolderOpen = false },
                onConfirm = { chosen -> savedFolderOpen = false; if (chosen.trim() != document.folderName) onFolder(chosen.trim()) }
            )
        }
    }

    // When the selected page disappears (deleted, or split into two new pages), stay at the same
    // position instead of jumping back to page 1.
    var lastSelectedIndex by rememberSaveable(document.id) { mutableIntStateOf(0) }
    // Record only while the selected page still exists: when it disappears, currentPage briefly falls
    // back to page 1 and would otherwise overwrite the position we want to return to.
    LaunchedEffect(currentIndex, ui.selectedPageId) {
        if (pages.any { it.id == ui.selectedPageId }) lastSelectedIndex = currentIndex
    }
    LaunchedEffect(pages.map { it.id }) {
        if (pages.none { it.id == ui.selectedPageId }) {
            ui.selectedPageId = pages.getOrNull(lastSelectedIndex.coerceAtMost(pages.lastIndex))?.id
        }
    }

    val wide = isWideWindow()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // The bottom and side system bars (and a cutout on its side) are kept clear (2026-11-18): with no insets the
        // snackbar sat behind the navigation bar and, in landscape, the right-hand column of pages under a side bar.
        // The top bar pads for the status bar itself.
        contentWindowInsets = WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
        topBar = {
            TopBarWithProgress(busy, onStop = onStop, canStop = canStop) {
                Column(Modifier.sideBarsPadding()) {
                    DocumentTopBar(
                        title = document.title,
                        status = if (busy) busyLabel else null,
                        onBack = stepBack,
                        documentId = document.id,
                        onTitleClick = if (busy) null else ({ dialogs.renameOpen = true })
                    ) {
                        // S16: Undo and Redo sit in the bar while either is possible (page edits made in this session:
                        // filters, crop, clean-up, mark-up, text, order); they were hidden in the overflow menu.
                        UndoRedoActions(
                            canUndo = undoState.canUndo,
                            canRedo = undoState.canRedo,
                            onUndo = onUndo,
                            onRedo = onRedo,
                            enabled = !busy,
                            hideWhenIdle = true
                        )
                        val favoriteState = stringResource(if (document.isFavorite) R.string.a11y_favorite_on else R.string.a11y_favorite_off)
                        IconButton(onClick = onToggleFavorite, enabled = !busy, modifier = Modifier.semantics { stateDescription = favoriteState }) {
                            Icon(
                                if (document.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(R.string.doc_favorite),
                                tint = if (document.isFavorite) favouriteStarColour() else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // On a phone Share is in the bottom bar (U6, F396); a wide window keeps it up here.
                        if (wide) {
                            IconButton(onClick = { dialogs.exportOpen = true }, enabled = !busy) {
                                Icon(Icons.Default.IosShare, contentDescription = stringResource(R.string.doc_export))
                            }
                        }
                        Box {
                            IconButton(onClick = { dialogs.menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.doc_more_options)) }
                            DropdownMenu(expanded = dialogs.menuOpen, onDismissRequest = { dialogs.menuOpen = false }) {
                                MenuItem(stringResource(R.string.common_rename), Icons.Default.Edit, !busy) { dialogs.menuOpen = false; dialogs.renameOpen = true }
                                MenuItem(stringResource(R.string.doc_tags), Icons.Default.Tag, !busy) { dialogs.menuOpen = false; dialogs.tagsOpen = true }
                                MenuItem(stringResource(R.string.doc_move_to_folder), Icons.Default.Folder, !busy) { dialogs.menuOpen = false; dialogs.folderOpen = true }
                                MenuItem(stringResource(R.string.doc_details), Icons.Default.Info) { dialogs.menuOpen = false; dialogs.detailsOpen = true }
                                MenuItem(stringResource(R.string.doc_tab_pdf_settings), Icons.Default.PictureAsPdf) { dialogs.menuOpen = false; dialogs.pdfSettingsOpen = true }
                                HorizontalDivider()
                                MenuItem(stringResource(R.string.doc_open_pdf), Icons.AutoMirrored.Filled.OpenInNew, !busy) { dialogs.menuOpen = false; onWithFreshPdf({}) { fresh, host -> openPdf(host, fresh) } }
                                MenuItem(stringResource(R.string.doc_share_png), Icons.Default.Image, !busy) { dialogs.menuOpen = false; onExportPng() }
                                MenuItem(stringResource(R.string.doc_duplicate_doc), Icons.Default.FileCopy, !busy) { dialogs.menuOpen = false; onDuplicateDocument() }
                                // Split and Merge are out of the page column (U31); the same conditions as before.
                                MenuItem(stringResource(R.string.doc_split), Icons.AutoMirrored.Filled.CallSplit, !busy && document.pageCount > 1) { dialogs.menuOpen = false; dialogs.splitAllOpen = true }
                                MenuItem(stringResource(R.string.doc_merge), Icons.Default.Merge, !busy && otherDocuments.isNotEmpty()) { dialogs.menuOpen = false; dialogs.mergeOpen = true }
                                // A wide window has no bottom bar, so More tools (audit row 24) lives here.
                                if (wide && onOpenTools != null) {
                                    MenuItem(stringResource(R.string.doc_more_tools), Icons.Default.Apps) { dialogs.menuOpen = false; onOpenTools() }
                                }
                                // A reminder set from the Scan saved sheet (W8-D) can be cancelled here.
                                if (hasReminder) {
                                    MenuItem(stringResource(R.string.r4_remind_cancel_menu), Icons.Default.NotificationsOff) {
                                        dialogs.menuOpen = false
                                        reminders.cancelAll(document.id)
                                        hasReminder = false
                                    }
                                }
                                HorizontalDivider()
                                MenuItem(stringResource(R.string.doc_move_to_recycle_bin), Icons.Default.Delete, !busy) { dialogs.menuOpen = false; dialogs.deleteDocumentOpen = true }
                            }
                        }
                    }
                    DocumentTabs(selected = tab, onSelect = { tab = it })
                }
            }
        },
        // U6 (F396): the actions people take most, within reach of a thumb on a phone.
        bottomBar = {
            if (!wide) {
                DocumentActionBar(
                    enabled = !busy,
                    canEditPage = currentPage != null,
                    onShare = { dialogs.exportOpen = true },
                    onEditPage = { currentPage?.let { ui.openPageOptions(it.id) } },
                    onAddWithCamera = onAddPagesWithCamera,
                    onAddPhotos = { appendLauncher.launchOrExplain(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onMoreTools = onOpenTools
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                // So the tabs' imePadding below does not count the navigation bar a second time.
                .consumeWindowInsets(padding)
        ) {
            when (DocumentTab.entries[tab]) {
                DocumentTab.PAGES -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    // The large page takes what the header, the move row and the strip leave (U31); fixed, so the
                    // image never decides the height.
                    // The other parts report their heights; until they have, an estimate is used.
                    val otherHeights = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
                    val density = LocalDensity.current
                    @Composable
                    fun Measured(key: String, content: @Composable () -> Unit) {
                        Box(Modifier.onSizeChanged { if (otherHeights[key] != it.height) otherHeights[key] = it.height }) { content() }
                    }
                    // Only the parts this document shows count (a height stays remembered while its part is scrolled away,
                    // so the page does not change size under a scrolling finger).
                    val shownParts = buildList {
                        add("details"); add("markup")
                        if (duplicatePages.isNotEmpty()) add("duplicates")
                        if (currentPage != null && pages.size > 1) add("strip")
                        if (wide) add("organise")
                    }
                    val pageHeight = if (shownParts.any { it !in otherHeights }) largePageHeight(maxHeight, density.fontScale)
                    else with(density) {
                        // 4 dp above the list, 4 dp between its parts, and 8 dp kept free above the bottom bar.
                        largePageHeightMeasured(maxHeight, shownParts.sumOf { otherHeights[it] ?: 0 }.toDp(), (4 + 4 * shownParts.size + 8).dp, density.fontScale)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Where the document lives and what it is (U31); the title is the top bar's, tapped to rename.
                        item(key = "details", contentType = "details") {
Measured("details") {
                            DocumentDetailsHeader(
                                document = document,
                                enabled = !busy,
                                onFolder = { dialogs.folderOpen = true },
                                onTags = { dialogs.tagsOpen = true }
                            )
                        }
                        }
                        if (duplicatePages.isNotEmpty()) {
                            item(key = "duplicates", contentType = "duplicates") {
Measured("duplicates") {
                                DuplicatePagesBanner(duplicatePages)
                            }
                        }
                        }
                        // The first page opens large, as in the scan review; the chips act on it and the strip picks another.
                        if (currentPage != null) {
                            item(key = "large-page", contentType = "large-page") {
                                LargePageCard(
                                    page = currentPage,
                                    index = currentIndex,
                                    count = pages.size,
                                    enabled = !busy,
                                    height = pageHeight,
                                    onOpen = { ui.openPreview(currentPage.id) },
                                    onOptions = { ui.openPageOptions(currentPage.id) },
                                    // The card's thumbnail is the first page: only that one travels from and to Files.
                                    sharedDocumentId = document.id.takeIf { currentIndex == 0 }
                                )
                            }
                        }
                        item(key = "markup", contentType = "markup") {
Measured("markup") {
                            // S19: two labelled rows. "This page" holds what acts on the page shown; "All pages" what acts on the
                            // whole document, so a watermark is not mistaken for a one-page tool.
                            val canMark = !busy && currentPage != null
                            // The page tools are wider than a phone: the end fades while there are more to the right, so Pen,
                            // Redact or Text off screen read as "scroll for more" rather than missing (E20).
                            val chipRow = rememberLazyListState()
                            val moreToTheEnd = chipRow.canScrollForward
                            // At large text a second row would push the page strip under the bottom bar, so the two groups share
                            // one scrolling row, each still behind its own label.
                            val twoRows = LocalDensity.current.fontScale <= 1.15f
                            val thisPage: LazyListScope.() -> Unit = {
                                item { SubHeaderSmall(stringResource(R.string.doc_this_page)) }
                                item { ActionChip(Icons.Default.Crop, stringResource(R.string.doc_crop), canMark) { dialogs.cropOpen = true } }
                                item { ActionChip(Icons.Default.Tune, stringResource(R.string.doc_clean_up), canMark) { dialogs.adjustmentsOpen = true } }
                                item { ActionChip(RotateRightIcon, stringResource(R.string.doc_rotate), canMark) { currentPage?.let { onRotate(it.id) } } }
                                item { ActionChip(Icons.Default.Gesture, stringResource(R.string.doc_pen), canMark) { dialogs.penOpen = true } }
                                item { ActionChip(Icons.Default.Draw, stringResource(R.string.doc_sign), canMark) { dialogs.signatureOpen = true } }
                                item { ActionChip(Icons.Default.TextFields, stringResource(R.string.doc_text), canMark) { dialogs.annotationTextOpen = true } }
                                // Highlight and Redact open the mark-up editor with the new band selected, so it is moved onto
                                // the right words before it is added; they used to drop a fixed bar across the middle (E05).
                                item { ActionChip(Icons.Default.Highlight, stringResource(R.string.doc_highlight), canMark) { if (currentPage != null) dialogs.openNewMarkup(AnnotationType.HIGHLIGHT) } }
                                item { ActionChip(Icons.Default.VisibilityOff, stringResource(R.string.doc_redact), canMark) { if (currentPage != null) dialogs.openNewMarkup(AnnotationType.REDACT) } }
                            }
                            val allPages: LazyListScope.() -> Unit = {
                                item { SubHeaderSmall(stringResource(R.string.doc_all_pages)) }
                                item { ActionChip(Icons.AutoMirrored.Filled.BrandingWatermark, stringResource(R.string.doc_watermark), canMark) { dialogs.watermarkOpen = true } }
                                item {
                                    FilterChip(
                                        selected = document.pageNumbers,
                                        enabled = !busy,
                                        onClick = { onPageNumbers(!document.pageNumbers) },
                                        label = { Text(stringResource(R.string.doc_page_numbers)) }
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                LazyRow(
                                    state = chipRow,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .testTag(DOC_MARKUP_ROW_TAG)
                                        .semantics { this[FadesEnd] = moreToTheEnd }
                                        .endFade(moreToTheEnd),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    thisPage()
                                    if (!twoRows) allPages()
                                }
                                if (twoRows) {
                                    LazyRow(Modifier.testTag(DOC_ALL_PAGES_ROW_TAG), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { allPages() }
                                }
                            }
                        }
                        }
                        if (currentPage != null && pages.size > 1) {
                            item(key = "strip", contentType = "strip") {
Measured("strip") {
                                PageStrip(
                                    pages = pages,
                                    currentIndex = currentIndex,
                                    enabled = !busy,
                                    onSelect = { ui.selectedPageId = it.id },
                                    onOptions = { ui.openPageOptions(it.id) },
                                    onMove = { moved, delta -> onMove(moved.id, delta) },
                                    addPage = {
                                        AddPageCell(!busy, onAddPagesWithCamera) {
                                            appendLauncher.launchOrExplain(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        }
                                    }
                                )
                            }
                        }
                        }
                        // A wide window has no bottom bar, so Add page sits here; Split and Merge are in the menu (U31).
                        if (wide) {
                            item(key = "organise", contentType = "organise") {
Measured("organise") {
                                Row(Modifier.padding(top = 4.dp)) {
                                // Add page offers the camera first, as Genius Scan, ACE and CamScanner do, and photos second.
                                var addChoice by remember { mutableStateOf(false) }
                                val pickPhotos = { appendLauncher.launchOrExplain(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                Box {
                                    FilledTonalButton(
                                        onClick = { if (onAddPagesWithCamera != null) addChoice = true else pickPhotos() },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.doc_add_page))
                                    }
                                    DropdownMenu(expanded = addChoice, onDismissRequest = { addChoice = false }) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.doc_add_page_camera)) },
                                            leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                                            onClick = { addChoice = false; onAddPagesWithCamera?.invoke() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.doc_add_page_photos)) },
                                            leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                            onClick = { addChoice = false; pickPhotos() }
                                        )
                                    }
                                }
                                }
                            }
                        }
                        }
                    }
                }

                // A lazy list: a Column laid out every page's text at once, which made a long document's Text tab
                // (where text-mode scans open) slow to show and to scroll.
                DocumentTab.TEXT -> LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)
                ) {
                  item(key = "text-tools", contentType = "text-tools") { Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionChip(Icons.Default.ContentCopy, stringResource(R.string.doc_copy), hasText) { copyText(context, document.ocrText) }
                        ReadAloudChip(document.ocrText, hasText)
                        var exportMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            ActionChip(Icons.Default.IosShare, stringResource(R.string.doc_export_txt), true, trailing = Icons.Default.ArrowDropDown) { exportMenuOpen = true }
                            DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                                val canExport = !busy && hasText
                                MenuItem(stringResource(R.string.doc_txt_file), Icons.Default.TextFields, canExport) { exportMenuOpen = false; onExportOcrTextFile() }
                                MenuItem(stringResource(R.string.doc_word_file), Icons.Default.Description, canExport) { exportMenuOpen = false; onExportWord() }
                                MenuItem(stringResource(R.string.doc_excel_file), Icons.Default.TableChart, canExport) { exportMenuOpen = false; onExportExcel() }
                                MenuItem(stringResource(R.string.doc_share_text), Icons.Default.Share) { exportMenuOpen = false; shareOcrText(context, document) }
                            }
                        }
                        FilterChip(
                            selected = translateOpen,
                            onClick = { translateOpen = !translateOpen },
                            label = { Text(stringResource(R.string.doc_translate)) },
                            leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
                        )
                        // The script the pages were read in; the menu switches script (reading again) or re-runs OCR.
                        var scriptMenuOpen by remember { mutableStateOf(false) }
                        val scriptLabel = stringResource(document.ocrScript.labelRes)
                        val scriptDescription = stringResource(R.string.doc_ocr_script_current, scriptLabel)
                        Box {
                            FilterChip(
                                selected = true,
                                onClick = { scriptMenuOpen = true },
                                label = { Text(scriptLabel) },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.semantics { contentDescription = scriptDescription }
                            )
                            DropdownMenu(expanded = scriptMenuOpen, onDismissRequest = { scriptMenuOpen = false }) {
                                Text(
                                    stringResource(R.string.doc_ocr_script),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                                OcrScript.entries.forEach { script ->
                                    val isSelected = document.ocrScript == script
                                    DropdownMenuItem(
                                        text = { Text(stringResource(script.labelRes), fontWeight = if (isSelected) FontWeight.SemiBold else null) },
                                        // Reading again in another script replaces corrections, so it asks first.
                                        onClick = {
                                            scriptMenuOpen = false
                                            if (pages.any { it.ocrEdited } && !isSelected) dialogs.reOcrConfirm = { onOcrScript(script) } else onOcrScript(script)
                                        },
                                        enabled = !busy,
                                        trailingIcon = { if (isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp)) },
                                        modifier = Modifier.background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else Color.Transparent).semantics { selected = isSelected }
                                    )
                                }
                                // The scripts ML Kit has no model for, said here so nobody reads a Tamil page as Latin.
                                Text(
                                    stringResource(R.string.settings_ocr_scripts_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.widthIn(max = 260.dp).padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                                HorizontalDivider()
                                MenuItem(stringResource(R.string.doc_rerun_ocr), Icons.Default.Replay, !busy) {
                                    scriptMenuOpen = false
                                    if (pages.any { it.ocrEdited }) dialogs.reOcrConfirm = { onReOcr() } else onReOcr()
                                }
                            }
                        }
                    }
                    if (translateOpen) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            val targetLabel = TranslationEngine.labelFor(translationTarget, LocalConfiguration.current.locales[0])
                            TranslateTargetMenu(selectedTag = translationTarget, onSelect = { translationTarget = it })
                            val startTranslation = {
                                detailScope.launch {
                                    translating = true
                                    translationResult = try {
                                        val translator = TranslationFeature.translator(context) { translationProgress = it }
                                        translationProgress = null
                                        translator.translate(document.ocrText, translationTarget)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        // A failure is a message, not a "translation" the user could copy or share.
                                        // The specific cause (no text, unknown language, no space, offline...), not one generic line.
                                        Toast.makeText(context, toolFailureText(error, resources.getString(R.string.doc_translation_failed)), Toast.LENGTH_LONG).show()
                                        ""
                                    } finally {
                                        translating = false
                                        translationProgress = null
                                    }
                                }
                                Unit
                            }
                            // The first translation into a language downloads its language pack over whatever connection
                            // the phone is on (F215): asked once for each language, so mobile data is never used unasked.
                            val downloadPrefs = remember { TranslationDownloadPrefs(context) }
                            var askDownloadFor by remember { mutableStateOf<String?>(null) }
                            askDownloadFor?.let { tag ->
                                AlertDialog(
                                    onDismissRequest = { askDownloadFor = null },
                                    title = { Text(stringResource(R.string.doc_translate_download_title)) },
                                    text = { Text(stringResource(R.string.doc_translate_download_body, targetLabel)) },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            downloadPrefs.approve(tag)
                                            askDownloadFor = null
                                            startTranslation()
                                        }) { Text(stringResource(R.string.doc_translate_download_confirm)) }
                                    },
                                    dismissButton = { TextButton(onClick = { askDownloadFor = null }) { Text(stringResource(R.string.common_cancel)) } }
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (downloadPrefs.isApproved(translationTarget)) startTranslation() else askDownloadFor = translationTarget
                                },
                                enabled = hasText && !translating
                            ) {
                                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    when (val progress = translationProgress) {
                                        is TranslationFeature.Progress.Preparing -> stringResource(R.string.doc_preparing_translation)
                                        is TranslationFeature.Progress.Downloading -> stringResource(R.string.doc_downloading_translation, progress.percent)
                                        is TranslationFeature.Progress.Installing -> stringResource(R.string.doc_installing_translation)
                                        null -> if (translating) stringResource(R.string.doc_translating) else stringResource(R.string.doc_translate)
                                    }
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.doc_translate_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (translationResult.isNotBlank()) {
                            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                SelectionContainer { Text(translationResult, modifier = Modifier.padding(12.dp)) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                  } }
                    // The whole document, page by page. Tapping a page's text (or its pencil) opens the editor
                    // for that page; the saved text is what search indexes.
                    items(pages.size, key = { pages[it].id }, contentType = { "page-text" }) { index ->
                      val page = pages[index]
                      val editLabel = stringResource(R.string.doc_edit_recognized_text)
                      Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MonoHeader(stringResource(R.string.doc_page_n, index + 1), modifier = Modifier.weight(1f))
                            IconButton(onClick = { ui.openOcrEdit(page.id) }, enabled = !busy) {
                                Icon(Icons.Default.Edit, contentDescription = editLabel, modifier = Modifier.size(20.dp))
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(enabled = !busy, role = Role.Button, onClickLabel = editLabel) { ui.openOcrEdit(page.id) }
                        ) {
                            val blank = page.ocrText.isBlank()
                            Text(
                                if (blank) stringResource(R.string.doc_no_text_recognized) else page.ocrText,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = if (blank) null else FontFamily.Monospace,
                                lineHeight = 20.sp,
                                color = if (blank) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                      }
                    }
                    item(key = "text-hint", contentType = "text-hint") {
                    Text(
                        stringResource(R.string.doc_text_editable_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                }

                DocumentTab.INSIGHTS -> Column(
                    Modifier
                        .fillMaxSize()
                        // The Ask field: the keyboard used to cover it and its answer.
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!hasText) {
                        InsightCard(stringResource(R.string.doc_detected_as)) {
                            Text(stringResource(R.string.doc_insights_no_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        InsightCard(stringResource(R.string.doc_detected_as)) {
                            Text(stringResource(insights.kind.labelRes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }
                        val card = businessCard
                        // Name, role, company and address are a card's reading of the text: only for a card scan.
                        val isCard = card != null && cardScan === card
                        val facts = buildList {
                            insights.amounts.forEach { add(R.string.doc_fact_label_amount to it) }
                            insights.dates.forEach { add(R.string.doc_fact_label_date to it) }
                            insights.references.forEach { add(R.string.doc_fact_label_reference to it) }
                            if (card != null) {
                                if (isCard) card.name?.let { add(R.string.doc_fact_label_name to it) }
                                if (isCard) card.jobTitle?.let { add(R.string.doc_fact_label_role to it) }
                                if (isCard) card.company?.let { add(R.string.doc_fact_label_company to it) }
                                card.phones.forEach { add(R.string.doc_fact_label_phone to it) }
                                card.emails.forEach { add(R.string.doc_fact_label_email to it) }
                                card.website?.let { add(R.string.doc_fact_label_website to it) }
                                if (isCard) card.address?.let { add(R.string.doc_fact_label_address to it) }
                            }
                        }
                        if (facts.isNotEmpty()) {
                            InsightCard(stringResource(R.string.doc_found_in_text)) {
                                facts.forEach { (labelRes, value) -> FactRow(stringResource(labelRes), value) }
                                if (card != null && isCard) {
                                    FilledTonalButton(onClick = { addContact(card) }, modifier = Modifier.padding(top = 6.dp)) {
                                        Text(stringResource(R.string.doc_add_to_contacts))
                                    }
                                }
                            }
                        }
                        InsightCard(stringResource(R.string.doc_summary)) {
                            SelectionContainer { Text(insights.summary, style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp) }
                        }
                        if (insights.actionItems.isNotEmpty()) {
                            InsightCard(stringResource(R.string.doc_potential_action_items)) {
                                insights.actionItems.forEach { item ->
                                    Text(stringResource(R.string.doc_bullet_item, item), style = MaterialTheme.typography.bodySmall, lineHeight = 19.sp, modifier = Modifier.padding(vertical = 2.dp))
                                }
                            }
                        }
                    }
                    InsightCard(stringResource(R.string.doc_ask_about_scan)) {
                        var asking by remember { mutableStateOf(false) }
                        val ask: (String) -> Unit = { query ->
                            val text = document.ocrText
                            if (query.isNotBlank() && text.isNotBlank()) {
                                asking = true
                                assistantQuestion = query
                                scope.launch {
                                    // Always cleared: an error while answering left the card saying it was still asking (F293).
                                    try {
                                        assistantAnswer = runCatching {
                                            withContext(Dispatchers.Default) { DocumentIntelligenceEngine.answer(query, text) }
                                        }.getOrElse { error -> if (error is CancellationException) throw error else assistantAnswer }
                                    } finally {
                                        asking = false
                                    }
                                }
                            }
                        }
                        if (hasText) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                // Labels in the app's language; the questions stay English, the language the assistant
                                // reads them in (F293: the labels were English in every language).
                                listOf(
                                    stringResource(R.string.doc_ask_chip_summary) to "summary of this document",
                                    stringResource(R.string.doc_ask_chip_total) to "what is the total amount due",
                                    stringResource(R.string.doc_ask_chip_dates) to "what are the key dates",
                                    stringResource(R.string.doc_ask_chip_actions) to "what are the action items"
                                ).forEach { (label, q) ->
                                    AssistChip(
                                        onClick = { ask(q) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.AutoFixHigh,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = assistantQuestion,
                            onValueChange = { assistantQuestion = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.doc_ask_placeholder)) },
                            trailingIcon = {
                                IconButton(onClick = { ask(assistantQuestion) }, enabled = assistantQuestion.isNotBlank() && hasText && !asking) {
                                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.doc_find_answer))
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { ask(assistantQuestion) }),
                            maxLines = 3
                        )
                        if (asking) {
                            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                                ProcessingDots(MaterialTheme.colorScheme.primary, dotSize = 6.dp)
                            }
                        }
                        AnimatedVisibility(
                            visible = assistantAnswer.isNotBlank() && !asking,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            SelectionContainer {
                                Text(
                                    assistantAnswer,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                        }
                        if (assistantAnswer.isBlank() && !asking) {
                            Text(
                                stringResource(R.string.doc_ask_supporting),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                    if (insights.suggestedTags.isNotEmpty()) {
                        InsightCard(stringResource(R.string.doc_suggested_tags)) {
                            Text(insights.suggestedTags.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    val merged = (document.tags + insights.suggestedTags).distinctBy { it.lowercase() }
                                    onTags(merged.joinToString(", "))
                                }
                            ) { Text(stringResource(R.string.doc_apply_suggested_tags)) }
                        }
                    }
                }
            }
        }
    }

    if (dialogs.exportOpen) {
        ModalBottomSheet(onDismissRequest = { dialogs.exportOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            // Each action closes the sheet first, so the share dialog or password prompt isn't hidden behind it.
            fun run(action: () -> Unit): () -> Unit = { dialogs.exportOpen = false; action() }
            val quality = stringResource(document.pdfQuality.labelRes)
            val pageSize = stringResource(document.pdfPageSize.labelRes)
            ExportSheetContent(
                pdfName = "${fileSafeName(document.title)}.pdf",
                pageCount = pages.size,
                sizeBytes = document.sizeBytes,
                firstPagePath = pages.firstOrNull()?.imagePath,
                firstPageVersion = pages.firstOrNull(),
                pdfHint = if (document.searchablePdf) stringResource(R.string.doc_export_pdf_hint_searchable, quality, pageSize) else stringResource(R.string.doc_export_pdf_hint, quality, pageSize),
                enabled = !busy,
                hasText = hasText,
                actions = ExportActions(
                    sharePdf = run { sharePdfNow() },
                    savePdf = run { savePdfLauncher.launchOrExplain(context, "${fileSafeName(document.title)}.pdf") },
                    shareImages = run { shareImages(context, document) },
                    choosePages = run { dialogs.sharePdfOpen = true },
                    protectedPdf = run { dialogs.passwordOpen = true },
                    longImage = run(onExportLongImage),
                    idCopy = run { if (onShareIdCopy != null) idPreviewOpen = true else onExportIdCopy() },
                    print = run { onWithFreshPdf({}) { fresh, host -> printPdf(host, fresh) } },
                    word = run(onExportWord),
                    excel = run(onExportExcel),
                    drive = run { saveToDrive(fileSafeName(document.title)) },
                    backup = run { dialogs.backupPasswordOpen = true }
                ),
                onClose = { dialogs.exportOpen = false }
            )
        }
    }

    if (idPreviewOpen && onShareIdCopy != null) {
        IdCopyPreview(pages, onShareIdCopy, onFindIdWords) { idPreviewOpen = false }
    }

    if (dialogs.pageSheetOpen && currentPage != null) {
        ModalBottomSheet(onDismissRequest = { dialogs.pageSheetOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            // Each tool closes the sheet first, so its dialog or result isn't hidden behind it.
            fun run(action: () -> Unit): () -> Unit = { dialogs.pageSheetOpen = false; action() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    stringResource(R.string.viewer_page_of, currentIndex + 1, pages.size),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(12.dp))
                SheetSection(stringResource(R.string.doc_section_look) + " \u00B7 " + stringResource(R.string.doc_filters))
                Spacer(Modifier.height(8.dp))
                // Each filter previewed on this page, made from the original photo so every look can be compared.
                val previews by produceState<Map<PageFilter, Bitmap>>(
                    emptyMap(), currentPage.id, currentPage.sourcePath, currentPage.crop, currentPage.rotationDegrees, currentPage.adjustments
                ) {
                    // Previews already made (this page or one seen before, unchanged) come back at once instead of
                    // decoding the photo and running every filter again (T52: several pages are kept, not only the last).
                    val key = listOf("doc", currentPage.id, currentPage.sourcePath, currentPage.crop, currentPage.rotationDegrees, currentPage.adjustments)
                    FilterPreviewMemory.get(key)?.let { value = it; return@produceState }
                    value = withContext(BackgroundWork.previews) {
                        runCatching {
                            val photo = ImageProcessor.decodeOrientedScaled(currentPage.sourcePath, 900) ?: return@runCatching emptyMap()
                            try {
                                ImageProcessor.filterPreviews(photo, currentPage.crop, currentPage.rotationDegrees, currentPage.adjustments)
                            } finally {
                                photo.recycle()
                            }
                        }.getOrDefault(emptyMap())
                    }.also { if (it.isNotEmpty()) FilterPreviewMemory.put(key, it) }
                }
                FilterStrip(
                    previews = previews,
                    selected = currentPage.filter,
                    enabled = !busy,
                    onSelect = { filter -> if (filter != currentPage.filter) onApplyFilter(currentPage.id, filter) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                if (pages.size > 1 && pages.any { it.filter != currentPage.filter }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            enabled = !busy,
                            onClick = { onApplyFilterToAll(currentPage.filter) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.scan_review_use_on_all, stringResource(currentPage.filter.labelRes)))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val hasMarkup = currentPage.annotations.isNotEmpty()
                // The six everyday tools as big tiles; the sections below hold the rest, each tool once.
                PageTileGrid(
                    listOf(
                        PageTile(Icons.Default.Crop, stringResource(R.string.doc_crop), !busy, run { dialogs.cropOpen = true }),
                        PageTile(Icons.Default.Tune, stringResource(R.string.doc_clean_up), !busy, run { dialogs.adjustmentsOpen = true }),
                        PageTile(RotateRightIcon, stringResource(R.string.doc_rotate), !busy, run { onRotate(currentPage.id) }),
                        PageTile(Icons.Default.Gesture, stringResource(R.string.doc_pen), !busy, run { dialogs.penOpen = true }),
                        PageTile(Icons.Default.CameraAlt, stringResource(R.string.doc_retake), !busy, run { onRetakePage(currentPage.id, currentIndex) }),
                        PageTile(Icons.Default.FileCopy, stringResource(R.string.doc_duplicate), !busy, run { onDuplicatePage(currentPage.id) })
                    ),
                    Modifier.padding(horizontal = 16.dp)
                )
                SheetSection(stringResource(R.string.doc_section_mark_up))
                SheetRow(Icons.Default.AutoFixOff, stringResource(R.string.doc_eraser), !busy, run { dialogs.eraserOpen = true })
                SheetRow(Icons.Default.EditNote, stringResource(R.string.doc_edit_text), !busy, run { dialogs.editTextOpen = true })
                SheetRow(Icons.Default.Edit, stringResource(R.string.doc_edit_markup), !busy && hasMarkup, run { dialogs.markupOpen = true })
                SheetRow(Icons.AutoMirrored.Filled.Notes, stringResource(R.string.doc_edit_recognized_text), !busy, run { dialogs.ocrEditOpen = true })
                SheetRow(Icons.Default.RemoveCircleOutline, stringResource(R.string.doc_remove_last), !busy && hasMarkup, run { onUndoAnnotation(currentPage.id) })
                SheetSection(stringResource(R.string.doc_section_page))
                SheetRow(Icons.Default.RestartAlt, stringResource(R.string.common_reset), !busy, run { onResetPage(currentPage.id) })
                SheetRow(Icons.Default.Output, stringResource(R.string.doc_extract), !busy, run { onExtractPage(currentPage.id) })
                SheetRow(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.doc_split_book), !busy, run { dialogs.bookSplitOpen = true })
                SheetSection(stringResource(R.string.doc_section_delete))
                SheetRow(Icons.Default.Delete, stringResource(R.string.doc_delete_page), !busy, run { if (pages.size == 1) dialogs.deletePageOpen = true else { haptics.delete(); onDeletePage(currentPage.id) } }, tint = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (dialogs.sharePdfOpen) {
        SharePdfSheet(
            pages = pages,
            preferredQuality = document.pdfQuality,
            estimates = pdfSizeEstimates?.second,
            busy = busy,
            onEstimate = onEstimatePdfSizes,
            onShare = onSharePdfSelection,
            onDismiss = { dialogs.sharePdfOpen = false },
            // Save to device has its own card on the export sheet; this sheet shares a chosen selection only.
            fileName = "${fileSafeName(document.title)}.pdf"
        )
    }

    if (dialogs.pdfSettingsOpen) {
        ModalBottomSheet(onDismissRequest = { dialogs.pdfSettingsOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            PdfSettingsContent(
                quality = document.pdfQuality, pageSize = document.pdfPageSize, mode = document.scanMode,
                searchable = document.searchablePdf, pageNumbers = document.pageNumbers, busy = busy,
                onQuality = onPdfQuality, onPageSize = onPdfPageSize, onMode = onScanMode,
                onSearchable = onSearchablePdf, onPageNumbers = onPageNumbers,
                // Settings chosen here apply to the next share, so it is offered straight from here.
                onShare = { dialogs.pdfSettingsOpen = false; sharePdfNow() }
            )
        }
    }

    if (dialogs.renameOpen) TextInputDialog(stringResource(R.string.doc_rename_document), document.title, stringResource(R.string.doc_name), fileExtension = ".pdf", onDismiss = { dialogs.renameOpen = false }) { onRename(it.takeWhole(120)); dialogs.renameOpen = false }
    dialogs.reOcrConfirm?.let { action ->
        ConfirmDialog(
            title = stringResource(R.string.doc_replace_corrected_title),
            message = stringResource(R.string.doc_replace_corrected_message),
            confirmLabel = stringResource(R.string.doc_read_again),
            onDismiss = { dialogs.reOcrConfirm = null },
            onConfirm = { dialogs.reOcrConfirm = null; action() }
        )
    }
    tablePreview?.let { found ->
        TablePreviewSheet(
            tables = found,
            onDismiss = { tablePreview = null },
            onExport = { tablePreview = null; exportExcelDirect() }
        )
    }

    if (dialogs.splitAllOpen) {
        ConfirmDialog(
            title = pluralStringResource(R.plurals.doc_split_into_title, document.pageCount, document.pageCount),
            message = stringResource(R.string.doc_split_into_message, document.title),
            confirmLabel = stringResource(R.string.doc_split),
            onDismiss = { dialogs.splitAllOpen = false },
            onConfirm = { dialogs.splitAllOpen = false; onSplitDocument() }
        )
    }
    if (dialogs.tagsOpen) TagsSheet(current = document.tags, suggestions = libraryTags, onDismiss = { dialogs.tagsOpen = false }) { onTags(it.joinToString(", ")); dialogs.tagsOpen = false }
    // The same folder picker as the "Scan saved" sheet (existing folders, a new name, or no folder), not a bare text box.
    if (dialogs.folderOpen) {
        FolderPickerDialog(
            title = stringResource(R.string.doc_move_to_folder),
            confirmLabel = stringResource(R.string.common_done),
            folders = folders,
            initial = document.folderName,
            onDismiss = { dialogs.folderOpen = false },
            onConfirm = { chosen -> dialogs.folderOpen = false; if (chosen.trim() != document.folderName) onFolder(chosen.trim()) }
        )
    }

    if (dialogs.watermarkOpen) WatermarkDialog(onDismiss = { dialogs.watermarkOpen = false }) { onWatermark(it); dialogs.watermarkOpen = false }
    if (dialogs.passwordOpen) PasswordInputDialog(
        title = stringResource(R.string.doc_protect_pdf_copy),
        message = stringResource(R.string.doc_protect_pdf_message),
        minimumLength = PdfSecurity.MIN_PASSWORD_LENGTH,
        confirmLabel = stringResource(R.string.doc_create),
        onDismiss = { dialogs.passwordOpen = false },
        confirmTwice = true
    ) { onExportProtectedPdf(it); dialogs.passwordOpen = false }
    if (dialogs.backupPasswordOpen) PasswordInputDialog(
        title = stringResource(R.string.doc_encrypted_backup_title),
        message = stringResource(R.string.doc_encrypted_backup_message),
        minimumLength = EncryptedDocumentPackage.MIN_NEW_PASSWORD_LENGTH,
        confirmLabel = stringResource(R.string.doc_create_backup),
        onDismiss = { dialogs.backupPasswordOpen = false },
        // Backups keep each page's original photo so edits stay reversible, including what redaction or erasing hid.
        warning = if (document.hidesContent()) stringResource(R.string.backup_warning_unredacted_document) else null,
        confirmTwice = true
    ) { onExportEncryptedBackup(it); dialogs.backupPasswordOpen = false }
    // S3: the text is typed on the page itself, dropped in its largest blank area, then moved and sized there.
    if (dialogs.annotationTextOpen && currentPage != null) {
        val page = currentPage
        TextPlacementDialog(
            loadPage = { java.io.File(page.imagePath) },
            words = page.ocrWords,
            annotations = page.annotations,
            onDismiss = { dialogs.annotationTextOpen = false },
            onAdd = { text, placement -> dialogs.annotationTextOpen = false; onPlaceText(page.id, text, placement) }
        )
    }
    if (dialogs.ocrEditOpen && currentPage != null) TextInputDialog(
        title = stringResource(R.string.doc_edit_recognized_text),
        initial = currentPage.ocrText,
        label = stringResource(R.string.doc_ocr_text),
        confirmLabel = stringResource(R.string.doc_save_text),
        maxLines = 12,
        asksBeforeClosing = true,
        onDismiss = { dialogs.ocrEditOpen = false }
    ) { text -> onUpdateOcrText(currentPage.id, text); dialogs.ocrEditOpen = false }

    if (dialogs.signatureOpen && currentPage != null) {
        SignaturePadDialog(
            saved = savedSignatures,
            onUseSaved = { file ->
                dialogs.signatureOpen = false
                pendingSignature = PendingSignature.Saved(file)
            },
            onDeleteSaved = onDeleteSignature,
            onDismiss = { dialogs.signatureOpen = false }
        ) { bitmap, keep ->
            dialogs.signatureOpen = false
            val scratch = newSignatureScratch(signatureScratch)
            pendingSignature = PendingSignature.Drawn(bitmap, keep, scratch)
            scope.launch { writePendingSignature(bitmap, scratch) }
        }
    }
    // Second step: put the signature where it belongs on the page, then Save.
    val pending = pendingSignature
    if (pending != null && currentPage != null) {
        val pageId = currentPage.id
        SignaturePlacementDialog(
            loadPage = { onLoadMarkupBase(pageId) },
            loadSignature = {
                when (pending) {
                    is PendingSignature.Drawn -> pending.load()
                    is PendingSignature.Saved -> ImageProcessor.decodeScaled(pending.file.absolutePath, 1600)
                }
            },
            onDismiss = { pendingSignature = null },
            onSave = { placement ->
                pendingSignature = null
                when (pending) {
                    // Save is enabled only once the signature has loaded, so the bitmap is in memory here.
                    is PendingSignature.Drawn -> pending.bitmap?.let { onSign(pageId, it, pending.keep, placement) }
                    is PendingSignature.Saved -> onSignSaved(pageId, pending.file, placement)
                }
            }
        )
    }

    if (dialogs.markupOpen && currentPage != null) {
        // A new band joins the page's mark-up as the last (selected) item; Cancel leaves the page as it was.
        val draft = remember(dialogs.markupNew, currentPage.id) {
            dialogs.markupNew?.let { runCatching { AnnotationType.valueOf(it) }.getOrNull() }?.let { newMarkup(it) }
        }
        MarkupEditorDialog(
            initial = currentPage.annotations + listOfNotNull(draft),
            loadBase = { onLoadMarkupBase(currentPage.id) },
            onDismiss = { dialogs.closeMarkup() },
            onApply = { edited ->
                dialogs.closeMarkup()
                onApplyMarkup(currentPage.id, edited)
            }
        )
    }

    if (dialogs.editTextOpen && currentPage != null) {
        EditTextDialog(
            imagePath = currentPage.imagePath,
            // A corrected page keeps its boxes only where each word was edited in place; otherwise there are none to tap.
            words = currentPage.ocrWords,
            onDismiss = { dialogs.editTextOpen = false },
            onApply = { edit ->
                dialogs.editTextOpen = false
                onReplaceText(currentPage.id, edit)
            }
        )
    }

    if (dialogs.penOpen && currentPage != null) {
        PenDialog(
            imagePath = currentPage.imagePath,
            onDismiss = { dialogs.penOpen = false },
            onApply = { ink ->
                dialogs.penOpen = false
                onApplyMarkup(currentPage.id, currentPage.annotations + ink)
            }
        )
    }

    if (dialogs.eraserOpen && currentPage != null) {
        EraserDialog(
            imagePath = currentPage.imagePath,
            onDismiss = { dialogs.eraserOpen = false },
            onApply = { strokes ->
                dialogs.eraserOpen = false
                onErase(currentPage.id, strokes)
            }
        )
    }

    if (dialogs.bookSplitOpen && currentPage != null) {
        BookSplitDialog(
            imagePath = currentPage.imagePath,
            onDismiss = { dialogs.bookSplitOpen = false },
            onConfirm = { fraction ->
                dialogs.bookSplitOpen = false
                onSplitBook(currentPage.id, fraction)
            }
        )
    }

    if (dialogs.previewOpen && currentPage != null && !dialogs.cropOpen) {
        PagePreviewDialog(
            pages = pages,
            index = currentIndex,
            onDismiss = { dialogs.previewOpen = false },
            onCrop = { dialogs.cropOpen = true },
            onPage = if (pages.size > 1) ({ target -> pages.getOrNull(target)?.let { ui.selectedPageId = it.id } }) else null
        )
    }

    if (dialogs.cropOpen && currentPage != null) {
        CropEditorDialog(
            sourcePath = currentPage.sourcePath,
            fallbackPath = currentPage.imagePath,
            initial = currentPage.crop,
            onDismiss = { dialogs.cropOpen = false },
            onConfirm = {
                // Done with the outline unchanged is not an edit: no re-render, no new "modified" time, nothing to undo.
                if (it != currentPage.crop) onCrop(currentPage.id, it)
                dialogs.cropOpen = false
                // Done finishes the job: back to the document, not to the page preview it may have been opened from
                // (that dark screen looked like the editor had not closed). Back from the editor still returns there.
                dialogs.previewOpen = false
            },
            onRotateRight = { onRotate(currentPage.id) },
            turns = currentPage.rotationDegrees / 90,
            pageIndex = currentIndex,
            pageCount = pages.size,
            // Moving to another page keeps the editor open; a changed crop on the page being left is applied first.
            onPage = { delta, crop ->
                if (crop != currentPage.crop) onCrop(currentPage.id, crop)
                pages.getOrNull(currentIndex + delta)?.let { ui.selectedPageId = it.id }
            }
        )
    }

    if (dialogs.adjustmentsOpen && currentPage != null) {
        AdjustmentsDialog(
            page = currentPage,
            pageCount = pages.size,
            onDismiss = { dialogs.adjustmentsOpen = false },
            onConfirm = { value, allPages ->
                onAdjustments(currentPage.id, value, allPages)
                dialogs.adjustmentsOpen = false
            }
        )
    }

    if (dialogs.mergeOpen) {
        var mergeQuery by rememberSaveable { mutableStateOf("") }
        var mergeId by rememberSaveable { mutableStateOf<String?>(null) }
        var mergeAtStart by rememberSaveable { mutableStateOf(false) }
        val candidates = remember(otherDocuments, mergeQuery) {
            otherDocuments.filter { mergeQuery.isBlank() || it.title.contains(mergeQuery, ignoreCase = true) }
                .sortedByDescending { it.updatedAt }
        }
        ModalBottomSheet(onDismissRequest = { dialogs.mergeOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            MergeSheetContent(
                currentPages = pages.size,
                candidates = candidates,
                query = mergeQuery, onQuery = { mergeQuery = it },
                selectedId = mergeId, onSelect = { mergeId = it },
                atStart = mergeAtStart, onAtStart = { mergeAtStart = it },
                busy = busy,
                onMerge = {
                    mergeId?.let { if (mergeAtStart) onMergeAtStart(it) else onMergeWith(it) }
                    dialogs.mergeOpen = false
                },
                onClose = { dialogs.mergeOpen = false }
            )
        }
    }

    if (dialogs.deletePageOpen && currentPage != null) {
        ConfirmDialog(
            title = stringResource(R.string.doc_delete_this_page),
            message = if (pages.size == 1) stringResource(R.string.doc_delete_only_page_message) else stringResource(R.string.doc_delete_page_message),
            confirmLabel = stringResource(R.string.common_delete),
            destructive = true,
            onDismiss = { dialogs.deletePageOpen = false },
            onConfirm = {
                dialogs.deletePageOpen = false
                haptics.delete()
                if (pages.size == 1) onDeleteDocument() else onDeletePage(currentPage.id)
            }
        )
    }

    if (dialogs.detailsOpen) {
        AlertDialog(
            onDismissRequest = { dialogs.detailsOpen = false },
            title = { Text(stringResource(R.string.doc_details)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.doc_details_pages, document.pageCount))
                    Text(stringResource(R.string.doc_details_pdf_size, formatBytes(LocalContext.current, document.sizeBytes)))
                    Text(stringResource(R.string.doc_details_updated, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(document.updatedAt))))
                    if (document.folderName.isNotBlank()) Text(stringResource(R.string.doc_details_folder, document.folderName))
                    if (document.tags.isNotEmpty()) Text(stringResource(R.string.doc_details_tags, document.tags.joinToString(", ")))
                }
            },
            confirmButton = { TextButton(onClick = { dialogs.detailsOpen = false }) { Text(stringResource(R.string.common_close)) } }
        )
    }

    if (dialogs.deleteDocumentOpen) {
        ConfirmDialog(
            title = stringResource(R.string.doc_move_to_recycle_bin_question),
            message = stringResource(R.string.doc_move_to_recycle_bin_message),
            confirmLabel = stringResource(R.string.doc_move),
            onDismiss = { dialogs.deleteDocumentOpen = false },
            onConfirm = { haptics.delete(); onDeleteDocument(); dialogs.deleteDocumentOpen = false }
        )
    }
}
