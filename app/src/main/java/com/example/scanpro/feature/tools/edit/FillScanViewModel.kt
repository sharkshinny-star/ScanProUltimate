package com.example.scanpro.feature.tools.edit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.imaging.PdfFillScanTools.FormField
import com.example.scanpro.imaging.PdfToolsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the Fill scanned form editor (N8) shows. [uri] null means the editor is closed. */
data class FillScanUiState(
    val uri: Uri? = null,
    val pageCount: Int = 0,
    /** Each page's size as it is shown (crop box turned by /Rotate), in points. */
    val pageSizes: List<Pair<Float, Float>> = emptyList(),
    val failed: Boolean = false,
    val page: Int = 0,
    /** The places to write found so far, by page; a page not listed has not been looked at yet. */
    val fields: Map<Int, List<FormField>> = emptyMap(),
    val entries: List<FillEntry> = emptyList(),
    val undo: List<List<FillEntry>> = emptyList(),
    val redo: List<List<FillEntry>> = emptyList(),
    /**
     * The stamp picked on the page (dragged, resized, deleted by the controls): an index into [entries] that the view
     * model keeps pointing at the same entry when one before it is removed (round 5, m5); -1 for none.
     */
    val selected: Int = -1
)

/**
 * Holds a Fill scanned form session outside the screen: what was typed and ticked, and the page, are kept in the saved
 * state, so turning the phone or the system closing the app in the background loses nothing. The places to write are
 * found again from the page pictures when needed.
 */
