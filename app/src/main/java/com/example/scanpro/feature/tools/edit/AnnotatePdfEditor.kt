package com.example.scanpro.feature.tools.edit

import com.example.scanpro.core.designsystem.barTonalElevation
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.designsystem.centredWidth
import com.example.scanpro.core.designsystem.bottomBarPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.scanpro.core.ui.StrokeShapes
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.feature.tools.ToolTour
import com.example.scanpro.R
import com.example.scanpro.core.ui.PageThumbStrip
import com.example.scanpro.imaging.InkSmoothing
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.TextMarks
import com.example.scanpro.core.designsystem.OwnColours
import androidx.compose.ui.geometry.Rect
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.PageOutlineArea
import androidx.compose.ui.unit.IntOffset
import com.example.scanpro.core.designsystem.MainButton
import com.example.scanpro.core.text.takeWhole

/** Draws page [page] [width] pixels wide; null when it cannot be drawn. The editor's page pictures come from here. */
internal fun interface AnnotatePageImages {
    suspend fun render(page: Int, width: Int): Bitmap?
}

/** The annotation kind a drawing tool makes; null for Select. */
internal fun AnnotateTool.kind(): Kind? = when (this) {
    AnnotateTool.SELECT, AnnotateTool.ERASER -> null
    AnnotateTool.HIGHLIGHT -> Kind.HIGHLIGHT
    AnnotateTool.UNDERLINE -> Kind.UNDERLINE
    AnnotateTool.STRIKEOUT -> Kind.STRIKEOUT
    AnnotateTool.PEN -> Kind.INK
    AnnotateTool.RECTANGLE -> Kind.RECTANGLE
    AnnotateTool.ELLIPSE -> Kind.ELLIPSE
    AnnotateTool.LINE -> Kind.LINE
    AnnotateTool.ARROW -> Kind.ARROW
    AnnotateTool.TEXTBOX -> Kind.TEXTBOX
    AnnotateTool.NOTE -> Kind.NOTE
}

/**
 * The tool a gesture that starts with a pointer of [type] acts as. A stylus's eraser end erases whatever tool is
 * chosen. With [stylusOnly], a finger does not draw: it acts as Select (taps pick an annotation, drags pan and zoom),
 * except to place a note, which is a tap and not a stroke.
 */
/**
 * The pressed pointers of an event that count for a gesture that began with a pointer of [downType] (m-b): with
 * [stylusOnly] on and the gesture begun with the pen (or its eraser end), touches (a resting palm) are left out, so they
 * neither turn the stroke into a pinch nor stand in for the pen. Otherwise all of them count.
 */
internal fun <T> annotateCountedPointers(stylusOnly: Boolean, downType: PointerType, pressed: List<T>, typeOf: (T) -> PointerType): List<T> {
    fun pen(type: PointerType) = type == PointerType.Stylus || type == PointerType.Eraser
    return if (stylusOnly && pen(downType)) pressed.filter { pen(typeOf(it)) } else pressed
}

/**
 * The strokes the eraser has crossed after the trail [trail] (x, y pairs) grew from [from] floats (m-e): [fading] plus
 * those the new part touches, tested from the last point before it, so a long erase costs no more per move than a short
 * one. The same strokes as testing the whole trail, as a stroke is crossed by the trail when one of its parts crosses it.
 */
internal fun annotateEraseStep(
    fading: List<PageAnnotation>,
    trail: List<Float>,
    from: Int,
    inkTouched: (List<Float>) -> List<PageAnnotation>
): List<PageAnnotation> {
    val start = (from - 2).coerceAtLeast(0)
    if (trail.size - start < 2) return fading
    val hit = inkTouched(trail.subList(start, trail.size).toList())
    val fresh = hit.filter { it !in fading }
    return if (fresh.isEmpty()) fading else fading + fresh
}

internal fun annotateEffectiveTool(tool: AnnotateTool, type: PointerType, stylusOnly: Boolean): AnnotateTool = when {
    type == PointerType.Eraser -> AnnotateTool.ERASER
    stylusOnly && type == PointerType.Touch && tool != AnnotateTool.NOTE -> AnnotateTool.SELECT
    else -> tool
}

/**
 * A finished drag with [tool] on [page] as an annotation; null for a slip of the finger. [path] holds x, y pairs,
 * normalised to the page as shown. Highlight, underline and strike-through snap to the [words] the drag runs over,
 * line by line; on a page of text away from any word they mark nothing, and on a page without text (a scan) the dragged
 * rectangle.
 */
internal fun dragToAnnotation(
    tool: AnnotateTool,
    page: Int,
    colour: Int,
    width: Float,
    path: List<Float>,
    words: List<PdfAnnotateTools.WordBox>,
    pageSizePt: Pair<Float, Float> = 612f to 792f,
    fontSize: Float = 0f
): PageAnnotation? {
    if (path.size < 4) return null
    val clamped = path.map { it.coerceIn(0f, 1f) }
    val sx = clamped[0]; val sy = clamped[1]
    val ex = clamped[clamped.size - 2]; val ey = clamped[clamped.size - 1]
    val kind = tool.kind() ?: return null
    return when (kind) {
        Kind.HIGHLIGHT, Kind.UNDERLINE, Kind.STRIKEOUT -> {
            val snapped = TextMarks.along(words, sx, sy, ex, ey)
            if (snapped != null) {
                PageAnnotation(page, kind, colour, width, snapped.first, snapped.second)
            } else {
                if (TextMarks.isTextPage(words) || abs(ex - sx) < MIN_SHARE && abs(ey - sy) < MIN_SHARE) return null
                // A flat drag marks a line of text's height around the finger.
                val half = maxOf(abs(ey - sy) / 2f, LINE_SHARE / 2f)
                val cy = (sy + ey) / 2f
                PageAnnotation(page, kind, colour, width, listOf(minOf(sx, ex), (cy - half).coerceAtLeast(0f), maxOf(sx, ex), (cy + half).coerceAtMost(1f)))
            }
        }
        Kind.INK -> {
            // Smoothed through every touch sample, then thinned to 0.3 pt (W1-C); the preview and the saved stroke agree.
            val thin = InkSmoothing.smooth(clamped, pageSizePt.first, pageSizePt.second)
            if (thin.size < 4) null else PageAnnotation(page, kind, colour, width, thin)
        }
        Kind.RECTANGLE, Kind.ELLIPSE, Kind.TEXTBOX -> {
            if (abs(ex - sx) < MIN_SHARE || abs(ey - sy) < MIN_SHARE) null
            else PageAnnotation(
                page, kind, colour, if (kind == Kind.TEXTBOX) 0f else width,
                listOf(minOf(sx, ex), minOf(sy, ey), maxOf(sx, ex), maxOf(sy, ey)), fontSize = if (kind == Kind.TEXTBOX) fontSize else 0f
            )
        }
        Kind.ARROW, Kind.LINE -> {
            if (abs(ex - sx) < MIN_SHARE && abs(ey - sy) < MIN_SHARE) null
            else PageAnnotation(page, kind, colour, width, listOf(sx, sy, ex, ey))
        }
        Kind.NOTE -> null
    }
}

