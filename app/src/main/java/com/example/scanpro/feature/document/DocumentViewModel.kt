package com.example.scanpro.feature.document

import com.example.scanpro.model.SignaturePlacement
import kotlinx.coroutines.flow.combine
import com.example.scanpro.feature.library.withoutHidden
import android.content.Context
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.util.findActivity
import java.lang.ref.WeakReference
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import com.example.scanpro.core.ui.PickedSave
import com.example.scanpro.core.ui.isNewPickedFile
import com.example.scanpro.core.ui.replacePickedFile
import android.provider.DocumentsContract
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.operations.ExportArtifact
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.model.CropQuad
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.DocumentStamp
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
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.data.UndoState
import com.example.scanpro.model.WatermarkStyle
import com.example.scanpro.model.hasCurrentPdf
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.navigation.ScanProDestinations
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.library.saveFolderChoices
import com.example.scanpro.core.text.userError
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.imaging.DuplicatePages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow

@HiltViewModel
class DocumentViewModel @Inject constructor(
    private val folderLock: FolderLock,
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val operations: OperationRunner,
    private val library: DocumentLibrary,
    private val signatures: SignatureLibrary,
    private val editor: DocumentEditor,
    private val settings: SettingsStore,
    private val toolResults: ToolResultsStore
) : ViewModel() {
    private val id: String = checkNotNull(savedStateHandle[ScanProDestinations.DOCUMENT_ID_ARG])

    init {
        // Undo and redo steps saved by an earlier session (the app was closed or killed) show up when the document opens.
        viewModelScope.launch { runCatching { repository.restoreUndoHistory(id) } }
    }

    // Changes whenever the document is edited, saved or rebuilt, so the pages are reloaded only then.
    // UNKNOWN until the first lookup; null once the document is gone or in the recycle bin.
    private val stamp: StateFlow<DocumentStamp?> = library.overview
        .map { repository.activeStamp(id) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UNKNOWN)

    /** True once the library no longer lists this document (trashed or deleted elsewhere). */
    val missing: StateFlow<Boolean> = stamp
        .map { it == null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // The library holds summaries without pages; the full document is read here, and again whenever the
    // stamp changes (every edit bumps updatedAt).
    val document: StateFlow<ScanDocument?> = stamp
        .map { current -> if (current == null || current === UNKNOWN) null else repository.loadDocument(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * R153: groups of page numbers that look the same (a page scanned twice), found in the background whenever the
     * pages change. Only a warning; no page is ever removed by this.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val duplicatePages: StateFlow<List<List<Int>>> = document
        .map { doc -> doc?.pages?.sortedBy { it.position }?.map { it.imagePath }.orEmpty() }
        .distinctUntilChanged()
        .mapLatest { paths ->
            if (paths.size < 2) emptyList()
            else withContext(BackgroundWork.tools) { DuplicatePages.groups(DuplicatePages.hashAll(paths)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The library's summary of this document when Home already holds it (its Recent list), so the screen can
     * show the title and cover the moment it opens, while the pages are still being read.
     */
    val preview: StateFlow<DocumentSummary?> = library.overview
        .map { overview -> overview.recent.firstOrNull { it.id == id } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), library.overview.value.recent.firstOrNull { it.id == id })

    /** Every document that can be merged in, newest first; those in closed locked folders are left out. */
    val otherDocuments: StateFlow<List<DocumentSummary>> = combine(library.overview, folderLock.hidden) { _, hidden -> hidden }
        .map { hidden -> repository.loadOtherSummaries(id, Int.MAX_VALUE).filterNot { FolderLock.hides(hidden, it.folderName) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Folders this document can be moved into from the "Scan saved" sheet: every folder except locked ones not opened this session. */
    val saveFolders: StateFlow<List<String>> = combine(library.overview, settings.listedFolders, folderLock.hidden) { overview, listed, hidden ->
        saveFolderChoices(overview.folders, listed.toList(), hidden)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** True right after this document was scanned: its screen offers share, save and rename at once. */
    val scanSaved: StateFlow<Boolean> = operations.scanSaved
        .map { it == id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), operations.scanSaved.value == id)

    /**
     * The device folder this just-saved scan's pages were also written to as pictures (blank: a folder with no name of
     * its own); null when it was saved as a PDF only. The Scan saved sheet then says "Images", not "PDF".
     */
    val scanSavedImagesFolder: StateFlow<String?> = operations.scanSavedImages
        .map { saved -> saved?.takeIf { it.first == id }?.second }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), operations.scanSavedImages.value?.takeIf { it.first == id }?.second)

    /** A run of the text worker for this document was seen to end (it finished, or left pages for a retry). */
    private var textRunSeen = false

    /**
     * True while this document's text is still to come after it was saved: the worker is reading it, or it is saved and
     * waiting for the worker (a quiet "Reading text…" shows on the sheet, and Share as PDF waits for it, W2-I). False once
     * the text is in, or a run ended and left pages for a retry that may be far off.
     */
    val readingText: StateFlow<Boolean> = operations.textReading
        .map { running ->
            val reading = id in running
            if (reading) textRunSeen = true
            // The marker is a file: read off the main thread, and only when the worker is not known to be running.
            val pending = reading || withContext(Dispatchers.IO) { repository.hasPendingText(id) }
            textUnfinished(reading, pending, runEnded = textRunSeen && !reading)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), id in operations.textReading.value)

    /**
     * The "Scan saved" sheet closed. If the feedback schedule is due, "Rate your experience" follows once the user is
     * back on a calm screen (ScanProApp decides when; an action that opened the camera keeps it waiting).
     */
    fun dismissScanSaved() {
        operations.clearScanSaved(id)
        if (FeedbackPrompts.isDue(context)) operations.requestFeedbackPrompt()
    }

    /** Whether this document has edits to undo or redo in this session. */
    val undoState: StateFlow<UndoState> = repository.undoState
        .map { it[id] ?: UndoState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.undoState.value[id] ?: UndoState())

    fun undo() = run(R.string.msg_undoing, null) { repository.undo(id) }
    fun redo() = run(R.string.msg_redoing, null) { repository.redo(id) }

    val busy: StateFlow<Boolean> = operations.busy
    val busyLabel: StateFlow<String?> = operations.busyLabel
    /** False while a scan is being saved, which cannot be stopped; Stop is hidden then. */
    val stoppable: StateFlow<Boolean> = operations.stoppable

    private fun run(@StringRes label: Int?, @StringRes successMessage: Int?, action: suspend () -> Unit) =
        operations.run(label?.let { context.getString(it) }, successMessage?.let { context.getString(it) }, action)

    fun rename(title: String) = editor.submit(id, DocumentEdit.Rename(title))

    fun stopCurrent() = operations.cancelCurrent()
    fun setTags(tags: String) = editor.submit(id, DocumentEdit.SetTags(tags))
    /** Every tag in use in the library, for the Tags sheet's chips (R35). */
    /** Tags of closed locked folders are left out, as on Files: a tag such as "divorce" would give the folder away. */
    val libraryTags: StateFlow<List<String>> = combine(library.overview, folderLock.hidden) { o, hidden ->
        o.withoutHidden(hidden).tags
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), library.overview.value.withoutHidden(folderLock.hidden.value).tags)
    fun setFolder(folder: String) = editor.submit(id, DocumentEdit.SetFolder(folder))
    fun toggleFavorite() = editor.submit(id, DocumentEdit.ToggleFavorite)

    fun setPdfQuality(quality: PdfQuality) = editor.submit(id, DocumentEdit.SetPdfQuality(quality))

    fun setPdfPageSize(size: PdfPageSize) = editor.submit(id, DocumentEdit.SetPdfPageSize(size))

    fun setSearchablePdf(enabled: Boolean) = editor.submit(id, DocumentEdit.SetSearchablePdf(enabled))

    fun setPageNumbers(enabled: Boolean) = editor.submit(id, DocumentEdit.SetPageNumbers(enabled))

    fun setScanMode(mode: ScanMode) = editor.submit(id, DocumentEdit.SetScanMode(mode))

    fun applyFilter(pageId: String, filter: PageFilter) = editor.submit(id, DocumentEdit.ApplyFilter(pageId, filter))

    fun applyFilterToAll(filter: PageFilter) = editor.submit(id, DocumentEdit.ApplyFilterToAll(filter))

    /** Pages turned on the screen before their pictures are saved (F1016). */
    val turns = PageTurns()

    fun rotatePage(pageId: String) {
        document.value?.pages?.firstOrNull { it.id == pageId }?.let(turns::tapped)
        editor.submit(id, DocumentEdit.RotatePage(pageId)) { viewModelScope.launch { turns.failed(pageId) } }
    }

    fun applyCrop(pageId: String, crop: CropQuad) = editor.submit(id, DocumentEdit.ApplyCrop(pageId, crop))

    fun applyAdjustments(pageId: String, adjustments: PageAdjustments, allPages: Boolean = false) =
        editor.submit(id, DocumentEdit.ApplyAdjustments(pageId, adjustments, allPages))

    fun resetPage(pageId: String) = editor.submit(id, DocumentEdit.ResetPage(pageId))

    fun movePage(pageId: String, delta: Int) = editor.submit(id, DocumentEdit.MovePage(pageId, delta))

    fun duplicatePage(pageId: String) = editor.submit(id, DocumentEdit.DuplicatePage(pageId))

    fun extractPage(pageId: String) = editor.submit(id, DocumentEdit.ExtractPage(pageId))

    fun splitBookSpread(pageId: String, splitFraction: Float) = editor.submit(id, DocumentEdit.SplitBookSpread(pageId, splitFraction))

    /** Removes the page and offers Undo; the page's files go only once the message is gone. */
    fun deletePage(pageId: String) = editor.submit(id, DocumentEdit.DeletePage(pageId))

    fun duplicateDocument() = editor.submit(id, DocumentEdit.DuplicateDocument)

    fun exportPng() = run(R.string.msg_converting_to_png, null) {
        val files = repository.exportPng(id)
        operations.publishExport(
            ExportArtifact(files.first().absolutePath, "image/png", context.getString(R.string.msg_share_png), files.drop(1).map { it.absolutePath })
        )
    }

    /** Saved signatures, newest first, offered in the signature dialog. */
    /** Locked folders not opened this session (lower-cased names). */
    val hiddenFolders: StateFlow<Set<String>> = folderLock.hidden
    fun unlockFolder(name: String) = folderLock.unlockForSession(name)

    val savedSignatures: StateFlow<List<java.io.File>> = signatures.items

    fun stampSignature(pageId: String, signature: Bitmap, keep: Boolean = false, placement: SignaturePlacement? = null) =
        run(R.string.msg_adding_signature, R.string.msg_signature_added) {
            if (keep) runCatching { signatures.save(signature) }
            repository.stampSignature(id, pageId, signature, placement)
        }

    fun stampSavedSignature(pageId: String, file: java.io.File, placement: SignaturePlacement? = null) =
        run(R.string.msg_adding_signature, R.string.msg_signature_added) {
            val bitmap = ImageProcessor.decodeScaled(file.absolutePath, 1600) ?: userError(R.string.msg_saved_signature_unreadable)
            try {
                repository.stampSignature(id, pageId, bitmap, placement)
            } finally {
                bitmap.recycle()
            }
        }

    fun deleteSavedSignature(file: java.io.File) {
        viewModelScope.launch(Dispatchers.IO) { signatures.delete(file) }
    }

    fun addTextAnnotation(pageId: String, text: String, placement: com.example.scanpro.model.TextPlacement? = null) =
        editor.submit(id, DocumentEdit.AddTextAnnotation(pageId, text, placement))

    fun addHighlight(pageId: String) = editor.submit(id, DocumentEdit.AddHighlight(pageId))

    fun addRedaction(pageId: String) = editor.submit(id, DocumentEdit.AddRedaction(pageId))

    fun undoLastAnnotation(pageId: String) = editor.submit(id, DocumentEdit.RemoveLastAnnotation(pageId))

    suspend fun markupBase(pageId: String) = repository.markupBase(id, pageId)

    fun applyMarkup(pageId: String, annotations: List<PageAnnotation>) = editor.submit(id, DocumentEdit.ReplaceAnnotations(pageId, annotations))

    fun addWatermark(style: WatermarkStyle) = editor.submit(id, DocumentEdit.AddWatermark(style))

    fun appendImages(imageUris: List<Uri>) {
        if (imageUris.isEmpty()) return
        run(R.string.msg_adding_pages, R.string.msg_pages_added) { repository.appendImages(id, imageUris) }
    }

    fun mergeWith(otherId: String, atStart: Boolean = false) = editor.submit(id, DocumentEdit.MergeWith(otherId, atStart))

    fun updatePageOcrText(pageId: String, text: String) = editor.submit(id, DocumentEdit.UpdatePageOcrText(pageId, text))

    fun reOcr() = editor.submit(id, DocumentEdit.ReOcr(null))

    fun reOcr(script: OcrScript) = editor.submit(id, DocumentEdit.ReOcr(script))

    fun splitDocument() = editor.submit(id, DocumentEdit.SplitDocument)

    // Share PDF card (R28): the page choice the estimates were made for, and the estimates.
    private val _pdfSizeEstimates = MutableStateFlow<Pair<Set<String>, Map<PdfQuality, Long>>?>(null)
    val pdfSizeEstimates: StateFlow<Pair<Set<String>, Map<PdfQuality, Long>>?> = _pdfSizeEstimates

    /** Works out the size per quality for [pageIds] in the background, once per page choice. */
    private var estimateJob: Job? = null
    private var estimateKey: Pair<Set<String>, Long>? = null

    /**
     * One estimate at a time, for the current choice and the document as it is now (F293): ticking pages quickly let an
     * older estimate finish last and show its sizes for the new choice (and "Keep under" picked a quality from them),
     * and estimates were never redone after the pages were edited.
     */
    fun estimatePdfSizes(pageIds: Set<String>) {
        val key = pageIds to (document.value?.updatedAt ?: 0L)
        if (key == estimateKey && _pdfSizeEstimates.value?.first == pageIds) return
        estimateKey = key
        estimateJob?.cancel()
        _pdfSizeEstimates.value = null
        estimateJob = viewModelScope.launch {
            val sizes = runCatching { repository.estimatePdfSizes(id, pageIds) }.getOrNull() ?: return@launch
            if (estimateKey == key) _pdfSizeEstimates.value = pageIds to sizes
        }
    }

    fun sharePdfSelection(pageIds: Set<String>, quality: PdfQuality, maxBytes: Long?) = run(R.string.msg_preparing_pdf, null) {
        val file = repository.exportPdfSelection(id, pageIds, quality, maxBytes)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.PDF, context.getString(R.string.core_share_pdf)))
    }

    fun exportIdCopy() = run(R.string.msg_creating_id_copy, null) {
        val file = repository.exportIdCopy(id)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.PDF, context.getString(R.string.msg_share_id_copy)))
    }

    /** D4: the ID copy as the user previewed it. */
    fun shareIdCopy(request: com.example.scanpro.imaging.IdShare.Request) = run(R.string.msg_creating_id_copy, null) {
        val file = repository.exportIdShare(id, request)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.PDF, context.getString(R.string.msg_share_id_copy)))
    }

    /**
     * D4: [page]'s words read afresh on the phone; its stored words when recognition cannot run, without those the user
     * added (R186): they have no width, so a cover over one would hide nothing.
     */
    suspend fun idSideWords(page: com.example.scanpro.model.ScanPage): List<com.example.scanpro.model.OcrWord> =
        runCatching { repository.recogniseWords(page.imagePath) }.getOrNull() ?: page.ocrWords.filter { it.right > it.left }

    fun exportLongImage() = run(R.string.msg_creating_long_image, null) {
        val file = repository.exportLongImage(id)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.JPEG, context.getString(R.string.msg_share_long_image)))
    }

    fun exportOcrTextFile() = run(R.string.msg_creating_text_export, null) {
        val file = repository.exportOcrText(id)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.PLAIN_TEXT, context.getString(R.string.msg_share_ocr_text_file)))
    }

    fun exportWordFile() = run(R.string.msg_creating_word_document, null) {
        val file = repository.exportWord(id)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.DOCX, context.getString(R.string.msg_share_word_document)))
    }

    fun exportExcelFile() = run(R.string.msg_creating_excel_workbook, null) {
        val file = repository.exportExcel(id)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.XLSX, context.getString(R.string.msg_share_excel_workbook)))
    }

    fun replaceText(pageId: String, edit: TextEdit) = editor.submit(id, DocumentEdit.ReplaceText(pageId, edit))

    fun erase(pageId: String, strokesByBrush: Map<Float, List<List<NormalizedPoint>>>) = editor.submit(id, DocumentEdit.Erase(pageId, strokesByBrush))

    fun exportPasswordProtectedPdf(password: String) = run(R.string.msg_encrypting_pdf, null) {
        val file = repository.exportPasswordProtectedPdf(id, password)
        operations.publishExport(ExportArtifact(file.absolutePath, MimeTypes.PDF, context.getString(R.string.msg_share_protected_pdf)))
    }

    fun exportEncryptedBackup(password: String) = run(R.string.msg_encrypting_backup, null) {
        val (file, withOriginals) = repository.exportEncryptedBackup(id, password)
        if (!withOriginals) operations.showMessage(context.resources.getQuantityString(R.plurals.settings_backup_without_originals, 1, 1))
        operations.publishExport(ExportArtifact(file.absolutePath, "application/octet-stream", context.getString(R.string.msg_share_encrypted_backup)))
    }

    // Queued, not rejected while busy: the screen closes as soon as this is tapped, so a dropped request would
    // leave the document in the library with nothing but a "still working" message to show for it, so the screen
    // can close straight away.
    fun moveToTrash() = moveToTrashQueued()

    private fun moveToTrashQueued() = operations.enqueue(null, null) {
        repository.moveToTrash(id)
        operations.showMessage(
            UiMessage(context.getString(R.string.msg_moved_to_recycle_bin), actionLabel = context.getString(R.string.common_undo), onAction = {
                operations.enqueue(null, context.getString(R.string.msg_document_restored)) { repository.restore(id) }
            })
        )
    }

    /**
     * Runs [onReady] with a document whose PDF is current. Page edits defer the PDF rebuild, so share,
     * open, print and save go through here; when the PDF is already current this is immediate.
     */
    fun withFreshPdf(requester: Context, onFailed: () -> Unit = {}, onReady: (ScanDocument, Context) -> Unit) {
        val current = document.value
        if (current == null) {
            onFailed()
            return
        }
        if (current.hasCurrentPdf()) {
            onReady(current, requester)
            return
        }
        // Queued rather than rejected while busy: by now the user has already asked for the file
        // (and for Save, already created the destination), so dropping the request would lose it.
        operations.enqueue(context.getString(R.string.msg_preparing_pdf), null) {
            val fresh = try {
                repository.ensurePdf(id)
            } catch (error: Throwable) {
                withContext(Dispatchers.Main) { onFailed() }
                throw error
            }
            withContext(Dispatchers.Main) {
                // R95 (5): the screen showing now; the one that asked may have been closed by a turn of the phone.
                val target = readyTarget(host?.get(), requester)
                if (target != null) onReady(fresh, target)
            }
        }
    }

    /** The document screen showing now, held weakly so the view model never keeps a closed screen alive. */
    private var host: WeakReference<Context>? = null

    fun attachHost(context: Context) {
        host = WeakReference(context)
    }

    fun detachHost(context: Context) {
        if (host?.get() === context) host = null
    }

    /**
     * Saves the document's PDF to [destination], chosen in the system save dialog (a new file or one to replace). Runs entirely in the
     * operation queue, so leaving the screen or rotating while the PDF is rebuilt can't leave an empty file behind.
     */
    fun savePdfTo(destination: Uri) {
        operations.enqueue(context.getString(R.string.msg_preparing_pdf), null) {
            savePdfToPicked(context, destination, toolResults::keep) { repository.ensurePdf(id).pdfPath }
        }
    }

    override fun onCleared() {
        // Leaving without closing the "Scan saved" sheet: don't offer it again next time this document opens.
        operations.clearScanSaved(id)
        // Signatures removed while editing were kept for Undo; drop the ones no step can bring back.
        operations.enqueueQuiet { repository.cleanUnusedSignatures(id) }
        // Leaving the editor: bring the PDF up to date in the background so it's ready next time.
        library.buildPdfInBackground(id)
    }

    private companion object {
        /** Stands for "not looked up yet", as opposed to null, which means the document is gone. */
        val UNKNOWN = DocumentStamp(updatedAt = -1L, sizeBytes = -1L)
    }
}