@HiltViewModel
class FillScanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saved: SavedStateHandle
) : ViewModel() {
    // Read and written off the main thread (StrictMode disk read, round 5 m6): the file is opened on first use there.
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow(FillScanUiState())
    val state: StateFlow<FillScanUiState> = _state.asStateFlow()

    private var openJob: Job? = null
    private val detectJobs = HashMap<Int, Job>()

    init {
        saved.get<Uri>(KEY_URI)?.let { uri ->
            val items = saved.get<ArrayList<String>>(KEY_ITEMS).orEmpty()
            val texts = saved.get<ArrayList<String>>(KEY_TEXTS).orEmpty()
            _state.value = FillScanUiState(
                uri = uri,
                page = saved.get<Int>(KEY_PAGE) ?: 0,
                entries = items.mapIndexedNotNull { i, s -> decode(s, texts.getOrElse(i) { "" }) }
            )
            load(uri)
        }
        viewModelScope.launch {
            _state.collect { st ->
                val uri = st.uri
                if (uri == null) {
                    listOf(KEY_URI, KEY_PAGE, KEY_ITEMS, KEY_TEXTS).forEach { saved.remove<Any>(it) }
                    return@collect
                }
                saved[KEY_URI] = uri
                saved[KEY_PAGE] = st.page
                saved[KEY_ITEMS] = ArrayList(st.entries.map(::encode))
                saved[KEY_TEXTS] = ArrayList(st.entries.map { it.text })
            }
        }
    }

    /** Opens the editor on [uri] with nothing written yet. */
    fun open(uri: Uri) {
        // "Try again" after a save that failed reopens the same file: the work is still here, so keep it.
        val current = _state.value
        if (current.uri == uri && !current.failed) return
        _state.value = FillScanUiState(uri = uri)
        load(uri)
    }

    /** Goes on with kept work: [entries] as they were written on [uri]. */
    fun openWith(uri: Uri, entries: List<FillEntry>) {
        _state.value = FillScanUiState(uri = uri, page = entries.lastOrNull()?.page ?: 0, entries = entries)
        load(uri)
    }

    /** Reads the page sizes. */
    private fun load(uri: Uri) {
        openJob?.cancel()
        detectJobs.values.forEach { it.cancel() }
        detectJobs.clear()
        openJob = viewModelScope.launch {
            val sizes = withContext(Dispatchers.IO) {
                runCatching {
                    val copy = FileLimits.stoppable { PdfToolsEngine.copyUriToTemp(context, uri, "fillscan_work_${UUID.randomUUID()}.pdf") }
                    try {
                        PdfToolsEngine.openPdf(copy).use { doc ->
                            (0 until doc.numberOfPages).map { i ->
                                val shape = PdfAnnotateTools.Shape.of(doc.getPage(i))
                                shape.displayWidth to shape.displayHeight
                            }
                        }
                    } finally {
                        copy.delete()
                    }
                }.getOrNull()
            }
            _state.update {
                if (it.uri != uri) it
                else if (sizes.isNullOrEmpty()) it.copy(failed = true)
                else it.copy(pageCount = sizes.size, pageSizes = sizes, page = it.page.coerceIn(0, sizes.size - 1), failed = false)
            }
        }
    }

    /** Finds the places to write on [page] from its picture [bitmap], once per page. */
    fun detect(page: Int, bitmap: Bitmap) {
        val uri = _state.value.uri ?: return
        if (_state.value.fields.containsKey(page) || detectJobs[page]?.isActive == true) return
        // Found and stored on a worker thread: the state flow is safe to update from there.
        detectJobs[page] = viewModelScope.launch(Dispatchers.Default) {
            val found = runCatching { PdfFillScanTools.detectFields(bitmap) }.getOrDefault(emptyList())
            // The search cannot stop half way: when the editor was closed or another file opened meanwhile, the old
            // page's fields went into the new session, and that page was never looked at again.
            ensureActive()
            _state.update { if (it.uri == uri) it.copy(fields = it.fields + (page to found)) else it }
        }
    }

    fun close() {
        openJob?.cancel()
        detectJobs.values.forEach { it.cancel() }
        detectJobs.clear()
        _state.value = FillScanUiState()
    }

    fun setPage(page: Int) {
        val st = _state.value
        _state.update { it.copy(page = page.coerceIn(0, (st.pageCount - 1).coerceAtLeast(0))) }
    }

    fun add(entry: FillEntry) = change(_state.value.entries + entry)

    /** Adds [entry] and picks it, so a stamp just placed can be nudged. */
    fun addAndSelect(entry: FillEntry) {
        add(entry)
        _state.update { it.copy(selected = it.entries.lastIndex) }
    }

    /** Picks the entry at [index] (-1 or out of range: none). */
    fun select(index: Int) = _state.update { it.copy(selected = if (index in it.entries.indices) index else -1) }

    /** W8-E: starts a move of a stamp: one undo step for the whole drag, however many [moveBy] calls follow. */
    fun beginMove() = change(_state.value.entries)

    /** Moves entry [index] by ([dx], [dy]) (normalised), kept on its page; no undo step of its own (see [beginMove]). */
    fun moveBy(index: Int, dx: Float, dy: Float) {
        val entries = _state.value.entries
        val entry = entries.getOrNull(index) ?: return
        _state.update { it.copy(entries = entries.toMutableList().also { list -> list[index] = PdfFillScanTools.movedBy(entry, dx, dy) }) }
    }

    /** Makes stamp [index] [factor] times as big about its centre, within the size limits; one undo step. */
    fun resize(index: Int, factor: Float) {
        val st = _state.value
        val entry = st.entries.getOrNull(index) ?: return
        val size = st.pageSizes.getOrNull(entry.page) ?: return
        val resized = PdfFillScanTools.resizedBy(entry, factor, size.first, size.second)
        if (resized != entry) change(st.entries.toMutableList().also { it[index] = resized })
    }

    /** Pinch step on stamp [index]: [factor] times as big, no undo step of its own (see [beginMove], called once at the start of the pinch). */
    fun resizeLive(index: Int, factor: Float) {
        val st = _state.value
        val entry = st.entries.getOrNull(index) ?: return
        val size = st.pageSizes.getOrNull(entry.page) ?: return
        val resized = PdfFillScanTools.resizedBy(entry, factor, size.first, size.second)
        if (resized != entry) _state.update { it.copy(entries = st.entries.toMutableList().also { l -> l[index] = resized }) }
    }

    /** The initials typed once for the initials stamp, kept on this phone; empty when none were given yet. */
    val initials: StateFlow<String> get() = _initials.asStateFlow()
    private val _initials = MutableStateFlow("")

    init {
        viewModelScope.launch(prefsThread) {
            val kept = prefs.getString(KEY_INITIALS, "").orEmpty()
            // Typed meanwhile (before the file was read): what was typed wins.
            _initials.update { if (it.isEmpty()) kept else it }
        }
    }

    fun setInitials(value: String) {
        val clean = value.trim().takeWhole(6)
        _initials.value = clean
        viewModelScope.launch(prefsThread) { prefs.edit().putString(KEY_INITIALS, clean).apply() }
    }

    /** Changes the text of entry [index]; blank text removes it. */
    fun setText(index: Int, text: String) {
        val entries = _state.value.entries
        val entry = entries.getOrNull(index) ?: return
        if (text.isBlank()) remove(index) else change(entries.toMutableList().also { it[index] = entry.copy(text = text) })
    }

    /** Removes entry [index]; the picked stamp stays the same stamp when an earlier entry goes (-1 when it is the one removed). */
    fun remove(index: Int) {
        val entries = _state.value.entries
        if (index !in entries.indices) return
        change(entries.filterIndexed { i, _ -> i != index }) { picked -> if (picked == index) -1 else if (picked > index) picked - 1 else picked }
    }

    /** The entry (index) on the shown page at normalised [x], [y]; -1 for none. */
    fun entryAt(x: Float, y: Float): Int {
        val st = _state.value
        var best = -1
        st.entries.forEachIndexed { i, e ->
            if (e.page == st.page && x in (e.left - 0.008f)..(e.right + 0.008f) && y in (e.top - 0.008f)..(e.bottom + 0.008f)) best = i
        }
        return best
    }

    fun undo() {
        val st = _state.value
        val previous = st.undo.lastOrNull() ?: return
        // Entries may have come or gone before the picked one: no stamp stays picked.
        _state.update { it.copy(entries = previous, undo = it.undo.dropLast(1), redo = (it.redo + listOf(it.entries)).takeLast(50), selected = -1) }
    }

    fun redo() {
        val next = _state.value.redo.lastOrNull() ?: return
        _state.update { it.copy(entries = next, redo = it.redo.dropLast(1), undo = (it.undo + listOf(it.entries)).takeLast(50), selected = -1) }
    }

    private fun change(entries: List<FillEntry>, selected: (Int) -> Int = { it }) {
        _state.update { it.copy(entries = entries, undo = (it.undo + listOf(it.entries)).takeLast(50), redo = emptyList(), selected = selected(it.selected)) }
    }

    override fun onCleared() = close()

    internal companion object {
        /** One at a time, in order, for every session: a write is read by the next session that opens. */
        private val prefsThread = Dispatchers.IO.limitedParallelism(1)
        private const val KEY_URI = "fillscan_uri"
        private const val KEY_PAGE = "fillscan_page"
        private const val KEY_ITEMS = "fillscan_items"
        private const val KEY_TEXTS = "fillscan_texts"
        /** Also read and written by Edit PDF's Sign mode, which offers the same initials (W2-C). */
        const val PREFS = "fill_scan_stamps"
        const val KEY_INITIALS = "initials"

        /** An entry without its text: page, tick, the four edges and (W8-E) the kind of stamp. */
        fun encode(e: FillEntry): String = listOf(e.page, if (e.tick) 1 else 0, e.left, e.top, e.right, e.bottom, e.mark.name).joinToString(",")

        /** Reads what [encode] wrote; a state saved before stamps existed has six parts and no mark. */
        fun decode(s: String, text: String): FillEntry? = runCatching {
            val p = s.split(',')
            val mark = p.getOrNull(6)?.let { name -> runCatching { PdfFillScanTools.Mark.valueOf(name) }.getOrNull() } ?: PdfFillScanTools.Mark.NONE
            FillEntry(p[0].toInt(), p[2].toFloat(), p[3].toFloat(), p[4].toFloat(), p[5].toFloat(), text, p[1] == "1", mark)
        }.getOrNull()
    }
}
