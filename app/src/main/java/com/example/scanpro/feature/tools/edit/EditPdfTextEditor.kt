package com.example.scanpro.feature.tools.edit

import com.example.scanpro.feature.tools.pages.actions
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.graphicsLayer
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
}

/** What the editor's controls ask for. */
internal class EditorCalls(
    val onBack: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onPage: (Int) -> Unit = {},
    val onSelect: (EditTarget?) -> Unit = {},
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
    startAdding: Boolean = false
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
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val edits = changes.edits
    // The sets of changes before each step, and those stepped back from, newest last: kept with the changes, across
    // a rotation and the system ending the app.
    val history = changes.history
    val undone = changes.undone
    val commit: (List<PdfTextEditor.Edit>) -> Unit = changes::commit
    var selected by rememberSaveable(stateSaver = EditTargetSaver) { mutableStateOf<EditTarget?>(null) }
    // New text whose words are being typed: on the page once it has some.
    var pending by rememberSaveable(stateSaver = PendingEditSaver) { mutableStateOf<PdfTextEditor.Edit?>(null) }
    var adding by rememberSaveable { mutableStateOf(startAdding) }
    // The Add text requests already acted on; a fresh editor counts the ones before it as done.
    var addRequestsSeen by rememberSaveable { mutableIntStateOf(addTextRequest) }
    LaunchedEffect(addTextRequest) {
        if (addTextRequest != addRequestsSeen) { addRequestsSeen = addTextRequest; adding = true; selected = null }
    }
    LaunchedEffect(adding) { host?.onAdding(adding) }
    LaunchedEffect(pageIndex) { host?.onPage(pageIndex) }
    // The mode bar went from Add text to Edit text (or back): the tap that places text is no longer (or now is) awaited.
    LaunchedEffect(startAdding) { if (adding != startAdding) { adding = startAdding; selected = null } }
    var sheet by rememberSaveable { mutableStateOf<EditorSheet?>(null) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(searching) { host?.onBusy(searching) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    // Back and the close button ask first when there are changes that would be lost.
    val close: () -> Unit = { if (host != null) host.onClose() else if (edits.isEmpty()) onDismiss() else confirmDiscard = true }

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
    val change: ((PdfTextEditor.Edit) -> PdfTextEditor.Edit) -> Unit = change@{ transform ->
        val target = selected ?: return@change
        val now = standing(target) ?: return@change
        val next = transform(now)
        // Asking for what is already there (Apply on a sheet nothing was changed in) is no step: it used to move the
        // change to the end of the list, which counted as one, and Undo then did nothing the first time.
        if (next == now) return@change
        // A line put back exactly as the PDF has it is no change at all, nor is added text with no words left.
        commit(PdfTextEditor.withEdit(edits, next, spanOf(target)?.let(::baseEdit)))
        if (next.isNew && next.text.isBlank()) selected = null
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
        current = pending ?: selected?.let(::standing),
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
        onSelect = { target ->
            // Hidden OCR text over a scanned photo can't be edited (the words seen are pixels): say so, select nothing.
            if (target != null && spanOf(target)?.invisible == true) {
                selected = null
                Toast.makeText(context, R.string.tools_edit_hidden_text, Toast.LENGTH_LONG).show()
            } else selected = target
        },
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
        onEditParagraph = para@{
            val target = selected?.takeIf { it.index >= 0 } ?: return@para
            // Already a block: its words are what the text sheet shows.
            if (standing(target)?.joined?.isNotEmpty() == true) { sheet = EditorSheet.TEXT; return@para }
            val block = PdfTextEditor.paragraph(pageSpans.orEmpty(), target.index, edits) ?: return@para
            selected = block.target
            pending = block
            sheet = EditorSheet.TEXT
        },
        onSetText = { text ->
            val fresh = pending
            if (fresh != null && !fresh.isNew) {
                // A paragraph's words as one block: its lines' own changes give way to it.
                if (text != fresh.text) {
                    val others = fresh.joined.toSet()
                    val kept = edits.filterNot { !it.isNew && it.page == fresh.page && it.index in others }
                    commit(PdfTextEditor.withEdit(kept, fresh.copy(text = text), spanOf(fresh.target)?.let(::baseEdit)))
                }
                pending = null
            } else if (fresh != null) {
                if (text.isNotBlank()) { commit(edits + fresh.copy(text = text)); selected = fresh.target }
                pending = null
            } else change { it.copy(text = text) }
            sheet = null
        },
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
        onDismissRequest = { if (sheet != null) { sheet = null; pending = null } else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        EditPdfWorkspace(state, calls, host = host)
        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text(stringResource(R.string.tools_edit_discard_title)) },
                text = { Text(stringResource(R.string.tools_edit_discard_body)) },
                confirmButton = { TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text(stringResource(R.string.tools_edit_discard)) } },
                dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
    }
}

/** The editor as drawn from [state]: header, mode row, page, the formatting panel, and the open sheet over them. */
@Composable
internal fun EditPdfWorkspace(state: EditorState, calls: EditorCalls, initialTab: Int = 0, host: EditHost? = null) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                EditorHeader(state, calls, hosted = host != null)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                // Inside the Edit PDF screen its bar holds Undo, Redo and Save for every mode.
                host?.bar?.invoke(EditorUndo(state.canUndo, state.canRedo, calls.onUndo, calls.onRedo))
                ModeRow(state, calls, hosted = host != null)
                PageArea(state, calls, Modifier.weight(1f))
                FormatPanel(state, calls, initialTab)
            }
            EditorSheets(state, calls)
        }
    }
}

