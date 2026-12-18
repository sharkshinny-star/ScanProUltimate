package com.example.scanpro.feature.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.feature.tools.edit.EraserIcon
import com.example.scanpro.imaging.InkSmoothing
import kotlin.math.roundToInt

internal const val MARKUP_TOOLBAR_TAG = "viewer_markup_toolbar"
internal const val MARKUP_POPOVER_TAG = "viewer_markup_popover"
internal const val MARKUP_SAVE_OVER_TAG = "viewer_markup_save_over"
internal const val MARKUP_SAVE_COPY_TAG = "viewer_markup_save_copy"
internal const val MARKUP_FAB_TAG = "viewer_markup_fab"
internal const val FAST_SCROLL_TAG = "viewer_fast_scroll"

// ------------------------------------------------------------------ drawing

/** The stroke being drawn: smoothed as it grows ([InkSmoothing.Live]), read only in the draw phase. */
internal class LiveInk {
    var page = -1
        private set
    var style: MarkupStroke? = null
        private set
    private var live: InkSmoothing.Live? = null
    private val raw = ArrayList<Float>()
    /** Bumped on every sample so the page under the pen redraws; nothing else recomposes. */
    var tick by mutableIntStateOf(0)
        private set

    fun begin(page: Int, widthPt: Float, heightPt: Float, style: MarkupStroke) {
        this.page = page; this.style = style
        live = InkSmoothing.Live(widthPt, heightPt)
        raw.clear()
        tick++
    }

    fun add(x: Float, y: Float) {
        live?.add(x, y); raw += x; raw += y; tick++
    }

    fun clear() { page = -1; style = null; live = null; raw.clear(); tick++ }

    /** The points to draw and how many floats are valid. */
    fun preview(): Pair<FloatArray, Int>? {
        val l = live ?: return null
        val n = l.previewPoints()
        return if (n >= 2) l.points to n else null
    }

    fun rawPoints(): List<Float> = raw.toList()
}

/**
 * Draws one page's marks over it, in the draw phase only: the strokes are read here, so adding a stroke or a frame of
 * the pen redraws this layer and does not recompose the page. Highlighter strokes are flat-tipped, translucent and
 * multiplied, so the page's text stays dark under them.
 */
internal fun Modifier.markupLayer(page: Int, markup: ViewerMarkup, live: LiveInk, pageWidthPt: () -> Float): Modifier =
    drawWithContent {
        drawContent()
        val pt = pageWidthPt().coerceAtLeast(1f)
        val scale = size.width / pt
        if (markup.visible) {
            for (s in markup.strokes) if (s.page == page) drawStroke(s.points, s.points.size, s.colour, s.widthPt * scale, s.highlighter)
        }
        live.tick
        val style = live.style
        if (live.page == page && style != null && style.widthPt > 0f) {
            live.preview()?.let { (pts, n) -> drawStroke(pts.asList(), n, style.colour, style.widthPt * scale, style.highlighter) }
        }
    }

