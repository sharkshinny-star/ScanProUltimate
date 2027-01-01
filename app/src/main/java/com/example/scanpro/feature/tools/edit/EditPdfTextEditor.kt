package com.example.scanpro.feature.tools.edit

import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.filled.OpenWith
import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.PaddingValues
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.feature.tools.pages.actions
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.imaging.PagePreview
import com.example.scanpro.imaging.PdfTextEditSession
import com.example.scanpro.imaging.PdfTextEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import android.widget.Toast
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.scanpro.core.text.isOutOfSpace
import kotlin.concurrent.thread
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.hypot
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay

/** What a change belongs to: a line of the PDF (its span [index]) or a piece of added text (its [id]). */
internal data class EditTarget(val page: Int, val index: Int, val id: Int)

internal val PdfTextEditor.Edit.target: EditTarget get() = EditTarget(page, index, id)

/** A box on the shown page (points from its top-left) that can be tapped: a line, or added text. */
internal data class PageBox(
    val target: EditTarget, val left: Float, val top: Float, val right: Float, val bottom: Float, val changed: Boolean, val text: String = "",
    /** A line that can't be edited (hidden OCR text over a scanned photo): read out, with no Edit, Move or Delete (m7). */
    val readOnly: Boolean = false
)

/** The sheets that slide up over the editor. */
internal enum class EditorSheet { TEXT, FONT, PARAGRAPH, COLOUR, TYPOGRAPHY, LISTS, POSITION, ACTIONS, STYLES, FIND, CHANGES, SAVE }

/** Everything the editor shows at one moment; [EditPdfWorkspace] draws it and keeps nothing of its own but zoom. */
internal class EditorState(
    val fileName: String,
    val edits: List<PdfTextEditor.Edit> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val pageIndex: Int = 0,
    val pageCount: Int = 1,
    val page: Bitmap? = null,
    /** The shown page's size in points. */
    val pageSize: Pair<Float, Float> = 595f to 842f,
    val boxes: List<PageBox> = emptyList(),
    val selected: EditTarget? = null,
    /**
     * The only outline on the page: round the selected paragraph (round just the line after a long press), in page points;
     * null with nothing selected, so nothing at all is drawn at rest. [outlineCount] is what tests read.
     */
    val outline: PageBox? = null,
    /** The selection is one line (long press: it can be dragged), not a whole paragraph. */
    val lineMode: Boolean = false,
    /** The selection as it now stands (the line's own look when it has not been changed), or text being added. */
    val current: PdfTextEditor.Edit? = null,
    /** The selection's colour in the PDF, 0xRRGGBB. */
    val originalColour: Int = 0,
    /** The selected line's own character spacing (Tc) in points: a letter-spacing change is added to it, so the preview adds it too (m5). */
    val ownLetterSpacing: Float = 0f,
    /** True while the next tap on the page says where new text goes. */
    val adding: Boolean = false,
    /** A message for the page area (no text on the page, the PDF would not open); 0 for none. */
    val notice: Int = 0,
    val busy: Boolean = false,
    val sheet: EditorSheet? = null,
    /** What each changed line read before, for the list of changes. */
    val before: Map<EditTarget, String> = emptyMap(),
    val suggestedName: String = ""
) {
    val selectedBox: PageBox? get() = boxes.firstOrNull { it.target == selected }
    /** How many outlines are drawn over the page: 0 at rest, 1 with a paragraph selected. */
    val shownOutline: PageBox? get() = outline ?: selectedBox
    val outlineCount: Int get() = if (shownOutline != null) 1 else 0
}

/** What the editor's controls ask for. */
internal class EditorCalls(
    val onBack: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onPage: (Int) -> Unit = {},
    val onSelect: (EditTarget?) -> Unit = {},
    /** A tap on the page found this line (or nothing): selects its whole paragraph and opens its words. */
    val onPick: (EditTarget?) -> Unit = {},
    /** A long press found this line (or nothing): selects just the line, which can then be moved. */
    val onPickLine: (EditTarget?) -> Unit = {},
    /** A tap on the page while adding text, in page points. */
    val onTapPoint: (Float, Float) -> Unit = { _, _ -> },
    /** Changes the selection: the function is given how it now stands. */
    val onChange: ((PdfTextEditor.Edit) -> PdfTextEditor.Edit) -> Unit = {},
    val onSheet: (EditorSheet?) -> Unit = {},
    val onAddText: () -> Unit = {},
    val onDuplicate: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** Opens the words of the whole paragraph the selected line is in, to change as one block. */
    val onEditParagraph: () -> Unit = {},
    val onSetText: (String) -> Unit = {},
    /** The words in the text sheet so far, not applied yet; null when there are none to keep. */
    val onTyped: (String?) -> Unit = {},
    val onReplaceAll: (query: String, replacement: String, matchCase: Boolean) -> Unit = { _, _, _ -> },
    val onOpenChange: (PdfTextEditor.Edit) -> Unit = {},
    val onRemoveChange: (PdfTextEditor.Edit) -> Unit = {},
    val onSave: (String) -> Unit = {}
)

internal const val EDIT_FIELDS = 28

internal fun PdfTextEditor.Edit.flat(): List<Any> = listOf(
    page, index, text, family.name, bold, italic, size, colour ?: -1, x, y, align.name, wrap, dx, dy, underline, strike,
    highlight ?: -1, lineSpacing, letterSpacing, pushBelow, list.name, script.name, indentLeft, indentRight, spaceBefore, spaceAfter, id,
    joined.joinToString(",")
)

internal fun editOf(f: List<Any>) = PdfTextEditor.Edit(
    page = f[0] as Int, index = f[1] as Int, text = f[2] as String, family = PdfTextEditor.Family.valueOf(f[3] as String),
    bold = f[4] as Boolean, italic = f[5] as Boolean, size = f[6] as Float, colour = (f[7] as Int).takeIf { it >= 0 },
    x = f[8] as Float, y = f[9] as Float, align = PdfTextEditor.Align.valueOf(f[10] as String), wrap = f[11] as Boolean,
    dx = f[12] as Float, dy = f[13] as Float, underline = f[14] as Boolean, strike = f[15] as Boolean,
    highlight = (f[16] as Int).takeIf { it >= 0 }, lineSpacing = f[17] as Float, letterSpacing = f[18] as Float,
    pushBelow = f[19] as Boolean, list = PdfTextEditor.ListStyle.valueOf(f[20] as String),
    script = PdfTextEditor.Script.valueOf(f[21] as String), indentLeft = f[22] as Float, indentRight = f[23] as Float,
    spaceBefore = f[24] as Float, spaceAfter = f[25] as Float, id = f[26] as Int,
    joined = (f.getOrNull(27) as? String).orEmpty().split(',').mapNotNull { it.toIntOrNull() }
)

