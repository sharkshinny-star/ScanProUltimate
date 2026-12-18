package com.example.scanpro.feature.tools.edit

import com.example.scanpro.feature.tools.pages.actions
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.scanpro.R
import com.example.scanpro.imaging.InkSmoothing
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.core.ui.rememberPdfPreviewSession
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import androidx.compose.ui.unit.IntOffset

/** Draws page [page] [width] pixels wide; null when it cannot be drawn. The editor's page pictures come from here. */
internal fun interface AnnotatePageImages {
    suspend fun render(page: Int, width: Int): Bitmap?
}

/** The annotation kind a drawing tool makes; null for Select. */
internal fun AnnotateTool.kind(): Kind? = when (this) {
    AnnotateTool.SELECT -> null
    AnnotateTool.HIGHLIGHT -> Kind.HIGHLIGHT
    AnnotateTool.UNDERLINE -> Kind.UNDERLINE
    AnnotateTool.STRIKEOUT -> Kind.STRIKEOUT
    AnnotateTool.PEN -> Kind.INK
    AnnotateTool.RECTANGLE -> Kind.RECTANGLE
    AnnotateTool.ARROW -> Kind.ARROW
    AnnotateTool.NOTE -> Kind.NOTE
}

/**
 * A finished drag with [tool] on [page] as an annotation; null for a slip of the finger. [path] holds x, y pairs,
 * normalised to the page as shown. Highlight, underline and strike-through snap to the [words] the drag runs over,
 * line by line; on a page without text (or away from it) they mark the dragged rectangle.
 */
