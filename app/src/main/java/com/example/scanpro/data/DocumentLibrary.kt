package com.example.scanpro.data

import com.example.scanpro.model.ScanDocument
import com.example.scanpro.core.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single source of truth for the document lists every screen observes.
 * Screens read these flows; [refresh] is called after anything changes the library.
 */
@Singleton
class DocumentLibrary @Inject constructor(
    private val repository: DocumentRepository,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val _overview = MutableStateFlow(LibraryOverview())
    /** Totals, folders and the newest documents; the full list is paged from the database (see DocumentRepository). */
    val overview: StateFlow<LibraryOverview> = _overview.asStateFlow()

    private val _trash = MutableStateFlow<List<DocumentSummary>>(emptyList())
    val trash: StateFlow<List<DocumentSummary>> = _trash.asStateFlow()

    private val _trashLoaded = MutableStateFlow(false)
    /** False until [trash] has been read once: its empty start value does not mean the bin is empty. Set after [trash]. */
    val trashLoaded: StateFlow<Boolean> = _trashLoaded.asStateFlow()

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    private val storageLock = Any()
    private var storageJob: Job? = null

    /** True when the library changed while nobody was showing the total: the next reader gets a fresh one. */
    @Volatile
    private var storageStale = true

    init {
        scope.launch {
            runCatching { refresh() }
            // Catch up on PDFs left stale when the app was closed before they were rebuilt. Not straight after the first
            // refresh: the first frames and the list load come first, then this slow work (it is only delayed, never dropped).
            delay(CATCH_UP_DELAY_MS)
            runCatching { repository.documentsNeedingPdf() }.getOrDefault(emptyList()).forEach { id ->
                runCatching { repository.ensurePdf(id) }
            }
            runCatching { refresh() }
        }
    }

    /** Rebuilds a document's PDF off the UI path, e.g. after leaving the editor. */
    fun buildPdfInBackground(id: String) {
        scope.launch {
            runCatching { repository.ensurePdf(id) }
            runCatching { refresh() }
        }
    }

    /** Returns the documents with current PDFs, rebuilding any that page edits made stale. */
    suspend fun withFreshPdfs(ids: Collection<String>): List<ScanDocument> = freshPdfs(ids).documents

    class FreshPdfs(val documents: List<ScanDocument>, val failed: Int)

    /** Like [withFreshPdfs], and says how many documents could not be prepared so the caller can tell the user. */
    suspend fun freshPdfs(ids: Collection<String>): FreshPdfs {
        var failed = 0
        val documents = ids.mapNotNull { id -> runCatching { repository.ensurePdf(id) }.getOrElse { failed++; null } }
        return FreshPdfs(documents, failed)
    }

    suspend fun refresh() {
        val next = repository.loadOverview(RECENT_LIMIT)
        _overview.value = next.copy(revision = _overview.value.revision + 1)
        _trash.value = repository.loadTrashSummaries()
        _trashLoaded.value = true
        refreshStorageLater()
    }

    /**
     * Totals the size of every file in the library off the caller's path. [refresh] runs after each edit while the
     * edit queue is held, and walking tens of thousands of page files there held up the next edit; a newer request
     * replaces one still walking, so only the latest total is published.
     */
    private fun refreshStorageLater() = synchronized(storageLock) {
        storageJob?.cancel()
        // Only while someone is showing the total (the Settings page): it walks every file of the library, and it used
        // to run after every change and twice at start although nothing was reading it (audit 2026-12-11, P3).
        if (_storageBytes.subscriptionCount.value == 0) {
            storageStale = true
            storageJob = null
        } else {
            storageStale = false
            storageJob = scope.launch { _storageBytes.value = repository.storageBytes() }
        }
    }

    init {
        scope.launch {
            _storageBytes.subscriptionCount.map { it > 0 }.distinctUntilChanged().collect { watched ->
                if (watched && storageStale) refreshStorageLater()
            }
        }
    }

    suspend fun search(query: String): List<DocumentSummary> = repository.search(query)

    /** True when [id] is a document in the library (not in the recycle bin). */
    suspend fun exists(id: String): Boolean = repository.activeStamp(id) != null

    private companion object {
        /** How many recent documents Home shows. */
        const val RECENT_LIMIT = 8
        const val CATCH_UP_DELAY_MS = 5_000L
    }
}