/** Saves a single [PdfTextEditor.Edit] across rotation. */
internal val EditSaver = listSaver<PdfTextEditor.Edit, Any>(
    save = { it.flat() },
    restore = ::editOf
)

internal fun encodeEditTarget(target: EditTarget?): List<Int> =
    if (target == null) emptyList() else listOf(target.page, target.index, target.id)

internal fun decodeEditTarget(flat: List<Int>): EditTarget? =
    if (flat.size >= 3) EditTarget(flat[0], flat[1], flat[2]) else null

private val EditTargetSaver = listSaver<EditTarget?, Int>(
    save = { encodeEditTarget(it) },
    restore = ::decodeEditTarget
)

internal fun encodePendingEdit(edit: PdfTextEditor.Edit?): List<Any> =
    edit?.flat().orEmpty()

internal fun decodePendingEdit(flat: List<Any>): PdfTextEditor.Edit? =
    if (flat.size >= EDIT_FIELDS) editOf(flat) else null

private val PendingEditSaver = listSaver<PdfTextEditor.Edit?, Any>(
    save = { encodePendingEdit(it) },
    restore = ::decodePendingEdit
)

/**
 * True when changed text that is not set to wrap ends past the right edge of the page (R104): it is cut off in the
 * saved PDF and in print, so the editor says so and points at Wrapping.
 */
internal fun runsPastPageEdge(boxes: List<PageBox>, edits: List<PdfTextEditor.Edit>, pageWidth: Float): Boolean =
    boxes.any { box -> box.changed && box.right > pageWidth + 1f && edits.firstOrNull { it.target == box.target }?.wrap == false }

/** Pages are drawn this wide for the editor, in pixels: enough to stay sharp when zoomed in on a phone. */
private const val PAGE_WIDTH_PX = 1600

/** How long the preview waits for further edits before it is made (milliseconds). */
private const val PREVIEW_DEBOUNCE_MS = 150L

/** How far the page can be zoomed in. */
private const val MAX_ZOOM = 5f

/** The light blue the editor marks text with (owner: page outlines are blue), and green for text already changed. */
private val SpanBlue = Color(0xFF2979FF)
private val ChangedGreen = Color(0xFF14804F)
private val SelectionIndigo = Color(0xFF3344D6)

/** A line of the PDF as an edit that changes nothing: what its controls start from. */
private fun baseEdit(span: PdfTextEditor.Span) = PdfTextEditor.unchanged(span)

/**
 * Closes [session] away from the main thread: closing waits for a page that is still being read, then closes the PDF
 * and deletes its copy, which held up the screen as the editor went away.
 */
private fun closeLater(session: PdfTextEditSession?) {
    if (session != null) thread(name = "pdfedit-close") { session.close() }
}

/**
 * Edit PDF text (F193; a Word-like workspace since F206, after the owner's ten-screen design): the page with every line
 * marked, a tap selects a line (a second tap opens its words), the selection can be dragged, and a small bar of
 * actions floats by it. The panel at the bottom formats the selection (Home), adds text (Insert), lays it out (Layout)
 * and reviews the work (Review); sheets slide up for fonts, colours, paragraphs, lists, typography and position. Every
 * change is drawn on the page as it will be saved, and can be undone. Done asks for a file name and hands the changes
 * back to the tool, which writes a new PDF; the original is not changed.
 */