/**
 * Rebuilds the PDF if needed ([ensurePdf] gives its path) and copies it out ([copy]). If that fails, or the job is
 * stopped, [deleteDestination] removes the file the picker already created, so no empty "saved" PDF is left behind;
 * an existing file the person chose to replace ([destinationIsNew] is false, asked before anything else) is kept.
 * Returns false when the PDF could not be saved.
 */
internal suspend fun savePdfCopy(
    ensurePdf: suspend () -> String,
    copy: suspend (pdfPath: String) -> Boolean,
    destinationIsNew: suspend () -> Boolean,
    deleteDestination: suspend () -> Unit
): Boolean {
    // Not cancellable: a Stop here must still know whether there is a new, empty file to remove.
    val isNew = withContext(NonCancellable) { destinationIsNew() }
    val saved = try {
        copy(ensurePdf())
    } catch (cancelled: CancellationException) {
        if (isNew) withContext(NonCancellable) { deleteDestination() }
        throw cancelled
    } catch (error: Exception) {
        false
    }
    if (!saved && isNew) deleteDestination()
    return saved
}

/**
 * [savePdfCopy] into [destination], as the save dialog returned it. A Stop also ends a copy that is under way; an existing
 * file is then put back as it was, and so it is after a failure ([replacePickedFile]). Throws the message to show when
 * the PDF could not be saved; [keep] moves the old content to Made with tools if it could not be put back.
 */
