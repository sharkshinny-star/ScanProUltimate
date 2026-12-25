package com.example.scanpro.feature.phonepdfs

import android.content.Context
import com.example.scanpro.data.prefs.PhoneFilesPrefs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.os.SystemClock
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.data.ToolResultsStore
import kotlinx.coroutines.sync.Mutex

data class PhoneFilesState(
    /** Null until checked. */
    val hasAccess: Boolean? = null,
    val loading: Boolean = false,
    /** Null until the first search has finished. */
    val all: List<PhoneFile>? = null,
    val filter: PhoneFileFilter = PhoneFileFilter.ALL,
    val query: String = "",
    /**
     * R102: the query [shown] and [folders] are worked out for, while the filtering for a newly typed [query] runs off
     * the main thread; the text box shows [query] at once. Null means the same as [query].
     */
    val appliedQuery: String? = null,
    val sort: PhoneFileSort = PhoneFileSort.DATE,
    val ascending: Boolean = PhoneFiles.defaultAscending(PhoneFileSort.DATE),
    /** Uris of the files ticked by a long-press, in the order they were ticked. */
    val selected: List<String> = emptyList(),
    /** The folder open in the Folders view ("" is the top of the storage); null shows every file in one list. */
    val folderPath: String? = null,
    /** Files as a grid of thumbnails instead of a list. */
    val grid: Boolean = false
) {
    /** The Folders view is showing: a search always looks through every folder. */
    val browsingFolders: Boolean get() = folderPath != null && shownQuery.isBlank()

    /** The query the list is currently filtered by. */
    val shownQuery: String get() = appliedQuery ?: query

    /** What the list shows: filtered by kind and [query] (and to the open folder when browsing), then sorted. */
    // Worked out once per set of inputs (see PhoneFiles.shownMemo), not once per state: every copy of this class (a
    // tick, the loading flag) used to filter and sort every file again.
    val shown: List<PhoneFile>? by lazy { all?.let { files ->
        PhoneFiles.shownMemo(files, if (browsingFolders) folderPath.orEmpty() else null, filter, shownQuery, sort, ascending)
    } }

    /** The folders inside the open one, for the kind chosen; empty outside the Folders view. */
    val folders: List<PhoneFolder> by lazy { if (!browsingFolders) emptyList() else all?.let { files ->
        PhoneFiles.foldersMemo(files, folderPath.orEmpty(), filter, sort, ascending)
    }.orEmpty() }
    // Worked out once for a state, and not at all with nothing ticked: it used to build a map of every file (up to 7,000)
    // on each read, and the screen reads it three times while it draws (speed review 2026-12-24).
    val selection: List<PhoneFile> by lazy {
        if (selected.isEmpty()) emptyList() else all.orEmpty().associateBy { it.uri.toString() }.let { byUri -> selected.mapNotNull(byUri::get) }
    }

    /**
     * This state with only the selected files that are still shown: a chip, a search or another folder used to leave
     * hidden files selected, and Share or Merge then acted on files the user could no longer see (F293).
     */
    fun keepingShownSelection(): PhoneFilesState {
        // First, so the list is not filtered and sorted here for nothing.
        if (selected.isEmpty()) return this
        val visible = shown ?: return this
        val keys = visible.mapTo(HashSet()) { it.uri.toString() }
        return copy(selected = selected.filter { it in keys })
    }

    companion object {
        /** Works out (and so remembers, see [PhoneFiles.shownMemo]) what [state] shows for [query]; safe on any thread. */
        fun warm(state: PhoneFilesState, query: String) {
            val files = state.all ?: return
            val browsing = state.folderPath != null && query.isBlank()
            PhoneFiles.shownMemo(files, if (browsing) state.folderPath.orEmpty() else null, state.filter, query, state.sort, state.ascending)
            if (browsing) PhoneFiles.foldersMemo(files, state.folderPath.orEmpty(), state.filter, state.sort, state.ascending)
        }
    }
}

/**
 * Files on this phone (Home's section, the Files tab's "On this phone" and the full screen): the access check, the
 * MediaStore search (cancelled with the screen), a refresh when MediaStore reports changes, and the list's options.
 */