/** Smaller than this share of the page either way, a drag is a slip of the finger. */
private const val MIN_SHARE = 0.012f
/** A drawn highlight on a page without text is at least this tall (share of the page), about one line. */
private const val LINE_SHARE = 0.018f

private const val MAX_ZOOM = 5f

/** How long the hint says that a drag met no words. */
private const val MISSED_HINT_MS = 4000L

/** The size of a text box put down by a tap, as a share of the page. */
private const val TEXTBOX_TAP_WIDTH = 0.4f
private const val TEXTBOX_TAP_HEIGHT = 0.05f

/** Offered in words, and only to someone whose stylus has touched the screen: a palm or finger then scrolls instead of drawing. */
@Composable
private fun StylusOnlyChip(on: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = on,
        onClick = { onChange(!on) },
        label = { Text(stringResource(R.string.ep2_annot_stylus_only), maxLines = 2) },
        leadingIcon = if (on) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
        modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("annotate_stylus")
    )
}

/**
 * Annotate PDF (F297): the pages one at a time with tools to highlight, underline and strike through text, draw with
 * a pen, add boxes, arrows and sticky notes. Everything lives in [viewModel], so it survives turning the phone and the
 * system closing the app. Save hands the annotations back; [onDismiss] after Back or Close (asked first when there
 * are unsaved annotations).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnotatePdfEditor(
    viewModel: AnnotatePdfViewModel,
    onDismiss: () -> Unit,
    onConfirm: (Uri, List<PageAnnotation>) -> Unit,
    images: AnnotatePageImages? = null,
    /** Set when shown inside the one Edit PDF screen (P2-1): its mode bar holds Undo, Redo and Save, and Back goes to it. */
    host: EditHost? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uri = state.uri ?: return
    val context = LocalContext.current
    val pageImages: AnnotatePageImages? = images ?: run {
        val session by rememberPdfPreviewSession(uri)
        session?.let { open -> remember(open) { AnnotatePageImages { page, width -> withContext(Dispatchers.IO) { open.render(page, width) } } } }
    }
    val page = state.page
    LaunchedEffect(page) { host?.onPage(page) }
    // The file's own annotations that are moved, changed, deleted or being moved are painted out of the page picture.
    val hidden = state.hiddenSources(page)
    // Zoomed in, the page is drawn again in more detail (F923); not while marks are painted out of it, which takes a second copy.
    var zoomedIn by remember(page) { mutableStateOf(false) }
    val drawnWidth = state.pageSizes.getOrNull(page)?.takeIf { zoomedIn && hidden.isEmpty() }?.let { (w, h) -> sharpPageWidth(w / h, 1100) } ?: 1100
    // The page, its picture, and whether the picture is a patched copy made here (true) or the renderer's own.
    val rendered by produceState<Triple<Int, Bitmap?, Boolean>?>(null, pageImages, page, hidden, drawnWidth) {
        value = pageImages?.let { source ->
            val base = runCatching { source.render(page, drawnWidth) }.getOrNull()
            val clean = if (base != null && hidden.isNotEmpty()) viewModel.withoutAnnotations(page, base, hidden) else null
            Triple(page, clean ?: base, clean != null)
        }
    }
    // The patched copy (a full page, about 7 MB at 1100 px) is this screen's own: freed once a newer picture has
    // replaced it, rather than left to the garbage collector (m-e). The renderer's own pictures are left alone.
    val patched = rendered?.takeIf { it.third }?.second
    DisposableEffect(patched) { onDispose { patched?.recycle() } }
    val bitmap = rendered?.takeIf { it.first == page }?.second

    var showExisting by rememberSaveable { mutableStateOf(false) }
    // A new note's place, or a new text box's area, while its text is typed; or whether the selected one's text is.
    var noteAt by rememberSaveable { mutableStateOf<List<Float>?>(null) }
    var boxAt by rememberSaveable { mutableStateOf<List<Float>?>(null) }
    var editingSelected by rememberSaveable { mutableStateOf(false) }
    var noteText by rememberSaveable { mutableStateOf("") }
    // Inside the Edit PDF screen that screen asks; opened on its own, this one does.
    val guard = rememberLeaveGuard(
        { host == null && state.annotations.isNotEmpty() }, onDismiss, onSave = { onConfirm(uri, state.annotations) },
        changedPages = { state.annotations.mapTo(HashSet()) { it.page }.size }
    )
    // Back and Close let go of a selected annotation first.
    val close: () -> Unit = {
        when {
            state.selectedAnnotation != null -> viewModel.deselect()
            host != null -> host.onClose()
            else -> guard.close()
        }
    }
    // Counts the drags over empty space on a page of text: the hint says why nothing was marked, for a moment.
    var missed by remember(page, state.tool) { mutableIntStateOf(0) }
    LaunchedEffect(missed) { if (missed > 0) { delay(MISSED_HINT_MS); missed = 0 } }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(
            Modifier.fillMaxSize().pointerInput(Unit) {
                // Told once the stylus is lifted: the chip that then appears must not move the page under a stroke.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.previousPressed && !it.pressed && (it.type == PointerType.Stylus || it.type == PointerType.Eraser) }) viewModel.stylusTouched()
                    }
                }
            },
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    // Inside the Edit PDF screen: the same bars as every other mode, with Back and the page.
                    if (host != null) EditHostBar(
                        host,
                        EditorUndo(
                            state.undo.isNotEmpty(), state.redo.isNotEmpty(), viewModel::undo, viewModel::redo,
                            lead = EditLead(
                                onBack = close, page = page, pageCount = state.pageCount, onPage = viewModel::setPage,
                                beside = { ToolDemoHelpButton("annotate") }
                            )
                        )
                    ) else EditToolBar(
                        stringResource(R.string.tools_card_annotate),
                        EditLead(
                            onBack = close, page = page, pageCount = state.pageCount, onPage = viewModel::setPage, closes = true,
                            beside = { ToolDemoHelpButton("annotate") }
                        ),
                        canUndo = state.undo.isNotEmpty(), canRedo = state.redo.isNotEmpty(), onUndo = viewModel::undo, onRedo = viewModel::redo,
                        modifier = Modifier.testTag("annotate_top_bar")
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = barTonalElevation()) {
                        Column(Modifier.bottomBarPadding()) {
                            if (state.pageCount > 1) {
                                PageThumbStrip(
                                    pageCount = state.pageCount,
                                    currentPage = page,
                                    onJump = { viewModel.setPage(it) },
                                    cacheKey = pageImages,
                                    thumbnail = { pageImages?.render(it, 96) },
                                    marked = state.annotations.mapTo(HashSet()) { it.page },
                                    floating = false,
                                    modifier = Modifier.fillMaxWidth().testTag("annotate_strip")
                                )
                            }
                            // Inside the Edit PDF screen, Save is on its mode bar.
                            if (host == null) MainButton(
                                onClick = { onConfirm(uri, state.annotations) },
                                enabled = state.annotations.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).centredWidth()
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.annotate_save, state.annotations.size))
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    ToolTour("annotate", ready = bitmap != null && state.annotations.isEmpty())
                    ToolRow(state.tool, viewModel::setTool)
                    OptionsRow(
                        state = state,
                        onColour = viewModel::setColour,
                        onWidth = viewModel::setWidth,
                        onFontSize = viewModel::setFontSize,
                        hint = stringResource(
                            when {
                                missed > 0 -> R.string.annotate_hint_no_words
                                else -> state.selectedAnnotation?.let { selectedHint(it, state.words[it.page].orEmpty()) } ?: annotateHint(state.tool, state.stylusOnly)
                            }
                        )
                    )
                    if (state.stylusSeen) StylusOnlyChip(state.stylusOnly, viewModel::setStylusOnly)
                    if (state.existing.isNotEmpty()) {
                        AssistChip(
                            onClick = { showExisting = true },
                            label = {
                                Text(
                                    pluralStringResource(R.plurals.annotate_existing_chip, state.existing.size, state.existing.size),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.padding(horizontal = 12.dp).testTag("annotate_existing_chip")
                        )
                    }
                    Box(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val size = state.pageSizes.getOrNull(page)
                        when {
                            state.failed -> Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                            size == null -> PageOutlineArea()
                            else -> AnnotatePage(
                                bitmap = bitmap,
                                pageSize = size,
                                page = page,
                                state = state,
                                onAdd = { missed = 0; viewModel.add(it) },
                                onNoWords = { missed++ },
                                actions = MarkActions(
                                    onDelete = viewModel::deleteSelected,
                                    onColour = viewModel::setColour,
                                    onDuplicate = viewModel::duplicateSelected,
                                    onEditText = { state.selectedAnnotation?.let { editingSelected = true; noteText = it.text } }
                                ),
                                onTap = { x, y, acting ->
                                    when (acting) {
                                        AnnotateTool.ERASER -> viewModel.eraseInk(listOf(x, y))
                                        else -> {
                                            // With a mark selected, a tap beside it only lets it go; the next one places something new.
                                            val had = state.selectedAnnotation != null
                                            val hit = if (viewModel.tap(x, y) == -1 && !had) -1 else 0
                                            if (hit == -1 && acting == AnnotateTool.NOTE) { noteAt = listOf(x, y); noteText = "" }
                                            // A tap with the text box tool on empty page puts a box of a sensible size there.
                                            if (hit == -1 && acting == AnnotateTool.TEXTBOX) {
                                                val left = x.coerceAtMost(1f - TEXTBOX_TAP_WIDTH)
                                                boxAt = listOf(left, y.coerceAtMost(1f - TEXTBOX_TAP_HEIGHT), left + TEXTBOX_TAP_WIDTH, y.coerceAtMost(1f - TEXTBOX_TAP_HEIGHT) + TEXTBOX_TAP_HEIGHT)
                                                noteText = ""
                                            }
                                        }
                                    }
                                },
                                onErase = { viewModel.eraseInk(it) },
                                inkTouched = viewModel::inkTouched,
                                onReplace = viewModel::replaceSelected,
                                onTextBox = { box -> boxAt = box; noteText = "" },
                                onSwipe = { viewModel.setPage(page + it) },
                                onZoomedIn = { zoomedIn = it }
                            )
                        }
                    }
                }
            }
        }
        if (noteAt != null || boxAt != null || editingSelected) {
            val editedKind = if (editingSelected) state.selectedAnnotation?.kind else null
            val isBox = boxAt != null || editedKind == Kind.TEXTBOX
            val closeText = { noteAt = null; boxAt = null; editingSelected = false }
            val finishText = {
                val at = noteAt
                val area = boxAt
                if (editingSelected) viewModel.setSelectedText(noteText.trim())
                else if (area != null) viewModel.add(PageAnnotation(page, Kind.TEXTBOX, state.colour, 0f, area, noteText.trim(), fontSize = state.fontSize))
                else if (at != null) viewModel.add(PageAnnotation(page, Kind.NOTE, state.colour, state.width, at, noteText.trim()))
                closeText()
            }
            AlertDialog(
                // Back or a tap outside keeps what was typed, as Done does; only Cancel leaves it out.
                onDismissRequest = {
                    val before = if (editingSelected) state.selectedAnnotation?.text.orEmpty() else ""
                    if (noteText.isNotBlank() && noteText.trim() != before) finishText() else closeText()
                },
                title = {
                    Text(
                        stringResource(
                            when {
                                isBox && editingSelected -> R.string.ep2_annot_textbox_edit
                                isBox -> R.string.ep2_annot_textbox_title
                                editingSelected -> R.string.annotate_note_edit
                                else -> R.string.annotate_note_title
                            }
                        )
                    )
                },
                text = {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.takeWhole(2000) },
                        placeholder = { Text(stringResource(if (isBox) R.string.ep2_annot_textbox_placeholder else R.string.annotate_note_placeholder)) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("annotate_note_field")
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = noteText.isNotBlank(),
                        onClick = finishText
                    ) { Text(stringResource(R.string.common_done)) }
                },
                dismissButton = { TextButton(onClick = closeText) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
        if (showExisting) ExistingSheet(
        state = state,
        onPick = { viewModel.selectExisting(it); showExisting = false },
        onDismiss = { showExisting = false }
    )
        LeaveQuestion(guard)
    }
}