internal suspend fun savePdfToPicked(context: Context, destination: Uri, keep: (File) -> File, ensurePdf: suspend () -> String) {
    var isNew = false
    var damaged: PickedSave.Damaged? = null
    val saved = savePdfCopy(
        ensurePdf = ensurePdf,
        copy = { path ->
            val job = currentCoroutineContext()[Job]
            // Not cancellable from outside: the copy looks for the Stop itself, so it can put the old file back first.
            val result = withContext(NonCancellable) {
                withContext(Dispatchers.IO) { replacePickedFile(context, path, destination, isNew, keep) { job?.isActive == false } }
            }
            if (result == PickedSave.Stopped) throw CancellationException("Stopped")
            damaged = result as? PickedSave.Damaged
            result == PickedSave.Saved
        },
        destinationIsNew = { withContext(Dispatchers.IO) { isNewPickedFile(context, destination) }.also { isNew = it } },
        deleteDestination = {
            withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, destination) } }
        }
    )
    if (saved) return
    damaged?.let { userError(R.string.save_replaced_file_damaged, it.keptAs) }
    userError(R.string.doc_could_not_save_pdf)
}

/**
 * R95 (5): where a PDF that finished rebuilding goes: the document screen showing now, else the screen that asked if it
 * is still open; null when neither is (the user left), so nothing is printed or shared from a closed screen.
 */
internal fun readyTarget(showing: Context?, requester: Context): Context? =
    showing ?: requester.takeIf { it.findActivity()?.isDestroyed == false }
