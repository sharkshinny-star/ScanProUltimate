package com.example.scanpro.feature.viewer

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.scanpro.imaging.InkSmoothing
import com.example.scanpro.imaging.OriginalPdfReplace
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.isOnlyInCache
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfCleanupTools
import com.example.scanpro.imaging.PdfToolsEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Immersive reading (viewer round): the controls (top bar, page strip, Mark up button) slide away when the reader scrolls
 * and come back on a tap. Kept apart from the screen so the rule is tested without a UI: scrolling hides, a tap toggles,
 * scrolling hides again.
 */
internal class ViewerChromeState(visible: Boolean = true) {
    var visible by mutableStateOf(visible)
        private set

    /** The reader's finger scrolled the pages (not a jump the app made itself). */
    fun onUserScroll() { visible = false }

    /** A single tap on a page. */
    fun onTap() { visible = !visible }

    fun show() { visible = true }
}

internal enum class MarkupTool { PEN, HIGHLIGHTER, ERASER }

/** One freehand mark: [points] are x, y shares of the page (0..1), [widthPt] is the line width in PDF points. */
internal data class MarkupStroke(
    val page: Int,
    val highlighter: Boolean,
    val colour: Int,
    val widthPt: Float,
    val points: List<Float>
)

/** The colours and sizes offered by the Pen and Highlighter popovers. */
internal object MarkupChoices {
    val PEN_COLOURS = listOf(0xFF212121.toInt(), 0xFFE53935.toInt(), 0xFF1E63E9.toInt(), 0xFF2E9E4F.toInt(), 0xFFF57C00.toInt(), 0xFF8E24AA.toInt())
    val HIGHLIGHT_COLOURS = listOf(0xFFFFEB3B.toInt(), 0xFF7CE35E.toInt(), 0xFFFF8FC8.toInt(), 0xFFFFA726.toInt(), 0xFF6EC6FF.toInt(), 0xFFC792FF.toInt())
    /** Pen widths in points; the highlighter's are wider. */
    val PEN_WIDTHS = listOf(1.5f, 3f, 6f)
    val HIGHLIGHT_WIDTHS = listOf(10f, 16f, 24f)
}

/**
 * The markup made in the viewer: strokes on every page, with one Undo and Redo history across all of them. Strokes are
 * kept as plain lists, so a snapshot of the history is cheap and a drawing frame only reads [strokes] in the draw phase.
 */
internal class ViewerMarkup {
    var active by mutableStateOf(false)
    var tool by mutableStateOf(MarkupTool.PEN)
    var penColour by mutableIntStateOf(MarkupChoices.PEN_COLOURS[1])
    var penSize by mutableIntStateOf(1)
    var highlightColour by mutableIntStateOf(MarkupChoices.HIGHLIGHT_COLOURS[0])
    var highlightSize by mutableIntStateOf(1)
    /** The eye: false hides the marks so they can be compared with the page. Drawing turns them back on. */
    var visible by mutableStateOf(true)

    var strokes by mutableStateOf<List<MarkupStroke>>(emptyList())
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val undoStack = ArrayDeque<List<MarkupStroke>>()
    private val redoStack = ArrayDeque<List<MarkupStroke>>()
    private var eraseStart: List<MarkupStroke>? = null

    val hasChanges: Boolean get() = strokes.isNotEmpty()

