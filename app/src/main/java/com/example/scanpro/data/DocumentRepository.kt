package com.example.scanpro.data

import com.example.scanpro.backup.ScheduledBackupFolders
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.WatermarkStyle
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.imaging.OcrEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import com.example.scanpro.model.SignaturePlacement
import kotlinx.coroutines.flow.StateFlow

/**
 * The PDF is password-protected; [wrongPassword] is true when a password was given and did not work. [permissions]: it
 * opens, but forbids something, and only its permissions password may take that off the library's copy.
 */
class PdfPasswordRequiredException(val wrongPassword: Boolean, val permissions: Boolean = false) :
    Exception(if (wrongPassword) "That password didn't work" else "This PDF is password-protected")

/**
 * The one entry point the screens and workers use for documents. The work lives in [DocumentStore] and the
 * classes built on it ([DocumentCatalog], [DocumentTrash], [DocumentImporter], [PageEditor], [PageOrganiser],
 * [DocumentExporter]); this class only delegates, so its public surface is unchanged (R9).
 */
@Singleton
class DocumentRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val db: DocumentDatabase,
    ocr: OcrEngine,
    settings: SettingsStore,
) {
    private val store = DocumentStore(context, db, ocr, settings)
    private val catalog = DocumentCatalog(store)
    private val trash = DocumentTrash(store)
    private val importer = DocumentImporter(store)
    private val recovery = LibraryRecovery(store)
    private val editor = PageEditor(store)
    private val organiser = PageOrganiser(store, trash)
    private val exporter = DocumentExporter(context, db) { store.ensurePdfNow(it) }

    /** Draws a page from its photo; tests replace it to stand in for the native image pipeline. */
    internal var pageRenderer: PageRenderer
        get() = store.pageRenderer
        set(value) { store.pageRenderer = value }

    /** Writes a document's PDF; tests replace it because Robolectric cannot run android.graphics.pdf. */
    internal var pdfWriter: (pages: List<ScanPage>, destination: File, document: ScanDocument) -> Unit
        get() = store.pdfWriter
        set(value) { store.pdfWriter = value }

    /** Tests can set this to throw before saving, to check clean-up when a save fails. */
    internal var onBeforeSave: ((ScanDocument) -> Unit)?
        get() = store.onBeforeSave
        set(value) { store.onBeforeSave = value }

    /** Undo and redo steps available per document, for this session. */
    val undoState: StateFlow<Map<String, UndoState>> = store.history.state

    // ---- DocumentCatalog
    suspend fun activeDocumentCount(): Int = catalog.activeDocumentCount()
    /** Whether [backupAll] would write anything: a document, or a file the tools made (those are packed without documents too). */
    suspend fun hasAnythingToBackUp(): Boolean = activeDocumentCount() > 0 || exporter.hasToolResults()
    fun pagedSummaries(
        folder: String,
        favoritesOnly: Boolean,
        sort: LibrarySort,
        ascending: Boolean = sort.defaultAscending,
        tag: String = ""
    ) =
        catalog.pagedSummaries(folder, favoritesOnly, sort, ascending, tag)
    suspend fun listedSummaries(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean, tag: String): List<DocumentSummary> =
        catalog.listedSummaries(folder, favoritesOnly, sort, ascending, tag)
    suspend fun loadOverview(recentLimit: Int): LibraryOverview = catalog.loadOverview(recentLimit)
    suspend fun loadOtherSummaries(excludeId: String, limit: Int): List<DocumentSummary> = catalog.loadOtherSummaries(excludeId, limit)
    /** Folder name of each active document in [ids] (ids with no active document are left out). */
    suspend fun folderNamesOf(ids: List<String>): Map<String, String> = catalog.folderNamesOf(ids)
    suspend fun activeStamp(id: String): DocumentStamp? = catalog.activeStamp(id)
    suspend fun hasDocument(id: String): Boolean = catalog.hasDocument(id)
    suspend fun pageCountOf(id: String): Int = catalog.pageCountOf(id)
    suspend fun loadDocument(id: String): ScanDocument? = catalog.loadDocument(id)
    suspend fun search(query: String): List<DocumentSummary> = catalog.search(query)
    suspend fun storageBytes(): Long = catalog.storageBytes()
    suspend fun rename(id: String, title: String): Boolean = catalog.rename(id, title)
    suspend fun deleteFolder(name: String): List<String> = catalog.deleteFolder(name)
    suspend fun folderExists(name: String): Boolean = catalog.folderExists(name)
    suspend fun setTags(id: String, tagsText: String) = catalog.setTags(id, tagsText)
    suspend fun setFolder(id: String, folder: String) = catalog.setFolder(id, folder)
    suspend fun returnToFolder(ids: Collection<String>, name: String): List<String> = catalog.returnToFolder(ids, name)
    suspend fun renameFolder(oldName: String, newName: String) = catalog.renameFolder(oldName, newName)
    suspend fun toggleFavorite(id: String) = catalog.toggleFavorite(id)
    suspend fun setFavorite(id: String, favorite: Boolean) = catalog.setFavorite(id, favorite)
    suspend fun existingIds(ids: Set<String>): Set<String> = catalog.existingIds(ids)
    suspend fun setPdfQuality(id: String, quality: PdfQuality) = catalog.setPdfQuality(id, quality)
    suspend fun setPdfPageSize(id: String, size: PdfPageSize) = catalog.setPdfPageSize(id, size)
    suspend fun setSearchablePdf(id: String, enabled: Boolean) = catalog.setSearchablePdf(id, enabled)
    suspend fun setPageNumbers(id: String, enabled: Boolean) = catalog.setPageNumbers(id, enabled)
    suspend fun setScanMode(id: String, mode: ScanMode) = catalog.setScanMode(id, mode)
    suspend fun ensurePdf(id: String): ScanDocument = catalog.ensurePdf(id)
    suspend fun documentsNeedingPdf(): List<String> = catalog.documentsNeedingPdf()
    suspend fun oversizedPdfs(): OversizedPdfs = catalog.oversizedPdfs()
    suspend fun compactPdfs(): Long = catalog.compactPdfs()

    // ---- DocumentTrash
    suspend fun trashExpiringWithin(withinMs: Long): Int = trash.trashExpiringWithin(withinMs)
    suspend fun loadTrashSummaries(): List<DocumentSummary> = trash.loadTrashSummaries()
    suspend fun moveToTrash(id: String) = trash.moveToTrash(id)
    suspend fun restore(id: String) = trash.restore(id)
    suspend fun deleteForever(id: String) = trash.deleteForever(id)
    suspend fun emptyTrash() = trash.emptyTrash()
    suspend fun purgeExpiredTrash(): Int = trash.purgeExpiredTrash()

    // ---- DocumentImporter
    internal var importPdfWriter: ((pages: List<ScanPage>, destination: File, quality: PdfQuality) -> Unit)?
        get() = importer.pdfWriter
        set(value) { importer.pdfWriter = value }
    internal var twoPagesAtOnce: (hd: Boolean) -> Boolean
        get() = importer.twoPagesAtOnce
        set(value) { importer.twoPagesAtOnce = value }
    suspend fun importScan(
        pdfUri: Uri?,
        imageUris: List<Uri>,
        quality: PdfQuality,
        autoTitle: Boolean,
        mode: ScanMode = ScanMode.DOCUMENT,
        filters: List<PageFilter> = emptyList(),
        adjustments: List<PageAdjustments?> = emptyList()
    ): ScanDocument =
        importer.importScan(pdfUri, imageUris, quality, autoTitle, mode, filters, adjustments)
    suspend fun importImages(
        imageUris: List<Uri>,
        quality: PdfQuality,
        autoTitle: Boolean,
        mode: ScanMode = ScanMode.DOCUMENT,
        crops: List<CropQuad?> = emptyList(),
        filters: List<PageFilter> = emptyList(),
        adjustments: List<PageAdjustments?> = emptyList(),
        title: String? = null,
        folder: String? = null,
        /** Called before each page is drawn and read, with its number (from 1) and the page count. */
        onPage: (suspend (page: Int, of: Int) -> Unit)? = null,
        /** Save once the pages and PDF are on disk and read the text later with [finishScanText]; see [DocumentImporter.importImages]. */
        deferText: Boolean = false,
        /** Find each page's outline where [crops] has none (Save now of a scan kept with no record); false keeps the whole photo. */
        detectCrops: Boolean = false,
        /** Told how many photos could not be read and were left out of the saved scan; see [DocumentImporter.importImages]. */
        onPagesSkipped: ((Int) -> Unit)? = null,
        /** Told why text could not be read while saving (never with [deferText]); see [DocumentImporter.importImages]. */
        onTextFailure: ((TextFailure) -> Unit)? = null
    ): ScanDocument =
        importer.importImages(imageUris, quality, autoTitle, mode, crops, filters, adjustments, title, folder, onPage, deferText, detectCrops, onPagesSkipped, onTextFailure)

    /** Whether the document was saved before its text was read and still waits for [finishScanText]. */
    fun hasPendingText(documentId: String): Boolean = importer.hasPendingText(documentId)

    /** Reads the text of a scan saved with `deferText`; returns the pages that could not be read (0 when done). */
    suspend fun finishScanText(documentId: String): Int = importer.finishScanText(documentId)

    /** [finishScanText] with the reason pages could not be read (model still downloading, no Play services). */
    internal suspend fun readScanText(documentId: String): TextReadResult = importer.readScanText(documentId)

    /** Stops waiting for a scan's text after the last try failed; the pages stay as saved. */
    fun giveUpPendingText(documentId: String) = importer.giveUpPendingText(documentId)

    /** The name a new scan would get if it were saved now, read from its first page; see [DocumentImporter.suggestScanTitle]. */
    suspend fun suggestScanTitle(firstPage: File?, crop: CropQuad, mode: ScanMode, autoTitle: Boolean): String =
        importer.suggestScanTitle(firstPage, crop, mode, autoTitle)

    /** Tests: stands in for the native page cut-out the name preview reads. */
    internal var titlePreviewRenderer: ((source: File, crop: CropQuad, destination: File) -> Unit)?
        get() = importer.titlePreviewRenderer
        set(value) { importer.titlePreviewRenderer = value }
    suspend fun importPdf(
        pdfUri: Uri,
        quality: PdfQuality,
        autoTitle: Boolean,
        password: String? = null
    ): ScanDocument =
        importer.importPdf(pdfUri, quality, autoTitle, password)
    /** Restore from Settings: a document, or (U32) the tool results of a backup. */
    suspend fun restoreBackup(source: Uri, password: String): RestoreOutcome = importer.restoreBackup(source, password)

    /**
     * H12: lists a picked backup folder's files (names and sizes only; nothing is read). Automatic backup writes each run
     * into a dated folder inside the one chosen for it, so when that one is picked, the files of its newest run are listed
     * instead, unless the picked folder holds backup files of its own from that day or later.
     *
     * A newest run without a summary may have been stopped half-way, hold only files the tools made, or have failed to write
     * its summary; nothing tells these apart before the packages are opened. So the older backups are listed with it, back to
     * the newest one that has a summary: nothing newer is left out, and nothing only the older one holds. The restore reads
     * the newest files first and brings each document and tool file back once. The summary is then left out of the list, as
     * its count would not be that of the restore.
     */
    suspend fun listBackupFolder(treeUri: Uri): List<BackupFile> = withContext(Dispatchers.IO) {
        val picked = listFolder(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val ownDay = picked.files.filter(::isPackage).maxOfOrNull { backupStamp(it.name).first }
        val (newer, older) = picked.folders.filter { (name, _) -> ScheduledBackupFolders.isOurs(name) }
            .sortedByDescending { (name, _) -> ScheduledBackupFolders.ageKey(name) }
            .partition { (name, _) -> ownDay == null || ScheduledBackupFolders.ageKey(name).substringBefore(" (") > ownDay }
        // A folder that cannot be read is passed over.
        fun files(run: Pair<String, String>) = runCatching { listFolder(treeUri, run.second).files }.getOrDefault(emptyList())
        val newestFirst = newer.asSequence().map(::files) + sequenceOf(picked.files) + older.asSequence().map(::files)
        val used = mutableListOf<List<BackupFile>>()
        for (files in newestFirst) {
            if (files.none(::isPackage)) continue
            used += files
            if (files.any(::isSummary)) break
        }
        used.singleOrNull() ?: used.flatten().filterNot(::isSummary)
    }

    private fun isSummary(file: BackupFile) = file.name.startsWith(BACKUP_INDEX_PREFIX)
    private fun isPackage(file: BackupFile) = file.name.endsWith(".scanpro", ignoreCase = true)

    /** What one folder holds: its files, and its folders as name to document id. */
    private class FolderListing(val files: List<BackupFile>, val folders: List<Pair<String, String>>)

    private fun listFolder(treeUri: Uri, folderId: String): FolderListing {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val files = mutableListOf<BackupFile>()
        val folders = mutableListOf<Pair<String, String>>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
        store.context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val name = cursor.getString(1) ?: continue
                if (cursor.getString(3) == DocumentsContract.Document.MIME_TYPE_DIR) folders += name to id
                else files += BackupFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, if (cursor.isNull(2)) 0L else cursor.getLong(2))
            }
        }
        return FolderListing(files, folders)
    }

    /** H12: see [DocumentImporter.previewBackupFolder]. */
    suspend fun previewBackupFolder(files: List<BackupFile>, password: String): BackupPreview = importer.previewBackupFolder(files, password)

    /** H12: see [DocumentImporter.restoreBackupFolder]; a replaced document goes to the Recycle bin. */
    suspend fun restoreBackupFolder(
        files: List<BackupFile>, password: String, choice: DuplicateChoice, onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): FolderRestoreOutcome = importer.restoreBackupFolder(files, password, choice, moveToTrash = { id -> trash.moveToTrash(id) }, onProgress = onProgress)

    /** Rebuilds documents whose files are on the device but whose records are gone; returns how many came back. */
    suspend fun recoverOrphanedDocuments(): Int = recovery.recoverOrphanedDocuments()
    /** O15: half-finished imports, offered for deletion in Settings > Backup (never deleted without the user's yes). */
    suspend fun unfinishedImportUsage(): UnfinishedImports = recovery.unfinishedImportUsage()
    suspend fun deleteUnfinishedImports(): Int = recovery.deleteUnfinishedImports()

    /** R289: the message for a library found corrupt at start-up, once, or null. */
    suspend fun takeLibraryRecoveryMessageRes(): Int? = withContext(Dispatchers.IO) { db.takeRecoveryMessageRes() }

    // ---- A library an older build moved aside, readable again by this one
    @Volatile private var movedAsideDeferred = false

    /** The library to offer back, or null when there is none or the user chose "Not now" in this session. */
    suspend fun movedAsideLibrary(): MovedAsideLibrary? =
        if (movedAsideDeferred) null else withContext(Dispatchers.IO) { db.movedAsideLibraries().firstOrNull() }
    fun deferMovedAsideLibrary() { movedAsideDeferred = true }
    suspend fun restoreMovedAsideLibrary(library: MovedAsideLibrary): Int = withContext(Dispatchers.IO) { db.restoreMovedAsideLibrary(library) }
    suspend fun declineMovedAsideLibrary(library: MovedAsideLibrary) = withContext(Dispatchers.IO) { db.declineMovedAsideLibrary(library) }

    // ---- PageEditor
    /** With `textLater`, here and in the three below, the pages keep their text for now; [readTextBehind] reads it again. */
    suspend fun applyFilter(documentId: String, pageId: String, filter: PageFilter, textLater: Boolean = false) =
        editor.applyFilter(documentId, pageId, filter, textLater)
    suspend fun applyFilterToAll(documentId: String, filter: PageFilter, textLater: Boolean = false) =
        editor.applyFilterToAll(documentId, filter, textLater)
    /** Reads the text of one page an edit left for later; false when [documentId] has none. */
    suspend fun readTextBehind(documentId: String): Boolean = editor.readTextBehind(documentId)
    suspend fun rotatePage(documentId: String, pageId: String) = editor.rotatePage(documentId, pageId)
    suspend fun rereadPage(documentId: String, pageId: String): Boolean = editor.rereadPage(documentId, pageId)
    suspend fun applyCrop(documentId: String, pageId: String, crop: CropQuad) = editor.applyCrop(documentId, pageId, crop)
    suspend fun applyAdjustments(
        documentId: String,
        pageId: String,
        adjustments: PageAdjustments,
        textLater: Boolean = false
    ) =
        editor.applyAdjustments(documentId, pageId, adjustments, textLater)
    suspend fun applyAdjustmentsToAll(
        documentId: String,
        pageId: String,
        adjustments: PageAdjustments,
        textLater: Boolean = false
    ) =
        editor.applyAdjustmentsToAll(documentId, pageId, adjustments, textLater)
    suspend fun resetPage(documentId: String, pageId: String) = editor.resetPage(documentId, pageId)
    suspend fun markupBase(documentId: String, pageId: String): File = editor.markupBase(documentId, pageId)
    suspend fun replaceAnnotations(
        documentId: String,
        pageId: String,
        annotations: List<PageAnnotation>
    ) =
        editor.replaceAnnotations(documentId, pageId, annotations)
    suspend fun addTextAnnotation(documentId: String, pageId: String, text: String, placement: com.example.scanpro.model.TextPlacement? = null) =
        editor.addTextAnnotation(documentId, pageId, text, placement)
    suspend fun addHighlight(documentId: String, pageId: String) = editor.addHighlight(documentId, pageId)
    suspend fun addRedaction(documentId: String, pageId: String) = editor.addRedaction(documentId, pageId)
    suspend fun removeLastAnnotation(documentId: String, pageId: String) = editor.removeLastAnnotation(documentId, pageId)
    suspend fun replaceText(
        documentId: String,
        pageId: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        text: String
    ) =
        editor.replaceText(documentId, pageId, left, top, right, bottom, text)
    suspend fun erase(
        documentId: String,
        pageId: String,
        strokesByBrush: Map<Float, List<List<NormalizedPoint>>>
    ) =
        editor.erase(documentId, pageId, strokesByBrush)
    suspend fun stampSignature(
        documentId: String,
        pageId: String,
        signature: Bitmap,
        placement: SignaturePlacement? = null
    ) =
        editor.stampSignature(documentId, pageId, signature, placement)
    suspend fun addWatermark(documentId: String, style: WatermarkStyle) = editor.addWatermark(documentId, style)
    suspend fun updatePageOcrText(documentId: String, pageId: String, text: String) = editor.updatePageOcrText(documentId, pageId, text)
    suspend fun reOcrDocument(id: String, script: OcrScript? = null): Int = editor.reOcrDocument(id, script)
    suspend fun restoreUndoHistory(documentId: String) = editor.restoreHistory(documentId)
    suspend fun undo(documentId: String): Boolean = editor.undo(documentId)
    suspend fun redo(documentId: String): Boolean = editor.redo(documentId)
    // A removed page still offered for Undo keeps its signatures too.
    suspend fun cleanUnusedSignatures(documentId: String) =
        editor.cleanUnusedSignatures(documentId, listOfNotNull(organiser.pendingRemovedPage(documentId)))

    // ---- PageOrganiser
    suspend fun movePage(documentId: String, pageId: String, delta: Int) = organiser.movePage(documentId, pageId, delta)
    suspend fun duplicatePage(documentId: String, pageId: String) = organiser.duplicatePage(documentId, pageId)
    suspend fun extractPage(documentId: String, pageId: String): ScanDocument = organiser.extractPage(documentId, pageId)
    suspend fun mergeDocuments(primaryId: String, secondaryId: String, secondaryFirst: Boolean = false): ScanDocument =
        organiser.mergeDocuments(primaryId, secondaryId, secondaryFirst)
    suspend fun splitBookSpread(
        documentId: String,
        pageId: String,
        splitFraction: Float = 0.5f
    ) =
        organiser.splitBookSpread(documentId, pageId, splitFraction)
    suspend fun appendImages(
        documentId: String,
        imageUris: List<Uri>,
        crops: List<CropQuad> = emptyList(),
        filters: List<PageFilter> = emptyList(),
        adjustments: List<PageAdjustments?> = emptyList()
    ) =
        organiser.appendImages(documentId, imageUris, crops, filters, adjustments)
    suspend fun replacePage(
        documentId: String,
        pageId: String,
        imageUri: Uri,
        crop: CropQuad,
        filter: PageFilter,
        adjustments: PageAdjustments? = null
    ) =
        organiser.replacePage(documentId, pageId, imageUri, crop, filter, adjustments)
    suspend fun deletePage(documentId: String, pageId: String) = organiser.deletePage(documentId, pageId)
    suspend fun restoreRemovedPage(documentId: String): Boolean = organiser.restoreRemovedPage(documentId)
    fun purgeRemovedPage(documentId: String, pageId: String? = null) = organiser.purgeRemovedPage(documentId, pageId)
    suspend fun duplicateDocument(documentId: String): ScanDocument = organiser.duplicateDocument(documentId)
    suspend fun splitIntoPageDocuments(id: String): Int = organiser.splitIntoPageDocuments(id)

    // Exports live in [DocumentExporter]; these keep the repository's public surface unchanged.
    suspend fun exportPng(id: String): List<File> = exporter.exportPng(id)

    suspend fun estimatePdfSizes(id: String, pageIds: Set<String>): Map<PdfQuality, Long> = exporter.estimatePdfSizes(id, pageIds)

    suspend fun exportPdfSelection(id: String, pageIds: Set<String>, quality: PdfQuality, maxBytes: Long?): File =
        exporter.exportPdfSelection(id, pageIds, quality, maxBytes)

    suspend fun exportIdCopy(id: String): File = exporter.exportIdCopy(id)
    suspend fun exportIdShare(id: String, request: com.example.scanpro.imaging.IdShare.Request): File = exporter.exportIdShare(id, request)
    /** D4: the words on a page picture, read on the phone (Latin script reads the digits of any ID). */
    suspend fun recogniseWords(imagePath: String): List<com.example.scanpro.model.OcrWord> =
        store.ocr.recognizeDetailed(File(imagePath), com.example.scanpro.model.OcrScript.LATIN).words

    suspend fun exportLongImage(id: String): File = exporter.exportLongImage(id)

    suspend fun exportOcrText(id: String): File = exporter.exportOcrText(id)

    suspend fun exportWord(id: String): File = exporter.exportWord(id)

    suspend fun exportExcel(id: String): File = exporter.exportExcel(id)

    suspend fun exportPasswordProtectedPdf(id: String, password: String): File = exporter.exportPasswordProtectedPdf(id, password)

    suspend fun exportEncryptedBackup(id: String, password: String): Pair<File, Boolean> = exporter.exportEncryptedBackup(id, password)

    suspend fun backupAll(
        treeUri: Uri, password: String, subfolder: String? = null, resume: BackupResume? = null,
        listedFolders: List<String> = emptyList(), onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): BackupOutcome = exporter.backupAll(treeUri, password, subfolder, resume, listedFolders, onProgress)
}