// Retire after device check R355–R358 (the old line editor; reachable from the document editor's long-press).
@Composable
internal fun EditPdfTextEditor(
    uri: Uri,
    /** The name offered for the saved PDF, without ".pdf". */
    suggestedName: String,
    onDismiss: () -> Unit,
    onSave: (List<PdfTextEditor.Edit>, String) -> Unit,
    /** Holds the changes and the Undo and Redo steps in the saved state (R104); tests pass their own. */
    changes: EditPdfTextViewModel = viewModel(),
    /** Set when shown inside the one Edit PDF screen (P2-1): its mode bar, and Back goes to it. */
    host: EditHost? = null,
    /** Raised by the Edit PDF screen's Add text mode: the next tap on the page places new text. */
    addTextRequest: Int = 0,
    /** Opened in Add text mode: starts waiting for the tap that places new text. */
    startAdding: Boolean = false,
    /** Review and save: a tap on a page there returns to it (the pair is the page and a counter, so the same page works twice). */
    pageJump: Pair<Int, Int>? = null,
    /** The page shown first, from 0: the one the mode before showed. */
    startPage: Int = 0
) {
    // A different PDF than the one the held changes belong to starts afresh; the same one (after the system ended the
    // app) keeps them.
    remember(uri) { changes.begin(uri.toString()); true }
    val onDismiss: () -> Unit = { changes.clear(); onDismiss() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PdfTextEditSession?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    // Opening copies the PDF into the app: on a full phone that is the reason, and the notice should say so.
    var openNoSpace by remember { mutableStateOf(false) }
    var pageIndex by rememberSaveable { mutableIntStateOf(startPage) }
    val edits = changes.edits
    // The sets of changes before each step, and those stepped back from, newest last: kept with the changes, across
    // a rotation and the system ending the app.
    val history = changes.history
    val undone = changes.undone
    val commit: (List<PdfTextEditor.Edit>) -> Unit = changes::commit
    var selected by rememberSaveable(stateSaver = EditTargetSaver) { mutableStateOf<EditTarget?>(null) }
    // True when the selection is just one line (long press); a tap selects its whole paragraph.
    var lineMode by rememberSaveable { mutableStateOf(false) }
    // New text whose words are being typed: on the page once it has some.
    var pending by rememberSaveable(stateSaver = PendingEditSaver) { mutableStateOf<PdfTextEditor.Edit?>(null) }
    var adding by rememberSaveable { mutableStateOf(startAdding) }
    // The Add text requests already acted on; a fresh editor counts the ones before it as done.
    var addRequestsSeen by rememberSaveable { mutableIntStateOf(addTextRequest) }
    LaunchedEffect(addTextRequest) {
        if (addTextRequest != addRequestsSeen) { addRequestsSeen = addTextRequest; adding = true; selected = null }
    }
    LaunchedEffect(adding) { host?.onAdding(adding) }
    LaunchedEffect(pageJump) { pageJump?.let { pageIndex = it.first.coerceAtLeast(0); selected = null } }
    LaunchedEffect(pageIndex) { host?.onPage(pageIndex) }
    // The mode bar went from Add text to Edit text (or back): the tap that places text is no longer (or now is) awaited.
    LaunchedEffect(startAdding) { if (adding != startAdding) { adding = startAdding; selected = null } }
    var sheet by rememberSaveable { mutableStateOf<EditorSheet?>(null) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(searching) { host?.onBusy(searching) }
    // Back and the close button ask first when there are changes that would be lost.
    val guard = rememberLeaveGuard(
        { host == null && edits.isNotEmpty() }, onDismiss, onSave = { sheet = EditorSheet.SAVE }, changedPages = { edits.mapTo(HashSet()) { it.page }.size }
    )
    // One step at a time: out of the sheet, out of placing new text, out of the selection, then out of the editor.
    val close: () -> Unit = {
        when {
            sheet != null -> { sheet = null; pending = null }
            adding -> if (host != null) host.onStopAdding() else adding = false
            selected != null -> selected = null
            host != null -> host.onClose()
            else -> guard.close()
        }
    }

    DisposableEffect(uri) {
        onDispose {
            val open = session
            session = null
            if (open != null) Thread { open.close() }.start()
        }
    }
    val opened by produceState<PdfTextEditSession?>(null, uri) {
        // Not cancellable: an editor closed while the PDF opens still gets the session back, to close it. It is kept
        // out here because withContext throws as it returns to a caller that was cancelled meanwhile: the session
        // made inside was lost, still open, with its copy of the PDF left in the cache.
        var built: PdfTextEditSession? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) {
                built = runCatching { PdfTextEditSession.open(context, uri) }
                    .onFailure { openNoSpace = isOutOfSpace(it) }
                    .getOrNull()
            }
        } catch (cancelled: CancellationException) {
            closeLater(built)
            throw cancelled
        }
        val made = built
        if (!isActive) { closeLater(made); return@produceState }
        if (made != null) pageIndex = pageIndex.coerceIn(0, (made.pageCount - 1).coerceAtLeast(0))
        value = made
        session = made
        openFailed = made == null
    }
    val current = opened
    val pageCount = current?.pageCount ?: 0
    val spans by produceState<List<PdfTextEditor.Span>?>(null, current, pageIndex) {
        value = null
        value = current?.let { s -> withContext(Dispatchers.IO) { s.spans(pageIndex) } }
    }
    val pageEdits = edits.filter { it.page == pageIndex }
    // The page that could not be drawn, or -1: its place says so, rather than showing a spinner that never ends.
    var failedPage by remember { mutableIntStateOf(-1) }
    val rendered by produceState<PagePreview?>(null, current, pageIndex, pageEdits) {
        // A short wait first: a new edit restarts this block, so a burst of taps makes one preview, not one per tap.
        if (pageEdits.isNotEmpty()) delay(PREVIEW_DEBOUNCE_MS.milliseconds)
        val open = current ?: return@produceState
        val made = withContext(Dispatchers.IO) {
            open.renderLock.withLock {
                // Replaced by a newer edit while waiting for the previous preview: skip the work.
                if (isActive) open.render(context, pageIndex, PAGE_WIDTH_PX, pageEdits) else null
            }
        }
        // A request that was replaced never gets here (withContext throws for it), so nothing made means it failed.
        if (made != null) { value = made; failedPage = -1 } else failedPage = pageIndex
    }
    val preview = rendered?.takeIf { it.page == pageIndex }
    // For one frame after the page changes these are still the last page's lines: not this page's, so not used.
    val pageSpans = spans?.takeIf { lines -> lines.all { it.page == pageIndex } }

    fun spanOf(target: EditTarget): PdfTextEditor.Span? =
        if (target.index >= 0 && target.page == pageIndex) pageSpans?.getOrNull(target.index) else null
    fun standing(target: EditTarget): PdfTextEditor.Edit? = edits.lastOrNull { it.target == target } ?: spanOf(target)?.let(::baseEdit)
    // The selected paragraph as one block (its lines' words joined), when the selection is a paragraph of several lines.
    fun blockOf(target: EditTarget): PdfTextEditor.Edit? {
        if (lineMode || target.index < 0 || target.page != pageIndex) return null
        return standing(target)?.takeIf { it.joined.isNotEmpty() }
            ?: PdfTextEditor.paragraph(pageSpans.orEmpty(), target.index, edits)?.takeIf { it.joined.isNotEmpty() }
    }
    // The changes with the selection's own put through a change, or null when that changes nothing. A value and not a local
    // function, like [withWords]: the calls below are remembered, and one that reaches the page's lines through two local
    // functions kept the lines of an earlier composition.
    val changed: ((PdfTextEditor.Edit) -> PdfTextEditor.Edit) -> List<PdfTextEditor.Edit>? = changed@{ transform ->
        val target = selected ?: return@changed null
        val block = blockOf(target)
        val now = block ?: standing(target) ?: return@changed null
        val next = transform(now)
        // Asking for what is already there (Apply on a sheet nothing was changed in) is no step: it used to move the
        // change to the end of the list, which counted as one, and Undo then did nothing the first time.
        if (next == now) return@changed null
        if (block != null) {
            // The whole paragraph is formatted, moved or removed as one block; its lines' own changes give way to it.
            val others = next.joined.toSet()
            return@changed PdfTextEditor.withEdit(edits.filterNot { !it.isNew && it.page == next.page && it.index in others }, next, null)
        }
        // A line put back exactly as the PDF has it is no change at all, nor is added text with no words left.
        PdfTextEditor.withEdit(edits, next, spanOf(target)?.let(::baseEdit))
    }
    val change: ((PdfTextEditor.Edit) -> PdfTextEditor.Edit) -> Unit = change@{ transform ->
        val target = selected ?: return@change
        commit(changed(transform) ?: return@change)
        if (target.index == PdfTextEditor.NEW && changes.edits.none { it.target == target }) selected = null
    }
    // The changes with [text] as the words of the sheet's text, as Apply leaves them; null when that changes nothing.
    val withWords: (String) -> List<PdfTextEditor.Edit>? = words@{ text ->
        val fresh = pending ?: return@words changed { it.copy(text = text) }
        if (fresh.isNew) return@words if (text.isNotBlank()) edits + fresh.copy(text = text) else null
        if (text == fresh.text) return@words null
        // A paragraph's words as one block: its lines' own changes give way to it.
        val others = fresh.joined.toSet()
        val kept = edits.filterNot { !it.isNew && it.page == fresh.page && it.index in others }
        PdfTextEditor.withEdit(kept, fresh.copy(text = text), spanOf(fresh.target)?.let(::baseEdit))
    }
    // Added text that Undo, Redo or Replace all took away can no longer be the selection.
    val dropLostSelection: () -> Unit = {
        selected = selected?.takeIf { target -> target.index != PdfTextEditor.NEW || edits.any { it.target == target } }
    }

    // The boxes to tap: each line where it now is (its new words' box, or lower when a line above pushed it down),
    // and each piece of added text.
    val boxes = remember(pageSpans, preview, pageEdits, pageIndex) {
        val placed = preview?.placed.orEmpty().associateBy { it.edit.target }
        // The other lines of a paragraph changed as one block are drawn with its first line, inside that line's box.
        val inBlocks = pageEdits.filterNot { it.isNew }.flatMap { it.joined }.toSet()
        val lines = pageSpans.orEmpty().filterNot { it.index in inBlocks }.map { span ->
            val target = EditTarget(pageIndex, span.index, 0)
            val at = placed[target]
            val down = preview?.moved?.get(span.index) ?: 0f
            if (at != null) PageBox(target, at.left, at.top, at.right, at.bottom, changed = true, text = at.edit.text)
            else PageBox(
                target, span.left, span.top + down, span.right, span.bottom + down,
                changed = pageEdits.any { it.target == target },
                text = pageEdits.firstOrNull { it.target == target }?.text ?: span.text,
                // Hidden OCR text over a photo: TalkBack reads it but offers nothing that can't be done (m7).
                readOnly = span.invisible
            )
        }
        val added = pageEdits.filter { it.isNew }.mapNotNull { edit ->
            placed[edit.target]?.let { PageBox(edit.target, it.left, it.top, it.right, it.bottom, changed = true, text = edit.text) }
        }
        lines + added
    }
    // The outline of the selection: its whole paragraph (the union of its lines' boxes), or just the line after a long press.
    val outline: PageBox? = remember(selected, lineMode, boxes, pageSpans) {
        val sel = selected ?: return@remember null
        val own = boxes.firstOrNull { it.target == sel }
        val spans = pageSpans
        if (lineMode || sel.index < 0 || spans == null) return@remember own
        val lines = PdfTextEditor.paragraphOf(spans, sel.index).toSet()
        val parts = boxes.filter { it.target.id == 0 && it.target.index in lines }
        if (parts.isEmpty()) own
        else PageBox(
            sel, parts.minOf { it.left }, parts.minOf { it.top }, parts.maxOf { it.right }, parts.maxOf { it.bottom },
            changed = parts.any { it.changed }, text = parts.joinToString(" ") { it.text }
        )
    }
    val before by produceState<Map<EditTarget, String>>(emptyMap(), current, edits, sheet == EditorSheet.CHANGES) {
        val open = current ?: return@produceState
        if (sheet != EditorSheet.CHANGES) return@produceState
        value = withContext(Dispatchers.IO) {
            edits.filterNot { it.isNew }.associate { edit ->
                edit.target to runCatching { open.spans(edit.page).getOrNull(edit.index)?.text }.getOrNull().orEmpty()
            }
        }
    }
    val state = EditorState(
        fileName = suggestedName.removeSuffix(" edited") + ".pdf",
        edits = edits,
        canUndo = history.isNotEmpty(),
        canRedo = undone.isNotEmpty(),
        pageIndex = pageIndex,
        pageCount = pageCount,
        page = preview?.bitmap,
        pageSize = (preview?.width ?: 595f) to (preview?.height ?: 842f),
        boxes = boxes,
        selected = selected,
        outline = outline,
        lineMode = lineMode,
        current = pending ?: selected?.let { blockOf(it) ?: standing(it) },
        originalColour = selected?.let(::spanOf)?.colour ?: 0,
        ownLetterSpacing = selected?.let(::spanOf)?.charSpacing ?: 0f,
        adding = adding,
        notice = when {
            openFailed -> if (openNoSpace) R.string.err_no_space else R.string.tools_edit_err_open
            preview == null && failedPage == pageIndex -> R.string.tools_edit_err_open
            // Said before Save (W2-A): a change inside a drawing that can't be opened up is only covered.
            preview?.covered?.isNotEmpty() == true -> R.string.ep2_cover_inside_drawing
            preview?.sharedWith?.isNotEmpty() == true -> R.string.ep2_fix_shared_drawing_notice
            (preview?.clipped ?: 0) > 0 -> R.string.ep2_clipped_notice
            pageSpans != null && pageSpans.isEmpty() && pageEdits.isEmpty() -> R.string.tools_edit_no_text
            runsPastPageEdge(boxes, pageEdits, preview?.width ?: 595f) -> R.string.tools_edit_past_edge
            else -> 0
        },
        busy = searching,
        sheet = sheet,
        before = before,
        suggestedName = suggestedName
    )
    val nextId = { (edits.maxOfOrNull { it.id } ?: 0) + 1 }
    // Selects [target] (a line, or nothing); [line] says whether it is the line alone. False when nothing was selected.
    fun selectLine(target: EditTarget?, line: Boolean = true): Boolean {
        lineMode = line
        // Hidden OCR text over a scanned photo can't be edited (the words seen are pixels): say so, select nothing.
        if (target != null && spanOf(target)?.invisible == true) {
            selected = null
            Toast.makeText(context, R.string.tools_edit_hidden_text, Toast.LENGTH_LONG).show()
            return false
        }
        selected = target
        return target != null
    }
    // Opens the words of the selected paragraph as one block.
    fun editParagraph() {
        val target = selected?.takeIf { it.index >= 0 } ?: return
        lineMode = false
        // Already a block: its words are what the text sheet shows.
        if (standing(target)?.joined?.isNotEmpty() == true) { sheet = EditorSheet.TEXT; return }
        val block = PdfTextEditor.paragraph(pageSpans.orEmpty(), target.index, edits) ?: return
        selected = block.target
        pending = block
        sheet = EditorSheet.TEXT
    }
    val calls = EditorCalls(
        onBack = close,
        onDone = { if (edits.isEmpty()) onDismiss() else sheet = EditorSheet.SAVE },
        onUndo = {
            if (changes.undo()) {
                val next = changes.edits
                if (selected?.index == PdfTextEditor.NEW && next.none { it.target == selected }) selected = null
            }
        },
        onRedo = {
            if (changes.redo()) {
                val next = changes.edits
                if (selected?.index == PdfTextEditor.NEW && next.none { it.target == selected }) selected = null
            }
        },
        onPage = { page -> pageIndex = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0)); selected = null },
        onSelect = { target -> selectLine(target) },
        onPick = { target ->
            // A tap: the whole paragraph under it, and its words to change as one block (F481). A line standing alone, or
            // added text, opens as the line it is.
            if (selectLine(target, line = false) && target != null) {
                if (tappedBlock(pageSpans.orEmpty(), target, edits) != null) editParagraph() else sheet = EditorSheet.TEXT
            }
        },
        onPickLine = { target -> selectLine(target) },
        onTapPoint = { x, y ->
            adding = false
            // The new words take the size and font of the nearest line; the tap is their middle, so the baseline sits
            // a little below it.
            val near = pageSpans.orEmpty().minByOrNull { s ->
                hypot(maxOf(s.left - x, 0f, x - s.right), maxOf(s.top - y, 0f, y - s.bottom))
            }
            val size = near?.fontSize ?: 12f
            pending = PdfTextEditor.Edit(pageIndex, PdfTextEditor.NEW, "", bold = false, italic = false, size = size, x = x, y = y + size * 0.35f, id = nextId())
            sheet = EditorSheet.TEXT
        },
        onChange = change,
        onSheet = { next -> sheet = next; if (next != EditorSheet.TEXT) pending = null },
        onAddText = { adding = !adding; selected = null },
        onDuplicate = dup@{
            val target = selected ?: return@dup
            val now = standing(target) ?: return@dup
            if (now.text.isBlank()) return@dup // a deleted line has nothing to copy
            val box = boxes.firstOrNull { it.target == target } ?: return@dup
            // A copy on the line below, as text of its own.
            val copy = now.copy(
                index = PdfTextEditor.NEW, id = nextId(), x = box.left, y = box.bottom + now.size * 1.15f, dx = 0f, dy = 0f,
                colour = now.colour ?: spanOf(target)?.colour,
                align = if (now.wrap) now.align else PdfTextEditor.Align.LEFT
            )
            commit(edits + copy)
            selected = copy.target
        },
        onDelete = {
            val target = selected
            if (target != null && target.index == PdfTextEditor.NEW) { commit(edits.filterNot { it.target == target }); selected = null }
            else change { it.copy(text = "") }
        },
        onEditParagraph = { editParagraph() },
        onSetText = { text ->
            val fresh = pending
            if (fresh == null) change { it.copy(text = text) }
            else {
                withWords(text)?.let { next -> commit(next); if (fresh.isNew) selected = fresh.target }
                pending = null
            }
            sheet = null
        },
        onTyped = { text -> host?.onTyped(text?.let(withWords)) },
        onReplaceAll = { query, replacement, matchCase ->
            sheet = null
            val open = current
            if (open != null) scope.launch {
                searching = true
                val changedLines = edits.filterNot { it.isNew }
                // Lines of the PDF holding the words, and the lines changed already (searched as they now read; with
                // the line as the PDF has it at hand, one replaced back to that is seen to be no change any more).
                val lines = withContext(Dispatchers.IO) {
                    runCatching {
                        (open.find(query, matchCase) + changedLines.mapNotNull { open.spans(it.page).getOrNull(it.index) })
                            .distinctBy { it.page to it.index }
                    }.getOrDefault(emptyList())
                }
                searching = false
                // The edits as they are now, not as they were when the search began (F601): the page stays usable while
                // a long PDF is searched, and a change made meanwhile was overwritten by the list captured before it.
                val (next, count) = PdfTextEditor.replaceAll(changes.edits, lines, query, replacement, matchCase)
                commit(next)
                dropLostSelection()
                // Matches that can't be changed (hidden OCR text over a photo) are said, not left out without a word (M1).
                val left = PdfTextEditor.unchangeable(lines)
                val message = listOfNotNull(
                    if (count == 0 && left == 0) resources.getString(R.string.tools_edit_no_matches, query) else null,
                    if (count > 0) resources.getQuantityString(R.plurals.tools_edit_replaced, count, count) else null,
                    if (left > 0) resources.getQuantityString(R.plurals.ep2_replace_unchangeable, left, left) else null
                ).joinToString(" ")
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        },
        onOpenChange = { edit ->
            pageIndex = edit.page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            selected = edit.target
            sheet = null
        },
        onRemoveChange = { edit ->
            val next = edits - edit
            commit(next)
            if (selected?.index == PdfTextEditor.NEW && next.none { it.target == selected }) selected = null
            if (next.isEmpty()) sheet = null
        },
        onSave = { name -> sheet = null; onSave(edits, name) }
    )

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        EditPdfWorkspace(state, calls, host = host)
        LeaveQuestion(guard)
    }
}