private fun toolIcon(tool: AnnotateTool): ImageVector = when (tool) {
    AnnotateTool.SELECT -> Icons.Default.PanTool
    AnnotateTool.HIGHLIGHT -> Icons.Default.BorderColor
    AnnotateTool.UNDERLINE -> Icons.Default.FormatUnderlined
    AnnotateTool.STRIKEOUT -> Icons.Default.FormatStrikethrough
    AnnotateTool.PEN -> Icons.Default.Gesture
    AnnotateTool.ERASER -> EraserIcon
    AnnotateTool.RECTANGLE -> Icons.Default.CropSquare
    AnnotateTool.ELLIPSE -> Icons.Default.RadioButtonUnchecked
    AnnotateTool.LINE -> Icons.Default.HorizontalRule
    AnnotateTool.ARROW -> Icons.Default.NorthEast
    AnnotateTool.TEXTBOX -> Icons.Default.TextFields
    AnnotateTool.NOTE -> @Suppress("DEPRECATION") Icons.Default.StickyNote2
}

/** An eraser: the material icon set has none. A tilted block with its lower end worn flat. */
internal val EraserIcon: ImageVector by lazy {
    ImageVector.Builder("Eraser", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(
            "M16.24,3.56l4.95,4.94c0.78,0.79 0.78,2.05 0,2.84L12,20.53c-1.56,1.56 -4.1,1.56 -5.66,0L2.81,17c-0.78,-0.79 -0.78,-2.05 0,-2.84l10.6,-10.6c0.79,-0.78 2.05,-0.78 2.83,0z" +
                "M4.22,15.58l3.54,3.53c0.78,0.79 2.04,0.79 2.83,0l3.53,-3.53l-4.95,-4.95l-4.95,4.95z"
        ).toNodes(),
        fill = SolidColor(Color.Black),
        pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
    ).build()
}

