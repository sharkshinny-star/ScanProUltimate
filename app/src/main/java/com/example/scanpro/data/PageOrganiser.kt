package com.example.scanpro.data

import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.MAX_PAGES
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import com.example.scanpro.core.text.takeWhole
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingPluralException
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.OcrResult
import com.example.scanpro.scanner.OpenCvScanProcessor
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private const val ERR_INVALID_DOCUMENT_FOLDER = "Invalid document folder"

/** Changes to which pages a document has and their order: move, copy, extract, merge, split, add, replace, remove (R9). */
internal class PageOrganiser(private val store: DocumentStore, private val trash: DocumentTrash) {
    private val ocr get() = store.ocr
    private val history get() = store.history
    private fun requireDocument(id: String) = store.requireDocument(id)

    /** Saves [pages] as [doc]'s new page list into the document as it is now (R188); fails if its pages changed meanwhile. */
    private fun commit(doc: ScanDocument, pages: List<ScanPage>, transform: (ScanDocument) -> ScanDocument = { it }): ScanDocument =
        try {
            store.commitStructure(doc, pages, transform)
        } catch (changed: DocumentStore.PageSetChangedException) {
            userError(R.string.err_page_changed)
        }
    private suspend fun renderAndOcr(page: ScanPage, runOcr: Boolean = true, redactionChanged: Boolean = false, script: OcrScript? = null) =
        store.renderAndOcr(page, runOcr, redactionChanged, script)
    private fun deletePageFiles(page: ScanPage) = store.deletePageFiles(page)
    private fun deleteSignatureAssets(annotations: List<PageAnnotation>) = store.deleteSignatureAssets(annotations)
    private fun deleteDocumentFilesAndRecord(doc: ScanDocument) = store.deleteDocumentFilesAndRecord(doc)
    private fun normalize(pages: List<ScanPage>) = store.normalize(pages)
    private fun copyFlattenedPage(source: ScanPage, documentId: String, folder: File, position: Int) =
        store.copyFlattenedPage(source, documentId, folder, position)
    private fun createFromPages(
        sourcePages: List<ScanPage>, title: String, quality: PdfQuality, pageSize: PdfPageSize, searchable: Boolean,
        pageNumbers: Boolean, mode: ScanMode, like: ScanDocument? = null
    ) = store.createFromPages(sourcePages, title, quality, pageSize, searchable, pageNumbers, mode, like)
    private suspend fun copyUri(source: Uri, destination: File) = FileLimits.stoppable { store.copyUri(source, destination) }

