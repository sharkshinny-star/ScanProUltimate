package com.example.scanpro.feature.library

import com.example.scanpro.core.launchPreferenceWrite
import androidx.paging.filter
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.operations.OperationStopped
import com.example.scanpro.core.operations.UiMessage
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.MovedAsideLibrary
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.work.KeptScanStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.ui.copyFileToUri
import com.example.scanpro.core.ui.hadContent
import com.example.scanpro.data.DEFAULT_TRASH_RETENTION_DAYS
import com.example.scanpro.feature.document.savePdfCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import android.net.Uri
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.phonepdfs.PhoneFile
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.imaging.PdfToolsEngine
import kotlin.time.Duration

/** Backs the Home, Files and Search tabs. Each tab gets its own instance, so queries don't leak between them. */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val operations: OperationRunner,
    private val library: DocumentLibrary,
    private val settings: SettingsStore,
    private val savedState: SavedStateHandle,
    private val folderLock: FolderLock,
    private val recentPdfStore: RecentPdfStore,
    toolResultsStore: ToolResultsStore,
    keptScans: KeptScanStore,
) : ViewModel() {
    /** The whole document with its text, for Export expenses (W8-A). */
    suspend fun loadForExport(id: String): com.example.scanpro.model.ScanDocument? =
        repository.loadDocument(id)?.takeUnless { FolderLock.hides(folderLock.hidden.value, it.folderName) }

    /** PDFs opened in ScanPro and files the tools made, for Home's "Recent files" strip. */
    val recentPdfs: StateFlow<List<RecentPdf>> = recentPdfStore.items
    val toolResults: StateFlow<List<ToolResultFile>> = toolResultsStore.items

    /** Takes one PDF off the Opened list (the file itself is not touched). */
    fun forgetRecentPdf(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) { recentPdfStore.remove(uri) }
    }

    /** Empties the Opened list; the files stay where they are. */
    fun clearRecentPdfs() {
        viewModelScope.launch(Dispatchers.IO) { recentPdfStore.clear() }
    }

    private val _movedAside = MutableStateFlow<MovedAsideLibrary?>(null)

    /** A library that an older build set aside and this one can read again; the screen offers to restore it. */
    val movedAsideLibrary: StateFlow<MovedAsideLibrary?> = _movedAside.asStateFlow()

    init {
        viewModelScope.launch {
            _movedAside.value = try {
                repository.movedAsideLibrary()
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                null
            }
        }
    }

    /** "Not now": the offer is hidden until the app is opened again. */
    fun deferMovedAsideRestore() {
        repository.deferMovedAsideLibrary()
        _movedAside.value = null
    }

    fun restoreMovedAside() {
        val found = _movedAside.value ?: return
        _movedAside.value = null
        operations.enqueue(context.getString(R.string.lib_restore_aside_running), null) {
            val count = repository.restoreMovedAsideLibrary(found)
            operations.showMessage(
                if (count == 0) context.getString(R.string.lib_restore_aside_none)
                else context.resources.getQuantityString(R.plurals.lib_restore_aside_done, count, count),
            )
        }
    }

    /** "Do not ask again": the old library's files are kept under another name and no longer offered. */
    fun declineMovedAside() {
        val found = _movedAside.value ?: return
        _movedAside.value = null
        operations.enqueue(null, null) { repository.declineMovedAsideLibrary(found) }
    }

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    // Folder and favourites filters live here (saved with the screen's state) because they decide which pages
    // the database returns.
    val folder: StateFlow<String> = savedState.getStateFlow(KEY_FOLDER, "")
    val favoritesOnly: StateFlow<Boolean> = savedState.getStateFlow(KEY_FAVORITES, initialValue = false)

    /** Sort and layout of the Files tab, kept across restarts. */
    val sort: StateFlow<LibrarySort> = settings.librarySort
        .map { name -> runCatching { LibrarySort.valueOf(name) }.getOrDefault(LibrarySort.UPDATED) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySort.UPDATED)
    val libraryGrid: StateFlow<Boolean> = settings.libraryGrid.stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = true)

    /** A display preference write; a failed write (storage full) keeps the old value instead of closing the app. */
    private fun savePreference(write: suspend () -> Unit) {
        viewModelScope.launchPreferenceWrite(write)
    }
    fun setFolder(value: String) { savedState[KEY_FOLDER] = value }
    fun setFavoritesOnly(value: Boolean) { savedState[KEY_FAVORITES] = value }
    /** Files tag filter (R35): blank for none. */
    val tag: StateFlow<String> = savedState.getStateFlow(KEY_TAG, "")
    fun setTag(value: String) { savedState[KEY_TAG] = value }
    fun setSort(value: LibrarySort) { savePreference { settings.setLibrarySort(value.name); settings.setLibrarySortAscending(null) } }

    /** Sort direction (R35): the saved choice, or the key's own default when none was made. */
    val sortAscending: StateFlow<Boolean> = combine(sort, settings.librarySortAscending) { key, saved -> saved ?: key.defaultAscending }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySort.UPDATED.defaultAscending)
    fun setSortAscending(value: Boolean) { savePreference { settings.setLibrarySortAscending(value) } }

    /** Recent search terms for the Search screen (R35), newest first. */
    val recentSearches: StateFlow<List<String>> = settings.recentSearches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun recordSearch(term: String) { savePreference { settings.recordSearch(term) } }
    fun clearRecentSearches() { savePreference { settings.clearRecentSearches() } }
    fun setLibraryGrid(value: Boolean) { savePreference { settings.setLibraryGrid(value) } }

    /** Locked folders (lower-cased) and the ones still closed this session; see FolderLock. */
    val lockedFolders: StateFlow<Set<String>> = folderLock.locked
    val hiddenFolders: StateFlow<Set<String>> = folderLock.hidden

    /** The library overview with what closed locked folders hold left out: Recent, the tags, and the counts. */
    val overview: StateFlow<LibraryOverview> = combine(library.overview, folderLock.hidden) { o, hidden ->
        o.withoutHidden(hidden)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, library.overview.value)

    fun setFolderLocked(name: String, locked: Boolean) = folderLock.setLocked(name, locked)

    /** Folders made with "New folder" that may hold no document yet (a stored list of names; see SettingsStore.listedFolders). */
    val listedFolders: StateFlow<List<String>> = settings.listedFolders
        .map { names -> names.sortedBy { it.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** "New folder": the name joins the stored list, so the folder shows even with no document in it. */
    fun createFolder(name: String) {
        val clean = name.trim().takeWhole(MAX_FOLDER_NAME)
        if (clean.isNotBlank()) savePreference { settings.addListedFolder(clean) }
    }

    /**
     * The documents that could be moved into [folder]: the newest [MOVE_HERE_LIMIT], without those already there and
     * without those in a closed locked folder. Read off the main thread.
     */
    suspend fun documentsToMove(folder: String): List<DocumentSummary> {
        val hidden = folderLock.hidden.value
        return repository.loadOtherSummaries("", MOVE_HERE_LIMIT)
            .filterNot { it.folderName.equals(folder, ignoreCase = true) || it.inHidden(hidden) }
    }

    init {
        // Leaving the app re-locks folders: a locked folder left selected in Files goes back to All.
        viewModelScope.launch {
            folderLock.hidden.collect { hidden ->
                if (FolderLock.hides(hidden, folder.value)) savedState[KEY_FOLDER] = ""
            }
        }
    }
    fun unlockFolder(name: String) = folderLock.unlockForSession(name)

    /** The "Did you know?" card on Home; off until loaded so it never flashes for people who closed it. */
    val homeTips: StateFlow<Boolean> = settings.homeTips.stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = false)
    fun hideHomeTips() { savePreference { settings.setHomeTips(value = false) } }

    /**
     * When a backup was last written (0 for never; null until the setting has been read): Home's one-time backup card stays
     * away once one exists, and does not show before it is known (H1: a 0 start flashed the card for people who back up).
     */
    val lastBackupAt: StateFlow<Long?> = settings.lastBackupAt.stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = null)

    /**
     * The documents to list (an empty search is not debounced, so the list starts at once and clearing a search
     * shows everything again without the typing delay). Without a search this is the paged database query for the current folder,
     * favourites and sort. A search returns its (small) result set, filtered and ordered the same way.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val documents: Flow<PagingData<DocumentSummary>> =
        combine(_query.debounce { if (it.isBlank()) Duration.ZERO else 180.milliseconds }, folder, favoritesOnly, combine(sort, sortAscending, tag) { k, a, t -> Triple(k, a, t) }, folderLock.hidden) { query, folder, favorites, (sort, ascending, tag), hidden -> Filters(query, folder, favorites, sort, ascending, tag) to hidden }
            .flatMapLatest { (f, hidden) ->
                // A closed locked folder shows nothing, and its documents stay out of All, favourites and search.
                if (FolderLock.hides(hidden, f.folder)) {
                    flow { emit(PagingData.empty()) }
                } else if (f.query.isBlank()) {
                    repository.pagedSummaries(f.folder, f.favoritesOnly, f.sort, f.ascending, f.tag)
                        .map { page -> if (hidden.isEmpty()) page else page.filter { !it.inHidden(hidden) } }
                } else {
                    flow { emit(PagingData.from(searchResults(f).filterNot { it.inHidden(hidden) })) }
                }
            }
            .cachedIn(viewModelScope)

    /**
     * Every document [documents] lists now, in the list's order, not only the pages loaded so far: what Select all picks.
     * Like the list, it leaves out what closed locked folders hold.
     */
    suspend fun allListed(): List<DocumentSummary> {
        val f = Filters(_query.value, folder.value, favoritesOnly.value, sort.value, sortAscending.value, tag.value)
        val all = if (f.query.isBlank()) repository.listedSummaries(f.folder, f.favoritesOnly, f.sort, f.ascending, f.tag) else searchResults(f)
        // Read after the documents, so a folder that closed meanwhile is left out too.
        val hidden = folderLock.hidden.value
        return if (FolderLock.hides(hidden, f.folder)) emptyList() else all.filterNot { it.inHidden(hidden) }
    }

    private data class Filters(val query: String, val folder: String, val favoritesOnly: Boolean, val sort: LibrarySort, val ascending: Boolean, val tag: String)

    private suspend fun searchResults(f: Filters): List<DocumentSummary> {
        val found = try {
            library.search(f.query)
        } catch (cancelled: CancellationException) {
            // A newer query superseded this one; don't emit an empty result for it.
            throw cancelled
        } catch (failed: Exception) {
            // Still shown as no results, but the failure is no longer invisible in a diagnostic report.
            com.example.scanpro.core.diagnostics.SafeLog.w("LibraryViewModel", "Search failed", failed)
            emptyList()
        }
        return found.filteredAndSorted(f.folder, f.favoritesOnly, f.sort, f.ascending, f.tag)
    }

    // --- One search (W5-A): scans, the tools' files and the phone's files in sections, with Type, Folder and Date filters ---

    private val _searchType = savedState.getStateFlow(KEY_SEARCH_TYPE, SearchType.ANY.name)
    private val _searchDate = savedState.getStateFlow(KEY_SEARCH_DATE, SearchDate.ANY.name)
    val searchType: StateFlow<SearchType> = _searchType
        .map { name -> runCatching { SearchType.valueOf(name) }.getOrDefault(SearchType.ANY) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchType.ANY)
    val searchDate: StateFlow<SearchDate> = _searchDate
        .map { name -> runCatching { SearchDate.valueOf(name) }.getOrDefault(SearchDate.ANY) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchDate.ANY)
    fun setSearchType(value: SearchType) { savedState[KEY_SEARCH_TYPE] = value.name }
    fun setSearchDate(value: SearchDate) { savedState[KEY_SEARCH_DATE] = value.name }

    /** The phone's files as the Files tab lists them, handed over by the screen (access, and the list once it is known). */
    private data class PhoneFeed(val access: Boolean, val files: List<PhoneFile>?)
    private val phoneFeed = MutableStateFlow(PhoneFeed(access = false, files = null))
    fun offerPhoneFiles(access: Boolean, files: List<PhoneFile>?) { phoneFeed.value = PhoneFeed(access, files) }

    private data class SearchCriteria(val query: String, val folder: String, val favoritesOnly: Boolean, val tag: String, val type: SearchType, val date: SearchDate)
    /**
     * The app's own tools and settings rows, handed over by the screen in the language it shows (as the phone's files
     * are): the one box finds them by the words typed. Nothing is stored; an empty catalogue finds none.
     */
    private val searchCatalogue = MutableStateFlow(SearchCatalogue())
    internal fun offerSearchCatalogue(catalogue: SearchCatalogue) { searchCatalogue.value = catalogue }

    private data class SearchSource(val sort: LibrarySort, val ascending: Boolean, val tools: List<ToolResultFile>, val phone: PhoneFeed, val catalogue: SearchCatalogue)

    /**
     * The Search screen's results. Worked out off the main thread (the library search, the name filter over the phone's
     * files and the sorting); a newer query or filter replaces one still running. A blank query shows nothing unless a
     * filter asks for a browse (a folder, a tag, Favourites, a type or a date).
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    internal val oneSearch: StateFlow<OneSearchState> = combine(
        combine(_query.debounce { if (it.isBlank()) Duration.ZERO else SEARCH_PAUSE_MS.milliseconds }, folder, favoritesOnly, tag, combine(searchType, searchDate) { t, d -> t to d }) { q, f, fav, t, (type, date) ->
            SearchCriteria(q, f, fav, t, type, date)
        },
        combine(sort, sortAscending, toolResultsStore.items, phoneFeed, searchCatalogue) { s, a, tools, phone, catalogue -> SearchSource(s, a, tools, phone, catalogue) },
        folderLock.hidden,
        readingCount()
    ) { criteria, source, hidden, reading -> SearchInput(criteria, source, hidden, reading) }
        .mapLatest { (criteria, source, hidden, reading) ->
            val active = criteria.query.isNotBlank() || OneSearch.filtered(criteria.type, criteria.date, criteria.folder, criteria.favoritesOnly, criteria.tag)
            if (!active || FolderLock.hides(hidden, criteria.folder)) return@mapLatest OneSearchState(query = criteria.query)
            val scans = searchScans(criteria, source).filterNot { it.inHidden(hidden) }
            val results = withContext(Dispatchers.Default) {
                OneSearch.build(
                    query = criteria.query, scans = scans, tools = source.tools, phoneFiles = source.phone.files, phoneAccess = source.phone.access,
                    type = criteria.type, date = criteria.date,
                    scansOnly = criteria.folder.isNotBlank() || criteria.favoritesOnly || criteria.tag.isNotBlank(),
                    now = System.currentTimeMillis(),
                    catalogue = source.catalogue
                )
            }
            OneSearchState(criteria.query, active = true, results = results, scansStillReading = reading)
        }
                // No replay of the last value once nobody collects (5 s): after folders re-lock, a returning screen must not first show
        // the cached hits of a folder that has closed since.
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), OneSearchState())

    private data class SearchInput(val criteria: SearchCriteria, val source: SearchSource, val hidden: Set<String>, val reading: Int)

    /**
     * How many scans are still being read that the user may see: documents in closed locked folders are not counted. The
     * search is keyed on this number (not on the set of ids) and it settles for half a second, so an import that finishes
     * pages one after another does not run the whole search again for each one.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun readingCount(): Flow<Int> = combine(operations.textReading, folderLock.hidden) { reading, hidden -> reading to hidden }
        .mapLatest { (reading, hidden) ->
            if (reading.isEmpty() || hidden.isEmpty()) reading.size
            else {
                val folders = repository.folderNamesOf(reading.toList())
                // An id with no row any more is not being read for anyone.
                reading.count { id -> folders[id]?.let { !FolderLock.hides(hidden, it) } == true }
            }
        }
        .distinctUntilChanged()
        .settledAfter(SEARCH_READING_SETTLE_MS)

    private suspend fun searchScans(c: SearchCriteria, source: SearchSource): List<DocumentSummary> {
        val found = try {
            library.search(c.query)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failed: Exception) {
            com.example.scanpro.core.diagnostics.SafeLog.w("LibraryViewModel", "Search failed", failed)
            emptyList()
        }
        return found.filteredAndSorted(c.folder, c.favoritesOnly, source.sort, source.ascending, c.tag)
    }

    /** What the recycle bin lists: documents of closed locked folders are hidden there, so they are not counted here. */
    val trashCount: StateFlow<Int> = combine(library.trash, folderLock.hidden) { trash, hidden ->
        trash.count { !FolderLock.hides(hidden, it.folderName) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), library.trash.value.size)

    /** Camera scans that couldn't be saved; Home points to them while there are any. */
    val keptScanCount: StateFlow<Int> = keptScans.scans
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** The newest kept scan's first photo and page count, for the Home banner's thumbnail and "Review 4 pages" (H7). */
    val keptScanPreview: StateFlow<KeptPreview?> = keptScans.scans
        .map { list -> list.firstOrNull()?.let { KeptPreview(it.photos.firstOrNull()?.path, it.photos.size) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val busy: StateFlow<Boolean> = operations.busy
    val busyLabel: StateFlow<String?> = operations.busyLabel
    /** False while a scan is being saved, which cannot be stopped; Stop is hidden then. */
    val stoppable: StateFlow<Boolean> = operations.stoppable

    fun setQuery(value: String) { _query.value = value }

    fun stopCurrent() = operations.cancelCurrent()

    /** Moves the selected documents into [folder] (blank for the top level). Queued if another job is running. */
    fun moveToFolder(ids: Set<String>, folder: String) = operations.run(
        context.resources.getQuantityString(R.plurals.lib_msg_moving_documents, ids.size, ids.size),
        null,
    ) {
        // Where each document was, so the message's Undo puts every one back in its own folder.
        val before = LinkedHashMap<String, String>()
        ids.forEach { id ->
            val doc = repository.loadDocument(id) ?: return@forEach
            if (!FolderLock.hides(folderLock.hidden.value, doc.folderName)) before[id] = doc.folderName
        }
        val landed = try {
            before.keys.forEach { repository.setFolder(it, folder) }
            before.keys.firstOrNull()?.let { repository.loadDocument(it)?.folderName }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw stoppedMove(before) ?: cancelled
        }
        // A name typed for a closed locked folder joins that folder, where Undo could not reach the documents: not offered.
        val moved = if (FolderLock.hides(folderLock.hidden.value, landed)) emptyMap() else before.filterValues { it != folder.trim() }
        operations.showMessage(
            UiMessage(
                if (folder.isBlank()) context.getString(R.string.lib_msg_moved_out_of_folder) else context.getString(R.string.lib_msg_moved_to_folder, folder.trim()),
                actionLabel = if (moved.isEmpty()) null else context.getString(R.string.common_undo),
                onAction = if (moved.isEmpty()) null else ({ moveBack(moved) })
            )
        )
    }

    /**
     * What a move stopped part-way says: "Stopped" with Undo for the documents that had already moved. Null when none had,
     * or when they are in a closed locked folder, where Undo could not reach them. The folders are read again, because a
     * Stop can arrive just after a document's move was saved.
     */
    private suspend fun stoppedMove(before: Map<String, String>): OperationStopped? = withContext(NonCancellable) {
        val now = repository.folderNamesOf(before.keys.toList())
        val moved = before.filter { (id, was) -> now[id]?.let { it != was } == true }
        if (moved.isEmpty() || moved.keys.any { FolderLock.hides(folderLock.hidden.value, now.getValue(it)) }) null
        else OperationStopped(
            UiMessage(context.getString(R.string.common_stopped), actionLabel = context.getString(R.string.common_undo), onAction = { moveBack(moved) })
        )
    }

    /** Undo of [moveToFolder]: every document back to the folder it came from (a folder locked meanwhile is left alone). */
    private fun moveBack(folders: Map<String, String>) = operations.enqueue(null, null) {
        var back = 0
        var locked = 0
        folders.forEach { (id, was) ->
            val doc = repository.loadDocument(id) ?: return@forEach
            if (FolderLock.hides(folderLock.hidden.value, doc.folderName)) locked++
            else { repository.setFolder(id, was); back++ }
        }
        // Said only when something did go back; none did when the folder was locked in the meantime.
        if (back > 0) operations.showMessage(context.getString(R.string.lib_msg_move_undone))
        else if (locked > 0) operations.showMessage(context.getString(R.string.lib_msg_move_undo_locked))
    }

    /** Renames one document from its card's ⋮ menu: the same rules as inside the document (a clash is allowed and said). */
    fun renameDocument(id: String, title: String) = operations.run(null, null) {
        if (repository.rename(id, title)) operations.showMessage(context.getString(R.string.msg_renamed_duplicate_name))
    }

    /** Stars or unstars the selected documents. Queued if another job is running. */
    fun setFavorite(ids: Set<String>, favorite: Boolean) = operations.run(
        null,
        context.getString(if (favorite) R.string.lib_msg_added_to_favorites else R.string.lib_msg_removed_from_favorites),
    ) {
        val accessibleIds = ids.filter { id ->
            val doc = repository.loadDocument(id) ?: return@filter false
            !FolderLock.hides(folderLock.hidden.value, doc.folderName)
        }
        accessibleIds.forEach { id -> if (repository.loadDocument(id)?.isFavorite == !favorite) repository.toggleFavorite(id) }
    }

    /** Takes every document out of the folder; the folder is gone once it holds nothing. */
    fun deleteFolder(name: String) = operations.run(context.getString(R.string.lib_msg_removing_folder), null) {
        if (FolderLock.hides(folderLock.hidden.value, name)) {
            // Said, not silently ignored.
            throw com.example.scanpro.core.operations.OperationSkipped(context.getString(R.string.doc_locked_folder_title, name))
        }
        val wasLocked = folderLock.isLocked(name)
        val wasListed = settings.listedFolders.first().any { it.equals(name.trim(), ignoreCase = true) }
        val ids = repository.deleteFolder(name)
        settings.removeListedFolder(name)
        folderLock.setLocked(name, lock = false)
        // Undo (F433): the documents go back into the folder, and it is locked again if it was. The documents are only
        // taken out of the folder, never deleted; an empty folder made with "New folder" comes back too.
        val undoable = ids.isNotEmpty() || wasListed
        operations.showMessage(
            UiMessage(
                context.getString(R.string.lib_msg_folder_removed),
                actionLabel = if (undoable) context.getString(R.string.common_undo) else null,
                onAction = if (undoable) { -> restoreFolder(name, ids, wasLocked, wasListed) } else null
            )
        )
    }

    private fun restoreFolder(name: String, ids: List<String>, lock: Boolean, listed: Boolean = false) = operations.enqueue(null, null) {
        // Skips a document deleted for ever or moved to another folder in the meantime (R213).
        repository.returnToFolder(ids, name)
        if (listed) settings.addListedFolder(name)
        if (lock) folderLock.setLocked(name, lock = true)
    }

    suspend fun folderExists(name: String): Boolean = repository.folderExists(name)

    /** The ids among [ids] still in the library, so a selection can drop documents deleted elsewhere. */
    suspend fun existingIds(ids: Set<String>): Set<String> = repository.existingIds(ids)

    /** Days the Recycle bin keeps a document; the card sheet says so under Delete. */
    val trashRetentionDays: StateFlow<Int> = settings.trashRetentionDays.stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_TRASH_RETENTION_DAYS)

    /** Makes a copy of one document ("name copy"): the card sheet's Duplicate. */
    fun duplicateDocument(id: String) {
        operations.enqueue(context.getString(R.string.lib_sheet_duplicating), context.getString(R.string.lib_sheet_duplicated)) {
            repository.duplicateDocument(id)
        }
    }

    /** Rebuilds the PDF if it is stale and copies it to [destination], chosen with the system picker (Save to device). */
    fun savePdfTo(id: String, destination: android.net.Uri) {
        operations.enqueue(context.getString(R.string.msg_preparing_pdf), null) {
            val saved = savePdfCopy(
                ensurePdf = { repository.ensurePdf(id).pdfPath },
                copy = { path -> withContext(Dispatchers.IO) { copyFileToUri(context, path, destination) } },
                destinationIsNew = { withContext(Dispatchers.IO) { !hadContent(context, destination) } },
                deleteDestination = {
                    withContext(Dispatchers.IO) { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, destination) } }
                }
            )
            if (!saved) userError(R.string.doc_could_not_save_pdf)
        }
    }

    /** False when nothing was selected, so the caller keeps its selection. */
    fun moveManyToTrash(ids: Set<String>): Boolean {
        if (ids.isEmpty()) return false
        operations.run(context.resources.getQuantityString(R.plurals.msg_moving_documents_to_recycle_bin, ids.size, ids.size), null) {
            val accessibleIds = ids.filter { id ->
                val doc = repository.loadDocument(id) ?: return@filter false
                !doc.isTrashed && !FolderLock.hides(folderLock.hidden.value, doc.folderName)
            }
            try {
                accessibleIds.forEach { repository.moveToTrash(it) }
            } catch (cancelled: CancellationException) {
                // Stopped part-way: read again which ones are in the bin, because a Stop can arrive just after a save.
                val binned = withContext(NonCancellable) { accessibleIds.toSet() - repository.existingIds(accessibleIds.toSet()) }
                throw if (binned.isEmpty()) cancelled else OperationStopped(binnedMessage(binned, asked = ids.size))
            }
            operations.showMessage(binnedMessage(accessibleIds.toSet(), asked = ids.size))
        }
        return true
    }

    /** Says how many documents really went to the bin, out of [asked], and offers to bring those back. */
    private fun binnedMessage(binned: Set<String>, asked: Int) = UiMessage(
        if (asked == 1 && binned.size == 1) context.getString(R.string.msg_moved_to_recycle_bin)
        else context.resources.getQuantityString(R.plurals.msg_documents_moved_to_recycle_bin, binned.size, binned.size),
        actionLabel = if (binned.isEmpty()) null else context.getString(R.string.common_undo),
        onAction = if (binned.isEmpty()) null else ({ restore(binned) })
    )

    private fun restore(ids: Set<String>) =
        operations.enqueue(null, if (ids.size == 1) context.getString(R.string.msg_document_restored) else context.resources.getQuantityString(R.plurals.msg_documents_restored, ids.size, ids.size)) {
            ids.forEach { repository.restore(it) }
        }

    /** Hands [onReady] the selected documents with current PDFs, rebuilding stale ones first. */
    fun withFreshPdfs(ids: Set<String>, onReady: (List<ScanDocument>) -> Unit) {
        operations.run(context.getString(R.string.msg_preparing_pdfs), null) {
            val fresh = library.freshPdfs(ids)
            val accessible = fresh.documents.filterNot { FolderLock.hides(folderLock.hidden.value, it.folderName) }
            val inaccessibleCount = fresh.documents.size - accessible.size
            if ((fresh.failed > 0) || (inaccessibleCount > 0)) {
                operations.showMessage(
                    if (accessible.isEmpty()) context.getString(R.string.lib_msg_pdf_not_prepared)
                    else context.resources.getQuantityString(R.plurals.lib_msg_pdfs_left_out, ids.size, fresh.failed + inaccessibleCount, ids.size),
                )
            }
            if (accessible.isNotEmpty()) withContext(Dispatchers.Main) { onReady(accessible) }
        }
    }

    /**
     * Combines the documents into one temporary PDF, in the order given, for sharing (Genius Scan and Adobe Scan can
     * share a selection as one file). The originals are untouched; the file lives in the exports cache.
     */
    fun combinePdfs(ids: List<String>, onReady: (java.io.File) -> Unit) {
        operations.run(context.getString(R.string.msg_preparing_pdfs), null) {
            val fresh = library.freshPdfs(ids)
            val accessible = fresh.documents.filterNot { FolderLock.hides(folderLock.hidden.value, it.folderName) }
            val inaccessibleCount = fresh.documents.size - accessible.size
            if ((fresh.failed > 0) || (inaccessibleCount > 0)) {
                operations.showMessage(
                    if (accessible.isEmpty()) context.getString(R.string.lib_msg_pdf_not_prepared)
                    else context.resources.getQuantityString(R.plurals.lib_msg_pdfs_left_out, ids.size, fresh.failed + inaccessibleCount, ids.size),
                )
            }
            if (accessible.isEmpty()) return@run
            val name = fileSafeName(
                if (accessible.size == 1) accessible.single().title else "${accessible.first().title} (+${accessible.size - 1})",
            )
            val out = java.io.File(java.io.File(context.cacheDir, "exports").apply { mkdirs() }, "$name.pdf")
            if (accessible.size == 1) java.io.File(accessible.single().pdfPath).copyTo(out, overwrite = true)
            else PdfToolsEngine.mergePdfs(context, accessible.map { Uri.fromFile(java.io.File(it.pdfPath)) }, out)
            withContext(Dispatchers.Main) { onReady(out) }
        }
    }

    /** Renames the folder; queued if another job is running. */
    fun renameFolder(oldName: String, newName: String) =
        operations.run(context.getString(R.string.msg_renaming_folder), context.getString(R.string.msg_folder_renamed)) {
            // The new name's lock is saved before the documents move, so no moment shows them under an unlocked name.
            folderLock.rename(oldName, newName) { repository.renameFolder(oldName, newName) }
            settings.renameListedFolder(oldName, newName)
        }

    private companion object {
        const val KEY_FOLDER = "folder"
        const val KEY_FAVORITES = "favoritesOnly"
        const val KEY_TAG = "tag"
        const val KEY_SEARCH_TYPE = "searchType"
        const val KEY_SEARCH_DATE = "searchDate"
        const val MAX_FOLDER_NAME = 80
        /** Most documents "Move documents here" offers (newest first); a library of this size is far beyond what phones hold. */
        const val MOVE_HERE_LIMIT = 500
        const val SEARCH_READING_SETTLE_MS = 500L
    }
}

private fun DocumentSummary.inHidden(hidden: Set<String>) = FolderLock.hides(hidden, folderName)

/**
 * [this] without anything the closed locked folders in [hidden] hold: their documents in Recent, their tag names (a tag
 * such as "divorce" would give the folder's contents away), and their share of the document and favourite counts. The
 * folder chips stay: a locked folder is shown as locked on purpose. Nothing is hidden when no folder is closed.
 */
internal fun LibraryOverview.withoutHidden(hidden: Set<String>): LibraryOverview {
    if (hidden.isEmpty()) return this
    val shown = facets.filterNot { (folder) -> FolderLock.hides(hidden, folder) }
    return copy(
        documentCount = shown.size,
        favoriteCount = shown.count { (_, favorite) -> favorite },
        tags = shown.asSequence().flatMap { (_, _, tags) -> tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.toList(),
        recent = recent.filterNot { it.inHidden(hidden) },
    )
}