private fun toolLabel(tool: AnnotateTool): Int = when (tool) {
    AnnotateTool.SELECT -> R.string.annotate_tool_select
    AnnotateTool.HIGHLIGHT -> R.string.annotate_tool_highlight
    AnnotateTool.UNDERLINE -> R.string.annotate_tool_underline
    AnnotateTool.STRIKEOUT -> R.string.annotate_tool_strikeout
    AnnotateTool.PEN -> R.string.annotate_tool_pen
    AnnotateTool.ERASER -> R.string.ep2_annot_tool_eraser
    AnnotateTool.RECTANGLE -> R.string.annotate_tool_rectangle
    AnnotateTool.ELLIPSE -> R.string.ep2_annot_tool_ellipse
    AnnotateTool.LINE -> R.string.ep2_annot_tool_line
    AnnotateTool.ARROW -> R.string.annotate_tool_arrow
    AnnotateTool.TEXTBOX -> R.string.ep2_annot_tool_textbox
    AnnotateTool.NOTE -> R.string.annotate_tool_note
}

private val COLOUR_LABELS = listOf(
    R.string.annotate_colour_yellow, R.string.annotate_colour_green, R.string.annotate_colour_blue,
    R.string.annotate_colour_pink, R.string.annotate_colour_red, R.string.annotate_colour_black
)
private val WIDTH_LABELS = listOf(R.string.annotate_width_thin, R.string.annotate_width_medium, R.string.annotate_width_thick)
private val FONT_LABELS = listOf(R.string.ep2_annot_text_small, R.string.ep2_annot_text_medium, R.string.ep2_annot_text_large)

/** The kinds whose line width the user may choose; a text box has a text size instead. */
private fun hasWidth(kind: Kind) = kind == Kind.INK || kind == Kind.RECTANGLE || kind == Kind.ELLIPSE || kind == Kind.LINE || kind == Kind.ARROW

/**
 * The tools, one button each, scrolling sideways on a narrow screen. A label may take two lines and its tile grows in
 * width (68 to 112 dp) to fit, so nothing is cut off at 360 dp, at large text or in Tamil (E12).
 */
@Composable
private fun ToolRow(chosen: AnnotateTool, onChoose: (AnnotateTool) -> Unit) {
    Row(
        Modifier.fillMaxWidth().wrapContentHeight().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp).testTag("annotate_tools"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnnotateTool.entries.forEach { tool ->
            val selected = tool == chosen
            val label = stringResource(toolLabel(tool))
            Column(
                (if (tool == AnnotateTool.SELECT) Modifier.coachTarget("annotate-select") else Modifier)
                    .widthIn(min = 68.dp, max = 112.dp)
                    .heightIn(min = 60.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onChoose(tool) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .semantics { this.selected = selected; contentDescription = label }
                    .testTag("annotate_tool_${tool.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(toolIcon(tool), contentDescription = null, modifier = Modifier.size(22.dp))
                // Half again as large at most: at 200 % "Underline" is wider than the widest tile and broke in two.
                Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp).cappedFontScale(1.5f), maxLines = 2, textAlign = TextAlign.Center, softWrap = true)
            }
        }
    }
}

/** E25: the file's own annotations (type, colour, a text snippet, page); tapping one selects it on its page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExistingSheet(state: AnnotateUiState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.annotate_existing_explain),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyColumn(Modifier.testTag("annotate_existing_list")) {
            itemsIndexed(state.existing) { index, item ->
                val a = item.annotation
                val type = stringResource(kindLabel(a.kind))
                val page = stringResource(R.string.annotate_existing_page, a.page + 1)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable(enabled = item.editable) { onPick(index) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("annotate_existing_$index"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Color(a.colour)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type, style = MaterialTheme.typography.bodyLarge)
                        if (a.text.isNotBlank()) Text(a.text.trim().takeWhole(80), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(page, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun kindLabel(kind: Kind): Int = when (kind) {
    Kind.HIGHLIGHT -> R.string.annotate_tool_highlight
    Kind.UNDERLINE -> R.string.annotate_tool_underline
    Kind.STRIKEOUT -> R.string.annotate_tool_strikeout
    Kind.INK -> R.string.annotate_tool_pen
    Kind.RECTANGLE -> R.string.annotate_tool_rectangle
    Kind.ELLIPSE -> R.string.ep2_annot_tool_ellipse
    Kind.LINE -> R.string.ep2_annot_tool_line
    Kind.ARROW -> R.string.annotate_tool_arrow
    Kind.TEXTBOX -> R.string.ep2_annot_tool_textbox
    Kind.NOTE -> R.string.annotate_tool_note
}

/** What the chosen tool does with a drag or a tap, in one sentence. With "stylus only" on, that is what matters for every tool that draws. */
internal fun annotateHint(tool: AnnotateTool, stylusOnly: Boolean): Int = when {
    tool == AnnotateTool.SELECT -> R.string.ep2_annot_hint_select
    tool == AnnotateTool.NOTE -> R.string.annotate_hint_note
    stylusOnly -> R.string.ep2_annot_hint_stylus
    tool == AnnotateTool.HIGHLIGHT || tool == AnnotateTool.UNDERLINE || tool == AnnotateTool.STRIKEOUT -> R.string.annotate_hint_markup
    tool == AnnotateTool.ERASER -> R.string.ep2_annot_hint_erase
    tool == AnnotateTool.TEXTBOX -> R.string.ep2_annot_hint_textbox
    else -> R.string.annotate_hint_draw
}

/** The hint while [mark] is selected: one on words is stretched by its ends, a note only moves, the rest do both. */
internal fun selectedHint(mark: PageAnnotation, words: List<PdfAnnotateTools.WordBox>): Int = when {
    TextMarks.onWords(mark, words) -> R.string.annotate_hint_selected_words
    TextMarks.canScale(mark, words) -> R.string.annotate_hint_selected
    else -> R.string.annotate_hint_selected_move
}

/** What a colour is called: its name, or "Custom colour" and its number for one the user made. */
@Composable
internal fun annotateColourName(colour: Int): String =
    ANNOTATE_COLOURS.indexOf(colour).takeIf { it >= 0 }?.let { stringResource(COLOUR_LABELS[it]) }
        ?: (stringResource(R.string.doc_ink_custom) + " #%06X".format(colour and 0xFFFFFF))

/** Which choices the options line shows in place of its buttons and the hint. */
private enum class MarkChoices { WIDTH, SIZE }

/** From this width the options line has all its choices open beside the hint. */
private val WIDE_OPTIONS = 600.dp

/**
 * One line for the options and the [hint], so the page keeps the rest (a selected mark's Delete, Colour, Duplicate and
 * Edit text are in its own small bar, [MarkBar]): a button with the colour in use and one with the line width (or a text box's text size),
 * for what is selected or, with nothing selected, for the tool; then the hint. The colours open as a small menu under their
 * button; the other choices take the line's place until one is picked. 48 dp tall; a hint that is long in large text may make it taller, never cut.
 */
