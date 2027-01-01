package com.example.scanpro.feature.tools.edit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.TextMarks
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfToolsEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.IdentityHashMap
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.round
import kotlinx.coroutines.delay

/**
 * The tools of the Annotate PDF editor (F297, Edit PDF round 2): [ERASER] removes whole ink strokes, [ELLIPSE], [LINE]
 * and [TEXTBOX] join the box and arrow.
 */
enum class AnnotateTool { SELECT, HIGHLIGHT, UNDERLINE, STRIKEOUT, PEN, ERASER, RECTANGLE, ELLIPSE, LINE, ARROW, TEXTBOX, NOTE }

/** Swatches offered for every tool: yellow, green, blue, pink, red, black. */
internal val ANNOTATE_COLOURS = listOf(0xFFFFD600.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFFEC407A.toInt(), 0xFFE53935.toInt(), 0xFF212121.toInt())

/** Pen, box and arrow widths in points: thin, medium, thick. */
internal val ANNOTATE_WIDTHS = listOf(1f, 2.5f, 5f)

/** Text sizes offered for a text box, in points: small, medium, large. */
internal val ANNOTATE_FONT_SIZES = listOf(10f, 14f, 20f)

/** One tool's remembered colour, line width and text size. */
internal data class ToolStyle(val colour: Int, val width: Float, val fontSize: Float)

/**
 * E11: each tool's last colour, width and text size, kept in local preferences. Defaults: Pen blue, Highlight yellow
 * (and Underline, Strike through), Box, Circle, Line and Arrow red, Note red, Free text black.
 */
internal object AnnotateToolPrefs {
    const val PREFS = "annotate_tool_styles"

    fun defaultColour(tool: AnnotateTool): Int = when (tool) {
        AnnotateTool.PEN -> ANNOTATE_COLOURS[2]
        AnnotateTool.RECTANGLE, AnnotateTool.ELLIPSE, AnnotateTool.LINE, AnnotateTool.ARROW, AnnotateTool.NOTE -> ANNOTATE_COLOURS[4]
        AnnotateTool.TEXTBOX -> ANNOTATE_COLOURS[5]
        else -> ANNOTATE_COLOURS[0]
    }

    fun read(context: Context, tool: AnnotateTool): ToolStyle {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ToolStyle(
            p.getInt("${tool.name}_colour", defaultColour(tool)),
            p.getFloat("${tool.name}_width", ANNOTATE_WIDTHS[1]),
            p.getFloat("${tool.name}_font", ANNOTATE_FONT_SIZES[1])
        )
    }

    fun write(context: Context, tool: AnnotateTool, style: ToolStyle) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("${tool.name}_colour", style.colour).putFloat("${tool.name}_width", style.width).putFloat("${tool.name}_font", style.fontSize).apply()
    }
}

/** What the Annotate PDF editor shows. [uri] null means the editor is closed. */
data class AnnotateUiState(
    val uri: Uri? = null,
    val pageCount: Int = 0,
    /** Each page's size as it is shown (crop box turned by /Rotate), in points. */
    val pageSizes: List<Pair<Float, Float>> = emptyList(),
    val failed: Boolean = false,
    val page: Int = 0,
    val tool: AnnotateTool = AnnotateTool.HIGHLIGHT,
    val colour: Int = ANNOTATE_COLOURS[0],
    val width: Float = ANNOTATE_WIDTHS[1],
    val annotations: List<PageAnnotation> = emptyList(),
    /** Index into [annotations] of the one selected, or -1. */
    val selected: Int = -1,
    /** Index into [existing] of a selected annotation the file already had and the user has not changed yet, or -1. */
    val selectedExisting: Int = -1,
    /** A text box's text size, in points. */
    val fontSize: Float = ANNOTATE_FONT_SIZES[1],
    /** Only a stylus (or its eraser end) draws; a finger pans and zooms. */
    val stylusOnly: Boolean = false,
    /** A stylus has touched the screen since the PDF was opened: only then is [stylusOnly] offered. */
    val stylusSeen: Boolean = false,
    val undo: List<List<PageAnnotation>> = emptyList(),
    val redo: List<List<PageAnnotation>> = emptyList(),
    /** Annotations the file already has; kept as they are and shown for reference. */
    val existing: List<PdfAnnotateTools.ExistingAnnotation> = emptyList(),
    /** Words of the pages read so far, by page, for snapping highlights to the text. */
    val words: Map<Int, List<PdfAnnotateTools.WordBox>> = emptyMap()
) {
    /** What is selected, new or from the file; null when nothing is. */
    val selectedAnnotation: PageAnnotation?
        get() = annotations.getOrNull(selected)?.takeUnless { it.removed } ?: existing.getOrNull(selectedExisting)?.annotation

    /**
     * Positions in page [page]'s /Annots of the file's own annotations the page picture must not show: the ones the user
     * changed or deleted, and the one selected (it is drawn here, where it is being moved).
     */
    fun hiddenSources(page: Int): Set<Int> {
        val out = HashSet<Int>()
        annotations.forEach { if (it.page == page && it.source >= 0) out += it.source }
        existing.getOrNull(selectedExisting)?.annotation?.let { if (it.page == page && it.source >= 0) out += it.source }
        return out
    }

    /** The file's own annotations on [page] that are still as the file has them, the ones to draw from [existing]. */
    fun untouchedExisting(page: Int): List<PdfAnnotateTools.ExistingAnnotation> {
        val taken = annotations.filter { it.page == page && it.source >= 0 }.map { it.source }.toSet()
        return existing.filter { it.annotation.page == page && it.annotation.source !in taken }
    }
}

