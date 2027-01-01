package com.example.scanpro.data

import com.example.scanpro.model.hasCurrentPdf
import com.example.scanpro.model.stalePdfMarker
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import android.content.Context
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.OcrEngine
import com.example.scanpro.imaging.PdfExporter
import com.example.scanpro.imaging.ThumbnailStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import android.os.Looper
import com.example.scanpro.BuildConfig

internal const val MAX_TITLE_LENGTH = 120
/** Folder names are cut to this wherever they are set (F293: restored backups too). */
internal const val MAX_FOLDER_LENGTH = 80
/** Tags per document, as Edit tags keeps them; and a bound on one tag's length for restored backups. */
internal const val MAX_TAGS = 20
internal const val MAX_TAG_LENGTH = 80
/** The current time in milliseconds; one definition for the data layer instead of a private copy per class. */
internal fun now() = System.currentTimeMillis()
internal const val MAX_IMPORT_BYTES = 300L * 1024 * 1024

/** Draws [source] with a page's settings into [destination]; see [DocumentStore.pageRenderer]. */
internal fun interface PageRenderer {
    fun render(
        source: File,
        destination: File,
        filter: PageFilter,
        manualRotationDegrees: Int,
        crop: CropQuad,
        adjustments: PageAdjustments,
        annotations: List<PageAnnotation>
    )
}

/**
 * What every document operation shares: the database, the per-document PDF locks, the undo history, saving
 * pages without rebuilding the PDF, rebuilding it, and drawing and reading a page again (R9). The other
 * classes in this package (DocumentCatalog, DocumentTrash, DocumentImporter, PageEditor, PageOrganiser) are built on it.
 */