    suspend fun movePage(documentId: String, pageId: String, delta: Int) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val pages = doc.pages.asSequence().sortedBy { it.position }.toMutableList()
        val from = pages.indexOfFirst { it.id == pageId }
        if (from == -1) userError(R.string.err_page_not_found)
        val to = (from + delta).coerceIn(0, pages.lastIndex)
        if (to == from) return@withContext
        val moved = pages.removeAt(from)
        pages.add(to, moved)
        commit(doc, normalize(pages)).also { history.record(doc.id, doc.pages) }
    }

    suspend fun duplicatePage(documentId: String, pageId: String) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val pages = doc.pages.asSequence().sortedBy { it.position }.toMutableList()
        val index = pages.indexOfFirst { it.id == pageId }
        userRequire(index >= 0, R.string.err_page_not_found)
        val folder = File(doc.pdfPath).parentFile ?: error(ERR_INVALID_DOCUMENT_FOLDER)
        val copy = copyFlattenedPage(pages[index], doc.id, folder, index + 1)
        pages.add(index + 1, copy)
        try {
            commit(doc, normalize(pages)).also { history.clear(doc.id) }
        } catch (error: Throwable) {
            // The copy was never recorded, so its files would stay behind unused.
            deletePageFiles(copy)
            throw error
        }
    }

    suspend fun extractPage(documentId: String, pageId: String): ScanDocument = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val page = doc.pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
        createFromPages(
            sourcePages = listOf(page),
            title = "${doc.title} - Page ${page.position + 1}",
            quality = doc.pdfQuality,
            pageSize = doc.pdfPageSize,
            searchable = doc.searchablePdf,
            pageNumbers = false,
            mode = doc.scanMode,
            like = doc
        )
    }

    suspend fun mergeDocuments(primaryId: String, secondaryId: String, secondaryFirst: Boolean = false): ScanDocument = withContext(Dispatchers.IO) {
        userRequire(primaryId != secondaryId, R.string.err_choose_different_document)
        val first = requireDocument(primaryId)
        val second = requireDocument(secondaryId)
        // The same limit as adding pages: two 300-page documents made a 600-page one that later edits could not save.
        if (first.pages.size + second.pages.size > MAX_PAGES) throw UserFacingPluralException(R.plurals.err_document_page_limit, MAX_PAGES, MAX_PAGES)
        createFromPages(
            sourcePages = mergedPageOrder(first.pages.sortedBy { it.position }, second.pages.sortedBy { it.position }, secondaryFirst),
            title = (if (secondaryFirst) "${second.title} + ${first.title}" else "${first.title} + ${second.title}").takeWhole(120),
            quality = first.pdfQuality,
            pageSize = first.pdfPageSize,
            searchable = first.searchablePdf,
            pageNumbers = first.pageNumbers,
            mode = first.scanMode,
            like = first
        )
    }

    /** Splits a two-page spread at [splitFraction] of its width (0.5 is the centre; move it for off-centre books). */
    suspend fun splitBookSpread(documentId: String, pageId: String, splitFraction: Float = 0.5f) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val pages = doc.pages.asSequence().sortedBy { it.position }.toMutableList()
        val index = pages.indexOfFirst { it.id == pageId }
        userRequire(index >= 0, R.string.err_page_not_found)
        val page = pages[index]
        val bitmap = ImageProcessor.decodeScaled(page.imagePath, 3800) ?: userError(R.string.err_could_not_decode_page)
        if (bitmap.width < 500) {
            bitmap.recycle()
            userError(R.string.err_page_too_narrow_to_split)
        }
        val folder = File(doc.pdfPath).parentFile ?: error(ERR_INVALID_DOCUMENT_FOLDER)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }

        // Kept outside the try so halves written before a failure can be removed again.
        var left: ScanPage? = null
        var right: ScanPage? = null
        val saved = try {
            val (leftHalf, rightHalf) = try {
                makeHalf(bitmap, left = true, splitFraction, doc.id, index, sourceDir, renderedDir, doc.ocrScript).also { left = it } to
                    makeHalf(bitmap, left = false, splitFraction, doc.id, index, sourceDir, renderedDir, doc.ocrScript).also { right = it }
            } finally {
                bitmap.recycle()
            }
            pages.removeAt(index)
            pages.add(index, rightHalf)
            pages.add(index, leftHalf)
            commit(doc, normalize(pages)) { it.copy(scanMode = ScanMode.BOOK) }
        } catch (error: Throwable) {
            // Halves that were never recorded would stay behind unused.
            left?.let(::deletePageFiles)
            right?.let(::deletePageFiles)
            throw error
        }
        // Steps from before the split refer to a page that no longer exists.
        history.clear(doc.id)
        // Delete the original spread only once both halves are saved.
        File(page.sourcePath).delete()
        File(page.imagePath).delete()
        deleteSignatureAssets(page.annotations)
        saved
    }

    suspend fun appendImages(
        documentId: String,
        imageUris: List<Uri>,
        /** From the camera's review screen, one per photo; missing entries are detected or left as they are. */
        crops: List<CropQuad> = emptyList(),
        filters: List<PageFilter> = emptyList(),
        adjustments: List<PageAdjustments?> = emptyList()
    ) = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) return@withContext
        val doc = requireDocument(documentId)
        if (doc.pages.size + imageUris.size > MAX_PAGES) throw UserFacingPluralException(R.plurals.err_document_page_limit, MAX_PAGES, MAX_PAGES)
        val folder = File(doc.pdfPath).parentFile ?: error(ERR_INVALID_DOCUMENT_FOLDER)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        val start = doc.pages.size
        val newPages = mutableListOf<ScanPage>()
        try {
            imageUris.forEachIndexed { offset, uri ->
                coroutineContext.ensureActive()
                val position = start + offset
                val pageId = UUID.randomUUID().toString()
                val source = File(sourceDir, "source_${position.toString().padStart(3, '0')}_$pageId.jpg")
                val rendered = File(renderedDir, "page_${position.toString().padStart(3, '0')}_$pageId.jpg")
                val page = ScanPage(
                    id = pageId,
                    documentId = doc.id,
                    position = position,
                    sourcePath = source.absolutePath,
                    imagePath = rendered.absolutePath
                )
                // Listed before copying, so a photo that fails half-way is cleaned up with the rest.
                newPages += page
                copyUri(uri, source)
                // The outline confirmed on the camera's review screen, or one found here, so a photo of a page on a
                // desk comes in cropped and straight.
                val crop = crops.getOrNull(offset) ?: runCatching { OpenCvScanProcessor.detectCrop(source, OpenCvScanProcessor.minAreaFor(doc.scanMode), doc.scanMode) }.getOrDefault(CropQuad.DEFAULT)
                newPages[newPages.lastIndex] = renderAndOcr(
                    page.copy(
                        crop = crop,
                        filter = filters.getOrNull(offset) ?: page.filter,
                        adjustments = adjustments.getOrNull(offset)?.normalized() ?: page.adjustments
                    )
                )
            }
            commit(doc, doc.pages.sortedBy { it.position } + newPages).also { history.clear(doc.id) }
        } catch (error: Throwable) {
            // One photo that can't be read must not leave the others' files behind, recorded nowhere.
            newPages.forEach(::deletePageFiles)
            throw error
        }
    }

    /**
     * Swaps a page's photo for a new one taken in the camera. The page keeps its place; its mark-up, text
     * corrections and adjustments belonged to the old photo and are dropped, and OCR runs again.
     */
    suspend fun replacePage(documentId: String, pageId: String, imageUri: Uri, crop: CropQuad, filter: PageFilter, adjustments: PageAdjustments? = null) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val old = doc.pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
        val folder = File(doc.pdfPath).parentFile ?: error(ERR_INVALID_DOCUMENT_FOLDER)
        val sourceDir = File(folder, "source").apply { mkdirs() }
        val renderedDir = File(folder, "rendered").apply { mkdirs() }
        val newId = UUID.randomUUID().toString()
        val position = old.position
        val source = File(sourceDir, "source_${position.toString().padStart(3, '0')}_$newId.jpg")
        val rendered = File(renderedDir, "page_${position.toString().padStart(3, '0')}_$newId.jpg")
        val page = try {
            // Inside the try: a copy cut short (full phone, revoked access) left a partial file with no record.
            copyUri(imageUri, source)
            renderAndOcr(
                ScanPage(
                    id = newId,
                    documentId = doc.id,
                    position = position,
                    sourcePath = source.absolutePath,
                    imagePath = rendered.absolutePath,
                    crop = crop,
                    filter = filter,
                    adjustments = adjustments?.normalized() ?: store.settings.newPageAdjustments()
                )
            )
        } catch (error: Throwable) {
            source.delete()
            rendered.delete()
            throw error
        }
        val pages = doc.pages.map { if (it.id == pageId) page else it }
        try {
            commit(doc, normalize(pages.sortedBy { it.position }))
        } catch (error: Throwable) {
            // Not saved: the old page stays, and the new page's files would have had no record.
            source.delete()
            rendered.delete()
            throw error
        }
        history.clear(doc.id)
        purgeRemovedPage(documentId)
        deletePageFiles(old)
        deleteSignatureAssets(old.annotations)
    }

    /** A page removed from a document whose files are still on disk, so the removal can be undone. */
    private class RemovedPage(val documentId: String, val page: ScanPage, val index: Int)

    // At most one removed page per document is kept; removing another page, or the "Page removed"
    // message going away, purges the earlier one.
    private val removedPages = ConcurrentHashMap<String, RemovedPage>()

    /**
     * Removes a page but keeps its files until [purgeRemovedPage] (or the next removal) drops them, so
     * [restoreRemovedPage] can put it back. A document's last page sends the whole document to the
     * recycle bin instead, which has its own restore.
     */
    suspend fun deletePage(documentId: String, pageId: String) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val sorted = doc.pages.sortedBy { it.position }
        val index = sorted.indexOfFirst { it.id == pageId }
        if (index == -1) userError(R.string.err_page_not_found)
        if (doc.pages.size == 1) {
            trash.moveToTrash(documentId)
            return@withContext
        }
        val pages = normalize(sorted.filterNot { it.id == pageId } )
        val saved = commit(doc, pages)
        // The document's page set changed, so earlier steps no longer fit it.
        history.clear(doc.id)
        // The page's files stay until the undo window closes; see purgeRemovedPage.
        purgeRemovedPage(documentId)
        removedPages[documentId] = RemovedPage(documentId, sorted[index], index)
        RemovedPageMarker.write(sorted[index])
        saved
    }

    /** Puts the most recently removed page back where it was; false when there is nothing to restore. */
    suspend fun restoreRemovedPage(documentId: String): Boolean = withContext(Dispatchers.IO) {
        // The entry and its marker are cleared only after the commit: if it throws, Undo still works and the
        // page's files stay known.
        val removed = removedPages[documentId] ?: return@withContext false
        if (!File(removed.page.imagePath).isFile) {
            removedPages.remove(documentId, removed)
            RemovedPageMarker.clear(removed.page)
            return@withContext false
        }
        val doc = requireDocument(documentId)
        val pages = doc.pages.sortedBy { it.position }.toMutableList()
        if (pages.none { it.id == removed.page.id }) {
            pages.add(removed.index.coerceIn(0, pages.size), removed.page)
            commit(doc, normalize(pages))
        }
        RemovedPageMarker.clear(removed.page)
        history.clear(doc.id)
        removedPages.remove(documentId, removed)
        true
    }

    /**
     * Deletes the files of a removed page once it can no longer be restored. With [pageId], only that
     * page is purged, so a message going away late cannot drop a page removed after it.
     */
    /** The page removed from [documentId] that Undo can still bring back, if any. */
    fun pendingRemovedPage(documentId: String): ScanPage? = removedPages[documentId]?.page

    fun purgeRemovedPage(documentId: String, pageId: String? = null) {
        val current = removedPages[documentId] ?: return
        if (pageId != null && current.page.id != pageId) return
        val removed = removedPages.remove(documentId) ?: return
        deletePageFiles(removed.page)
        deleteSignatureAssets(removed.page.annotations)
        RemovedPageMarker.clear(removed.page)
    }

    /** A new document with copies of every page, for editing one version while keeping the other. */
    suspend fun duplicateDocument(documentId: String): ScanDocument = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        createFromPages(
            sourcePages = doc.pages.sortedBy { it.position },
            title = "${doc.title} copy".takeWhole(120),
            quality = doc.pdfQuality,
            pageSize = doc.pdfPageSize,
            searchable = doc.searchablePdf,
            pageNumbers = doc.pageNumbers,
            mode = doc.scanMode,
            like = doc
        )
    }

    suspend fun splitIntoPageDocuments(id: String): Int = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val created = mutableListOf<ScanDocument>()
        try {
            doc.pages.sortedBy { it.position }.forEachIndexed { index, page ->
                coroutineContext.ensureActive()
                created += createFromPages(
                    sourcePages = listOf(page),
                    title = "${doc.title} - ${index + 1}",
                    quality = doc.pdfQuality,
                    pageSize = doc.pdfPageSize,
                    searchable = doc.searchablePdf,
                    pageNumbers = false,
                    mode = doc.scanMode,
                    like = doc
                )
            }
        } catch (error: Throwable) {
            // All or nothing: a failure or a cancel part-way leaves no half set of page documents behind.
            created.forEach { partial -> runCatching { deleteDocumentFilesAndRecord(partial) } }
            throw error
        }
        doc.pages.size
    }

    private suspend fun makeHalf(
        bitmap: Bitmap,
        left: Boolean,
        splitFraction: Float,
        docId: String,
        index: Int,
        sourceDir: File,
        renderedDir: File,
        script: OcrScript
    ): ScanPage {
        val halfWidth = (bitmap.width * splitFraction).toInt().coerceIn(1, bitmap.width - 1)
        val x = if (left) 0 else halfWidth
        val width = if (left) halfWidth else bitmap.width - halfWidth
        val half = Bitmap.createBitmap(bitmap, x, 0, width, bitmap.height)
        val id = UUID.randomUUID().toString()
        // The position is in the name, as for every other page, so a document rebuilt from its folder keeps the halves in place.
        val source = File(sourceDir, "book_${index.toString().padStart(3, '0')}_$id.jpg")
        val rendered = File(renderedDir, "book_${index.toString().padStart(3, '0')}_$id.jpg")
        try {
            try {
                ImageProcessor.saveBitmapJpeg(half, source, 98)
                ImageProcessor.saveBitmapJpeg(half, rendered, 96)
            } finally {
                if (half !== bitmap) half.recycle()
            }
            val read = try {
                ocr.recognizeDetailed(rendered, script)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                OcrResult("", emptyList())
            }
            return ScanPage(
                id = id,
                documentId = docId,
                position = index,
                sourcePath = source.absolutePath,
                imagePath = rendered.absolutePath,
                ocrText = read.text,
                ocrWords = read.words
            )
        } catch (error: Throwable) {
            source.delete()
            rendered.delete()
            throw error
        }
    }
}