@Composable
internal fun OptionsRow(
    state: AnnotateUiState,
    onColour: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onFontSize: (Float) -> Unit = {},
    hint: String = ""
) {
    val chosen = state.selectedAnnotation
    val shownColour = chosen?.colour ?: state.colour
    val widthKind = chosen?.kind ?: when (state.tool) {
        AnnotateTool.PEN -> Kind.INK
        AnnotateTool.RECTANGLE -> Kind.RECTANGLE
        AnnotateTool.ELLIPSE -> Kind.ELLIPSE
        AnnotateTool.LINE -> Kind.LINE
        AnnotateTool.ARROW -> Kind.ARROW
        AnnotateTool.TEXTBOX -> Kind.TEXTBOX
        else -> null
    }
    val shownWidth = chosen?.width ?: state.width
    val shownSize = chosen?.fontSize?.takeIf { it > 0f } ?: state.fontSize
    val hasWidths = widthKind != null && hasWidth(widthKind)
    val hasSizes = widthKind == Kind.TEXTBOX
    // Select and the eraser use no colour of their own.
    val hasColour = chosen != null || (state.tool != AnnotateTool.SELECT && state.tool != AnnotateTool.ERASER)
    var choices by remember(state.tool, chosen == null) { mutableStateOf<MarkChoices?>(null) }
    val colours: @Composable () -> Unit = {
        ColourChoices(OwnColours.kindFor(chosen?.kind ?: state.tool.kind()), shownColour) { choices = null; onColour(it) }
    }
    val widths: @Composable () -> Unit = {
        ANNOTATE_WIDTHS.forEachIndexed { i, w ->
            Choice(abs(shownWidth - w) < 0.01f, stringResource(WIDTH_LABELS[i]), onClick = { choices = null; onWidth(w) }) { WidthBar(i) }
        }
    }
    val sizes: @Composable () -> Unit = {
        ANNOTATE_FONT_SIZES.forEachIndexed { i, size ->
            Choice(abs(shownSize - size) < 0.01f, stringResource(FONT_LABELS[i]), onClick = { choices = null; onFontSize(size) }) { SizeLetter(i) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("annotate_options")) {
        val wide = maxWidth >= WIDE_OPTIONS
        val open = choices
        if (open != null && !wide) {
            Row(Modifier.fillMaxWidth().requiredHeight(48.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { choices = null }, modifier = Modifier.requiredSize(48.dp).testTag("annotate_choices_back")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.doc_fmt_other_buttons))
                }
                when (open) {
                    MarkChoices.WIDTH -> widths()
                    MarkChoices.SIZE -> sizes()
                }
            }
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (wide) {
                if (hasColour) colours()
                if (hasWidths) widths() else if (hasSizes) sizes()
            } else {
                if (hasColour) {
                    val name = annotateColourName(shownColour)
                    var colourMenu by remember(state.tool, chosen == null) { mutableStateOf(false) }
                    Box {
                        ChoicesButton(stringResource(R.string.annotate_colour_now, name), "annotate_colour_button", { colourMenu = true }) { ColourDot(shownColour, chosen = false) }
                        ColourMenu(colourMenu, OwnColours.kindFor(chosen?.kind ?: state.tool.kind()), shownColour, onDismiss = { colourMenu = false }, onColour = onColour)
                    }
                }
                if (hasWidths) {
                    val i = ANNOTATE_WIDTHS.indices.minBy { abs(ANNOTATE_WIDTHS[it] - shownWidth) }
                    ChoicesButton(stringResource(R.string.annotate_width_now, stringResource(WIDTH_LABELS[i])), "annotate_width_button", { choices = MarkChoices.WIDTH }) { WidthBar(i) }
                } else if (hasSizes) {
                    val i = ANNOTATE_FONT_SIZES.indices.minBy { abs(ANNOTATE_FONT_SIZES[it] - shownSize) }
                    ChoicesButton(stringResource(R.string.annotate_size_now, stringResource(FONT_LABELS[i])), "annotate_size_button", { choices = MarkChoices.SIZE }) { SizeLetter(i) }
                }
            }
            if (hint.isNotEmpty()) OptionsHint(hint, Modifier.weight(1f))
        }
    }
}

/** The hint beside the options: its text gives up some of a large font size before it takes more than three lines. */
@Composable
private fun OptionsHint(hint: String, modifier: Modifier) {
    val base = MaterialTheme.typography.bodySmall
    val styles = listOf(base, base.cappedFontScale(1.5f), base.cappedFontScale(1.25f), base.cappedFontScale(1f))
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.padding(start = 8.dp, end = 12.dp)) {
        val room = constraints.maxWidth
        val style = remember(hint, styles, room) { styles.firstOrNull { measurer.fits(hint, it, room, lines = 3) } ?: styles.last() }
        Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("annotate_hint"))
    }
}

/** One of several choices: a 48 dp radio button. */
@Composable
internal fun Choice(on: Boolean, label: String, shape: Shape = RoundedCornerShape(10.dp), fill: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.requiredSize(48.dp).clip(shape)
            .background(if (on && fill) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on; contentDescription = label },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** The choice in use with an arrow; a tap opens the others in the line's place. */
@Composable
private fun ChoicesButton(label: String, tag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier.requiredSize(48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        content()
        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.requiredSize(16.dp))
    }
}