/**
 * The editor as drawn from [state]: one compact bar (Back, the page counter with its menu, Add text, Undo, Redo, Save), the
 * page at full width, the formatting panel (only while something is selected), and the open sheet over them.
 */
@Composable
internal fun EditPdfWorkspace(state: EditorState, calls: EditorCalls, initialTab: Int = 0, host: EditHost? = null) {
    val snackbar = remember { SnackbarHostState() }
    // The first-time tip (what a tap, a long press and a double-tap do): one line under the page with "Got it", shown
    // until it is dismissed once and never again (P7). It takes its own room, so it never lies over the page (P8).
    val context = LocalContext.current
    var tipSeen by rememberSaveable { mutableStateOf(EditTipMemory.seen(context)) }
    val addHint = stringResource(R.string.tools_edit_add_hint)
    // While waiting for the tap that places new text, say so (the mode's pill that said it is gone).
    var wasAdding by remember { mutableStateOf(false) }
    LaunchedEffect(state.adding) {
        if (state.adding) {
            wasAdding = true
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(addHint, duration = SnackbarDuration.Indefinite)
        } else if (wasAdding) {
            wasAdding = false
            snackbar.currentSnackbarData?.dismiss()
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            // The format panel reaches under the navigation bar itself; without it the page, the tip and the snackbar stop above it.
            Column(Modifier.fillMaxSize().then(if (state.current == null) Modifier.navigationBarsPadding() else Modifier)) {
                if (host != null) {
                    // Inside the Edit PDF screen its bar holds the modes, Undo, Redo and Save; Back and the counter lead it.
                    EditHostBar(host, EditorUndo(state.canUndo, state.canRedo, calls.onUndo, calls.onRedo, lead = lineEditorLead(state, calls)))
                } else {
                    CompactBar(state, calls)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                PageArea(state, calls, Modifier.weight(1f))
                if (state.page != null && !tipSeen && !state.adding) {
                    EditTipLine(onDismiss = { tipSeen = true; EditTipMemory.markSeen(context) })
                }
                SnackbarHost(snackbar, Modifier.fillMaxWidth())
                // Hidden until a paragraph or line is selected (or text is being added): nothing to format before that.
                if (state.current != null) FormatPanel(state, calls, initialTab)
            }
            EditorSheets(state, calls)
        }
    }
}

/** Back, the page shown, and beside the title a menu with Find and replace and Changes. */
private fun lineEditorLead(state: EditorState, calls: EditorCalls) = EditLead(
    onBack = calls.onBack, page = state.pageIndex, pageCount = state.pageCount, onPage = calls.onPage,
    beside = {
        EditMoreButton { close ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tools_edit_find_replace)) },
                leadingIcon = { Icon(Icons.Default.FindReplace, contentDescription = null) },
                onClick = { close(); calls.onSheet(EditorSheet.FIND) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tools_edit_changes_title)) },
                leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                enabled = state.edits.isNotEmpty(),
                onClick = { close(); calls.onSheet(EditorSheet.CHANGES) }
            )
        }
    }
)