internal fun dragToAnnotation(
    tool: AnnotateTool,
    page: Int,
    colour: Int,
    width: Float,
    path: List<Float>,
    words: List<PdfAnnotateTools.WordBox>,
    pageSizePt: Pair<Float, Float> = 612f to 792f
): PageAnnotation? {
    if (path.size < 4) return null
    val clamped = path.map { it.coerceIn(0f, 1f) }
    val sx = clamped[0]; val sy = clamped[1]
    val ex = clamped[clamped.size - 2]; val ey = clamped[clamped.size - 1]
    val kind = tool.kind() ?: return null
    return when (kind) {
        Kind.HIGHLIGHT, Kind.UNDERLINE, Kind.STRIKEOUT -> {
            val snapped = PdfAnnotateTools.snapToWords(words, sx, sy, ex, ey)
            if (snapped != null) {
                PageAnnotation(page, kind, colour, width, snapped.first, snapped.second)
            } else {
                if (abs(ex - sx) < MIN_SHARE && abs(ey - sy) < MIN_SHARE) return null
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
        Kind.RECTANGLE -> {
            if (abs(ex - sx) < MIN_SHARE || abs(ey - sy) < MIN_SHARE) null
            else PageAnnotation(page, kind, colour, width, listOf(minOf(sx, ex), minOf(sy, ey), maxOf(sx, ex), maxOf(sy, ey)))
        }
        Kind.ARROW -> {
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
    val rendered by produceState<Pair<Int, Bitmap?>?>(null, pageImages, page) {
        value = pageImages?.let { page to runCatching { it.render(page, 1100) }.getOrNull() }
    }
    val bitmap = rendered?.takeIf { it.first == page }?.second

    var askDiscard by rememberSaveable { mutableStateOf(false) }
    // A new note's place while its text is typed, or the index of the note being changed.
    var noteAt by rememberSaveable { mutableStateOf<List<Float>?>(null) }
    var editingNote by rememberSaveable { mutableIntStateOf(-1) }
    var noteText by rememberSaveable { mutableStateOf("") }
    val close: () -> Unit = { if (host != null) host.onClose() else if (state.annotations.isNotEmpty()) askDiscard = true else onDismiss() }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                stringResource(if (host != null) R.string.tools_card_edit_pdf else R.string.tools_card_annotate),
                                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close)) } },
                        actions = {
                            ToolDemoHelpButton("annotate")
                            if (host == null) {
                                IconButton(onClick = viewModel::undo, enabled = state.undo.isNotEmpty()) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.common_undo))
                                }
                                IconButton(onClick = viewModel::redo, enabled = state.redo.isNotEmpty()) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.common_redo))
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                        Column(Modifier.navigationBarsPadding()) {
                            if (state.pageCount > 1) {
                                Row(
                                    Modifier.fillMaxWidth().requiredHeight(48.dp).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    IconButton(onClick = { viewModel.setPage(page - 1) }, enabled = page > 0) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = stringResource(R.string.tools_redact_box_previous))
                                    }
                                    Text(stringResource(R.string.viewer_page_of, page + 1, state.pageCount), style = MaterialTheme.typography.labelLarge)
                                    IconButton(onClick = { viewModel.setPage(page + 1) }, enabled = page < state.pageCount - 1) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = stringResource(R.string.tools_redact_box_next))
                                    }
                                }
                            }
                            // Inside the Edit PDF screen, Save is on its mode bar.
                            if (host == null) Button(
                                onClick = { onConfirm(uri, state.annotations) },
                                enabled = state.annotations.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 52.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.annotate_save, state.annotations.size), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    host?.bar?.invoke(EditorUndo(state.undo.isNotEmpty(), state.redo.isNotEmpty(), viewModel::undo, viewModel::redo))
                    ToolRow(state.tool, viewModel::setTool)
                    OptionsRow(
                        state = state,
                        onColour = viewModel::setColour,
                        onWidth = viewModel::setWidth,
                        onDelete = viewModel::deleteSelected,
                        onEditNote = {
                            val note = state.annotations.getOrNull(state.selected)
                            if (note != null) { editingNote = state.selected; noteText = note.text }
                        }
                    )
                    Text(
                        stringResource(
                            when (state.tool) {
                                AnnotateTool.SELECT -> R.string.annotate_hint_select
                                AnnotateTool.HIGHLIGHT, AnnotateTool.UNDERLINE, AnnotateTool.STRIKEOUT -> R.string.annotate_hint_markup
                                AnnotateTool.NOTE -> R.string.annotate_hint_note
                                else -> R.string.annotate_hint_draw
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    if (state.existing.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.annotate_existing, state.existing.size, state.existing.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        )
                    }
                    Box(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val size = state.pageSizes.getOrNull(page)
                        when {
                            state.failed -> Text(stringResource(R.string.annotate_err_preview), style = MaterialTheme.typography.bodyMedium)
                            size == null -> ScanProLoading(loading = true, kind = LoadingKind.Page)
                            else -> AnnotatePage(
                                bitmap = bitmap,
                                pageSize = size,
                                page = page,
                                state = state,
                                onAdd = viewModel::add,
                                onTap = { x, y ->
                                    val hit = viewModel.tap(x, y)
                                    if (state.tool == AnnotateTool.NOTE && hit < 0) { noteAt = listOf(x, y); noteText = "" }
                                },
                                onSwipe = { viewModel.setPage(page + it) }
                            )
                        }
                    }
                }
            }
        }
        if (noteAt != null || editingNote >= 0) {
            AlertDialog(
                onDismissRequest = { noteAt = null; editingNote = -1 },
                title = { Text(stringResource(if (editingNote >= 0) R.string.annotate_note_edit else R.string.annotate_note_title)) },
                text = {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(2000) },
                        placeholder = { Text(stringResource(R.string.annotate_note_placeholder)) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("annotate_note_field")
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = noteText.isNotBlank(),
                        onClick = {
                            val at = noteAt
                            if (editingNote >= 0) viewModel.setNoteText(editingNote, noteText.trim())
                            else if (at != null) viewModel.add(PageAnnotation(page, Kind.NOTE, state.colour, state.width, at, noteText.trim()))
                            noteAt = null; editingNote = -1
                        }
                    ) { Text(stringResource(R.string.common_done)) }
                },
                dismissButton = { TextButton(onClick = { noteAt = null; editingNote = -1 }) { Text(stringResource(R.string.common_cancel)) } }
            )
        }
        if (askDiscard) {
            AlertDialog(
                onDismissRequest = { askDiscard = false },
                title = { Text(stringResource(R.string.annotate_discard_title)) },
                text = { Text(stringResource(R.string.annotate_discard_body)) },
                confirmButton = { TextButton(onClick = { askDiscard = false; onDismiss() }) { Text(stringResource(R.string.annotate_discard)) } },
                dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.annotate_keep_editing)) } }
            )
        }
    }
}

private fun toolIcon(tool: AnnotateTool): ImageVector = when (tool) {
    AnnotateTool.SELECT -> Icons.Default.PanTool
    AnnotateTool.HIGHLIGHT -> Icons.Default.BorderColor
    AnnotateTool.UNDERLINE -> Icons.Default.FormatUnderlined
    AnnotateTool.STRIKEOUT -> Icons.Default.FormatStrikethrough
    AnnotateTool.PEN -> Icons.Default.Gesture
    AnnotateTool.RECTANGLE -> Icons.Default.CropSquare
    AnnotateTool.ARROW -> Icons.Default.NorthEast
    AnnotateTool.NOTE -> @Suppress("DEPRECATION") Icons.Default.StickyNote2
}

private fun toolLabel(tool: AnnotateTool): Int = when (tool) {
    AnnotateTool.SELECT -> R.string.annotate_tool_select
    AnnotateTool.HIGHLIGHT -> R.string.annotate_tool_highlight
    AnnotateTool.UNDERLINE -> R.string.annotate_tool_underline
    AnnotateTool.STRIKEOUT -> R.string.annotate_tool_strikeout
    AnnotateTool.PEN -> R.string.annotate_tool_pen
    AnnotateTool.RECTANGLE -> R.string.annotate_tool_rectangle
    AnnotateTool.ARROW -> R.string.annotate_tool_arrow
    AnnotateTool.NOTE -> R.string.annotate_tool_note
}