private fun DrawScope.drawStroke(points: List<Float>, count: Int, colour: Int, widthPx: Float, highlighter: Boolean) {
    if (count < 2) return
    val path = Path()
    path.moveTo(points[0] * size.width, points[1] * size.height)
    if (count == 2) path.lineTo(points[0] * size.width + 0.1f, points[1] * size.height)
    var i = 2
    while (i + 1 < count) { path.lineTo(points[i] * size.width, points[i + 1] * size.height); i += 2 }
    val c = Color(colour)
    if (highlighter) {
        drawPath(path, c.copy(alpha = 0.45f), style = Stroke(widthPx, cap = StrokeCap.Butt, join = StrokeJoin.Bevel), blendMode = BlendMode.Multiply)
    } else {
        drawPath(path, c, style = Stroke(widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ------------------------------------------------------------------ gestures

/** Where a touch landed: the page, and the page's box in the list's own coordinates. */
internal data class PageHit(val page: Int, val left: Float, val top: Float, val width: Float, val height: Float) {
    fun nx(x: Float) = ((x - left) / width).coerceIn(0f, 1f)
    fun ny(y: Float) = ((y - top) / height).coerceIn(0f, 1f)
}

/**
 * Markup gestures on the whole page area (screen space, outside the zoom): a finger or stylus draws with the Pen or
 * Highlighter and erases with the Eraser; a second finger turns it into pinch and scroll. Once a stylus has been seen,
 * a finger no longer draws but scrolls and zooms, so a hand can rest and move the page while the pen writes.
 */
internal fun Modifier.markupPointer(
    markup: ViewerMarkup,
    live: LiveInk,
    hitPage: (Offset) -> PageHit?,
    pageSizePt: (Int) -> Pair<Float, Float>,
    onTransform: (pan: Offset, zoom: Float) -> Unit,
    stylusSeen: () -> Boolean,
    onStylus: () -> Unit
): Modifier = pointerInput(markup) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val type = down.type
        val pen = type == PointerType.Stylus || type == PointerType.Eraser
        if (pen) onStylus()
        val draws = pen || !stylusSeen()
        val hit = if (draws) hitPage(down.position) else null
        var drawing = hit != null
        if (hit != null) {
            val tool = if (type == PointerType.Eraser) MarkupTool.ERASER else markup.tool
            val (wPt, hPt) = pageSizePt(hit.page)
            down.consume()
            var lastX = hit.nx(down.position.x); var lastY = hit.ny(down.position.y)
            if (tool == MarkupTool.ERASER) {
                markup.beginErase()
                markup.eraseAlong(hit.page, listOf(lastX, lastY, lastX, lastY))
            } else {
                live.begin(hit.page, wPt, hPt, markup.newStroke(hit.page, emptyList()))
                live.add(lastX, lastY)
            }
            while (true) {
                val event = awaitPointerEvent()
                if (!pen && event.changes.count { it.pressed } >= 2) {
                    // A second finger: this was a pinch or a two-finger scroll, not a stroke.
                    if (tool == MarkupTool.ERASER) markup.endErase() else live.clear()
                    drawing = false
                    break
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                for (h in change.historical) {
                    val x = hit.nx(h.position.x); val y = hit.ny(h.position.y)
                    if (tool == MarkupTool.ERASER) markup.eraseAlong(hit.page, listOf(lastX, lastY, x, y)) else live.add(x, y)
                    lastX = x; lastY = y
                }
                val x = hit.nx(change.position.x); val y = hit.ny(change.position.y)
                if (tool == MarkupTool.ERASER) markup.eraseAlong(hit.page, listOf(lastX, lastY, x, y)) else live.add(x, y)
                lastX = x; lastY = y
                change.consume()
                if (!change.pressed) {
                    if (tool == MarkupTool.ERASER) markup.endErase() else {
                        val smooth = ViewerMarkup.finish(live.rawPoints(), wPt, hPt)
                        markup.add(markup.newStroke(hit.page, smooth))
                        live.clear()
                    }
                    return@awaitEachGesture
                }
            }
            if (drawing) return@awaitEachGesture
        }
        // Pinch and scroll (also one finger, when a stylus is doing the drawing).
        do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            if (!canceled) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onTransform(pan, zoom)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (!canceled && event.changes.any { it.pressed })
    }
}

// ------------------------------------------------------------------ toolbar and popover

private fun toolIcon(tool: MarkupTool): ImageVector = when (tool) {
    MarkupTool.PEN -> Icons.Default.Edit
    MarkupTool.HIGHLIGHTER -> Icons.Default.BorderColor
    MarkupTool.ERASER -> EraserIcon
}

@Composable
private fun toolName(tool: MarkupTool) = stringResource(
    when (tool) {
        MarkupTool.PEN -> R.string.viewer_mk_pen
        MarkupTool.HIGHLIGHTER -> R.string.viewer_mk_highlighter
        MarkupTool.ERASER -> R.string.viewer_mk_eraser
    }
)

/** The floating rounded toolbar: Pen, Highlighter, Eraser (a tool's colour shows under its icon), Undo, Redo, the eye. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MarkupToolbar(
    markup: ViewerMarkup,
    onTool: (MarkupTool) -> Unit,
    onPopover: (MarkupTool) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier.testTag(MARKUP_TOOLBAR_TAG)
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            for (tool in MarkupTool.entries) {
                val selected = markup.tool == tool
                val dot = when (tool) {
                    MarkupTool.PEN -> markup.penColour
                    MarkupTool.HIGHLIGHTER -> markup.highlightColour
                    MarkupTool.ERASER -> null
                }
                val name = toolName(tool)
                Box(
                    Modifier
                        .requiredSize(48.dp)
                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape)
                        // A second tap on the chosen tool, or a long press, opens its colours and sizes.
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = name,
                            onLongClickLabel = name,
                            onClick = { if (selected) onPopover(tool) else onTool(tool) },
                            onLongClick = { onTool(tool); onPopover(tool) }
                        )
                        .semantics { contentDescription = name; this.selected = selected }
                        .testTag("viewer_markup_" + tool.name.lowercase()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(toolIcon(tool), contentDescription = null, modifier = Modifier.size(24.dp).padding(bottom = if (dot != null) 3.dp else 0.dp))
                    if (dot != null) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(width = 18.dp, height = 4.dp)
                                .background(Color(dot), RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
            ToolbarIconButton(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.common_undo), markup.canUndo, "viewer_markup_undo") { markup.undo() }
            ToolbarIconButton(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.common_redo), markup.canRedo, "viewer_markup_redo") { markup.redo() }
            ToolbarIconButton(
                if (markup.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                stringResource(if (markup.visible) R.string.viewer_mk_hide else R.string.viewer_mk_show),
                true, "viewer_markup_eye"
            ) { markup.visible = !markup.visible }
        }
    }
}

@Composable
private fun ToolbarIconButton(icon: ImageVector, label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.requiredSize(48.dp).testTag(tag).semantics { contentDescription = label }) {
        Icon(icon, contentDescription = null)
    }
}

@Composable
private fun colourName(colour: Int): String = stringResource(
    when (colour) {
        0xFF212121.toInt() -> R.string.viewer_mk_c_black
        0xFFE53935.toInt() -> R.string.viewer_mk_c_red
        0xFF1E63E9.toInt(), 0xFF6EC6FF.toInt() -> R.string.viewer_mk_c_blue
        0xFF2E9E4F.toInt(), 0xFF7CE35E.toInt() -> R.string.viewer_mk_c_green
        0xFFF57C00.toInt(), 0xFFFFA726.toInt() -> R.string.viewer_mk_c_orange
        0xFF8E24AA.toInt(), 0xFFC792FF.toInt() -> R.string.viewer_mk_c_purple
        0xFFFFEB3B.toInt() -> R.string.viewer_mk_c_yellow
        else -> R.string.viewer_mk_c_pink
    }
)

/**
 * Colours (six swatches) and thickness (three sizes, drawn at their real look) for the Pen or Highlighter; the
 * Eraser's choices are "Erase strokes" and "Clear page". Every target is 48 dp.
 */
@Composable
internal fun MarkupPopover(
    markup: ViewerMarkup,
    tool: MarkupTool,
    onClearPage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(max = 336.dp).testTag(MARKUP_POPOVER_TAG)
    ) {
        Column(Modifier.padding(12.dp)) {
            if (tool == MarkupTool.ERASER) {
                PopoverRow(stringResource(R.string.viewer_mk_erase_strokes), selected = true, tag = "viewer_markup_erase_strokes") { onDismiss() }
                PopoverRow(stringResource(R.string.viewer_mk_clear_page), selected = false, tag = "viewer_markup_clear_page") { onClearPage() }
            } else {
                val highlighter = tool == MarkupTool.HIGHLIGHTER
                val colours = if (highlighter) MarkupChoices.HIGHLIGHT_COLOURS else MarkupChoices.PEN_COLOURS
                val chosen = if (highlighter) markup.highlightColour else markup.penColour
                val sizes = if (highlighter) MarkupChoices.HIGHLIGHT_WIDTHS else MarkupChoices.PEN_WIDTHS
                val size = if (highlighter) markup.highlightSize else markup.penSize
                Row {
                    for (colour in colours) {
                        val name = colourName(colour)
                        Box(
                            Modifier.requiredSize(48.dp).clickable(role = Role.RadioButton, onClickLabel = name) {
                                if (highlighter) markup.highlightColour = colour else markup.penColour = colour
                            }.semantics { contentDescription = name; selected = colour == chosen },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(32.dp).background(Color(colour), CircleShape)
                                    .border(if (colour == chosen) 3.dp else 1.dp, if (colour == chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val labels = listOf(R.string.viewer_mk_thin, R.string.viewer_mk_medium, R.string.viewer_mk_thick)
                    for (i in sizes.indices) {
                        val label = stringResource(labels[i])
                        Box(
                            Modifier.requiredSize(48.dp).clickable(role = Role.RadioButton, onClickLabel = label) {
                                if (highlighter) markup.highlightSize = i else markup.penSize = i
                            }.background(if (i == size) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(12.dp))
                                .semantics { contentDescription = label; selected = i == size },
                            contentAlignment = Alignment.Center
                        ) {
                            // The line at its real thickness (a point is about a dp), flat-ended for the highlighter.
                            val thickness = if (highlighter) (sizes[i] * 0.55f).dp else (sizes[i] * 1.2f).dp
                            Box(
                                Modifier.width(28.dp).height(thickness).background(
                                    Color(chosen).copy(alpha = if (highlighter) 0.6f else 1f),
                                    if (highlighter) RoundedCornerShape(0.dp) else RoundedCornerShape(50)
                                )
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    // A sample stroke in the chosen colour and size.
                    Box(Modifier.weightedSample(chosen, sizes[size], highlighter))
                }
            }
        }
    }
}

private fun Modifier.weightedSample(colour: Int, widthPt: Float, highlighter: Boolean): Modifier =
    this.size(width = 120.dp, height = 48.dp).drawWithContent {
        val p = Path()
        p.moveTo(8.dp.toPx(), size.height * 0.65f)
        p.cubicTo(size.width * 0.3f, size.height * 0.1f, size.width * 0.6f, size.height * 1.0f, size.width - 8.dp.toPx(), size.height * 0.35f)
        val w = widthPt * density
        val c = Color(colour)
        if (highlighter) drawPath(p, c.copy(alpha = 0.45f), style = Stroke(w, cap = StrokeCap.Butt), blendMode = BlendMode.Multiply)
        else drawPath(p, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

@Composable
private fun PopoverRow(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

// ------------------------------------------------------------------ save sheet

/**
 * The sheet Save opens: "Save" (updates this PDF; only offered when [canOverwrite]) and "Save as copy" (a new file named
 * "<name> (marked up)" kept in Made with tools). The last choice is highlighted. [notes] explain a signed or protected PDF.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkupSaveSheet(
    copyName: String,
    canOverwrite: Boolean,
    lastChoice: SaveChoice,
    notes: List<String>,
    flatten: Boolean,
    onFlatten: (Boolean) -> Unit,
    onChoose: (SaveChoice) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.viewer_mk_save_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            val defaultChoice = if (lastChoice == SaveChoice.SAVE && !canOverwrite) SaveChoice.COPY else lastChoice
            if (canOverwrite) {
                SaveOption(
                    title = stringResource(R.string.viewer_mk_save_over),
                    body = stringResource(R.string.viewer_mk_save_over_body),
                    highlighted = defaultChoice == SaveChoice.SAVE,
                    tag = MARKUP_SAVE_OVER_TAG
                ) { onChoose(SaveChoice.SAVE) }
                Spacer(Modifier.height(8.dp))
            }
            SaveOption(
                title = stringResource(R.string.viewer_mk_save_copy),
                body = stringResource(R.string.viewer_mk_save_copy_body, copyName),
                highlighted = defaultChoice == SaveChoice.COPY,
                tag = MARKUP_SAVE_COPY_TAG
            ) { onChoose(SaveChoice.COPY) }
            for (note in notes) {
                Spacer(Modifier.height(8.dp))
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { onFlatten(!flatten) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = flatten, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.viewer_mk_flatten), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.viewer_mk_flatten_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SaveOption(title: String, body: String, highlighted: Boolean, tag: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (highlighted) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).testTag(tag)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (highlighted) Text(stringResource(R.string.viewer_mk_last_used), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ------------------------------------------------------------------ fast scroll

/**
 * A handle on the right edge that drags through the pages, with a "12/18" badge beside it. It shows while the pages
 * scroll or the handle is held and fades out when idle ([visible]); the page it points at is [onJump]ed to as it moves.
 */
@Composable
internal fun FastScrollHandle(
    listState: LazyListState,
    pageCount: Int,
    currentPage: Int,
    visible: Boolean,
    onDragging: (Boolean) -> Unit,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    BoxWithConstraints(modifier.testTag(FAST_SCROLL_TAG)) {
        val thumbH = 56.dp
        val trackPx = with(androidx.compose.ui.platform.LocalDensity.current) { (maxHeight - thumbH).toPx() }.coerceAtLeast(1f)
        val listFraction by remember {
            androidx.compose.runtime.derivedStateOf {
                val info = listState.layoutInfo
                val first = info.visibleItemsInfo.firstOrNull()
                when {
                    pageCount < 2 || first == null -> 0f
                    !listState.canScrollForward -> 1f
                    else -> ((first.index + (-first.offset).toFloat() / first.size.coerceAtLeast(1)) / (pageCount - 1)).coerceIn(0f, 1f)
                }
            }
        }
        val fraction = dragFraction ?: listFraction
        val shownPage = dragFraction?.let { (it * (pageCount - 1)).roundToInt() + 1 } ?: currentPage
        AnimatedVisibility(visible = visible || dragFraction != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd)) {
            Row(
                Modifier.offset { IntOffset(0, (fraction * trackPx).roundToInt()) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f), shadowElevation = 4.dp) {
                    Text(
                        stringResource(R.string.viewer_fast_badge, shownPage, pageCount),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.inverseOnSurface
                    )
                }
                val description = stringResource(R.string.viewer_fast_scroll)
                Box(
                    Modifier.requiredSize(width = 48.dp, height = thumbH)
                        .semantics { contentDescription = description }
                        .pointerInput(pageCount) {
                            detectVerticalDragGestures(
                                onDragStart = { dragFraction = listFraction; onDragging(true) },
                                onDragEnd = { dragFraction = null; onDragging(false) },
                                onDragCancel = { dragFraction = null; onDragging(false) }
                            ) { change, amount ->
                                change.consume()
                                val next = ((dragFraction ?: listFraction) + amount / trackPx).coerceIn(0f, 1f)
                                dragFraction = next
                                onJump((next * (pageCount - 1)).roundToInt())
                            }
                        },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(width = 22.dp, height = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(3) { Box(Modifier.size(width = 10.dp, height = 2.dp).background(MaterialTheme.colorScheme.onPrimary, RoundedCornerShape(1.dp))) }
                            }
                        }
                    }
                }
            }
        }
    }
}