internal class DocumentStore(
    val context: Context,
    val db: DocumentDatabase,
    val ocr: OcrEngine,
    val settings: SettingsStore,
) {
    // Lazy: Hilt builds this on the main thread at start-up, and the first filesDir access reads from disk.
    val rootDir: File by lazy { File(context.filesDir, "documents").apply { mkdirs() } }


    /**
     * Per-document locks that serialise page saves with PDF rebuilds, so a rebuild never publishes a PDF
     * older than the pages, and a long rebuild of one document doesn't block edits to another.
     */
    internal val pdfLocks = ConcurrentHashMap<String, Any>()

    /** One page edit per document at a time, so two edits never draw the same image at once (R185). */
    private val editLocks = ConcurrentHashMap<String, Mutex>()
    internal val metadataLock = MetadataLock()
    internal fun editLock(documentId: String): Mutex = editLocks.computeIfAbsent(documentId) { Mutex() }

    /** Steps are saved to `undo.json` in the document's folder (UndoStore), except in locked folders, the bin or after a redaction. */
    internal val history = EditHistory(
        persistence = UndoStore(
            documentOf = { id -> db.loadDocument(id) },
            // The cached set (W6-B): no DataStore read per save. This runs on the undo writer's thread; until the first
            // read has finished the answer is "unknown" (null): UndoStore then writes nothing and keeps what is saved.
            isLocked = { doc ->
                if (doc.folderName.isBlank()) false
                else settings.lockedFoldersNowOrWait(LOCKED_FOLDERS_WAIT_MS)
                    ?.any { it.trim().equals(doc.folderName.trim(), ignoreCase = true) }
            }
        )
    )

    init {
        // Starts the locked-folder cache off the main thread, so it is filled before the first undo save.
        settings.lockedFoldersNow
    }

    /** Tests can set this to throw before saving, to check clean-up when a save fails. */
    internal var onBeforeSave: ((ScanDocument) -> Unit)? = null

    /** Draws a page from its photo; a property so tests can stand in for the native image pipeline. */
    internal var pageRenderer: PageRenderer = PageRenderer { source, destination, filter, manualRotationDegrees, crop, adjustments, annotations ->
        ImageProcessor.renderPage(source, destination, filter, manualRotationDegrees, crop, adjustments, annotations)
    }

    /** Writes a document's PDF; a property so tests can stand in for android.graphics.pdf, which Robolectric cannot run. */
    internal var pdfWriter: (pages: List<ScanPage>, destination: File, document: ScanDocument) -> Unit = { pages, destination, document ->
        PdfExporter.export(
            pages = pages,
            destination = destination,
            quality = document.pdfQuality,
            pageSize = document.pdfPageSize,
            searchable = document.searchablePdf,
            pageNumbers = document.pageNumbers
        )
    }

    internal fun pdfLock(documentId: String): Any = pdfLocks.computeIfAbsent(documentId) { Any() }

    internal fun createFromPages(
        sourcePages: List<ScanPage>,
        title: String,
        quality: PdfQuality,
        pageSize: PdfPageSize,
        searchable: Boolean,
        pageNumbers: Boolean,
        mode: ScanMode,
        /** The document the pages come from: its folder, tags, favourite mark and OCR script carry over. */
        like: ScanDocument? = null
    ): ScanDocument {
        userRequire(sourcePages.isNotEmpty(), R.string.err_document_has_no_pages)
        val created = now()
        val id = UUID.randomUUID().toString()
        val folder = File(rootDir, id).apply { mkdirs() }
        try {
            val pages = sourcePages.mapIndexed { index, source -> copyFlattenedPage(source, id, folder, index) }
            val pdf = File(folder, "document.pdf")
            val doc = ScanDocument(
                id = id,
                title = title,
                createdAt = created,
                updatedAt = created,
                pdfPath = pdf.absolutePath,
                pages = pages,
                sizeBytes = 0,
                pdfQuality = quality,
                pdfPageSize = pageSize,
                searchablePdf = searchable,
                pageNumbers = pageNumbers,
                scanMode = mode,
                folderName = like?.folderName.orEmpty(),
                tags = like?.tags.orEmpty(),
                isFavorite = like?.isFavorite ?: false,
                ocrScript = like?.ocrScript ?: OcrScript.LATIN
            )
            return regenerateAndSave(doc)
        } catch (error: Throwable) {
            folder.deleteRecursively()
            throw error
        }
    }

    /**
     * Runs a change that redraws pages and then saves them. Each page is added to `touched` before it is drawn;
     * if any step fails, the save included, those pages are drawn again as they are saved, so no image is left
     * showing an edit the database never recorded.
     */
    internal suspend fun <T> allOrNothing(block: suspend (touched: MutableList<ScanPage>) -> T): T {
        val touched = mutableListOf<ScanPage>()
        try {
            return block(touched)
        } catch (error: Throwable) {
            touched.forEach { page ->
                runCatching {
                    pageRenderer.render(
                        File(page.sourcePath), File(page.imagePath), page.filter, page.rotationDegrees,
                        page.crop, page.adjustments, page.annotations
                    )
                }
            }
            throw error
        }
    }

    /** Writes the stale-PDF marker of an existing document before one of its page images is replaced (S15). */
    internal fun markPdfStaleBeforeRedraw(documentId: String) {
        val folder = File(rootDir, documentId)
        if (!folder.isDirectory || !db.hasDocument(documentId)) return
        runCatching { File(folder, "document.pdf.stale").createNewFile() }
    }

    /**
     * Renders the page and, when [runOcr], reads its text again. [wordsMoved] is false for an edit that leaves every
     * word where it was (a filter, the sliders), so earlier word boxes stay valid. [redactionChanged] means a redaction was added,
     * moved or removed: the page is then always read again, even over hand-corrected text, because the old text
     * may include words that are now covered. [onTextFailure] is told why the text could not be read; the page is still returned.
     */
    internal suspend fun renderAndOcr(page: ScanPage, runOcr: Boolean = true, redactionChanged: Boolean = false, script: OcrScript? = null, wordsMoved: Boolean = true, onTextFailure: ((Exception) -> Unit)? = null): ScanPage {
        ThumbnailStore.forget(context, page.imagePath)
        // Marker first (S15): a kill between the new picture landing and the record being saved must not leave the PDF
        // looking current while a page image has changed. A needless rebuild is the worst a stray marker costs. A
        // document still being created has no record and no PDF yet, so it needs none.
        markPdfStaleBeforeRedraw(page.documentId)
        pageRenderer.render(
            source = File(page.sourcePath),
            destination = File(page.imagePath),
            filter = page.filter,
            manualRotationDegrees = page.rotationDegrees,
            crop = page.crop,
            adjustments = page.adjustments,
            annotations = page.annotations
        )
        // The image is new, so the page's revision moves on; a slow step that started from the old one is discarded (R185).
        val drawn = page.copy(imageRevision = page.imageRevision + 1)
        val hasRedaction = page.annotations.any { it.hidesContent }
        // Corrected text is the user's work: keep it through edits, unless a redaction changed. Its word boxes
        // belong to the old image, though, so a redraw that may move the words leaves the text unpositioned (R184).
        if (page.ocrEdited && !redactionChanged) return if (runOcr && wordsMoved) drawn.copy(ocrWords = emptyList()) else drawn
        return if (runOcr || redactionChanged) {
            // A document being created has no row yet; its builder passes the script it will be saved with.
            val script = script ?: db.loadOcrScript(page.documentId) ?: OcrScript.LATIN
            // Recognition runs on the flattened image, where covered text is gone. If it fails and the words may have
            // moved (crop, rotate, reset) or a redaction was added, the page must not keep the old text and word boxes:
            // they describe the previous image, and after a redaction they include what was covered (R184). A filter,
            // an adjustment or a signature leaves every word where it was, so a failed read keeps what the page had. Not runCatching: that would swallow a cancellation (Stop, or the system stopping an
            // import worker) and the edit or import would be saved anyway.
            val read = try {
                ocr.recognizeDetailed(File(page.imagePath), script)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onTextFailure?.invoke(error)
                null
            }
            when {
                read != null -> drawn.copy(ocrEdited = false, ocrText = read.text, ocrWords = read.words)
                wordsMoved || hasRedaction -> drawn.copy(ocrEdited = false, ocrText = "", ocrWords = emptyList())
                else -> drawn.copy(ocrEdited = false)
            }
        } else drawn
    }

    /**
     * [updated] is a page turned a quarter clockwise: its finished picture is turned as it is, and its words with it (F1016). Null when
     * that cannot be done; the page is then drawn from its photo. The text is read again later, quietly: see [PageEditor.rereadPage].
     */
    internal fun turnedPage(updated: ScanPage): ScanPage? {
        val picture = File(updated.imagePath)
        ThumbnailStore.forget(context, updated.imagePath)
        markPdfStaleBeforeRedraw(updated.documentId)
        if (!ImageProcessor.turnPage(picture)) return null
        return updated.copy(
            imageRevision = updated.imageRevision + 1,
            ocrWords = updated.ocrWords.map { it.copy(left = 1f - it.bottom, top = it.left, right = 1f - it.top, bottom = it.right) }
        )
    }

    /** One page's result from a step that began with [snapshot]; [imageEdit] is false for a step that only reads text. */
    internal class PageChange(val snapshot: ScanPage, val updated: ScanPage, val imageEdit: Boolean = true)

    /** The page was redrawn by someone else since this edit read it; [current] is the page as saved now. */
    internal class PageChangedException(val current: ScanPage) : RuntimeException("page changed during edit")

    /** The page set or order changed since a structural step read the document; [currentPages] is what is saved now. */
    internal class PageSetChangedException(val currentPages: List<ScanPage>) : RuntimeException("page set changed during edit")

    /** What [commitPages] did: the document as it was, as it is now, and the pages whose text result was dropped. */
    internal class Commit(val before: ScanDocument, val saved: ScanDocument, val dropped: List<String>)

    /**
     * Saves [changes] into the document as it is now, not as the step first read it (R185): a rename, favourite,
     * move or edit to another page made meanwhile stays. A change applies only while the page's image revision still
     * matches its snapshot; a text-only change from a stale snapshot is dropped, text saved since the snapshot is kept over an image edit's older read, and an image edit of a redrawn page fails with
     * [PageChangedException] rather than overwrite a newer image. [transform] adjusts the current document first.
     */
    /**
     * Saves a step that changes the page set or order (move, add, remove, replace, split, undo, redo) into the document
     * as it is now (R188). [snapshot] is what the step read and [newPages] what it wants. The document's own fields
     * (title, favourite, tags, folder) come from the current document, and a page the step left alone keeps its current
     * version, so a rename or a text correction made meanwhile stays. If the page set or order changed meanwhile, or a
     * page the step changed was redrawn meanwhile, nothing is saved and [PageSetChangedException] says so.
     */
    internal fun commitStructure(snapshot: ScanDocument, newPages: List<ScanPage>, transform: (ScanDocument) -> ScanDocument = { it }): ScanDocument =
        synchronized(pdfLock(snapshot.id)) { underMetadataLock {
            val current = requireDocument(snapshot.id)
            fun order(d: ScanDocument) = d.pages.sortedBy { it.position }.map { it.id }
            if (order(snapshot) != order(current)) throw PageSetChangedException(current.pages)
            val snapById = snapshot.pages.associateBy { it.id }
            val curById = current.pages.associateBy { it.id }
            val merged = newPages.map { np ->
                val sp = snapById[np.id] ?: return@map np // added by this step
                val cp = curById.getValue(np.id)
                // Only moved: the current version, in its new place.
                if (np.copy(position = sp.position) == sp) return@map cp.copy(position = np.position)
                if (cp.imageRevision != sp.imageRevision) throw PageSetChangedException(current.pages)
                // Drawn again (replaced, split, restored by undo): a new image revision, so slow reads of the old one are dropped.
                if (sameRendering(np, sp)) np else np.copy(imageRevision = cp.imageRevision + 1)
            }
            saveWithStalePdf(transform(current).copy(pages = merged, updatedAt = now()), stored = current.pages)
        } }

    internal fun commitPages(documentId: String, changes: List<PageChange>, transform: (ScanDocument) -> ScanDocument = { it }): Commit =
        synchronized(pdfLock(documentId)) { underMetadataLock {
            val current = requireDocument(documentId)
            val byId = changes.associateBy { it.snapshot.id }
            val dropped = mutableListOf<String>()
            val pages = current.pages.map { page ->
                val change = byId[page.id] ?: return@map page
                if (page.imageRevision != change.snapshot.imageRevision) {
                    if (change.imageEdit) throw PageChangedException(page)
                    dropped += page.id
                    return@map page
                }
                var next = change.updated
                val snap = change.snapshot
                // The page's text changed since the step read it: the user corrected it, or another step read it again.
                val textChanged = page.ocrText != snap.ocrText || page.ocrEdited != snap.ocrEdited || page.ocrWords != snap.ocrWords
                // A redaction always reads the page again and replaces corrections: the old text may include covered words.
                val redactionChanged = next.annotations.filter { it.hidesContent } != snap.annotations.filter { it.hidesContent }
                if (textChanged && !redactionChanged) {
                    // Text saved meanwhile is kept, never replaced by this step's older read (a hand correction made
                    // while a filter or a re-read waited on recognition would otherwise be lost).
                    if (!change.imageEdit) {
                        dropped += page.id
                        return@map page
                    }
                    val wordsMoved = next.rotationDegrees != snap.rotationDegrees || next.crop != snap.crop
                    next = next.copy(ocrText = page.ocrText, ocrEdited = page.ocrEdited, ocrWords = if (wordsMoved) emptyList() else page.ocrWords)
                }
                next.copy(position = page.position)
            }
            Commit(current, saveWithStalePdf(transform(current).copy(pages = pages, updatedAt = now()), stored = current.pages), dropped)
        } }

    /**
     * Runs [block] holding [metadataLock], the lock a rename, favourite, move or bin change writes under. A commit saves
     * the whole document row, so without it a rename landing between the commit's read and its write was written back
     * as the old title (B10). Taken inside the document's PDF lock, so a commit waiting for a long PDF rebuild does not
     * hold up every rename in the library meanwhile (review batch 3, m1); no holder of [metadataLock] takes a PDF lock.
     * Lock order: PDF lock, then metadata lock. A plain lock since W6-B, so no runBlocking here.
     */
    private fun <T> underMetadataLock(block: () -> T): T = metadataLock.withLock(block)

    internal suspend fun mutateDocument(id: String, block: (ScanDocument) -> ScanDocument) =
        withContext(Dispatchers.IO) {
            // Metadata-only change: update the document row without rewriting every page and search row, and without
            // reading them either: [block] gets the record with an empty page list (renaming or filing a long document
            // decoded the text and word boxes of all its pages first).
            // One at a time: the row is read, changed and written whole, so two of these at once (a rename and a move
            // to the bin) would have the later write undo the earlier change.
            metadataLock.withLock { db.saveDocumentMetadata(block(requireHeader(id))) }
        }

    /**
     * Saves page edits without rebuilding the PDF. Rebuilding re-decodes every page, so doing it on each
     * filter, rotate or markup made edits slow on long documents. The PDF is marked stale (the old file is
     * kept as a fallback) and rebuilt once by [ensurePdf] when it's next needed: share, open, print, save,
     * or leaving the document. [stored] is the pages as they are in the database, when the caller holds the locks and has
     * just read them.
     */
    internal fun saveWithStalePdf(document: ScanDocument, keepUpdatedAt: Boolean = false, stored: List<ScanPage>? = null): ScanDocument {
        onBeforeSave?.invoke(document)
        val sorted = document.pages.sortedBy { it.position }
        userRequire(sorted.isNotEmpty(), R.string.err_document_has_no_pages)
        val final = document.copy(pages = sorted, updatedAt = if (keepUpdatedAt) document.updatedAt else now())
        // Under the document's lock so a concurrent rebuild can't finish after this and look current.
        synchronized(pdfLock(final.id)) {
            // Marker first: if the process dies between the two steps, the PDF is rebuilt needlessly
            // rather than an outdated PDF being treated as current.
            final.stalePdfMarker.createNewFile()
            db.saveDocument(final, stored)
        }
        return final
    }

    /**
     * Changes a document's PDF settings: the PDF is marked stale and only the settings columns are written, under the
     * PDF lock and then [metadataLock], with the document read inside them. Saving a whole row read earlier would undo a
     * page-text commit landing in between (the pattern R185 and B10 removed).
     */
    internal suspend fun mutatePdfSettings(id: String, block: (ScanDocument) -> ScanDocument) {
        withContext(Dispatchers.IO) {
            synchronized(pdfLock(id)) {
                // Marker first, as in saveWithStalePdf: a stop in between rebuilds needlessly rather than keeping an outdated PDF.
                requireHeader(id).stalePdfMarker.createNewFile()
                metadataLock.withLock { db.savePdfSettings(block(requireHeader(id)).copy(updatedAt = now())) }
            }
        }
    }

    internal fun ensurePdfNow(id: String): ScanDocument = synchronized(pdfLock(id)) {
        // Reload inside the lock so the rebuild always uses the latest saved pages.
        val doc = requireDocument(id)
        if (doc.hasCurrentPdf()) return@synchronized doc
        val size = writePdf(doc)
        // Only the size column changes. Writing the whole row would undo a rename, favourite or trash
        // made while this rebuild ran, and a deferred rebuild keeps the document's place in Recent.
        db.updateSize(doc.id, size)
        doc.copy(sizeBytes = size)
    }

    /** Builds the PDF beside the real file and renames it into place; returns its size. */
    internal fun writePdf(document: ScanDocument): Long {
        val sorted = document.pages.sortedBy { it.position }
        userRequire(sorted.isNotEmpty(), R.string.err_document_has_no_pages)
        val pdf = File(document.pdfPath)
        // Write beside the real file and rename, so an interrupted build never leaves a partial
        // PDF that would later be mistaken for an up-to-date one.
        val partial = File(pdf.parentFile, "${pdf.name}.partial")
        try {
            pdfWriter(sorted, partial, document)
            // rename() replaces the old file atomically, so there is never a moment with no PDF.
            userRequire(partial.renameTo(pdf), R.string.err_could_not_save_pdf)
            document.stalePdfMarker.delete()
        } finally {
            partial.delete()
        }
        return pdf.length()
    }

    /**
     * Rebuilds [id]'s PDF with the compact exporter and keeps the new file only when it is smaller, so a PDF written
     * the old, lossless way (several times larger than needed) shrinks and nothing ever grows. Returns the bytes saved.
     * A document with edits waiting is rebuilt by [ensurePdfNow] instead, which also clears its stale marker.
     */
    internal fun compactPdf(id: String): Long = synchronized(pdfLock(id)) {
        val doc = requireDocument(id)
        val pdf = File(doc.pdfPath)
        if (!pdf.isFile) return@synchronized 0L
        val before = pdf.length()
        if (doc.stalePdfMarker.exists()) {
            ensurePdfNow(id)
            return@synchronized (before - File(doc.pdfPath).length()).coerceAtLeast(0L)
        }
        val partial = File(pdf.parentFile, "${pdf.name}.partial")
        try {
            PdfExporter.export(
                pages = doc.pages.sortedBy { it.position },
                destination = partial,
                quality = doc.pdfQuality,
                pageSize = doc.pdfPageSize,
                searchable = doc.searchablePdf,
                pageNumbers = doc.pageNumbers
            )
            val after = partial.length()
            // rename() replaces the old file atomically; only the size column changes, like a deferred rebuild.
            if (after in 1 until before && partial.renameTo(pdf)) {
                db.updateSize(id, after)
                before - after
            } else {
                0L
            }
        } finally {
            partial.delete()
        }
    }

    internal fun regenerateAndSave(document: ScanDocument, touch: Boolean = true): ScanDocument = synchronized(pdfLock(document.id)) {
        val sorted = document.pages.sortedBy { it.position }
        val size = writePdf(document)
        val final = document.copy(
            pages = sorted,
            sizeBytes = size,
            updatedAt = if (touch) now() else document.updatedAt
        )
        db.saveDocument(final)
        final
    }

    internal fun copyFlattenedPage(source: ScanPage, documentId: String, folder: File, position: Int): ScanPage {
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val newSource = File(sourceDir, "source_${position.toString().padStart(3, '0')}_$id.jpg")
        val newRendered = File(renderedDir, "page_${position.toString().padStart(3, '0')}_$id.jpg")
        File(source.imagePath).copyTo(newSource, overwrite = true)
        File(source.imagePath).copyTo(newRendered, overwrite = true)
        return ScanPage(
            id = id,
            documentId = documentId,
            position = position,
            sourcePath = newSource.absolutePath,
            imagePath = newRendered.absolutePath,
            // The copy is the same image, so its text, word positions and "corrected by hand" mark still apply.
            ocrText = source.ocrText,
            ocrEdited = source.ocrEdited,
            ocrWords = source.ocrWords
        )
    }

    internal fun normalize(pages: List<ScanPage>) = pages.mapIndexed { index, page -> page.copy(position = index) }

    /** Deletes a page's own image files (not its signature assets, which may be shared with history). */
    internal fun deletePageFiles(page: ScanPage) {
        File(page.sourcePath).delete()
        File(page.imagePath).delete()
        ThumbnailStore.forget(context, page.imagePath)
    }

    /** Deletes the image files behind signature annotations that are being removed. */
    internal fun deleteSignatureAssets(annotations: List<PageAnnotation>) {
        annotations.filter { it.type == AnnotationType.SIGNATURE && it.assetPath.isNotBlank() }
            .forEach { File(it.assetPath).delete() }
    }

    internal fun requireDocument(id: String) = db.loadDocument(id) ?: userError(R.string.err_document_not_found)

    /** The record with an empty page list, for changes that write no pages. */
    internal fun requireHeader(id: String) = db.loadHeader(id) ?: userError(R.string.err_document_not_found)

    internal fun deleteDocumentFilesAndRecord(doc: ScanDocument) {
        // The record goes first: a kill in between leaves unreachable files, not a record whose pages are gone, which
        // opens broken (audit E1). The folder is marked deleted before that, so the recovery tool never brings a
        // permanently deleted scan back from those files (S5): it finishes the delete instead.
        val folder = File(doc.pdfPath).parentFile
        folder?.let { DeletingMarker.start(it) }
        try {
            db.deleteDocument(doc.id)
        } catch (error: Throwable) {
            // The record stays, so the marker must go: Recover would otherwise delete a document still in the library.
            folder?.let { DeletingMarker.clear(it) }
            throw error
        }
        folder?.deleteRecursively()
        doc.pages.forEach { ThumbnailStore.forget(context, it.imagePath) }
    }

    /** Copies an imported file into app storage, refusing anything over [MAX_IMPORT_BYTES] so a huge share can't fill the device. Ends early in [FileLimits.stoppable]. */
    internal fun copyUri(source: Uri, destination: File) {
        destination.parentFile?.mkdirs()
        val stop = FileLimits.stopOfThisWork()
        // Refuse up front when the declared size of the file will not fit (R170); an unknown size is checked as it is copied.
        val declared = runCatching { context.contentResolver.openAssetFileDescriptor(source, "r", stop)?.use { it.length } }.getOrNull() ?: -1L
        stop?.throwIfCanceled()
        if (declared > 0) StorageSpace.requireFree(destination.parentFile, declared)
        try {
            FileLimits.copy(context, source, destination, MAX_IMPORT_BYTES)
        } catch (error: Throwable) {
            // Never leave a half-copied file behind: a full disk part-way through must not look like a finished import.
            destination.delete()
            throw error
        }
    }

}