@Composable
internal fun ColourDot(colour: Int, chosen: Boolean) {
    Box(
        Modifier.requiredSize(if (chosen) 30.dp else 24.dp).clip(CircleShape).background(Color(colour))
            .border(if (chosen) 3.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
    )
}

@Composable
private fun WidthBar(index: Int) =
    Box(Modifier.requiredSize(width = 22.dp, height = (2 + index * 3).dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface))

/** A fixed size, not scaled with the system font: the letter shows which size it picks. */
@Composable
private fun SizeLetter(index: Int) =
    Text("A", fontSize = with(LocalDensity.current) { (12 + index * 4).dp.toSp() }, fontWeight = FontWeight.SemiBold, maxLines = 1)

/** Wrapped text of text boxes, kept between frames: laying text out is not free and the boxes do not change per frame. */
private class TextLayouts {
    private val cache = HashMap<Triple<String, Float, Int>, PdfAnnotateTools.TextLayout>()

    fun of(a: PageAnnotation, pageWidthPt: Float): PdfAnnotateTools.TextLayout {
        val width = (a.points[2] - a.points[0]) * pageWidthPt
        val key = Triple(a.text, PdfAnnotateTools.fontSizeOf(a), width.toInt())
        if (cache.size > 64) cache.clear()
        return cache.getOrPut(key) { PdfAnnotateTools.layoutText(a.text, PdfAnnotateTools.fontSizeOf(a), width) }
    }
}

/** The page with its annotations, taking the drawing, erasing, moving, tapping, swiping and pinching. */
@Composable
private fun AnnotatePage(
    bitmap: Bitmap?,
    pageSize: Pair<Float, Float>,
    page: Int,
    state: AnnotateUiState,
    onAdd: (PageAnnotation) -> Unit,
    onNoWords: () -> Unit,
    actions: MarkActions,
    onTap: (Float, Float, AnnotateTool) -> Unit,
    onErase: (List<Float>) -> Unit,
    inkTouched: (List<Float>) -> List<PageAnnotation>,
    onReplace: (PageAnnotation) -> Unit,
    onTextBox: (List<Float>) -> Unit,
    onSwipe: (Int) -> Unit,
    onZoomedIn: (Boolean) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val areaW = with(density) { maxWidth.toPx() }
        val areaH = with(density) { maxHeight.toPx() }
        val aspect = (pageSize.first / pageSize.second).takeIf { it.isFinite() && it > 0f } ?: 0.707f
        val fitW = minOf(areaW, areaH * aspect)
        val fitH = fitW / aspect
        var zoom by remember(page) { mutableFloatStateOf(1f) }
        var pan by remember(page) { mutableStateOf(Offset.Zero) }
        ZoomedInEffect(page, { zoom }, onZoomedIn)
        val draft = remember(page) { mutableStateListOf<Float>() }
        // The pen stroke smoothed as it grows, so a long stroke costs no more per frame than a short one (m8).
        val live = remember(page, pageSize) { InkSmoothing.Live(pageSize.first, pageSize.second) }
        // The tool the gesture under way acts as (a finger acts as Select when only the stylus draws), and the
        // selected annotation as it would be if the finger were lifted now.
        var drawTool by remember(page) { mutableStateOf(state.tool) }
        var dragPreview by remember(page) { mutableStateOf<PageAnnotation?>(null) }
        // What the eraser is crossing, shown fading until the finger lifts.
        // Appended to, not copied, on each move (m-e); only the newest part is tested against the strokes.
        val eraseTrail = remember(page) { mutableStateListOf<Float>() }
        var fading by remember(page) { mutableStateOf<List<PageAnnotation>>(emptyList()) }
        val layouts = remember { TextLayouts() }
        val inks = remember { StrokeShapes() }
        val tool = state.tool
        val words = state.words[page].orEmpty()
        // Read when a drag ends rather than restarting the gesture: the words of a page arrive a moment after it is
        // shown, and a stroke already under the finger must not be dropped when they do.
        val latestWords by rememberUpdatedState(words)
        val swipeDistance = with(density) { 72.dp.toPx() }
        val grabReach = with(density) { 28.dp.toPx() }
        val bodyReach = with(density) { 10.dp.toPx() }
        val endReach = with(density) { 20.dp.toPx() }
        val pinchReach = with(density) { 24.dp.toPx() }
        val selection = state.selectedAnnotation?.takeIf { it.page == page }
        // A finger is on the page: the selected mark's bar stays out of the way until it lifts.
        var touching by remember(page) { mutableStateOf(false) }

        fun origin() = Offset((areaW - fitW * zoom) / 2f + pan.x, (areaH - fitH * zoom) / 2f + pan.y)
        fun norm(p: Offset): Offset { val o = origin(); return Offset((p.x - o.x) / (fitW * zoom), (p.y - o.y) / (fitH * zoom)) }
        fun clampPan() {
            val maxX = (fitW * zoom - fitW).coerceAtLeast(0f) / 2f
            val maxY = (fitH * zoom - fitH).coerceAtLeast(0f) / 2f
            pan = Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
        }

        Canvas(
            Modifier
                .fillMaxSize()
                .testTag("annotate_page")
                .pointerInput(page, tool, state.colour, state.width, state.fontSize, state.stylusOnly, selection, areaW, areaH, fitW, fitH) {
                    touching = false
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val acting = annotateEffectiveTool(tool, down.type, state.stylusOnly)
                        drawTool = acting
                        val erasing = acting == AnnotateTool.ERASER
                        val start = down.position
                        // Whatever the tool, a handle or the body of the selected mark is grabbed, so a drag resizes or
                        // moves it; a drag that begins elsewhere draws, pans or turns the page as before.
                        var grabbed = -1
                        var moving = false
                        if (!erasing && selection != null) {
                            val o = origin()
                            val handles = TextMarks.handles(selection, latestWords)
                            val onWords = TextMarks.onWords(selection, latestWords)
                            // The ends of a mark on words take less room: the next line may begin right beside them.
                            var best = if (onWords) endReach else grabReach
                            for (k in 0 until handles.size / 2) {
                                val d = (Offset(o.x + handles[k * 2] * fitW * zoom, o.y + handles[k * 2 + 1] * fitH * zoom) - start).getDistance()
                                if (d <= best) { best = d; grabbed = k }
                            }
                            if (grabbed < 0 && !onWords) {
                                val b = PdfAnnotateTools.bounds(selection)
                                moving = start.x in o.x + b[0] * fitW * zoom - bodyReach..o.x + b[2] * fitW * zoom + bodyReach &&
                                    start.y in o.y + b[1] * fitH * zoom - bodyReach..o.y + b[3] * fitH * zoom + bodyReach
                            }
                        }
                        val holding = grabbed >= 0 || moving
                        val drawing = !holding && !erasing && acting != AnnotateTool.SELECT && acting != AnnotateTool.NOTE
                        // Two fingers: on the selected mark they resize it, elsewhere they zoom the page. Settled as they land.
                        var scaling = false
                        var scale = 1f
                        var shift = Offset.Zero
                        touching = true
                        var last = start
                        var pinched = false
                        var moved = false
                        draft.clear(); live.reset()
                        eraseTrail.clear(); fading = emptyList()
                        fun sample(n: Offset) {
                            draft += n.x; draft += n.y
                            if (acting == AnnotateTool.PEN) live.add(n.x.coerceIn(0f, 1f), n.y.coerceIn(0f, 1f))
                        }
                        val startNorm = norm(start)
                        // Samples before the finger passes the touch slop: kept for the start of the stroke, shown once it moves.
                        val beforeSlop = ArrayList<Offset>()
                        beforeSlop += startNorm
                        while (true) {
                            val event = awaitPointerEvent()
                            // With stylus-only on, a palm resting on the screen while the pen draws neither pinches nor
                            // takes over the stroke (m-b).
                            val pressed = annotateCountedPointers(state.stylusOnly, down.type, event.changes.filter { it.pressed }) { it.type }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (!pinched && !erasing && selection != null && TextMarks.canScale(selection, latestWords)) {
                                    val o = origin()
                                    val b = PdfAnnotateTools.bounds(selection)
                                    val mark = Rect(o.x + b[0] * fitW * zoom, o.y + b[1] * fitH * zoom, o.x + b[2] * fitW * zoom, o.y + b[3] * fitH * zoom)
                                    scaling = mark.inflate(pinchReach).contains(pressed.fold(Offset.Zero) { sum, it -> sum + it.position } / pressed.size.toFloat())
                                }
                                pinched = true
                                if (scaling && selection != null) {
                                    scale *= event.calculateZoom()
                                    shift += event.calculatePan()
                                    draft.clear(); live.reset()
                                    dragPreview = TextMarks.scale(selection, scale, shift.x / (fitW * zoom), shift.y / (fitH * zoom))
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                draft.clear(); live.reset(); dragPreview = null; eraseTrail.clear(); fading = emptyList()
                                // About the fingers (B10): the point of the page under the pinch stays under it.
                                val centroid = event.calculateCentroid()
                                val newZoom = (zoom * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                                pan = annotatePanAfterZoom(centroid, norm(centroid), newZoom, areaW, areaH, fitW, fitH) + event.calculatePan()
                                zoom = newZoom
                                clampPan()
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (pinched) continue
                            val change = pressed.first()
                            // Android batches the samples between two frames into one event: take them all (W1-C).
                            val samples = if (drawing || erasing) change.historical.map { it.position } + change.position else listOf(change.position)
                            if (!moved && (change.position - start).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                if (drawing) beforeSlop.forEach(::sample)
                                if (erasing) { eraseTrail.clear(); beforeSlop.forEach { eraseTrail += it.x; eraseTrail += it.y } }
                                beforeSlop.clear()
                            }
                            if (moved) {
                                when {
                                    holding && selection != null -> {
                                        val n = norm(change.position)
                                        dragPreview = if (grabbed >= 0) TextMarks.drag(selection, grabbed, n.x, n.y, latestWords)
                                        else PdfAnnotateTools.translate(selection, n.x - startNorm.x, n.y - startNorm.y)
                                    }
                                    drawing -> samples.forEach { sample(norm(it)) }
                                    erasing -> {
                                        val from = eraseTrail.size
                                        samples.forEach { val n = norm(it); eraseTrail += n.x; eraseTrail += n.y }
                                        fading = annotateEraseStep(fading, eraseTrail, from, inkTouched)
                                    }
                                    zoom > 1f -> { pan += change.position - last; clampPan() }
                                }
                                change.consume()
                            } else if (drawing) {
                                samples.forEach { beforeSlop += norm(it) }
                            } else if (erasing) {
                                samples.forEach { beforeSlop += norm(it) }
                            }
                            last = change.position
                        }
                        val path = draft.toList()
                        val trail = eraseTrail.toList()
                        val preview = dragPreview
                        draft.clear(); live.reset()
                        dragPreview = null; eraseTrail.clear(); fading = emptyList()
                        touching = false
                        if (scaling) { if (preview != null) onReplace(preview); return@awaitEachGesture }
                        if (pinched) return@awaitEachGesture
                        if (!moved) {
                            if (startNorm.x in 0f..1f && startNorm.y in 0f..1f) onTap(startNorm.x, startNorm.y, acting)
                            return@awaitEachGesture
                        }
                        when {
                            holding -> preview?.let(onReplace)
                            erasing -> if (trail.size >= 2) onErase(trail)
                            acting == AnnotateTool.SELECT || acting == AnnotateTool.NOTE -> {
                                val dx = last.x - start.x
                                if (zoom <= 1f && abs(dx) > swipeDistance && abs(dx) > abs(last.y - start.y)) onSwipe(if (dx < 0) 1 else -1)
                            }
                            acting == AnnotateTool.TEXTBOX ->
                                dragToAnnotation(acting, page, state.colour, 0f, path, latestWords, pageSize, state.fontSize)?.let { onTextBox(it.points) }
                            else -> {
                                val made = dragToAnnotation(acting, page, state.colour, state.width, path, latestWords, pageSize)
                                if (made != null) onAdd(made)
                                else if (acting.kind()?.let(TextMarks::isTextMark) == true && TextMarks.isTextPage(latestWords)) onNoWords()
                            }
                        }
                    }
                }
        ) {
            val o = origin()
            val w = fitW * zoom
            val h = fitH * zoom
            val ptToPx = w / pageSize.first
            drawRect(Color.White, o, Size(w, h))
            if (bitmap != null) {
                drawImage(bitmap.asImageBitmap(), dstOffset = IntOffset(o.x.toInt(), o.y.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
            }
            drawRect(Color(0x33000000), o, Size(w, h), style = Stroke(1f))
            // Annotations the file already has: the page picture shows those with an appearance; the rest are drawn here,
            // and so is the one selected, which is painted out of the picture while it is moved.
            val shownExisting = state.existing.getOrNull(state.selectedExisting)?.annotation
            state.untouchedExisting(page).forEach {
                if (it.annotation == shownExisting) return@forEach
                if (!it.hasAppearance) drawAnnotation(it.annotation, o, w, h, ptToPx, pageSize, layouts, inks, 1f)
            }
            state.annotations.forEachIndexed { i, a ->
                if (a.page != page || a.removed) return@forEachIndexed
                // The selected one is drawn where the finger has taken it.
                if (i == state.selected && dragPreview != null) return@forEachIndexed
                drawAnnotation(a, o, w, h, ptToPx, pageSize, layouts, inks, if (a in fading) 0.25f else 1f)
            }
            state.untouchedExisting(page).forEach {
                if (it.annotation in fading) drawAnnotation(it.annotation, o, w, h, ptToPx, pageSize, layouts, inks, 0.25f)
            }
            if (shownExisting != null && shownExisting.page == page && dragPreview == null) drawAnnotation(shownExisting, o, w, h, ptToPx, pageSize, layouts, inks, 1f)
            val shown = dragPreview ?: selection
            if (shown != null && (selection != null)) {
                if (dragPreview != null) drawAnnotation(dragPreview!!, o, w, h, ptToPx, pageSize, layouts, null, 1f)
                val b = PdfAnnotateTools.bounds(shown)
                val pad = 4.dp.toPx()
                drawRect(
                    Color(0xFF1E88E5),
                    Offset(o.x + b[0] * w - pad, o.y + b[1] * h - pad),
                    Size((b[2] - b[0]) * w + 2 * pad, (b[3] - b[1]) * h + 2 * pad),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())))
                )
                // Handles: the ends of a line, the corners of anything else that can be stretched.
                val handles = TextMarks.handles(shown, words)
                for (k in 0 until handles.size / 2) {
                    val c = Offset(o.x + handles[k * 2] * w, o.y + handles[k * 2 + 1] * h)
                    drawCircle(Color.White, 7.dp.toPx(), c)
                    drawCircle(Color(0xFF1E88E5), 7.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                }
            }
            // The stroke or drag being drawn, as it will be saved (the pen: as smoothed so far).
            if (draft.size >= 4 && drawTool != AnnotateTool.SELECT && drawTool != AnnotateTool.NOTE && drawTool != AnnotateTool.ERASER) {
                if (drawTool == AnnotateTool.PEN) {
                    // The live buffer itself, not a copy of it (m-e): only its tail changed since the last frame.
                    val count = live.previewPoints()
                    val pv = live.points
                    if (count >= 4) {
                        val path = Path()
                        for (i in 0 until count / 2) {
                            val x = o.x + pv[i * 2].coerceIn(0f, 1f) * w
                            val y = o.y + pv[i * 2 + 1].coerceIn(0f, 1f) * h
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Color(state.colour), style = Stroke((state.width * ptToPx).coerceAtLeast(1.5f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                } else {
                    dragToAnnotation(drawTool, page, state.colour, state.width, draft.toList(), words, pageSize, state.fontSize)?.let { drawAnnotation(it, o, w, h, ptToPx, pageSize, layouts, null, 1f) }
                }
            }
            // The eraser's path.
            if (eraseTrail.size >= 4) {
                val trail = Path()
                for (i in 0 until eraseTrail.size / 2) {
                    val x = o.x + eraseTrail[i * 2] * w
                    val y = o.y + eraseTrail[i * 2 + 1] * h
                    if (i == 0) trail.moveTo(x, y) else trail.lineTo(x, y)
                }
                drawPath(trail, Color(0x66888888), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (selection != null && !touching) {
            val onWords = TextMarks.onWords(selection, words)
            val o = origin()
            val b = PdfAnnotateTools.bounds(selection)
            val mark = Rect(o.x + b[0] * fitW * zoom, o.y + b[1] * fitH * zoom, o.x + b[2] * fitW * zoom, o.y + b[3] * fitH * zoom)
            val button = with(density) { MARK_BAR_BUTTON.dp.toPx() }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                MarkBar(selection, onWords, actions, markBarPlace(mark, button * markBarButtons(selection, onWords), button, with(density) { 16.dp.toPx() }, areaW, areaH))
            }
        }
    }
}

/**
 * One annotation as the saved file shows it, on the page drawn at [o] and [w] x [h] pixels; [alpha] fades it. The shape of a pen
 * stroke is kept in [inks]; null for one that is another with every frame, as it is being drawn or moved.
 */
private fun DrawScope.drawAnnotation(
    a: PageAnnotation, o: Offset, w: Float, h: Float, ptToPx: Float, pageSize: Pair<Float, Float>, layouts: TextLayouts, inks: StrokeShapes?, alpha: Float
) {
    val colour = Color(a.colour).copy(alpha = alpha)
    val p = a.points
    fun at(i: Int) = Offset(o.x + p[i] * w, o.y + p[i + 1] * h)
    val stroke = (a.width * ptToPx).coerceAtLeast(1.5f)
    when (a.kind) {
        Kind.HIGHLIGHT -> for (i in 0 until p.size / 4) {
            drawRect(colour.copy(alpha = PdfAnnotateTools.HIGHLIGHT_OPACITY * alpha), at(i * 4), Size((p[i * 4 + 2] - p[i * 4]) * w, (p[i * 4 + 3] - p[i * 4 + 1]) * h), blendMode = BlendMode.Multiply)
        }
        Kind.UNDERLINE, Kind.STRIKEOUT -> for (i in 0 until p.size / 4) {
            val top = p[i * 4 + 1]
            val bottom = p[i * 4 + 3]
            val y = if (a.kind == Kind.UNDERLINE) bottom - (bottom - top) * 0.07f else (top + bottom) / 2f
            drawLine(colour, Offset(o.x + p[i * 4] * w, o.y + y * h), Offset(o.x + p[i * 4 + 2] * w, o.y + y * h), ((bottom - top) * h * 0.07f).coerceAtLeast(1.5f))
        }
        Kind.INK -> {
            // Put together in points and scaled as it is drawn, so zooming and moving the page keep the shape too.
            val (widthPt, heightPt) = pageSize
            fun Path.trace() {
                for (i in 0 until p.size / 2) { val x = p[i * 2] * widthPt; val y = p[i * 2 + 1] * heightPt; if (i == 0) moveTo(x, y) else lineTo(x, y) }
            }
            val path = inks?.of(p, widthPt, heightPt) { trace() } ?: Path().apply { trace() }
            withTransform({ translate(o.x, o.y); scale(w / widthPt, h / heightPt, Offset.Zero) }) {
                drawPath(path, colour, style = Stroke(stroke / ptToPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Kind.RECTANGLE -> if (p.size >= 4) {
            drawRect(colour, at(0), Size((p[2] - p[0]) * w, (p[3] - p[1]) * h), style = Stroke(stroke))
        }
        Kind.ELLIPSE -> if (p.size >= 4) {
            drawOval(colour, at(0), Size((p[2] - p[0]) * w, (p[3] - p[1]) * h), style = Stroke(stroke))
        }
        Kind.LINE -> if (p.size >= 4) {
            drawLine(colour, at(0), at(2), stroke, StrokeCap.Round)
        }
        Kind.ARROW -> if (p.size >= 4) {
            val s = at(0)
            val e = at(2)
            drawLine(colour, s, e, stroke, StrokeCap.Round)
            val angle = atan2(e.y - s.y, e.x - s.x)
            val head = (a.width * 4f + 4f) * ptToPx
            for (side in listOf(-0.5f, 0.5f)) {
                val back = angle + Math.PI.toFloat() + side
                drawLine(colour, e, Offset(e.x + head * cos(back), e.y + head * sin(back)), stroke, StrokeCap.Round)
            }
        }
        Kind.TEXTBOX -> if (p.size >= 4) {
            val size = Size((p[2] - p[0]) * w, (p[3] - p[1]) * h)
            if (a.text.isBlank()) {
                // A box not yet typed in: its outline, so a drag shows where it will be.
                drawRect(Color(0xFF1E88E5), at(0), size, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
            } else {
                val layout = layouts.of(a, pageSize.first)
                val left = at(0)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = colour.toArgb()
                    textSize = layout.fontSize * ptToPx
                }
                drawIntoCanvas { canvas ->
                    layout.lines.forEachIndexed { i, line ->
                        val baseline = left.y + (layout.padding + layout.fontSize * 0.8f + i * layout.lineHeight) * ptToPx
                        canvas.nativeCanvas.drawText(line, left.x + layout.padding * ptToPx, baseline, paint)
                    }
                }
            }
        }
        Kind.NOTE -> if (p.size >= 2) {
            val c = at(0)
            val half = maxOf(PdfAnnotateTools.NOTE_SIZE_PT * ptToPx, 22.dp.toPx()) / 2f
            drawRoundRect(colour, Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(half * 0.25f))
            drawRoundRect(Color.Black.copy(alpha = 0.4f * alpha), Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(half * 0.25f), style = Stroke(1.dp.toPx()))
            val ink = if (a.colour == ANNOTATE_COLOURS.last()) Color.White else Color.Black.copy(alpha = 0.6f)
            for (k in 0 until 3) {
                val y = c.y - half * 0.45f + k * half * 0.45f
                drawLine(ink, Offset(c.x - half * 0.55f, y), Offset(c.x + half * (if (k == 2) 0.15f else 0.55f), y), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/**
 * The pan that keeps the page point [underFingers] (normalised, 0..1 across the page) at [centroid] once the page is
 * shown at [zoom] (B10): the page is laid out centred in the [areaW] x [areaH] view at [fitW] x [fitH] times the zoom.
 */
internal fun annotatePanAfterZoom(
    centroid: Offset, underFingers: Offset, zoom: Float, areaW: Float, areaH: Float, fitW: Float, fitH: Float
): Offset = Offset(
    centroid.x - underFingers.x * fitW * zoom - (areaW - fitW * zoom) / 2f,
    centroid.y - underFingers.y * fitH * zoom - (areaH - fitH * zoom) / 2f
)