    private fun record(before: List<MarkupStroke>) {
        undoStack.addLast(before)
        if (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
        redoStack.clear()
        sync()
    }

    private fun sync() { canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty() }

    /** The stroke the pen or highlighter is about to draw, from a finished touch. */
    fun newStroke(page: Int, points: List<Float>): MarkupStroke {
        val highlighter = tool == MarkupTool.HIGHLIGHTER
        return MarkupStroke(
            page = page,
            highlighter = highlighter,
            colour = if (highlighter) highlightColour else penColour,
            widthPt = if (highlighter) MarkupChoices.HIGHLIGHT_WIDTHS[highlightSize] else MarkupChoices.PEN_WIDTHS[penSize],
            points = points
        )
    }

    fun add(stroke: MarkupStroke) {
        record(strokes)
        strokes = strokes + stroke
        visible = true
    }

    fun beginErase() { eraseStart = strokes }

    /** Removes the strokes on [page] that the segment [path] (x, y pairs) touches; true when any went. */
    fun eraseAlong(page: Int, path: List<Float>): Boolean {
        val asInk = strokes.map { PageAnnotation(it.page, Kind.INK, it.colour, it.widthPt, it.points) }
        val hit = PdfAnnotateTools.inkTouchedBy(asInk, page, path).toSet()
        if (hit.isEmpty()) return false
        strokes = strokes.filterIndexed { i, _ -> i !in hit }
        return true
    }

    /** One Undo step for everything one eraser drag removed. */
    fun endErase() {
        val before = eraseStart ?: return
        eraseStart = null
        if (before != strokes) record(before)
    }

    fun clearPage(page: Int) {
        if (strokes.none { it.page == page }) return
        record(strokes)
        strokes = strokes.filter { it.page != page }
    }

    fun undo() {
        val back = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(strokes)
        strokes = back
        sync()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(strokes)
        strokes = next
        sync()
    }

    /** Names this set of marks, so marks written into the PDF are known when an older saved state brings them back (F968). */
    var id: String = UUID.randomUUID().toString()
        internal set

    /** Forgets every mark and its history and leaves markup mode (after a save, or Discard). */
    fun reset() {
        strokes = emptyList(); undoStack.clear(); redoStack.clear(); eraseStart = null; id = UUID.randomUUID().toString()
        sync(); active = false; visible = true
    }

    fun pageHasMarks(page: Int) = strokes.any { it.page == page }

    /**
     * The strokes as PDF annotations: a pen stroke is an ink annotation; a highlighter stroke is a real highlight whose
     * rectangles follow the stroke, so other readers show it (and Annotate edits it) like any highlight.
     * [pageSizePt] gives a page's width and height in points.
     */
    fun toAnnotations(pageSizePt: (Int) -> Pair<Float, Float>): List<PageAnnotation> = joinHighlights(strokes.mapNotNull { s ->
        val (w, h) = pageSizePt(s.page)
        if (s.points.size < 2) return@mapNotNull null
        if (!s.highlighter) {
            val pts = if (s.points.size == 2) s.points + s.points else s.points
            PageAnnotation(s.page, Kind.INK, s.colour, s.widthPt, pts)
        } else {
            val rects = highlightRects(s.points, s.widthPt, w, h)
            PageAnnotation(s.page, Kind.HIGHLIGHT, s.colour, 0f, rects)
        }
    })

    /**
     * The marks and the pen in use, for the saved state: at most [max] bytes, because Android closes an app whose saved state is
     * too large. Heavier marks lose every second point of their lines until they fit, never a mark. Undo steps are not kept.
     */
    fun toBytes(max: Int = MAX_SAVED_BYTES): ByteArray {
        var lines = strokes.map { it.points }
        while (HEADER_BYTES + lines.sumOf { STROKE_BYTES + it.size * 2 } > max && lines.any { it.size > 4 }) {
            lines = lines.map { p -> p.filterIndexed { i, _ -> i / 2 % 2 == 0 || i >= p.size - 2 } }
        }
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeBoolean(active); writeBoolean(visible); writeByte(tool.ordinal)
            writeInt(penColour); writeByte(penSize); writeInt(highlightColour); writeByte(highlightSize)
            writeInt(strokes.size)
            strokes.forEachIndexed { i, s ->
                writeInt(s.page); writeBoolean(s.highlighter); writeInt(s.colour); writeFloat(s.widthPt)
                writeInt(lines[i].size)
                // A share of the page in 1/65535: a hundredth of a point.
                lines[i].forEach { writeShort((it.coerceIn(0f, 1f) * 65535f).roundToInt()) }
            }
        }
        return out.toByteArray()
    }

