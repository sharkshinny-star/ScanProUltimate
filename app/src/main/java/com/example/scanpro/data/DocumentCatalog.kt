package com.example.scanpro.data

import com.example.scanpro.model.hasCurrentPdf
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.R
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.text.userRequire
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Reads and light edits of the library: queries, names, folders, tags, favourites, per-document PDF settings (R9). */
internal class DocumentCatalog(private val store: DocumentStore) {
    private val db get() = store.db
    private val settings get() = store.settings
    private val rootDir get() = store.rootDir
    private suspend fun mutateDocument(id: String, block: (ScanDocument) -> ScanDocument) = store.mutateDocument(id, block)
    private fun ensurePdfNow(id: String) = store.ensurePdfNow(id)

    /** Documents in the library (not in the recycle bin). */
    suspend fun activeDocumentCount(): Int = withContext(Dispatchers.IO) { db.loadOverview(recentLimit = 0).documentCount }

    /** The Files list as pages; see [DocumentDatabase.pagedSummaries]. */
    fun pagedSummaries(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean = sort.defaultAscending, tag: String = "") = db.pagedSummaries(folder, favoritesOnly, sort, ascending, tag)

    /** The whole Files list for the same filters; see [DocumentDatabase.listedSummaries]. */
    suspend fun listedSummaries(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean, tag: String): List<DocumentSummary> =
        withContext(Dispatchers.IO) { db.listedSummaries(folder, favoritesOnly, sort, ascending, tag) }

    suspend fun loadOverview(recentLimit: Int): LibraryOverview = withContext(Dispatchers.IO) { db.loadOverview(recentLimit) }

    suspend fun loadOtherSummaries(excludeId: String, limit: Int): List<DocumentSummary> =
        withContext(Dispatchers.IO) { db.loadOtherSummaries(excludeId, limit) }

    suspend fun folderNamesOf(ids: List<String>): Map<String, String> =
        withContext(Dispatchers.IO) { db.loadSummaries(ids).associate { it.id to it.folderName } }

    /** Null when the document is missing or in the recycle bin. */
    suspend fun activeStamp(id: String): DocumentStamp? = withContext(Dispatchers.IO) { db.loadActiveStamp(id) }

    /** True while the document exists, in the library or in the recycle bin. No pages are read. */
    suspend fun hasDocument(id: String): Boolean = withContext(Dispatchers.IO) { db.hasDocument(id) }

    /** How many pages a document has (0 once it is gone), without reading them. */
    suspend fun pageCountOf(id: String): Int = withContext(Dispatchers.IO) { db.loadSummaries(listOf(id)).firstOrNull()?.pageCount ?: 0 }

    /** The full document with its pages, or null when it no longer exists. */
    suspend fun loadDocument(id: String): ScanDocument? = withContext(Dispatchers.IO) { db.loadDocument(id) }

    suspend fun search(query: String): List<DocumentSummary> = withContext(Dispatchers.IO) { db.search(query) }