/** Back, the PDF's name with what state the work is in, and Done. */
@Composable
private fun EditorHeader(state: EditorState, calls: EditorCalls, hosted: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = calls.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
        // The name as the person knows it, without ".pdf" and without an icon tile taking its width (W4-C).
        Column(Modifier.weight(1f)) {
            Text(state.fileName.removeSuffix(".pdf").removeSuffix(".PDF"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(ChangedGreen))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (state.edits.isEmpty()) stringResource(R.string.tools_edit_status_none)
                    else stringResource(R.string.tools_edit_status, pluralStringResource(R.plurals.tools_edit_changes, state.edits.size, state.edits.size)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!hosted) {
            Spacer(Modifier.width(8.dp))
            Button(onClick = calls.onDone, shape = RoundedCornerShape(14.dp)) { Text(stringResource(R.string.common_done), fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** The mode the page is in (editing text, or waiting for the tap that places new text), Undo, Redo and more. */
@Composable
private fun ModeRow(state: EditorState, calls: EditorCalls, hosted: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
        Surface(
            shape = CircleShape,
            color = if (state.adding) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (state.adding) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(CircleShape).clickable(enabled = state.adding, onClick = calls.onAddText)
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (state.adding) R.string.tools_edit_add_hint else R.string.tools_edit_mode),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        }
        if (!hosted) {
            IconButton(onClick = calls.onUndo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.tools_edit_undo)) }
            IconButton(onClick = calls.onRedo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.tools_edit_redo)) }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, contentDescription = stringResource(R.string.common_more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tools_edit_find_replace)) },
                    leadingIcon = { Icon(Icons.Default.FindReplace, contentDescription = null) },
                    onClick = { menu = false; calls.onSheet(EditorSheet.FIND) }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tools_edit_changes_title)) },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                    enabled = state.edits.isNotEmpty(),
                    onClick = { menu = false; calls.onSheet(EditorSheet.CHANGES) }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tools_edit_add_text)) },
                    leadingIcon = { Icon(Icons.Default.TextFields, contentDescription = null) },
                    onClick = { menu = false; calls.onAddText() }
                )
            }
        }
    }
}

/** The page on a grey desk, with the page number and any message for it. */
@Composable
private fun PageArea(state: EditorState, calls: EditorCalls, modifier: Modifier) {
    Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val bitmap = state.page
        when {
            bitmap != null -> PageCanvas(state, bitmap, calls)
            state.notice != 0 -> Text(stringResource(state.notice), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
            else -> ScanProLoading(loading = true, kind = LoadingKind.Page)
        }
        if (bitmap != null && state.notice != 0) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.inverseSurface, modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)) {
                Text(
                    stringResource(state.notice), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
        ScanProLoading(loading = state.busy, kind = LoadingKind.Inline, size = 40.dp)
        if (state.pageCount > 1) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { calls.onPage(state.pageIndex - 1) }, enabled = state.pageIndex > 0, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.tools_redact_box_previous))
                    }
                    Text("${state.pageIndex + 1} / ${state.pageCount}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { calls.onPage(state.pageIndex + 1) }, enabled = state.pageIndex < state.pageCount - 1, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.tools_redact_box_next))
                    }
                }
            }
        }
    }
}