    /** Puts back what [toBytes] kept; bytes that cannot be read leave the page without marks. */
    fun restore(bytes: ByteArray) {
        runCatching {
            DataInputStream(ByteArrayInputStream(bytes)).run {
                val wasActive = readBoolean()
                visible = readBoolean()
                tool = MarkupTool.entries[readByte().toInt()]
                penColour = readInt(); penSize = readByte().toInt().coerceIn(MarkupChoices.PEN_WIDTHS.indices)
                highlightColour = readInt(); highlightSize = readByte().toInt().coerceIn(MarkupChoices.HIGHLIGHT_WIDTHS.indices)
                strokes = List(readInt()) {
                    MarkupStroke(readInt(), readBoolean(), readInt(), readFloat(), List(readInt()) { readUnsignedShort() / 65535f })
                }
                active = wasActive
            }
        }
    }

    companion object {
        const val MAX_HISTORY = 200
        private const val MAX_SAVED_BYTES = 250_000
        private const val HEADER_BYTES = 17
        private const val STROKE_BYTES = 17

        /**
         * Samples up to this far apart on the page (in points) are joined by a curve. A page is shown at about half its size
         * on a phone, so a quick stroke's samples are further apart here than in the editor, and were joined by corners.
         */
        const val CURVE_GAP_PT = 72f
        private const val MAX_HIGHLIGHT_RECTS = 80

        /** The rectangles (left, top, right, bottom per rectangle) that cover a flat-tipped stroke of [widthPt] along [points]. */
        fun highlightRects(points: List<Float>, widthPt: Float, pageWidthPt: Float, pageHeightPt: Float): List<Float> {
            val hw = widthPt / 2f / pageWidthPt
            val hh = widthPt / 2f / pageHeightPt
            var p = points
            var tolerance = 0.002f
            while (p.size / 2 - 1 > MAX_HIGHLIGHT_RECTS && tolerance < 0.2f) { tolerance *= 1.7f; p = PdfAnnotateTools.thin(points, tolerance) }
            val n = p.size / 2
            val out = ArrayList<Float>()
            fun rect(ax: Float, ay: Float, bx: Float, by: Float) {
                out += (minOf(ax, bx) - hw).coerceIn(0f, 1f); out += (minOf(ay, by) - hh).coerceIn(0f, 1f)
                out += (maxOf(ax, bx) + hw).coerceIn(0f, 1f); out += (maxOf(ay, by) + hh).coerceIn(0f, 1f)
            }
            if (n == 1) rect(p[0], p[1], p[0], p[1])
            for (i in 0 until n - 1) rect(p[i * 2], p[i * 2 + 1], p[i * 2 + 2], p[i * 2 + 3])
            return out
        }

        /** A finished touch as the stroke to keep: smoothed and thinned like Annotate's ink. */
        fun finish(points: List<Float>, pageWidthPt: Float, pageHeightPt: Float): List<Float> =
            InkSmoothing.smooth(points, pageWidthPt, pageHeightPt, curveGapPt = CURVE_GAP_PT)

        /**
         * A finished highlighter stroke: one drawn along a line of text, with the small wobble of a finger, becomes the
         * straight band it was meant to be; anything else is kept as drawn ([finish]).
         */
        fun finishHighlight(points: List<Float>, widthPt: Float, pageWidthPt: Float, pageHeightPt: Float): List<Float> {
            val smooth = finish(points, pageWidthPt, pageHeightPt)
            val n = smooth.size / 2
            if (n < 2) return smooth
            val ys = (0 until n).map { smooth[it * 2 + 1] }
            val xs = (0 until n).map { smooth[it * 2] }
            val across = (xs.max() - xs.min()) * pageWidthPt
            val wobble = (ys.max() - ys.min()) * pageHeightPt
            if (across < 2f * widthPt || wobble > 0.6f * widthPt) return smooth
            val level = (ys.max() + ys.min()) / 2f
            return listOf(xs.min(), level, xs.max(), level)
        }

        /**
         * Highlights of one colour on one page that lie over each other become one highlight, so the saved page has one even
         * colour there, as on the screen, instead of a darker patch over the words. The others stay apart.
         */
        internal fun joinHighlights(marks: List<PageAnnotation>): List<PageAnnotation> {
            val out = ArrayList<PageAnnotation>()
            for (mark in marks) {
                if (mark.kind != Kind.HIGHLIGHT) { out += mark; continue }
                val over = out.filter { it.kind == Kind.HIGHLIGHT && it.page == mark.page && it.colour == mark.colour && touch(it.points, mark.points) }
                out.removeAll(over)
                out += if (over.isEmpty()) mark else mark.copy(points = over.flatMap { it.points } + mark.points)
            }
            return out
        }

        private fun touch(a: List<Float>, b: List<Float>): Boolean {
            for (i in a.indices step 4) for (j in b.indices step 4) {
                if (a[i] < b[j + 2] && b[j] < a[i + 2] && a[i + 1] < b[j + 3] && b[j + 1] < a[i + 3]) return true
            }
            return false
        }
    }
}