/**
 * A removed page's files wait for the Undo window, known only in memory (F293). If the app ends first they stayed on
 * disk for good, and Library Recovery, which reads a document's folder, brought the deleted page back. A small file in
 * the document's folder names them until they are restored or deleted; recovery skips and deletes what it names.
 */
internal object RemovedPageMarker {
    private const val PREFIX = ".removed_"

    private fun markerFor(page: ScanPage): File? =
        File(page.imagePath).parentFile?.parentFile?.let { File(it, PREFIX + page.id) }

    fun write(page: ScanPage) {
        runCatching { markerFor(page)?.writeText(listOf(page.imagePath, page.sourcePath).joinToString("\n") { File(it).name }) }
    }

    fun clear(page: ScanPage) {
        runCatching { markerFor(page)?.delete() }
    }

    /** File names (in rendered/ and source/) of pages removed from the document in [folder] and not restored. */
    fun removedNames(folder: File): Set<String> =
        folder.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) }.orEmpty()
            .flatMap { marker -> runCatching { marker.readLines() }.getOrDefault(emptyList()) }
            .map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** Deletes the files the markers in [folder] name, and the markers. */
    fun purge(folder: File) {
        val names = removedNames(folder)
        for (dir in listOf("rendered", "source")) File(folder, dir).listFiles { f -> f.name in names }.orEmpty().forEach { it.delete() }
        folder.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) }.orEmpty().forEach { it.delete() }
    }
}

/** S9: the pages of a merged copy: the other document's after [current] (the default), or before it when [otherFirst]. */
internal fun <T> mergedPageOrder(current: List<T>, other: List<T>, otherFirst: Boolean): List<T> = if (otherFirst) other + current else current + other