/** True when both pages draw the same image: same photo, filter, turn, crop, adjustments and mark-up. */
internal fun sameRendering(a: ScanPage, b: ScanPage) =
    a.sourcePath == b.sourcePath && a.filter == b.filter && a.rotationDegrees == b.rotationDegrees &&
        a.crop == b.crop && a.adjustments == b.adjustments && a.annotations == b.annotations

/** How long an undo save waits, off the main thread, for the locked-folder setting's first read before counting it as locked. */
private const val LOCKED_FOLDERS_WAIT_MS = 2_000L

/**
 * The lock every whole-row write of a document's record takes (W6-B, replacing a coroutine Mutex that the page commits
 * could only take through runBlocking inside a `synchronized` PDF lock). A plain [ReentrantLock]: every holder runs
 * only database and file work under it and never suspends (the block is not a suspend lambda, so a suspending call
 * does not compile). Holders: [DocumentStore.commitPages], [DocumentStore.commitStructure],
 * [DocumentStore.mutateDocument], DocumentCatalog's folder rename and delete, and DocumentTrash.restore. Lock order: a
 * document's PDF lock, then this lock, then the bin's lock; nothing takes a PDF lock while holding this one.
 * Debug builds check that it is never taken on the main thread, where waiting for it would freeze the screen.
 */
internal class MetadataLock {
    private val lock = ReentrantLock()

    fun <T> withLock(block: () -> T): T {
        assertNotMainThread()
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    internal val isHeldByCurrentThread: Boolean get() = lock.isHeldByCurrentThread

    companion object {
        /** True where the check applies: debug builds. Tests may switch it to check the check itself. */
        @Volatile internal var checkMainThread: Boolean = BuildConfig.DEBUG

        internal fun assertNotMainThread() {
            if (checkMainThread && Looper.myLooper() == Looper.getMainLooper()) {
                throw IllegalStateException("Document metadata lock taken on the main thread")
            }
        }
    }
}