    suspend fun storageBytes(): Long = withContext(Dispatchers.IO) {
        rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Renames the document. Returns true when another document already has this name, so the caller can say so. */
    suspend fun rename(id: String, title: String): Boolean = withContext(Dispatchers.IO) {
        val clean = title.trim().takeWhole(MAX_TITLE_LENGTH)
        userRequire(clean.isNotBlank(), R.string.err_name_required)
        val clash = db.loadHeaders().any { it.id != id && it.title.equals(clean, ignoreCase = true) }
        mutateDocument(id) { doc -> doc.copy(title = clean, updatedAt = now()) }
        clash
    }

    /**
     * Takes every document out of the folder (they go to the top level, and the folder is gone); returns their ids, so
     * the removal can be undone (F433). Filing and tagging are not edits, so here and below the modified time stays as
     * it was, as it does for a star: Undo puts a document back in its place in a list sorted by it (R407).
     */
    suspend fun deleteFolder(name: String): List<String> = withContext(Dispatchers.IO) {
        val target = name.trim()
        userRequire(target.isNotBlank(), R.string.err_folder_name_required)
        store.metadataLock.withLock {
            db.loadHeaders(includeTrashed = true)
                .filter { doc -> doc.folderName.equals(target, ignoreCase = true) }
                .onEach { doc -> db.saveDocumentMetadata(doc.copy(folderName = "")) }
                .map { it.id }
        }
    }

    /**
     * Undo of [deleteFolder]: files [ids] in [name] again. A document deleted for ever since is skipped, and so is one
     * put in another folder within the Undo time, so that later move wins (R213). Returns the ids filed again.
     */
    suspend fun returnToFolder(ids: Collection<String>, name: String): List<String> = withContext(Dispatchers.IO) {
        val wanted = ids.toSet()
        db.loadHeaders(includeTrashed = true)
            .filter { it.id in wanted && it.folderName.isEmpty() }
            .map { it.id }
            .onEach { setFolder(it, name) }
    }

    /** True when a folder of this name (in any case) already exists, for the rename dialog's merge warning. */
    suspend fun folderExists(name: String): Boolean = withContext(Dispatchers.IO) {
        val target = name.trim()
        target.isNotBlank() && db.loadHeaders().any { it.folderName.equals(target, ignoreCase = true) }
    }

    suspend fun setTags(id: String, tagsText: String) = mutateDocument(id) { doc ->
        val tags = tagsText.splitToSequence(',', '#')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(20)
            .toList()
        doc.copy(tags = tags)
    }

    suspend fun setFolder(id: String, folder: String) = withContext(Dispatchers.IO) {
        val wanted = folder.trim().takeWhole(80)
        // "bills" joins an existing "Bills" rather than starting a second folder that differs only in case.
        val existing = if (wanted.isBlank()) "" else db.folderSpellings().firstOrNull { it.equals(wanted, ignoreCase = true) } ?: wanted
        mutateDocument(id) { doc -> doc.copy(folderName = existing) }
    }

    suspend fun renameFolder(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val source = oldName.trim()
        val target = newName.trim().takeWhole(80)
        userRequire(source.isNotBlank(), R.string.err_folder_name_required)
        userRequire(target.isNotBlank(), R.string.err_new_folder_name_required)
        store.metadataLock.withLock {
            val all = db.loadHeaders(includeTrashed = true)
            // Renamed onto another folder's name in other capitals ("école" onto "École"): it joins that folder as it is
            // written, as moving a document does, instead of two folders the chips show as one but filter apart (F293).
            val joined = all.map { it.folderName }
                .firstOrNull { it.isNotBlank() && it.equals(target, ignoreCase = true) && !it.equals(source, ignoreCase = true) } ?: target
            all.filter { doc -> doc.folderName.equals(source, ignoreCase = true) }
                .forEach { doc -> db.saveDocumentMetadata(doc.copy(folderName = joined)) }
        }
    }

    /** Stars or unstars [id] straight in the database: no pages are read, and a document that already has that value is untouched. */
    suspend fun setFavorite(id: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        // Under the lock an edit saves the whole row under: a star set in between was written back as it was before (F970).
        store.metadataLock.withLock { db.setFavorite(id, favorite) }
    }

    /** Starring is not an edit, so the modified time stays as it was (see [DocumentDatabase]'s favourite query). */
    suspend fun toggleFavorite(id: String) = mutateDocument(id) { doc ->
        doc.copy(isFavorite = !doc.isFavorite)
    }

    /** The ids among [ids] that are still active documents, for a screen holding a selection. */
    suspend fun existingIds(ids: Set<String>): Set<String> = withContext(Dispatchers.IO) { db.activeIds(ids) }

    // PDF settings mark the PDF stale and rebuild it on the next export, like page edits do, so changing
    // three settings in a row costs one rebuild rather than three blocking ones.
    suspend fun setPdfQuality(id: String, quality: PdfQuality) = store.mutatePdfSettings(id) { it.copy(pdfQuality = quality) }

    suspend fun setPdfPageSize(id: String, size: PdfPageSize) = store.mutatePdfSettings(id) { it.copy(pdfPageSize = size) }

    suspend fun setSearchablePdf(id: String, enabled: Boolean) = store.mutatePdfSettings(id) { it.copy(searchablePdf = enabled) }

    // Like the others: the PDF is rebuilt with page numbers when it is next needed (ensurePdfNow).
    suspend fun setPageNumbers(id: String, enabled: Boolean) = store.mutatePdfSettings(id) { it.copy(pageNumbers = enabled) }

    suspend fun setScanMode(id: String, mode: ScanMode) = mutateDocument(id) { doc ->
        doc.copy(scanMode = mode, updatedAt = now())
    }

    /** Returns the document with an up-to-date PDF, rebuilding it first if page edits made it stale. */
    suspend fun ensurePdf(id: String): ScanDocument = withContext(Dispatchers.IO) { ensurePdfNow(id) }

    /** Ids of active documents whose PDF still needs rebuilding. */
    suspend fun documentsNeedingPdf(): List<String> = withContext(Dispatchers.IO) {
        db.loadHeaders().filterNot { it.hasCurrentPdf() }.map { it.id }
    }

    /** A PDF holding more than this per page was written the old, lossless way; a JPEG page is a few hundred kB. */
    private val DocumentSummary.isOversized: Boolean
        get() = pageCount > 0 && File(pdfPath).let { it.isFile && it.length() > pageCount * OVERSIZED_BYTES_PER_PAGE }

    /** How many PDFs are far larger than needed, and a cautious estimate of what rebuilding them would free. */
    suspend fun oversizedPdfs(): OversizedPdfs = withContext(Dispatchers.IO) {
        val oversized = db.loadSummaries().filter { it.isOversized }
        val freeable = oversized.sumOf { (File(it.pdfPath).length() - it.pageCount * EXPECTED_BYTES_PER_PAGE).coerceAtLeast(0L) }
        OversizedPdfs(oversized.size, freeable)
    }

    /** Rebuilds every oversized PDF compactly (never making one larger); returns the bytes freed. */
    suspend fun compactPdfs(): Long = withContext(Dispatchers.IO) {
        db.loadSummaries().filter { it.isOversized }.sumOf { store.compactPdf(it.id) }
    }

    private companion object {
        const val OVERSIZED_BYTES_PER_PAGE = 2_000_000L
        const val EXPECTED_BYTES_PER_PAGE = 800_000L
    }
}

/** PDFs that rebuilding would shrink: how many, and roughly how many bytes would be freed. */
data class OversizedPdfs(val count: Int, val estimatedBytes: Long)
