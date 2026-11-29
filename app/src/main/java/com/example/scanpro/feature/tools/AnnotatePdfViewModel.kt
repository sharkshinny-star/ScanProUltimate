package com.example.scanpro.feature.tools

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfToolsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tools of the Annotate PDF editor (F297). */
enum class AnnotateTool { SELECT, HIGHLIGHT, UNDERLINE, STRIKEOUT, PEN, RECTANGLE, ARROW, NOTE }

/** Swatches offered for every tool: yellow, green, blue, pink, red, black. */
internal val ANNOTATE_COLOURS = listOf(0xFFFFD600.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFFEC407A.toInt(), 0xFFE53935.toInt(), 0xFF212121.toInt())

/** Pen, box and arrow widths in points: thin, medium, thick. */
internal val ANNOTATE_WIDTHS = listOf(1f, 2.5f, 5f)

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
    val undo: List<List<PageAnnotation>> = emptyList(),
    val redo: List<List<PageAnnotation>> = emptyList(),
    /** Annotations the file already has; kept as they are and shown for reference. */
    val existing: List<PdfAnnotateTools.ExistingAnnotation> = emptyList(),
    /** Words of the pages read so far, by page, for snapping highlights to the text. */
    val words: Map<Int, List<PdfAnnotateTools.WordBox>> = emptyMap()
)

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
        val file: File,
        val sizes: List<Pair<Float, Float>>,
        val existing: List<PdfAnnotateTools.ExistingAnnotation>,
        val words: Pair<Int, List<PdfAnnotateTools.WordBox>>
    )

    private var working: File? = null
    private var openJob: Job? = null
    private val wordJobs = HashMap<Int, Job>()

    init {
        saved.get<Uri>(KEY_URI)?.let { uri ->
            val items = saved.get<ArrayList<String>>(KEY_ITEMS).orEmpty()
            val texts = saved.get<ArrayList<String>>(KEY_TEXTS).orEmpty()
            val annotations = items.mapIndexedNotNull { i, s -> decode(s, texts.getOrElse(i) { "" }) }
            _state.value = AnnotateUiState(
                uri = uri,
                page = saved.get<Int>(KEY_PAGE) ?: 0,
                tool = saved.get<String>(KEY_TOOL)?.let { runCatching { AnnotateTool.valueOf(it) }.getOrNull() } ?: AnnotateTool.HIGHLIGHT,
                colour = saved.get<Int>(KEY_COLOUR) ?: ANNOTATE_COLOURS[0],
                width = saved.get<Float>(KEY_WIDTH) ?: ANNOTATE_WIDTHS[1],
                annotations = annotations
            )
            load(uri)
        }
        viewModelScope.launch {
            _state.collect { st ->
                val uri = st.uri
                if (uri == null) {
                    listOf(KEY_URI, KEY_PAGE, KEY_TOOL, KEY_COLOUR, KEY_WIDTH, KEY_ITEMS, KEY_TEXTS).forEach { saved.remove<Any>(it) }
                    return@collect
                }
                saved[KEY_URI] = uri
                saved[KEY_PAGE] = st.page
                saved[KEY_TOOL] = st.tool.name
                saved[KEY_COLOUR] = st.colour
                saved[KEY_WIDTH] = st.width
                saved[KEY_ITEMS] = ArrayList(st.annotations.map(::encode))
                saved[KEY_TEXTS] = ArrayList(st.annotations.map { it.text })
            }
        }
    }

    /** Opens the editor on [uri] with nothing drawn yet. */
    fun open(uri: Uri) {
        _state.value = AnnotateUiState(uri = uri)
        load(uri)
    }

    /** Reads the page sizes, the file's own annotations and the first page's words. */
    private fun load(uri: Uri) {
        openJob?.cancel()
        wordJobs.values.forEach { it.cancel() }
        wordJobs.clear()
        working?.delete()
        working = null
        openJob = viewModelScope.launch {
            val opened = withContext(Dispatchers.IO) {
                runCatching {
                    val copy = PdfToolsEngine.copyUriToTemp(context, uri, "annot_work_${UUID.randomUUID()}.pdf")
                    try {
                        // The page shown first has its words read here too, from the document already open.
                        val first = _state.value.page
                        PdfToolsEngine.openPdf(copy).use { doc ->
                            Opened(
                                copy,
                                (0 until doc.numberOfPages).map { i ->
                                    val shape = PdfAnnotateTools.Shape.of(doc.getPage(i))
                                    shape.displayWidth to shape.displayHeight
                                },
                                PdfAnnotateTools.readAnnotations(doc),
                                first to PdfAnnotateTools.pageWords(doc, first)
                            )
                        }
                    } catch (error: Throwable) {
                        copy.delete()
                        throw error
                    }
                }.getOrNull()
            }
            if (opened == null || opened.sizes.isEmpty()) {
                opened?.file?.delete()
                _state.update { if (it.uri == uri) it.copy(failed = true) else it }
                return@launch
            }
            working = opened.file
            _state.update {
                if (it.uri != uri) it else it.copy(
                    pageCount = opened.sizes.size,
                    pageSizes = opened.sizes,
                    page = it.page.coerceIn(0, opened.sizes.size - 1),
                    existing = opened.existing,
                    words = it.words + opened.words,
                    failed = false
                )
            }
            loadWords(_state.value.page)
        }
    }

    private fun loadWords(page: Int) {
        val file = working ?: return
        if (_state.value.words.containsKey(page) || wordJobs[page]?.isActive == true) return
        wordJobs[page] = viewModelScope.launch {
            val words = PdfAnnotateTools.pageWords(file, page)
            _state.update { it.copy(words = it.words + (page to words)) }
        }
    }

    fun close() {
        openJob?.cancel()
        wordJobs.values.forEach { it.cancel() }
        wordJobs.clear()
        working?.delete()
        working = null
        _state.value = AnnotateUiState()
    }

    fun setPage(page: Int) {
        val st = _state.value
        val target = page.coerceIn(0, (st.pageCount - 1).coerceAtLeast(0))
        _state.update { it.copy(page = target, selected = -1) }
        loadWords(target)
    }

    fun setTool(tool: AnnotateTool) = _state.update { it.copy(tool = tool, selected = -1) }

    fun setWidth(width: Float) = _state.update { it.copy(width = width) }

    /** Chooses the colour for what is drawn next and, with an annotation selected, gives it that colour too. */
    fun setColour(colour: Int) {
        val st = _state.value
        val chosen = st.annotations.getOrNull(st.selected)
        if (chosen != null && chosen.colour != colour) {
            change(st.annotations.toMutableList().also { it[st.selected] = chosen.copy(colour = colour) }, keepSelection = true)
        }
        _state.update { it.copy(colour = colour) }
    }

    fun add(annotation: PageAnnotation) {
        change(_state.value.annotations + annotation)
    }

    /** A tap at ([x], [y]) on the current page: selects the annotation there, or clears the selection. */
    fun tap(x: Float, y: Float): Int {
        val st = _state.value
        val hit = PdfAnnotateTools.hitTest(st.annotations, st.page, x, y)
        _state.update { it.copy(selected = hit) }
        return hit
    }

    fun deleteSelected() {
        val st = _state.value
        if (st.selected !in st.annotations.indices) return
        change(st.annotations.toMutableList().also { it.removeAt(st.selected) })
    }

    fun setNoteText(index: Int, text: String) {
        val st = _state.value
        val note = st.annotations.getOrNull(index) ?: return
        if (note.text == text) return
        change(st.annotations.toMutableList().also { it[index] = note.copy(text = text) }, keepSelection = true)
    }

    fun undo() {
        val st = _state.value
        val previous = st.undo.lastOrNull() ?: return
        _state.value = st.copy(annotations = previous, undo = st.undo.dropLast(1), redo = st.redo + listOf(st.annotations), selected = -1)
        showPageOfChange(st.annotations, previous)
    }

    fun redo() {
        val st = _state.value
        val next = st.redo.lastOrNull() ?: return
        _state.value = st.copy(annotations = next, redo = st.redo.dropLast(1), undo = st.undo + listOf(st.annotations), selected = -1)
        showPageOfChange(st.annotations, next)
    }

    /** After an undo or redo, turns to the page it changed, so the change is seen. */
    private fun showPageOfChange(before: List<PageAnnotation>, after: List<PageAnnotation>) {
        val changed = (before - after.toSet()) + (after - before.toSet())
        val page = changed.firstOrNull()?.page ?: return
        if (page != _state.value.page) setPage(page)
    }

    private fun change(annotations: List<PageAnnotation>, keepSelection: Boolean = false) {
        _state.update {
            it.copy(
                annotations = annotations,
                undo = (it.undo + listOf(it.annotations)).takeLast(MAX_UNDO),
                redo = emptyList(),
                selected = if (keepSelection) it.selected else -1
            )
        }
    }

    override fun onCleared() {
        working?.delete()
    }

    internal companion object {
        const val KEY_URI = "annotate_uri"
        const val KEY_PAGE = "annotate_page"
        const val KEY_TOOL = "annotate_tool"
        const val KEY_COLOUR = "annotate_colour"
        const val KEY_WIDTH = "annotate_width"
        const val KEY_ITEMS = "annotate_items"
        const val KEY_TEXTS = "annotate_texts"
        const val MAX_UNDO = 100

        /** One annotation as "KIND;page;colour;width;x,y,..." (its text is kept beside it). */
        fun encode(a: PageAnnotation): String =
            "${a.kind.name};${a.page};${a.colour};${a.width};${a.points.joinToString(",")}"

        fun decode(s: String, text: String): PageAnnotation? = runCatching {
            val parts = s.split(';')
            PageAnnotation(
                page = parts[1].toInt(),
                kind = Kind.valueOf(parts[0]),
                colour = parts[2].toInt(),
                width = parts[3].toFloat(),
                points = if (parts[4].isEmpty()) emptyList() else parts[4].split(',').map { it.toFloat() },
                text = text
            )
        }.getOrNull()
    }
}