/**
 * Keeps the marks on one PDF for as long as its viewer is open. They were kept in the screen itself, which the app lock, a new text
 * size and a restart of the activity take away, and were gone without a word (F885). After Android closed the app in the
 * background they come back from the saved state.
 */
internal class ViewerMarkupHolder(state: SavedStateHandle, isWritten: (id: String) -> Boolean = { false }) : ViewModel() {
    val markup = ViewerMarkup().apply {
        val saved = state.get<Bundle>(KEY) ?: return@apply
        val was = saved.getString(ID)
        // The state was saved while the marks were being written into the PDF: back again, they would be written twice (F968).
        if (was != null && isWritten(was)) return@apply
        saved.getByteArray(KEY)?.let { restore(it) }
        if (was != null) id = was
    }

    init {
        state.setSavedStateProvider(KEY) {
            Bundle().apply { if (markup.active || markup.hasChanges) { putByteArray(KEY, markup.toBytes()); putString(ID, markup.id) } }
        }
    }

    private companion object { const val KEY = "viewer_marks"; const val ID = "viewer_marks_id" }
}

/** The marks on [pdf], the same ones each time its viewer comes back (see [ViewerMarkupHolder]). */
@Composable
internal fun rememberViewerMarkup(pdf: Uri): ViewerMarkup {
    val context = LocalContext.current.applicationContext
    return viewModel<ViewerMarkupHolder>(key = "viewer-marks:$pdf") {
        ViewerMarkupHolder(createSavedStateHandle()) { ViewerPrefs.writtenMarks(context, pdf) == it }
    }.markup
}

/** Remembered between visits: the last page read in each PDF, and keeping the screen on. */
internal object ViewerPrefs {
    private const val FILE = "viewer_prefs"
    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun pageKey(uri: Uri) = "page_" + uri.toString().hashCode()

    fun lastPage(context: Context, uri: Uri): Int = prefs(context).getInt(pageKey(uri), 0)

    fun setLastPage(context: Context, uri: Uri, page: Int) {
        prefs(context).edit().putInt(pageKey(uri), page).apply()
    }

    /** The marks last written into [uri] itself (see [ViewerMarkup.id]). */
    fun writtenMarks(context: Context, uri: Uri): String? = prefs(context).getString("marks_" + uri.toString().hashCode(), null)

    fun setWrittenMarks(context: Context, uri: Uri, id: String) {
        prefs(context).edit().putString("marks_" + uri.toString().hashCode(), id).commit()
    }

    fun keepScreenOn(context: Context): Boolean = prefs(context).getBoolean("keep_screen_on", false)

    fun setKeepScreenOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("keep_screen_on", on).apply()
    }
}

/** A save over the original failed and putting the version before back failed too; [keptName] is that version's copy. */
internal class MarkupOriginalDamaged(val keptName: String, cause: Throwable) : IllegalStateException("the original may be damaged", cause)

/**
 * Writes the viewer's markup. [keep] moves a finished file into the app's results (ToolResultsStore.keep), where it can
 * be shared or saved to the device. The original is never changed by [saveAsCopy]; [saveOver] keeps a copy of it first.
 */