/** The editor's own bar when it is not inside the Edit PDF screen: the same top bar, with Add text on it. */
@Composable
private fun CompactBar(state: EditorState, calls: EditorCalls) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        EditTopRow(
            titles = emptyList(), lead = lineEditorLead(state, calls),
            canUndo = state.canUndo, canRedo = state.canRedo, onUndo = calls.onUndo, onRedo = calls.onRedo,
            modifier = Modifier.statusBarsPadding()
        ) {
            val addLabel = stringResource(R.string.tools_edit_add_text)
            FilledTonalIconToggleButton(
                checked = state.adding, onCheckedChange = { calls.onAddText() },
                // A 40 dp circle in its 48 dp place, so it does not touch Save.
                modifier = Modifier.requiredSize(48.dp).semantics { contentDescription = addLabel }.testTag("edit_add_text_icon").wrapContentSize()
            ) { Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(20.dp)) }
            // A word, not a bare tick (P2): the same Save as the Edit PDF screen's bar.
            FilledTonalButton(
                onClick = calls.onDone,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.padding(end = 6.dp).heightIn(min = 48.dp).testTag("edit_compact_save")
            ) { Text(stringResource(R.string.common_save), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** The page on a grey desk, with any message for it above it (a notice never lies over the page). */
@Composable
private fun PageArea(state: EditorState, calls: EditorCalls, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val bitmap = state.page
        if (bitmap != null && state.notice != 0) {
            Text(
                stringResource(state.notice), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                bitmap != null -> PageCanvas(state, bitmap, calls)
                state.notice != 0 -> Text(stringResource(state.notice), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
                else -> PageOutlineArea(Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            }
            ScanProLoading(loading = state.busy, kind = LoadingKind.Inline, size = 40.dp)
        }
    }
}

/**
 * What a tap on [target] opens: the whole paragraph it is in as one block (its lines' words joined, F481), or null when the
 * line stands alone or is added text, which open as the line they are.
 */
internal fun tappedBlock(spans: List<PdfTextEditor.Span>, target: EditTarget, edits: List<PdfTextEditor.Edit>): PdfTextEditor.Edit? =
    if (target.index < 0 || PdfTextEditor.paragraphOf(spans, target.index).size < 2) null
    else PdfTextEditor.paragraph(spans, target.index, edits)

/**
 * The page at the width of the screen, scrolling up and down (sideways too once pinched in). Nothing is drawn on the text
 * at rest. A tap selects the whole paragraph under it and opens its words; a long press selects just that line, which can
 * then be dragged; a double tap fits the page again (or zooms in from the fitted page); two fingers zoom. Only the
 * selected paragraph (or line) has an outline: 1 dp, the primary colour at 40 % and no fill.
 */
@Composable
private fun PageCanvas(state: EditorState, bitmap: Bitmap, calls: EditorCalls) {
    val pageKey = state.pageIndex
    var zoom by remember(pageKey) { mutableFloatStateOf(1f) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val outline = state.shownOutline
    // How far the selected line has been dragged; it is let go of once the page is drawn again with it moved.
    var drag by remember(state.selected) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(outline, bitmap) { drag = Offset.Zero }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val accent = MaterialTheme.colorScheme.primary
    // On the page, which is white in the dark theme too.
    val onPaper = onPaperAccent()
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("edit_page_area")) {
        val density = LocalDensity.current
        val margin = 8.dp
        val fitW = maxWidth - margin * 2
        val shownWDp = fitW * zoom
        val shownW = with(density) { shownWDp.toPx() }
        val shownH = shownW * bitmap.height / bitmap.width
        // Boxes are in points of the page as shown; the picture is that page at shownW x shownH.
        val perPoint = if (state.pageSize.first > 0f) shownW / state.pageSize.first else 1f
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pageKey) {
                    // Two fingers zoom; a single finger is left to the scrolling. Watched before the children, never consumed alone.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var event: PointerEvent
                        do {
                            event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.size >= 2 && event.changes.all { it.pressed }) {
                                val by = event.calculateZoom()
                                if (by != 1f) { zoom = (zoom * by).coerceIn(1f, MAX_ZOOM); event.changes.forEach { it.consume() } }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .verticalScroll(rememberScrollState())
        ) {
            Column(Modifier.horizontalScroll(rememberScrollState()).padding(margin)) {
                Box(Modifier.size(shownWDp, with(density) { shownH.toDp() }).testTag("edit_page")) {
                    Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(state.boxes, perPoint, state.adding) {
                                detectTapGestures(
                                    onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2f },
                                    onLongPress = { tap ->
                                        if (!state.adding) calls.onPickLine(pick(state.boxes, tap, perPoint, density))
                                    },
                                    onTap = { tap ->
                                        if (state.adding) { calls.onTapPoint(tap.x / perPoint, tap.y / perPoint); return@detectTapGestures }
                                        calls.onPick(pick(state.boxes, tap, perPoint, density))
                                    }
                                )
                            }
                    )
                    // One accessibility node per line, over the picture: TalkBack reads the line and offers Edit, Move and Delete.
                    state.boxes.forEachIndexed { index, box ->
                        LineNode(box, index + 1, state.boxes.size, perPoint, box.target == state.selected, calls)
                    }
                    if (outline != null) {
                        // Words that were deleted have nothing to move. A line, or text that was added, is dragged by itself; a
                        // paragraph can fill the screen and a finger on it scrolls, so it is dragged by its handle only (F826).
                        val hasWords = state.current?.text?.isNotEmpty() == true
                        val movable = hasWords && (state.lineMode || state.current?.joined?.isEmpty() == true)
                        val dropped = {
                            val moved = drag
                            if (moved.getDistance() < perPoint * 0.5f) drag = Offset.Zero
                            else calls.onChange { it.copy(dx = it.dx + moved.x / perPoint, dy = it.dy + moved.y / perPoint) }
                        }
                        Box(
                            Modifier
                                .testTag("edit_outline")
                                .offset { IntOffset((outline.left * perPoint + drag.x).roundToInt(), (outline.top * perPoint + drag.y).roundToInt()) }
                                .size(
                                    with(density) { ((outline.right - outline.left) * perPoint).coerceAtLeast(1f).toDp() },
                                    with(density) { ((outline.bottom - outline.top) * perPoint).coerceAtLeast(1f).toDp() }
                                )
                                .drawBehind {
                                    // The words go with the finger, not an empty frame: their part of the page's picture.
                                    if (drag != Offset.Zero) {
                                        val k = bitmap.width / shownW
                                        val from = IntOffset((outline.left * perPoint * k).roundToInt().coerceIn(0, bitmap.width - 1), (outline.top * perPoint * k).roundToInt().coerceIn(0, bitmap.height - 1))
                                        val part = IntSize((size.width * k).roundToInt().coerceIn(1, bitmap.width - from.x), (size.height * k).roundToInt().coerceIn(1, bitmap.height - from.y))
                                        drawImage(image, from, part, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = 0.85f)
                                    }
                                    val pad = 2.dp.toPx()
                                    drawRect(onPaper.copy(alpha = 0.4f), Offset(-pad, -pad), Size(size.width + pad * 2, size.height + pad * 2), style = Stroke(1.dp.toPx()))
                                }
                                .pointerInput(outline.target, state.lineMode) {
                                    detectTapGestures { if (state.lineMode) calls.onSheet(EditorSheet.TEXT) else calls.onEditParagraph() }
                                }
                                .pointerInput(outline.target, perPoint, movable) {
                                    if (movable) detectDragGestures(onDragEnd = dropped, onDragCancel = { drag = Offset.Zero }) { change, amount -> change.consume(); drag += amount }
                                }
                        )
                        if (!state.adding) {
                            // The actions float just above the selection (below it when there is no room above).
                            val gap = with(density) { 10.dp.toPx() }
                            FloatingActions(
                                calls,
                                Modifier
                                    .align(Alignment.TopStart)
                                    .widthIn(max = shownWDp)
                                    .offset {
                                        val centre = (outline.left + outline.right) / 2f * perPoint + drag.x
                                        val top = outline.top * perPoint + drag.y
                                        val bottom = outline.bottom * perPoint + drag.y
                                        val x = (centre - barSize.width / 2f).coerceIn(0f, maxOf(0f, shownW - barSize.width))
                                        // The page's other text, so the bar goes to the side of the selection where it covers least.
                                        val others = state.boxes.filter { b ->
                                            val cy = (b.top + b.bottom) / 2f
                                            b.target != outline.target && (cy < outline.top || cy > outline.bottom)
                                        }.map { Rect(it.left * perPoint, it.top * perPoint, it.right * perPoint, it.bottom * perPoint) }
                                        val y = floatingActionsTop(top, bottom, x, barSize.width.toFloat(), barSize.height.toFloat(), gap, shownH, others)
                                        IntOffset(x.roundToInt(), y.roundToInt())
                                    }
                                    .onSizeChanged { barSize = it }
                            )
                        }
                        if (hasWords && !state.adding) {
                            // F826 (owner, 2026-12-25): text could only be dragged by its own thin line, or moved blind from a sheet.
                            val side = with(density) { MOVE_HANDLE.toPx() }
                            val gap = with(density) { 4.dp.toPx() }
                            val moveName = stringResource(R.string.tools_edit_move)
                            Box(
                                Modifier
                                    .offset {
                                        val right = outline.right * perPoint + drag.x
                                        val top = outline.top * perPoint + drag.y
                                        val bottom = outline.bottom * perPoint + drag.y
                                        // Beside the text where there is room, else under its end.
                                        val beside = outline.right * perPoint + gap + side <= shownW
                                        val x = if (beside) right + gap else right - side
                                        val y = if (beside) (top + bottom - side) / 2f else bottom + gap
                                        IntOffset(x.coerceIn(0f, maxOf(0f, shownW - side)).roundToInt(), y.coerceIn(0f, maxOf(0f, shownH - side)).roundToInt())
                                    }
                                    .requiredSize(MOVE_HANDLE)
                                    .testTag("edit_move_handle")
                                    .semantics { contentDescription = moveName }
                                    .pointerInput(outline.target, perPoint) {
                                        detectDragGestures(onDragEnd = dropped, onDragCancel = { drag = Offset.Zero }) { change, amount -> change.consume(); drag += amount }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.requiredSize(36.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.OpenWith, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.requiredSize(20.dp))
                                }
                            }
                        }
                    }
                }
                if (state.pageCount > 1) {
                    // Under the page, scrolled with it: nothing floats over the text.
                    Row(Modifier.width(fitW).testTag("edit_page_footer"), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { calls.onPage(state.pageIndex - 1) }, enabled = state.pageIndex > 0) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null)
                            Text(stringResource(R.string.tools_redact_box_previous), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { calls.onPage(state.pageIndex + 1) }, enabled = state.pageIndex < state.pageCount - 1) {
                            Text(stringResource(R.string.tools_redact_box_next), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

/** The round handle the selected text is dragged by. */
private val MOVE_HANDLE = 48.dp

/** The line under a tap on the page (the page's own pixels), by the screen's reach: 8 dp round a line, 48 dp at least, 24 dp at most (m6). */
private fun pick(boxes: List<PageBox>, tap: Offset, perPoint: Float, density: androidx.compose.ui.unit.Density): EditTarget? = with(density) {
    val reach = 1f / perPoint
    pickBox(boxes, tap.x / perPoint, tap.y / perPoint, TAP_SLACK_DP.dp.toPx() * reach, TAP_MIN_DP.dp.toPx() * reach, TAP_MAX_REACH_DP.dp.toPx() * reach)
}

/**
 * Round a line, a tap still means that line: 8 dp each side, and a box at least 48 dp tall and wide (W1-D), but never
 * more than 24 dp from the line itself (m6).
 */
internal const val TAP_SLACK_DP = 8f
internal const val TAP_MIN_DP = 48f
internal const val TAP_MAX_REACH_DP = 24f

/**
 * The box a tap at ([x], [y]) page points means. First the boxes within [slackPt] of the tap; failing those, the boxes
 * grown to at least [minSidePt] in height and width that hold it, as long as it is no further than [maxReachPt] from
 * the box itself (m6: on a dense page the grown boxes covered nearly all the blank space, so a tap rarely let go). Of
 * those, the one whose own box is nearest wins (the smaller when the tap is inside several), so dense small lines still
 * pick the line under the finger. Null lets go.
 */
internal fun pickBox(boxes: List<PageBox>, x: Float, y: Float, slackPt: Float, minSidePt: Float, maxReachPt: Float = minSidePt / 2f): EditTarget? {
    val scored = boxes.map { box ->
        val dx = maxOf(box.left - x, 0f, x - box.right)
        val dy = maxOf(box.top - y, 0f, y - box.bottom)
        Triple(box, hypot(dx, dy), (box.right - box.left) * (box.bottom - box.top))
    }
    val order = compareBy<Triple<PageBox, Float, Float>> { it.second }.thenBy { it.third }
    scored.filter { it.second <= slackPt }.minWithOrNull(order)?.let { return it.first.target }
    return scored.filter { (box, distance, _) ->
        val padX = maxOf(slackPt, (minSidePt - (box.right - box.left)) / 2f)
        val padY = maxOf(slackPt, (minSidePt - (box.bottom - box.top)) / 2f)
        distance <= maxReachPt && x >= box.left - padX && x <= box.right + padX && y >= box.top - padY && y <= box.bottom + padY
    }.minWithOrNull(order)?.first?.target
}

/** The node TalkBack sees for one line: no drawing, no touch handling (the page's own tap does that), only semantics. */
@Composable
private fun LineNode(box: PageBox, number: Int, total: Int, perPoint: Float, selected: Boolean, calls: EditorCalls) {
    val density = LocalDensity.current
    val description = when {
        box.readOnly -> stringResource(R.string.ep2_a11y_line_hidden, number, total, box.text)
        box.text.isBlank() -> stringResource(R.string.ep1_a11y_line_deleted, number, total)
        else -> stringResource(R.string.ep1_a11y_line, number, total, box.text)
    }
    val changed = stringResource(R.string.ep1_a11y_changed)
    val editLabel = stringResource(R.string.tools_edit_edit)
    val deleteLabel = stringResource(R.string.common_delete)
    val moveLabel = stringResource(R.string.tools_edit_move)
    Box(
        Modifier
            .offset { IntOffset((box.left * perPoint).roundToInt(), (box.top * perPoint).roundToInt()) }
            .size(
                with(density) { ((box.right - box.left) * perPoint).coerceAtLeast(1f).toDp() },
                with(density) { ((box.bottom - box.top) * perPoint).coerceAtLeast(1f).toDp() }
            )
            .semantics {
                contentDescription = description
                this.selected = selected
                if (box.changed) stateDescription = changed
                // Hidden OCR text: read out only, with no actions that would just say it can't be done (m7).
                if (box.readOnly) return@semantics
                onClick(label = editLabel) { calls.onSelect(box.target); calls.onSheet(EditorSheet.TEXT); true }
                customActions = listOf(
                    CustomAccessibilityAction(editLabel) { calls.onSelect(box.target); calls.onSheet(EditorSheet.TEXT); true },
                    CustomAccessibilityAction(deleteLabel) { calls.onSelect(box.target); calls.onDelete(); true },
                    CustomAccessibilityAction(moveLabel) { calls.onSelect(box.target); calls.onSheet(EditorSheet.POSITION); true }
                )
            }
    )
}

/**
 * Where the small bar goes: [gap] above the selection ([selTop] to [selBottom]) or below it, whichever side covers less
 * of the page's other text ([others]); above when both are equally free. Never over the selection itself while one of
 * the two sides has room for the bar on the page ([pageHeight]).
 */
internal fun floatingActionsTop(
    selTop: Float, selBottom: Float, x: Float, barWidth: Float, barHeight: Float, gap: Float, pageHeight: Float, others: List<Rect>
): Float {
    val above = selTop - barHeight - gap
    val below = selBottom + gap
    val aboveFits = above >= 0f
    val belowFits = below + barHeight <= pageHeight
    fun covered(y: Float): Float = others.sumOf { r ->
        val w = minOf(r.right, x + barWidth) - maxOf(r.left, x)
        val h = minOf(r.bottom, y + barHeight) - maxOf(r.top, y)
        if (w > 0f && h > 0f) (w * h).toDouble() else 0.0
    }.toFloat()
    return when {
        aboveFits && belowFits -> if (covered(below) < covered(above)) below else above
        aboveFits -> above
        else -> below.coerceIn(0f, maxOf(0f, pageHeight - barHeight))
    }
}

/** Whether the editor's first-time tip has been dismissed: asked once ever, kept on the phone only. */
internal object EditTipMemory {
    private const val FILE = "edit_pdf_tips"
    private const val KEY = "text_tip_seen"
    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun seen(context: Context): Boolean = prefs(context).getBoolean(KEY, false)
    fun markSeen(context: Context) = prefs(context).edit().putBoolean(KEY, true).apply()
}

/** The first-time tip as one line under the page: the words and "Got it" (48 dp), as tall as its words need and no more. */
@Composable
private fun EditTipLine(onDismiss: () -> Unit) {
    com.example.scanpro.core.designsystem.HintTimeout(onDismiss)
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.fillMaxWidth().testTag("edit_tip_line")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.edit_r0_hint), style = MaterialTheme.typography.bodySmall.cappedFontScale(),
                modifier = Modifier.weight(1f).padding(vertical = 6.dp)
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("edit_tip_got_it")) {
                Text(stringResource(R.string.hint_got_it), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The small bar by the selection: change its words, format it, colour it, or see everything that can be done. */
@Composable
private fun FloatingActions(calls: EditorCalls, modifier: Modifier) {
    Surface(modifier.testTag("edit_floating_actions"), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Row(Modifier.padding(4.dp)) {
            // Colour is not here: the "A" button on the panel's toolbar row is the one way into colours (W4-C).
            FloatingAction(Icons.Default.Edit, stringResource(R.string.tools_edit_edit), Modifier.weight(1f, fill = false)) { calls.onSheet(EditorSheet.TEXT) }
            FloatingAction(Icons.Default.TextFormat, stringResource(R.string.tools_edit_format), Modifier.weight(1f, fill = false)) { calls.onSheet(EditorSheet.FONT) }
            FloatingAction(Icons.Default.Delete, stringResource(R.string.common_delete), Modifier.weight(1f, fill = false), tint = MaterialTheme.colorScheme.error) { calls.onDelete() }
            FloatingAction(Icons.Default.MoreHoriz, stringResource(R.string.common_more), Modifier.weight(1f, fill = false)) { calls.onSheet(EditorSheet.ACTIONS) }
        }
    }
}

@Composable
private fun FloatingAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