/**
 * Holds an Annotate PDF session outside the screen: the annotations drawn so far, the page, tool, colour and width
 * are kept in the saved state, so turning the phone or the system closing the app in the background loses nothing.
 * The working copy used to read the words is app-private cache, deleted when the editor closes.
 */
@HiltViewModel
class AnnotatePdfViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(AnnotateUiState())
    val state: StateFlow<AnnotateUiState> = _state.asStateFlow()

    private class Opened(
        val reader: WordReader,
        val sizes: List<Pair<Float, Float>>,
        val existing: List<PdfAnnotateTools.ExistingAnnotation>,
        val words: Pair<Int, List<PdfAnnotateTools.WordBox>>
    )

    /**
     * The working copy and the document open on it, kept for the session: each page turned used to load the whole copy
     * again for its words, so a swipe through ten pages of a large PDF parsed it ten times at once. PDFBox documents are
     * not thread-safe, so once the editor holds it, it is read and closed only on [wordThread].
     */
    private class WordReader(private val file: File, private val doc: PDDocument) {
        /** The words on [page]; empty for a page of pictures or one that cannot be read. */
        fun words(page: Int): List<PdfAnnotateTools.WordBox> =
            runCatching { PdfAnnotateTools.pageWords(doc, page) }.getOrDefault(emptyList())

        /** See [AnnotatePdfViewModel.withoutAnnotations]. On the word thread only. */
        fun without(page: Int, base: Bitmap, hidden: Set<Int>): Bitmap? {
            if (hidden.isEmpty() || page !in 0 until doc.numberOfPages) return null
            val pdPage = doc.getPage(page)
            val all = pdPage.annotations
            val skip = hidden.mapNotNull { all.getOrNull(it) }
            if (skip.isEmpty()) return null
            val shape = PdfAnnotateTools.Shape.of(pdPage)
            val padX = PATCH_PAD_PT / shape.displayWidth
            val padY = PATCH_PAD_PT / shape.displayHeight
            val rects = skip.mapNotNull { a ->
                val r = a.rectangle ?: return@mapNotNull null
                val c1 = shape.toDisplay(r.lowerLeftX, r.lowerLeftY)
                val c2 = shape.toDisplay(r.upperRightX, r.upperRightY)
                floatArrayOf(minOf(c1.first, c2.first) - padX, minOf(c1.second, c2.second) - padY, maxOf(c1.first, c2.first) + padX, maxOf(c1.second, c2.second) + padY)
            }
            val objects = skip.map { it.cosObject }
            val renderer = com.example.scanpro.imaging.PdfPageDrawer(doc)
            renderer.annotationsFilter = com.tom_roush.pdfbox.pdmodel.interactive.annotation.AnnotationFilter { a -> objects.none { it === a.cosObject } }
            val clean = renderer.renderImage(page, base.width / shape.displayWidth)
            return try { AnnotateBackdrop.patch(base, clean, rects) } finally { clean.recycle() }
        }

        fun close() {
            runCatching { doc.close() }
            file.delete()
        }
    }

    /** One low-priority thread for the words: pages are read one at a time and give way to the UI thread. */
    private val wordThread = BackgroundWork.tools.limitedParallelism(1)
    /** Page reads wait their turn here, so whether the page is still shown is checked just before its read. */
    private val wordQueue = Mutex()
    private var reader: WordReader? = null
    private var openJob: Job? = null
    private val wordJobs = HashMap<Int, Job>()

    private var persisted: List<PageAnnotation>? = null
    private var persistJob: Job? = null

    /** Each annotation as [encode] wrote it, for [persistAnnotations]. */
    private var encoded = IdentityHashMap<PageAnnotation, String>()

    init {
        saved.get<Uri>(KEY_URI)?.let { uri ->
            // A large session was kept in a file rather than in the saved state (see persistAnnotations).
            val fromFile = if (saved.get<Boolean>(KEY_IN_FILE) == true) readSessionFile() else null
            val items = fromFile?.first ?: saved.get<ArrayList<String>>(KEY_ITEMS).orEmpty()
            val texts = fromFile?.second ?: saved.get<ArrayList<String>>(KEY_TEXTS).orEmpty()
            val annotations = items.mapIndexedNotNull { i, s -> decode(s, texts.getOrElse(i) { "" }) }
            _state.value = AnnotateUiState(
                uri = uri,
                page = saved.get<Int>(KEY_PAGE) ?: 0,
                tool = saved.get<String>(KEY_TOOL)?.let { runCatching { AnnotateTool.valueOf(it) }.getOrNull() } ?: AnnotateTool.HIGHLIGHT,
                colour = saved.get<Int>(KEY_COLOUR) ?: ANNOTATE_COLOURS[0],
                width = saved.get<Float>(KEY_WIDTH) ?: ANNOTATE_WIDTHS[1],
                fontSize = saved.get<Float>(KEY_FONT) ?: ANNOTATE_FONT_SIZES[1],
                stylusOnly = saved.get<Boolean>(KEY_STYLUS) == true && saved.get<Boolean>(KEY_STYLUS_SEEN) == true,
                stylusSeen = saved.get<Boolean>(KEY_STYLUS_SEEN) == true,
                annotations = annotations
            )
            load(uri)
        }
        viewModelScope.launch {
            _state.collect { st ->
                val uri = st.uri
                if (uri == null) {
                    listOf(KEY_URI, KEY_PAGE, KEY_TOOL, KEY_COLOUR, KEY_WIDTH, KEY_FONT, KEY_STYLUS, KEY_STYLUS_SEEN, KEY_ITEMS, KEY_TEXTS, KEY_IN_FILE).forEach { saved.remove<Any>(it) }
                    persistJob?.cancel()
                    persisted = null
                    viewModelScope.launch(Dispatchers.IO) { sessionFile().delete() }
                    return@collect
                }
                saved[KEY_URI] = uri
                saved[KEY_PAGE] = st.page
                saved[KEY_TOOL] = st.tool.name
                saved[KEY_COLOUR] = st.colour
                saved[KEY_WIDTH] = st.width
                saved[KEY_FONT] = st.fontSize
                saved[KEY_STYLUS] = st.stylusOnly
                saved[KEY_STYLUS_SEEN] = st.stylusSeen
                persistAnnotations(st.annotations)
            }
        }
    }

    /**
     * The annotations as they would come back after the system closed the app. Small sessions go in the saved state;
     * a large one (hundreds of pen strokes, each a long list of points) would make that bundle too large to hand over,
     * which crashes the app when the user switches away (review of F297), so it is written to a private cache file
     * instead, a moment after the last change, and only a flag stays in the saved state.
     */
    private fun persistAnnotations(annotations: List<PageAnnotation>) {
        if (annotations === persisted) return
        persisted = annotations
        persistJob?.cancel()
        // Only what is new is written out: with hundreds of strokes on a page, each further one had to wait for all the others.
        val before = encoded
        val now = IdentityHashMap<PageAnnotation, String>(annotations.size)
        val items = annotations.map { a -> (before[a] ?: encode(a)).also { now[a] = it } }
        encoded = now
        val texts = annotations.map { it.text }
        if (items.sumOf { it.length } + texts.sumOf { it.length } <= SAVED_BUDGET_CHARS) {
            saved[KEY_ITEMS] = ArrayList(items)
            saved[KEY_TEXTS] = ArrayList(texts)
            saved.remove<Boolean>(KEY_IN_FILE)
            return
        }
        persistJob = viewModelScope.launch {
            delay(SESSION_WRITE_DELAY_MS)
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val json = org.json.JSONObject().put("items", org.json.JSONArray(items)).put("texts", org.json.JSONArray(texts))
                    val target = sessionFile()
                    val temp = File(target.path + ".tmp")
                    temp.writeText(json.toString())
                    if (!temp.renameTo(target)) { temp.copyTo(target, overwrite = true); temp.delete() }
                }.isSuccess
            }
            if (written) {
                saved.remove<ArrayList<String>>(KEY_ITEMS)
                saved.remove<ArrayList<String>>(KEY_TEXTS)
                saved[KEY_IN_FILE] = true
            } else {
                // The file was not written (full cache): keep the last copy held in the saved state rather than nothing.
                saved.remove<Boolean>(KEY_IN_FILE)
            }
        }
    }

    /** The private file a large session is kept in; under a prefix the cache sweep removes after an hour unused. */
    private fun sessionFile() = File(context.cacheDir, "annot_work_session.json")

    private fun readSessionFile(): Pair<List<String>, List<String>>? = runCatching {
        val json = org.json.JSONObject(sessionFile().readText())
        val items = json.getJSONArray("items").let { a -> List(a.length()) { a.getString(it) } }
        val texts = json.getJSONArray("texts").let { a -> List(a.length()) { a.getString(it) } }
        items to texts
    }.getOrNull()

    /** Opens the editor on [uri] with nothing drawn yet, showing [page] (from 0; the last page when the PDF has fewer). */
    fun open(uri: Uri, page: Int = 0) {
        // "Try again" after a save that failed reopens the same file: the work is still here, so keep it.
        val current = _state.value
        if (current.uri == uri && !current.failed) return
        _state.value = styled(AnnotateUiState(uri = uri, page = page.coerceAtLeast(0)))
        load(uri)
    }

    /** [st] with the remembered colour, width and text size of its tool. */
    private fun styled(st: AnnotateUiState): AnnotateUiState {
        val style = AnnotateToolPrefs.read(context, st.tool)
        return st.copy(colour = style.colour, width = style.width, fontSize = style.fontSize)
    }

    private fun remember(st: AnnotateUiState) = AnnotateToolPrefs.write(context, st.tool, ToolStyle(st.colour, st.width, st.fontSize))

    /**
     * Opens the editor on [uri] with [snapshot]'s annotations and Undo steps: Edit PDF stepping back into Mark up
     * (P2-1 step 3), so the next Undo takes back the last annotation drawn there.
     */
    internal fun openWith(uri: Uri, snapshot: MarkUpSnapshot) {
        _state.value = styled(AnnotateUiState(uri = uri, annotations = snapshot.annotations, undo = snapshot.undo.takeLast(MAX_UNDO)))
        load(uri)
    }

    /** The annotations and their Undo steps as they stand, for Edit PDF to keep when it leaves Mark up. */
    internal fun snapshot(): MarkUpSnapshot = _state.value.let { MarkUpSnapshot(it.annotations, it.undo) }

    /** Reads the page sizes, the file's own annotations and the first page's words. */
    private fun load(uri: Uri) {
        openJob?.cancel()
        wordJobs.values.forEach { it.cancel() }
        wordJobs.clear()
        releaseReader()
        openJob = viewModelScope.launch {
            // Held outside withContext, as in PdfPreviewSession.open: when the editor was closed or another file opened
            // while the copy was made, withContext threw as it returned and the copy was left in the cache.
            var opened: Opened? = null
            try {
                withContext(Dispatchers.IO) { FileLimits.stoppable { opened = openCopy(uri, _state.value.page) } }
            } catch (error: Throwable) {
                opened?.let { closeLater(it.reader) }
                throw error
            }
            val ready = opened
            if (ready == null) {
                _state.update { if (it.uri == uri) it.copy(failed = true) else it }
                return@launch
            }
            reader = ready.reader
            _state.update {
                if (it.uri != uri) it else it.copy(
                    pageCount = ready.sizes.size,
                    pageSizes = ready.sizes,
                    page = it.page.coerceIn(0, ready.sizes.size - 1),
                    existing = ready.existing,
                    words = it.words + ready.words,
                    failed = false
                )
            }
            loadWords(_state.value.page)
        }
    }

    /**
     * Copies [uri] to the cache and reads its page sizes, its own annotations and the words of page [first], the page
     * shown first (the last page when there are fewer); the document stays open for the other pages' words. Null when it
     * cannot be read or has no pages.
     */
    private fun openCopy(uri: Uri, first: Int): Opened? {
        val copy = runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "annot_work_${UUID.randomUUID()}.pdf") }
            .getOrElse { return null }
        val doc = runCatching { PdfToolsEngine.openPdf(copy) }.getOrElse { copy.delete(); return null }
        val opened = runCatching {
            val sizes = (0 until doc.numberOfPages).map { i ->
                val shape = PdfAnnotateTools.Shape.of(doc.getPage(i))
                shape.displayWidth to shape.displayHeight
            }
            if (sizes.isEmpty()) null
            else {
                val page = first.coerceIn(0, sizes.size - 1)
                Opened(WordReader(copy, doc), sizes, PdfAnnotateTools.readAnnotations(doc), page to PdfAnnotateTools.pageWords(doc, page))
            }
        }.getOrNull()
        if (opened == null) WordReader(copy, doc).close()
        return opened
    }

    private fun loadWords(page: Int) {
        val source = reader ?: return
        if (_state.value.words.containsKey(page) || wordJobs[page]?.isActive == true) return
        wordJobs[page] = viewModelScope.launch {
            wordQueue.withLock {
                // Skipped when the page was turned again while it waited: a swipe through ten pages reads only the page
                // it stops on, not every page it passed. Checked here on the main thread, where pages are turned, so a
                // page turned back to meanwhile still finds its job waiting or gets a new one.
                if (_state.value.page == page) {
                    val words = withContext(wordThread) { source.words(page) }
                    _state.update { it.copy(words = it.words + (page to words)) }
                }
            }
        }
    }

    /** Lets the session's document go; it is closed and its copy deleted by [closeLater]. */
    private fun releaseReader() {
        reader?.let { closeLater(it) }
        reader = null
    }

    /**
     * Closes [reader] on [wordThread], after any read still running there: a page's words cannot be stopped half way,
     * and the document must not be closed under them. Not tied to viewModelScope, so it still runs in onCleared.
     */
    private fun closeLater(reader: WordReader) {
        wordThread.asExecutor().execute { reader.close() }
    }

    fun close() {
        openJob?.cancel()
        wordJobs.values.forEach { it.cancel() }
        wordJobs.clear()
        releaseReader()
        _state.value = AnnotateUiState()
    }

    fun setPage(page: Int) {
        val st = _state.value
        // While the PDF is still being read its length is not known: kept as asked, and brought within it once it is.
        val target = if (st.pageCount > 0) page.coerceIn(0, st.pageCount - 1) else page.coerceAtLeast(0)
        _state.update { it.copy(page = target, selected = -1, selectedExisting = -1) }
        loadWords(target)
    }

    /** Lets go of the selected annotation. */
    fun deselect() = _state.update { it.copy(selected = -1, selectedExisting = -1) }

    fun setTool(tool: AnnotateTool) = _state.update {
        val style = AnnotateToolPrefs.read(context, tool)
        it.copy(tool = tool, colour = style.colour, width = style.width, fontSize = style.fontSize, selected = -1, selectedExisting = -1)
    }

    /** Chooses the line width for the next stroke or shape and, with one selected, gives it that width too. */
    fun setWidth(width: Float) {
        modifySelected { if (it.kind != Kind.HIGHLIGHT && it.kind != Kind.UNDERLINE && it.kind != Kind.STRIKEOUT && it.kind != Kind.NOTE && it.kind != Kind.TEXTBOX) it.copy(width = width) else it }
        _state.update { it.copy(width = width).also(::remember) }
    }

    /** Only the stylus draws when [on]; a finger then pans, zooms and selects. Never on for someone who has only used a finger. */
    fun setStylusOnly(on: Boolean) = _state.update { it.copy(stylusOnly = on && it.stylusSeen) }

    /** A stylus (or its eraser end) has touched the screen. */
    fun stylusTouched() = _state.update { if (it.stylusSeen) it else it.copy(stylusSeen = true) }

    /** Chooses the text size for the next text box and, with a text box selected, gives it that size too. */
    fun setFontSize(size: Float) {
        _state.update { it.copy(fontSize = size).also(::remember) }
        modifySelected { if (it.kind == Kind.TEXTBOX) it.copy(fontSize = size) else it }
    }

    /** Chooses the colour for what is drawn next and, with an annotation selected, gives it that colour too. */
    fun setColour(colour: Int) {
        modifySelected { if (it.colour != colour) it.copy(colour = colour) else it }
        _state.update { it.copy(colour = colour).also(::remember) }
    }

    fun add(annotation: PageAnnotation) {
        val size = _state.value.pageSizes.getOrNull(annotation.page)
        val fitted = if (size != null) PdfAnnotateTools.fitTextBox(annotation, size.first, size.second) else annotation
        val (list, at) = joined(_state.value, fitted, -1)
        // A new shape is ready to be moved or resized. Not a stroke or a mark on words: the next one often starts beside it.
        change(list, select = if (annotation.kind in SELECTED_WHEN_ADDED) at else -1)
    }

    /**
     * The session's annotations with [mark] put in, joined with the marks already over the same words (see
     * [TextMarks.join]), the file's own ones too. [at] is its place when it is a changed one. Returns the list and its place.
     */
    private fun joined(st: AnnotateUiState, mark: PageAnnotation, at: Int): Pair<List<PageAnnotation>, Int> {
        if (!TextMarks.isTextMark(mark.kind)) {
            return if (at >= 0) st.annotations.toMutableList().also { it[at] = mark } to at else st.annotations + mark to st.annotations.size
        }
        val own = st.untouchedExisting(mark.page).filter { it.editable && it.annotation.kind == mark.kind && it.annotation.source != mark.source }.map { it.annotation }
        val (list, place) = TextMarks.join(st.annotations + own, mark, st.words[mark.page].orEmpty(), at)
        // The file's own marks the new one did not touch stay as the file has them.
        val untouched = own.toSet()
        return list.filterIndexed { i, a -> i == place || a !in untouched } to list.take(place).count { it !in untouched }
    }

    /** Puts a copy of the selected annotation a little below it, selected. A mark on words has none: it belongs to its words. */
    fun duplicateSelected() {
        val st = _state.value
        val chosen = st.selectedAnnotation ?: return
        if (TextMarks.onWords(chosen, st.words[chosen.page].orEmpty())) return
        val b = PdfAnnotateTools.bounds(chosen)
        val dx = if (b[2] + COPY_SHIFT <= 1f) COPY_SHIFT else -COPY_SHIFT
        val dy = if (b[3] + COPY_SHIFT <= 1f) COPY_SHIFT else -COPY_SHIFT
        val list = st.annotations + PdfAnnotateTools.translate(chosen.copy(source = -1, removed = false), dx, dy)
        change(list, select = list.lastIndex)
    }

    /**
     * What a tap at ([x], [y]) on the current page can reach: the annotations made in this session and the file's own,
     * the file's underneath. [listIndex] is the position in [AnnotateUiState.annotations] or -1; [existingIndex] the
     * position in [AnnotateUiState.existing] or -1. Deleted ones and ones this editor cannot rewrite are left out.
     */
    private class Reach(val annotation: PageAnnotation, val listIndex: Int, val existingIndex: Int)

    private fun reachable(st: AnnotateUiState): List<Reach> {
        val taken = st.annotations.filter { it.source >= 0 }.map { it.page to it.source }.toSet()
        val own = st.existing.withIndex()
            .filter { it.value.editable && (it.value.annotation.page to it.value.annotation.source) !in taken }
            .map { Reach(it.value.annotation, -1, it.index) }
        val made = st.annotations.withIndex().filter { !it.value.removed }.map { Reach(it.value, it.index, -1) }
        return own + made
    }

    /**
     * A tap at ([x], [y]) on the current page: selects the annotation there, or clears the selection. Returns its
     * position in the session's annotations, [EXISTING] for one the file already had, or -1 for none.
     */
    fun tap(x: Float, y: Float): Int {
        val st = _state.value
        val reach = reachable(st)
        val hit = PdfAnnotateTools.hitTest(reach.map { it.annotation }, st.page, x, y)
        val found = reach.getOrNull(hit)
        _state.update { it.copy(selected = found?.listIndex ?: -1, selectedExisting = found?.existingIndex ?: -1) }
        return when {
            found == null -> -1
            found.listIndex >= 0 -> found.listIndex
            else -> EXISTING
        }
    }

    /**
     * E25: selects the file's own annotation at [existingIndex] (a position in [AnnotateUiState.existing]) and shows its
     * page. One already changed here is selected as the changed copy; a deleted or locked one is left alone.
     */
    fun selectExisting(existingIndex: Int) {
        val st = _state.value
        val old = st.existing.getOrNull(existingIndex)?.takeIf { it.editable } ?: return
        val a = old.annotation
        val copy = st.annotations.indexOfFirst { it.page == a.page && it.source == a.source && a.source >= 0 }
        if (copy >= 0 && st.annotations[copy].removed) return
        setPage(a.page)
        _state.update { it.copy(selected = copy, selectedExisting = if (copy >= 0) -1 else existingIndex) }
    }

    /**
     * Applies [transform] to the selected annotation as one Undo step. A file's own annotation that is selected becomes
     * a session annotation that replaces it when saved (the original is taken out then, not before).
     */
    private fun modifySelected(transform: (PageAnnotation) -> PageAnnotation) {
        val st = _state.value
        val size = st.pageSizes.getOrNull(st.page)
        fun fitted(a: PageAnnotation) = if (size != null) PdfAnnotateTools.fitTextBox(a, size.first, size.second) else a
        val chosen = st.annotations.getOrNull(st.selected)?.takeUnless { it.removed }
        if (chosen != null) {
            val updated = fitted(transform(chosen))
            if (updated != chosen) joined(st, updated, st.selected).let { (list, at) -> change(list, select = at) }
            return
        }
        val old = st.existing.getOrNull(st.selectedExisting)?.takeIf { it.editable } ?: return
        val updated = fitted(transform(old.annotation))
        if (updated == old.annotation) return
        val (list, at) = joined(st, updated, -1)
        change(list, select = at)
    }

    /** Replaces the selected annotation with [updated] (moved or resized by a drag), as one Undo step. */
    fun replaceSelected(updated: PageAnnotation) = modifySelected { updated.copy(page = it.page, source = it.source, removed = false) }

    fun deleteSelected() {
        val st = _state.value
        val chosen = st.annotations.getOrNull(st.selected)?.takeUnless { it.removed }
        if (chosen != null) {
            change(st.annotations.toMutableList().also { if (chosen.source >= 0) it[st.selected] = chosen.copy(removed = true) else it.removeAt(st.selected) })
            return
        }
        val old = st.existing.getOrNull(st.selectedExisting)?.takeIf { it.editable } ?: return
        change(st.annotations + old.annotation.copy(removed = true))
    }

    /**
     * Erases the ink strokes the path [path] (x, y pairs on the current page: a drag, or one point for a tap) touches,
     * whole strokes, as one Undo step. Returns how many were removed.
     */
    fun eraseInk(path: List<Float>): Int {
        val st = _state.value
        val reach = reachable(st)
        val hits = PdfAnnotateTools.inkTouchedBy(reach.map { it.annotation }, st.page, path).map { reach[it] }
        if (hits.isEmpty()) return 0
        val list = st.annotations.toMutableList()
        val gone = HashSet<Int>()
        val tombstones = ArrayList<PageAnnotation>()
        for (hit in hits) {
            if (hit.listIndex >= 0) {
                val a = list[hit.listIndex]
                if (a.source >= 0) list[hit.listIndex] = a.copy(removed = true) else gone += hit.listIndex
            } else tombstones += hit.annotation.copy(removed = true)
        }
        change(list.filterIndexed { i, _ -> i !in gone } + tombstones)
        return hits.size
    }

    /** The ink strokes on the current page [path] would erase, for showing them fading while the finger is still down. */
    fun inkTouched(path: List<Float>): List<PageAnnotation> {
        val st = _state.value
        val reach = reachable(st)
        return PdfAnnotateTools.inkTouchedBy(reach.map { it.annotation }, st.page, path).map { reach[it].annotation }
    }

    fun setNoteText(index: Int, text: String) {
        val st = _state.value
        val note = st.annotations.getOrNull(index) ?: return
        if (note.text == text) return
        change(st.annotations.toMutableList().also { it[index] = note.copy(text = text) }, keepSelection = true)
    }

    /** Gives the selected note or text box [text]; a text box grows to hold it. */
    fun setSelectedText(text: String) = modifySelected { if (it.text == text) it else it.copy(text = text) }

    fun undo() {
        val st = _state.value
        val previous = st.undo.lastOrNull() ?: return
        _state.value = st.copy(annotations = previous, undo = st.undo.dropLast(1), redo = st.redo + listOf(st.annotations), selected = -1, selectedExisting = -1)
        showPageOfChange(st.annotations, previous)
    }

    fun redo() {
        val st = _state.value
        val next = st.redo.lastOrNull() ?: return
        _state.value = st.copy(annotations = next, redo = st.redo.dropLast(1), undo = st.undo + listOf(st.annotations), selected = -1, selectedExisting = -1)
        showPageOfChange(st.annotations, next)
    }

    /** After an undo or redo, turns to the page it changed, so the change is seen. */
    private fun showPageOfChange(before: List<PageAnnotation>, after: List<PageAnnotation>) {
        val changed = (before - after.toSet()) + (after - before.toSet())
        val page = changed.firstOrNull()?.page ?: return
        if (page != _state.value.page) setPage(page)
    }

    private fun change(annotations: List<PageAnnotation>, keepSelection: Boolean = false, select: Int = -1) {
        _state.update {
            it.copy(
                annotations = annotations,
                undo = (it.undo + listOf(it.annotations)).takeLast(MAX_UNDO),
                redo = emptyList(),
                selected = if (select >= 0) select else if (keepSelection) it.selected else -1,
                selectedExisting = if (select >= 0 || !keepSelection) -1 else it.selectedExisting
            )
        }
    }

    /**
     * [base], the page picture, with the file's own annotations [hidden] (positions in the page's /Annots) painted out,
     * so one that is moved or deleted does not stay where it was. The page is drawn again with PDFBox, those left out,
     * and only the patch under each hidden annotation is taken from it, so the rest of the picture is the one the
     * previewer drew. Null when it cannot be done (the picture then keeps the old annotation, and the new one is drawn
     * over it).
     */
    suspend fun withoutAnnotations(page: Int, base: Bitmap, hidden: Set<Int>): Bitmap? {
        val source = reader ?: return null
        return withContext(wordThread) { runCatching { source.without(page, base, hidden) }.getOrNull() }
    }

    override fun onCleared() {
        releaseReader()
    }

    internal companion object {
        const val KEY_URI = "annotate_uri"
        const val KEY_PAGE = "annotate_page"
        const val KEY_TOOL = "annotate_tool"
        const val KEY_COLOUR = "annotate_colour"
        const val KEY_WIDTH = "annotate_width"
        const val KEY_FONT = "annotate_font"
        const val KEY_STYLUS = "annotate_stylus"
        const val KEY_STYLUS_SEEN = "annotate_stylus_seen"
        const val KEY_ITEMS = "annotate_items"
        const val KEY_TEXTS = "annotate_texts"
        const val KEY_IN_FILE = "annotate_in_file"
        const val MAX_UNDO = 100
        /** How far a copy is put from its original, as a share of the page. */
        const val COPY_SHIFT = 0.03f
        val SELECTED_WHEN_ADDED = setOf(Kind.RECTANGLE, Kind.ELLIPSE, Kind.LINE, Kind.ARROW, Kind.TEXTBOX, Kind.NOTE)
        /** What [tap] returns for an annotation the file already had. */
        const val EXISTING = -2
        /** Extra room round a hidden annotation's rectangle when its patch is cut from the clean picture, in points. */
        const val PATCH_PAD_PT = 3f
        /** About 200 KB in the saved state at most (UTF-16); larger sessions are kept in a file. */
        const val SAVED_BUDGET_CHARS = 100_000
        const val SESSION_WRITE_DELAY_MS = 400L

        /**
         * One annotation as "KIND;page;colour;width;x,y,...;fontSize;source;removed" (its text is kept beside it). The
         * last three are left off by older saves, which still decode.
         */
        fun encode(a: PageAnnotation): String =
            "${a.kind.name};${a.page};${a.colour};${a.width};${a.points.joinToString(",") { point(it) }};${a.fontSize};${a.source};${if (a.removed) 1 else 0}"

        /** A point's share of the page to five places (a hundredth of a point on A4): shorter than a full float. */
        private fun point(value: Float): String {
            val rounded = round(value * 100_000f) / 100_000f
            return if (rounded == rounded.toInt().toFloat()) rounded.toInt().toString() else rounded.toString()
        }

        fun decode(s: String, text: String): PageAnnotation? = runCatching {
            val parts = s.split(';')
            PageAnnotation(
                page = parts[1].toInt(),
                kind = Kind.valueOf(parts[0]),
                colour = parts[2].toInt(),
                width = parts[3].toFloat(),
                points = if (parts[4].isEmpty()) emptyList() else parts[4].split(',').map { it.toFloat() },
                text = text,
                fontSize = parts.getOrNull(5)?.toFloatOrNull() ?: 0f,
                source = parts.getOrNull(6)?.toIntOrNull() ?: -1,
                removed = parts.getOrNull(7) == "1"
            )
        }.getOrNull()
    }
}