internal class ViewerMarkupSaver(
    private val context: Context,
    private val keep: (File) -> File,
    /** Where the version before [saveOver] goes (plan A3); without one it is kept in the results as before. */
    private val recycleBin: FileRecycleBin? = null,
    /** Called when the version before has left the results for the Recycle bin, so their list is read again. */
    private val onMovedToBin: () -> Unit = {}
) {

    /**
     * "[fileName].pdf" in the results ("report marked up.pdf" by default). [source] is read, never written. [lock] runs on
     * the written copy before it is kept (the password or limits of a protected source, see [lockMarkedUpCopy]); if it
     * fails, the copy is deleted and nothing is kept.
     */
    suspend fun saveAsCopy(
        source: Uri,
        fileName: String,
        annotations: List<PageAnnotation>,
        flatten: Boolean,
        author: String,
        lock: suspend (File) -> File = { it }
    ): File = withContext(Dispatchers.IO) {
        val out = PdfToolsEngine.outputLocation(context, fileSafeName(fileName) + ".pdf")
        try {
            writeMarkup(source, annotations, flatten, author, out)
            keep(lock(out))
        } catch (error: Throwable) {
            out.delete()
            throw error
        }
    }

    /**
     * Updates the PDF at [original] in place; the version before goes to the Recycle bin. Returns where that copy is.
     * Fails, with [original] unchanged, when that version cannot be kept first (a full phone).
     */
    suspend fun saveOver(
        original: Uri,
        baseName: String,
        annotations: List<PageAnnotation>,
        flatten: Boolean,
        author: String
    ): File? = withContext(NonCancellable + Dispatchers.IO) {
        val edited = PdfToolsEngine.outputLocation(context, "$baseName marked_${UUID.randomUUID().toString().take(6)}.pdf")
        val safety = PdfToolsEngine.outputLocation(context, "$baseName (before markup).pdf")
        try {
            writeMarkup(original, annotations, flatten, author, edited)
            val outcome = OriginalPdfReplace.replace(
                edited = edited,
                password = null,
                expectProtected = false,
                safetyCopy = safety,
                // In the results before the original is touched: the app or phone may stop during the write. A copy that could
                // only stay in the cache is deleted after a day, so then the original is not touched at all (F852).
                secure = { copy -> keep(copy).also { check(!it.isOnlyInCache(context)) { "the version before could not be kept" } } },
                readOriginal = { context.contentResolver.openInputStream(original) },
                writeOriginal = { context.contentResolver.openOutputStream(original, "wt") }
            )
            // Replaced: an exact copy of the version before moves on to the Recycle bin (30 days, restorable over this
            // PDF). Otherwise, or when the bin cannot take it, it stays in the results, so it is never lost.
            val binned = if (outcome is OriginalPdfReplace.Outcome.Replaced && recycleBin != null) {
                runCatching { recycleBin.adopt(outcome.safetyCopy, "$baseName.pdf", original.toString()).file }.getOrNull()
            } else null
            if (binned != null) onMovedToBin()
            val kept = binned ?: outcome.safetyCopy
            // Restoring failed: the original may be damaged, and the only good copy is the one just kept (m4).
            if (outcome is OriginalPdfReplace.Outcome.RestoreFailed) throw MarkupOriginalDamaged(kept?.name.orEmpty(), outcome.cause)
            check(outcome is OriginalPdfReplace.Outcome.Replaced) { "the PDF was not updated" }
            kept
        } finally {
            edited.delete()
        }
    }

    private suspend fun writeMarkup(source: Uri, annotations: List<PageAnnotation>, flatten: Boolean, author: String, out: File) {
        if (!flatten) {
            PdfAnnotateTools.annotatePdf(context, source, annotations, out, author)
            return
        }
        val stage = PdfToolsEngine.outputLocation(context, "markup_stage_${UUID.randomUUID().toString().take(6)}.pdf")
        try {
            PdfAnnotateTools.annotatePdf(context, source, annotations, stage, author)
            PdfCleanupTools.flatten(context, Uri.fromFile(stage), out)
        } finally {
            stage.delete()
        }
    }
}