/**
 * The page with a thin blue box round every line of text (green once changed). A tap selects the line under it; the
 * selection is filled, has a handle at two corners, can be dragged to move it and is opened by a second tap. Two
 * fingers zoom in (small print is hard to hit on a phone) and a drag moves the zoomed page; the zoom stays while lines
 * are changed and goes back to the whole page on another page.
 */
@Composable
private fun PageCanvas(state: EditorState, bitmap: Bitmap, calls: EditorCalls) {
    val pageKey = state.pageIndex
    var zoom by remember(pageKey) { mutableFloatStateOf(1f) }
    var pan by remember(pageKey) { mutableStateOf(Offset.Zero) }
    // Zoom, pan and drag change on every touch event, so they are read only while drawing or placing; the page is
    // composed again only when the zoom crosses the mark that shows the reset button.
    val zoomed by remember(pageKey) { derivedStateOf { zoom > 1.01f } }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val selectedBox = state.selectedBox
    // How far the selection has been dragged; it is let go of once the page is drawn again with it moved.
    var drag by remember(state.selected) { mutableStateOf(Offset.Zero) }
    // Also on a new picture of the page: a move that left the box where it was (the preview fell back to the plain
    // page) kept the selection drawn away from its line.
    LaunchedEffect(selectedBox, bitmap) { drag = Offset.Zero }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    // The page is white whatever the theme, so the selection keeps one strong colour on it.
    val accent = SelectionIndigo
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("edit_page_area"), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val scale = minOf((maxW - margin * 2) / bitmap.width, (maxH - margin * 2) / bitmap.height).coerceAtLeast(0.01f)
        val shownW = bitmap.width * scale
        val shownH = bitmap.height * scale
        // Boxes are in points of the page as shown; the picture is that page at shownW x shownH.
        val perPoint = if (state.pageSize.first > 0f) shownW / state.pageSize.first else 1f
        // The zoomed page can be dragged until its edge reaches the edge of the space, no further.
        fun held(offset: Offset, at: Float) = Offset(
            offset.x.coerceIn(-maxOf(0f, (shownW * at - maxW) / 2f + margin), maxOf(0f, (shownW * at - maxW) / 2f + margin)),
            offset.y.coerceIn(-maxOf(0f, (shownH * at - maxH) / 2f + margin), maxOf(0f, (shownH * at - maxH) / 2f + margin))
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pageKey, shownW, shownH, maxW, maxH) {
                    detectTransformGestures { _, moved, change, _ ->
                        val next = (zoom * change).coerceIn(1f, MAX_ZOOM)
                        pan = if (next <= 1.001f) Offset.Zero else held(pan * (next / zoom) + moved, next)
                        zoom = next
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }
            ) {
                Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(state.boxes, perPoint, state.adding) {
                            detectTapGestures { tap ->
                                val x = tap.x / perPoint
                                val y = tap.y / perPoint
                                if (state.adding) { calls.onTapPoint(x, y); return@detectTapGestures }
                                // The line under the finger, or the nearest one within reach; a tap on nothing lets go. The reach
                                // is the screen's, not the page's: 8 dp round a line, at least 48 dp tall and wide (W1-D), and
                                // never more than 24 dp from a line, so a tap in blank space lets go (m6).
                                val reach = 1f / (zoom * perPoint)
                                calls.onSelect(
                                    pickBox(state.boxes, x, y, TAP_SLACK_DP.dp.toPx() * reach, TAP_MIN_DP.dp.toPx() * reach, TAP_MAX_REACH_DP.dp.toPx() * reach)
                                )
                            }
                        }
                ) {
                    val stroke = Stroke(width = 1.dp.toPx() / zoom)
                    for (box in state.boxes) {
                        if (box.target == state.selected) continue
                        val colour = if (box.changed) ChangedGreen else SpanBlue
                        val topLeft = Offset(box.left * perPoint, box.top * perPoint)
                        val size = Size((box.right - box.left) * perPoint, (box.bottom - box.top) * perPoint)
                        drawRect(colour.copy(alpha = if (box.changed) 0.12f else 0.05f), topLeft, size)
                        drawRect(colour.copy(alpha = 0.6f), topLeft, size, style = stroke)
                    }
                }
                // One accessibility node per line, over the picture: TalkBack reads the line and offers Edit, Move and Delete.
                state.boxes.forEachIndexed { index, box ->
                    LineNode(box, index + 1, state.boxes.size, perPoint, box.target == state.selected, calls)
                }
                if (selectedBox != null) {
                    // A line whose words were deleted has nothing to move.
                    val movable = state.current?.text?.isNotEmpty() == true
                    Box(
                        Modifier
                            .offset { IntOffset((selectedBox.left * perPoint + drag.x).roundToInt(), (selectedBox.top * perPoint + drag.y).roundToInt()) }
                            .size(
                                with(density) { ((selectedBox.right - selectedBox.left) * perPoint).coerceAtLeast(1f).toDp() },
                                with(density) { ((selectedBox.bottom - selectedBox.top) * perPoint).coerceAtLeast(1f).toDp() }
                            )
                            .drawBehind {
                                val pad = 2.dp.toPx() / zoom
                                val topLeft = Offset(-pad, -pad)
                                val around = Size(size.width + pad * 2, size.height + pad * 2)
                                drawRect(accent.copy(alpha = 0.14f), topLeft, around)
                                drawRect(accent, topLeft, around, style = Stroke(2.dp.toPx() / zoom))
                                drawCircle(accent, 5.dp.toPx() / zoom, topLeft)
                                drawCircle(accent, 5.dp.toPx() / zoom, Offset(size.width + pad, size.height + pad))
                            }
                            .pointerInput(selectedBox.target) { detectTapGestures { calls.onSheet(EditorSheet.TEXT) } }
                            .pointerInput(selectedBox.target, perPoint, movable) {
                                if (movable) detectDragGestures(
                                    onDragEnd = {
                                        val moved = drag
                                        if (moved.getDistance() < perPoint * 0.5f) drag = Offset.Zero
                                        else calls.onChange { it.copy(dx = it.dx + moved.x / perPoint, dy = it.dy + moved.y / perPoint) }
                                    },
                                    onDragCancel = { drag = Offset.Zero }
                                ) { change, amount -> change.consume(); drag += amount }
                            }
                    )
                }
            }
        }
        if (selectedBox != null && !state.adding) {
            // The actions float just above the selection (below it when there is no room above), whatever the zoom. The
            // place is worked out as the bar is laid out, so a pinch, pan or drag moves it without composing the page.
            val gap = with(density) { 10.dp.toPx() }
            FloatingActions(
                calls,
                Modifier
                    .align(Alignment.TopStart)
                    // Never wider than the screen, whatever the text size: the labels give way (W1-D).
                    .widthIn(max = maxWidth - 8.dp)
                    .offset {
                        val centre = maxW / 2f + pan.x + ((selectedBox.left + selectedBox.right) / 2f * perPoint + drag.x - shownW / 2f) * zoom
                        val top = maxH / 2f + pan.y + (selectedBox.top * perPoint + drag.y - shownH / 2f) * zoom
                        val bottom = maxH / 2f + pan.y + (selectedBox.bottom * perPoint + drag.y - shownH / 2f) * zoom
                        val x = (centre - barSize.width / 2f).coerceIn(4f, maxOf(4f, maxW - barSize.width - 4f))
                        val y = if (top - barSize.height - gap >= 0f) top - barSize.height - gap
                        else (bottom + gap).coerceIn(0f, maxOf(0f, maxH - barSize.height))
                        IntOffset(x.roundToInt(), y.roundToInt())
                    }
                    .onSizeChanged { barSize = it }
            )
        }
        if (zoomed) {
            FilledTonalButton(onClick = { zoom = 1f; pan = Offset.Zero }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Text(stringResource(R.string.tools_edit_zoom_reset))
            }
        }
    }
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