private val COLOUR_LABELS = listOf(
    R.string.annotate_colour_yellow, R.string.annotate_colour_green, R.string.annotate_colour_blue,
    R.string.annotate_colour_pink, R.string.annotate_colour_red, R.string.annotate_colour_black
)
private val WIDTH_LABELS = listOf(R.string.annotate_width_thin, R.string.annotate_width_medium, R.string.annotate_width_thick)

/** The tools, one fixed-size button each, scrolling sideways on a narrow screen. */
@Composable
private fun ToolRow(chosen: AnnotateTool, onChoose: (AnnotateTool) -> Unit) {
    Row(
        Modifier.fillMaxWidth().requiredHeight(64.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp).testTag("annotate_tools"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnnotateTool.entries.forEach { tool ->
            val selected = tool == chosen
            val label = stringResource(toolLabel(tool))
            Column(
                Modifier
                    .requiredSize(width = 68.dp, height = 60.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onChoose(tool) }
                    .semantics { this.selected = selected; contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(toolIcon(tool), contentDescription = null, modifier = Modifier.size(22.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Colour swatches, then pen widths (or, with an annotation selected, Delete and Edit note). One fixed-height row. */
@Composable
internal fun OptionsRow(
    state: AnnotateUiState,
    onColour: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onDelete: () -> Unit,
    onEditNote: () -> Unit
) {
    val chosen = state.annotations.getOrNull(state.selected)
    val shownColour = chosen?.colour ?: state.colour
    Row(
        Modifier.fillMaxWidth().requiredHeight(48.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("annotate_options"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ANNOTATE_COLOURS.forEachIndexed { i, colour ->
            val label = stringResource(COLOUR_LABELS[i])
            Box(
                Modifier
                    .requiredSize(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.RadioButton) { onColour(colour) }
                    .semantics { selected = colour == shownColour; contentDescription = label },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .requiredSize(if (colour == shownColour) 30.dp else 24.dp)
                        .clip(CircleShape)
                        .background(Color(colour))
                        .border(if (colour == shownColour) 3.dp else 1.dp, if (colour == shownColour) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        if (chosen != null) {
            IconButton(onClick = onDelete, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.common_delete))
            }
            if (chosen.kind == Kind.NOTE) {
                IconButton(onClick = onEditNote, modifier = Modifier.requiredSize(48.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.annotate_note_edit))
                }
            }
        } else if (state.tool == AnnotateTool.PEN || state.tool == AnnotateTool.RECTANGLE || state.tool == AnnotateTool.ARROW) {
            ANNOTATE_WIDTHS.forEachIndexed { i, w ->
                val label = stringResource(WIDTH_LABELS[i])
                val on = abs(state.width - w) < 0.01f
                Box(
                    Modifier
                        .requiredSize(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onWidth(w) }
                        .semantics { selected = on; contentDescription = label },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.requiredSize(width = 22.dp, height = (2 + i * 3).dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface))
                }
            }
        }
    }
}

/** The page with its annotations, taking the drawing, tapping, swiping and pinching. */
@Composable
private fun AnnotatePage(
    bitmap: Bitmap?,
    pageSize: Pair<Float, Float>,
    page: Int,
    state: AnnotateUiState,
    onAdd: (PageAnnotation) -> Unit,
    onTap: (Float, Float) -> Unit,
    onSwipe: (Int) -> Unit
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
        val draft = remember(page) { mutableStateListOf<Float>() }
        val tool = state.tool
        val words = state.words[page].orEmpty()
        // Read when a drag ends rather than restarting the gesture: the words of a page arrive a moment after it is
        // shown, and a stroke already under the finger must not be dropped when they do.
        val latestWords by rememberUpdatedState(words)
        val swipeDistance = with(density) { 72.dp.toPx() }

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
                .pointerInput(page, tool, state.colour, state.width, areaW, areaH, fitW, fitH) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position
                        var last = start
                        var pinched = false
                        var moved = false
                        draft.clear()
                        // Samples before the finger passes the touch slop: kept for the start of the stroke, shown once it moves.
                        val beforeSlop = ArrayList<Float>()
                        val first = norm(start)
                        beforeSlop += first.x; beforeSlop += first.y
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                pinched = true
                                draft.clear()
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
                            val drawing = tool != AnnotateTool.SELECT && tool != AnnotateTool.NOTE
                            // Android batches the samples between two frames into one event: take them all (W1-C).
                            val samples = if (drawing) change.historical.map { it.position } + change.position else listOf(change.position)
                            if (!moved && (change.position - start).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                draft.addAll(beforeSlop)
                                beforeSlop.clear()
                            }
                            if (moved) {
                                if (!drawing) {
                                    if (zoom > 1f) { pan += change.position - last; clampPan() }
                                } else {
                                    for (position in samples) {
                                        val n = norm(position)
                                        draft += n.x; draft += n.y
                                    }
                                }
                                change.consume()
                            } else if (drawing) {
                                for (position in samples) {
                                    val n = norm(position)
                                    beforeSlop += n.x; beforeSlop += n.y
                                }
                            }
                            last = change.position
                        }
                        val path = draft.toList()
                        draft.clear()
                        if (pinched) return@awaitEachGesture
                        if (!moved) {
                            val n = norm(start)
                            if (n.x in 0f..1f && n.y in 0f..1f) onTap(n.x, n.y)
                            return@awaitEachGesture
                        }
                        if (tool == AnnotateTool.SELECT || tool == AnnotateTool.NOTE) {
                            val dx = last.x - start.x
                            if (zoom <= 1f && abs(dx) > swipeDistance && abs(dx) > abs(last.y - start.y)) onSwipe(if (dx < 0) 1 else -1)
                        } else {
                            dragToAnnotation(tool, page, state.colour, state.width, path, latestWords, pageSize)?.let(onAdd)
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
            // Annotations the file already has: the page picture shows those with an appearance; the rest are drawn here.
            state.existing.filter { it.annotation.page == page && !it.hasAppearance }.forEach { drawAnnotation(it.annotation, o, w, h, ptToPx) }
            state.annotations.forEachIndexed { i, a ->
                if (a.page != page) return@forEachIndexed
                drawAnnotation(a, o, w, h, ptToPx)
                if (i == state.selected) {
                    val b = PdfAnnotateTools.bounds(a)
                    val pad = 4.dp.toPx()
                    drawRect(
                        Color(0xFF1E88E5),
                        Offset(o.x + b[0] * w - pad, o.y + b[1] * h - pad),
                        Size((b[2] - b[0]) * w + 2 * pad, (b[3] - b[1]) * h + 2 * pad),
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())))
                    )
                }
            }
            // The stroke or drag being drawn, as it will be saved.
            if (draft.size >= 4 && tool != AnnotateTool.SELECT && tool != AnnotateTool.NOTE) {
                dragToAnnotation(tool, page, state.colour, state.width, draft.toList(), words, pageSize)?.let { drawAnnotation(it, o, w, h, ptToPx) }
            }
        }
    }
}

/** One annotation as the saved file shows it, on the page drawn at [o] and [w] x [h] pixels. */
private fun DrawScope.drawAnnotation(a: PageAnnotation, o: Offset, w: Float, h: Float, ptToPx: Float) {
    val colour = Color(a.colour)
    val p = a.points
    fun at(i: Int) = Offset(o.x + p[i] * w, o.y + p[i + 1] * h)
    val stroke = (a.width * ptToPx).coerceAtLeast(1.5f)
    when (a.kind) {
        Kind.HIGHLIGHT -> for (i in 0 until p.size / 4) {
            drawRect(colour.copy(alpha = PdfAnnotateTools.HIGHLIGHT_OPACITY), at(i * 4), Size((p[i * 4 + 2] - p[i * 4]) * w, (p[i * 4 + 3] - p[i * 4 + 1]) * h), blendMode = BlendMode.Multiply)
        }
        Kind.UNDERLINE, Kind.STRIKEOUT -> for (i in 0 until p.size / 4) {
            val top = p[i * 4 + 1]
            val bottom = p[i * 4 + 3]
            val y = if (a.kind == Kind.UNDERLINE) bottom - (bottom - top) * 0.07f else (top + bottom) / 2f
            drawLine(colour, Offset(o.x + p[i * 4] * w, o.y + y * h), Offset(o.x + p[i * 4 + 2] * w, o.y + y * h), ((bottom - top) * h * 0.07f).coerceAtLeast(1.5f))
        }
        Kind.INK -> {
            val path = Path()
            for (i in 0 until p.size / 2) { val pt = at(i * 2); if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y) }
            drawPath(path, colour, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Kind.RECTANGLE -> if (p.size >= 4) {
            drawRect(colour, at(0), Size((p[2] - p[0]) * w, (p[3] - p[1]) * h), style = Stroke(stroke))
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
        Kind.NOTE -> if (p.size >= 2) {
            val c = at(0)
            val half = maxOf(PdfAnnotateTools.NOTE_SIZE_PT * ptToPx, 22.dp.toPx()) / 2f
            drawRoundRect(colour, Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(half * 0.25f))
            drawRoundRect(Color.Black.copy(alpha = 0.4f), Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(half * 0.25f), style = Stroke(1.dp.toPx()))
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