@HiltViewModel
class PhonePdfsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    results: ToolResultsStore
) : ViewModel() {
    private val prefs = PhoneFilesPrefs(context)
    private val _state = MutableStateFlow(PhoneFilesState(all = lastFound, grid = prefs.grid).sortedAsChosen(prefs.sort))
    val state: StateFlow<PhoneFilesState> = _state.asStateFlow()

    /** The files the PDF and image tools made, for the "Processed files" entry. */
    val processed: StateFlow<List<ToolResultFile>> = results.items
    private var loadJob: Job? = null
    private var changeJob: Job? = null

    // MediaStore reports every new photo or download; wait for a quiet second, then look again.
    private val stopObserving = PhonePdfSource.observe(context) {
        lastChangeAt = SystemClock.elapsedRealtime()
        if (_state.value.hasAccess != true) return@observe
        changeJob?.cancel()
        changeJob = viewModelScope.launch {
            delay(1_000)
            refresh(force = false)
        }
    }

    /** Called on every resume: the user may have just turned the access on or off in system settings. */
    fun checkAccess() {
        val granted = PhonePdfSource.hasAccess(context)
        val before = _state.value.hasAccess
        _state.update { it.copy(hasAccess = granted, all = if (granted) it.all else null, selected = if (granted) it.selected else emptyList()) }
        if (granted && (before != true || _state.value.all == null)) refresh(force = false)
        if (!granted) {
            loadJob?.cancel()
            lastFound = null
        }
    }

    /** Searches again; with [force] false, a search another screen finished after the latest change is used instead. */
    fun refresh(force: Boolean = true) {
        if (!PhonePdfSource.hasAccess(context)) return
        loadJob?.cancel()
        _state.update { it.copy(loading = true) }
        loadJob = viewModelScope.launch {
            try {
                val found = sharedLoad(force)
                // Filtered and sorted in the background first (speed-7): the next frame reads [PhoneFilesState.shown], and
                // a new list of up to 7,000 files used to be sorted there, on the main thread.
                withContext(Dispatchers.Default) { _state.value.let { PhoneFilesState.warm(it.copy(all = found), it.shownQuery) } }
                _state.update { state ->
                    val present = found.mapTo(HashSet()) { it.uri.toString() }
                    state.copy(all = found, loading = false, selected = state.selected.filter { it in present })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(all = it.all ?: emptyList(), loading = false) }
            }
        }
    }

    private var queryJob: Job? = null

    /**
     * The text box follows the keystroke at once; the list is filtered and sorted on a background thread (7,000 files
     * were filtered on the main thread per keystroke) and switches to the new query when that is done.
     */
    fun setQuery(query: String) {
        _state.update { it.copy(query = query, appliedQuery = it.appliedQuery ?: it.query) }
        queryJob?.cancel()
        queryJob = viewModelScope.launch(Dispatchers.Default) {
            _state.value.let { PhoneFilesState.warm(it, query) }
            _state.update { if (it.query == query) it.copy(appliedQuery = null).keepingShownSelection() else it }
        }
    }
    fun setFilter(filter: PhoneFileFilter) = _state.update { it.copy(filter = filter).keepingShownSelection() }

    /** Choosing the current sort again flips its direction; a new sort starts in its natural direction. */
    fun setSort(sort: PhoneFileSort) {
        _state.update {
            if (it.sort == sort) it.copy(ascending = !it.ascending) else it.copy(sort = sort, ascending = PhoneFiles.defaultAscending(sort))
        }
        prefs.sort = _state.value.let { it.sort.name to it.ascending }
    }

    /** The whole list again, as on a new visit: no folder, kind, search or ticks. False when it was so already. */
    fun startAfresh(): Boolean {
        val now = _state.value
        if (now.folderPath == null && now.filter == PhoneFileFilter.ALL && now.query.isEmpty() && now.selected.isEmpty()) return false
        openFolder(null)
        setFilter(PhoneFileFilter.ALL)
        setQuery("")
        clearSelection()
        return true
    }

    fun toggleSelection(file: PhoneFile) = _state.update {
        val key = file.uri.toString()
        it.copy(selected = if (key in it.selected) it.selected - key else it.selected + key)
    }

    fun clearSelection() = _state.update { it.copy(selected = emptyList()) }

    /** Opens [path] in the Folders view ("" is the top of the storage); null goes back to the single list. */
    fun openFolder(path: String?) = _state.update { it.copy(folderPath = path?.trim('/'), query = if (path != null) "" else it.query, appliedQuery = null).keepingShownSelection() }

    /** One folder up; at the top, leaves the Folders view. */
    fun folderUp() = _state.update { state ->
        val path = state.folderPath ?: return@update state
        state.copy(folderPath = if (path.isEmpty()) null else path.substringBeforeLast('/', "")).keepingShownSelection()
    }

    fun setGrid(grid: Boolean) {
        prefs.grid = grid
        _state.update { it.copy(grid = grid) }
    }

    /**
     * Home's section, the Files tab and the full screen each have a view model, and each ran its own search of up to
     * 7,000 files when it first showed and again on every MediaStore change (two or three at once). The searches now
     * take turns, and one that started after the latest change and is less than [SHARE_FOR_MS] old is shared.
     */
    private suspend fun sharedLoad(force: Boolean): List<PhoneFile> = loadLock.withLock {
        val now = SystemClock.elapsedRealtime()
        val found = lastFound
        if (!force && found != null && lastFoundAt >= lastChangeAt && now - lastFoundAt < SHARE_FOR_MS) return@withLock found
        PhonePdfSource.load(context).also {
            lastFound = it
            lastFoundAt = now
        }
    }

    override fun onCleared() {
        stopObserving()
    }

    private companion object {

        /** The last list found, shared by Home and Files so switching between them shows it at once while it refreshes. */
        @Volatile
        var lastFound: List<PhoneFile>? = null

        /** When the search that found [lastFound] started, and when MediaStore last reported a change (elapsed time). */
        @Volatile
        var lastFoundAt = 0L
        @Volatile
        var lastChangeAt = 0L

        /** One search at a time for all the view models; see sharedLoad. */
        val loadLock = Mutex()

        /** How long a search is shared with another screen's view model when nothing changed meanwhile. */
        const val SHARE_FOR_MS = 15_000L
    }
}

/** The state with the [chosen] sort of an earlier visit; as it is when there is none (or it is not known any more). */
private fun PhoneFilesState.sortedAsChosen(chosen: Pair<String, Boolean>?): PhoneFilesState {
    val sort = PhoneFileSort.entries.firstOrNull { it.name == chosen?.first } ?: return this
    return copy(sort = sort, ascending = chosen?.second ?: PhoneFiles.defaultAscending(sort))
}
