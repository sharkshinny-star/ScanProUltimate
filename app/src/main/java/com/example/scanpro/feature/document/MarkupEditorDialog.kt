package com.example.scanpro.feature.document

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.example.scanpro.core.designsystem.GestureHint
import com.example.scanpro.core.designsystem.HandMove
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.data.newMarkup
import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.foundation.layout.displayCutoutPadding
import com.example.scanpro.core.ui.DarkDialogBars
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.AccentButton
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.DarkOutlinedButton
import com.example.scanpro.core.designsystem.DarkTextButton
import com.example.scanpro.core.designsystem.GlassIconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.imaging.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import com.example.scanpro.core.ui.UndoRedoActions
import com.example.scanpro.core.ui.UndoStack
import com.example.scanpro.core.ui.detectEditorGestures
import com.example.scanpro.imaging.MarkupGeometry
import com.example.scanpro.imaging.StampGesture
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val Blue = Color(0xFF2FD6A6)
private const val MIN_SIZE = 0.03f
private const val MAX_ZOOM = 5f

internal const val MARKUP_PAGE_TAG = "markup_page"
internal const val MARKUP_ADD_TAG = "markup_add_highlight"

/** Light colours, which leave the words under them easy to read (F1017). */
private val HIGHLIGHT_COLOURS = listOf(
    PageAnnotation.HIGHLIGHT_YELLOW to R.string.viewer_mk_c_yellow,
    0xFF7CF29A.toInt() to R.string.viewer_mk_c_green,
    0xFF7FD8FF.toInt() to R.string.viewer_mk_c_blue,
    0xFFFF9EC7.toInt() to R.string.viewer_mk_c_pink,
    0xFFFFC37A.toInt() to R.string.viewer_mk_c_orange,
    0xFFCDB0FF.toInt() to R.string.viewer_mk_c_purple
)

/** What a finger on the page is doing. */
private enum class MarkupDrag { NONE, PAGE, ITEM, RESIZE }

/**
 * Move, resize, turn and delete the markup already on a page (S4). One finger drags a box, or a round corner to resize
 * it freely; two fingers on the selected box pinch and turn it (turns cling to straight and quarter turns, as stamps
 * do); two fingers elsewhere zoom and pan the page. Undo and Redo cover every change; the buttons give precise,
 * non-drag changes.
 */
@Composable
fun MarkupEditorDialog(
    initial: List<PageAnnotation>,
    loadBase: suspend () -> File,
    onDismiss: () -> Unit,
    onApply: (List<PageAnnotation>) -> Unit
) {
    // Saved across rotation and theme changes, so the dialog never reopens with its edits (or their Undo) silently reset.
    var stack by rememberSaveable(saver = annotationStackSaver()) { mutableStateOf(UndoStack(initial)) }
    val items = stack.current
    var selectedId by rememberSaveable { mutableStateOf(initial.lastOrNull { it.onPage }?.id) }
    // Back, the arrow and Cancel all ask first when something was changed.
    val guard = rememberLeaveGuard({ stack.current != initial }, onDismiss, onSave = { onApply(stack.current) })
    val close = guard::close
    var baseFailed by remember { mutableStateOf(false) }
    val base by produceState<Bitmap?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeScaled(loadBase().absolutePath, 1600) }.getOrNull() }
        baseFailed = value == null
    }
    val selectedIndex = items.indexOfFirst { it.id == selectedId }
    val pagePreview = stringResource(R.string.a11y_page_preview)
    // The page's spot in the middle of the view, where a new mark goes.
    var seen by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var colour by rememberSaveable { mutableIntStateOf(PageAnnotation.HIGHLIGHT_YELLOW) }

    fun changed(list: List<PageAnnotation>, index: Int, change: (PageAnnotation) -> PageAnnotation): List<PageAnnotation> =
        if (index !in list.indices) list else list.toMutableList().also { it[index] = change(list[index]).keptWithin(list[index]) }

    /** One button press: one Undo step. */
    fun update(index: Int, change: (PageAnnotation) -> PageAnnotation) {
        stack = stack.push(changed(stack.current, index, change))
    }

    /** One more mark in the middle of what is seen, a little lower than one already there. */
    fun add(type: AnnotationType) {
        val new = newMarkup(type) ?: return
        var y = seen.y - new.height / 2f
        while (stack.current.any { abs(it.y - y) < 0.02f } && y + new.height < 0.95f) y += new.height * 1.2f
        val mark = new.copy(x = seen.x - new.width / 2f, y = y, color = if (type == AnnotationType.HIGHLIGHT) colour else new.color)
        stack = stack.push(stack.current + mark.keptWithin(new))
        selectedId = mark.id
    }

    // Edge to edge like the rest of the app: the editor draws behind the bars and pads its own content.
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        DarkDialogBars()
        Surface(Modifier.fillMaxSize(), color = DarkChrome.backdrop) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_close), onClick = close)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.doc_edit_markup), color = DarkChrome.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(
                            stringResource(R.string.r5a_markup_hint),
                            color = DarkChrome.mutedText,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    UndoRedoActions(stack, onChange = { next ->
                        stack = next
                        if (next.current.none { it.id == selectedId }) selectedId = next.current.lastOrNull()?.id
                    }, tint = DarkChrome.text)
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).clipToBounds(), contentAlignment = Alignment.Center) {
                    val image = base
                    if (image == null) {
                        PagePictureWait(baseFailed, onDark = true)
                        return@BoxWithConstraints
                    }
                    val viewW = constraints.maxWidth.toFloat()
                    val viewH = constraints.maxHeight.toFloat()
                    val fit = minOf(viewW / image.width, viewH / image.height)
                    val pageW = image.width * fit
                    val pageH = image.height * fit
                    val originX = (viewW - pageW) / 2f
                    val originY = (viewH - pageH) / 2f
                    // Page zoom and pan, in screen pixels; the page fills its place at zoom 1.
                    var zoom by remember { mutableFloatStateOf(1f) }
                    var panX by remember { mutableFloatStateOf(0f) }
                    var panY by remember { mutableFloatStateOf(0f) }
                    val latestStack by rememberUpdatedState(stack)
                    val latestSelected by rememberUpdatedState(selectedId)
                    val handleReach = with(LocalDensity.current) { 28.dp.toPx() }
                    val zoomState = stringResource(R.string.r5a_markup_zoom, (zoom * 100).roundToInt())

                    fun toPage(p: Offset) = Offset((p.x - originX - panX) / zoom, (p.y - originY - panY) / zoom)
                    fun clampPan() {
                        // The page never leaves a gap at its edges once zoomed in; at zoom 1 it stays centred.
                        val spareX = (pageW * zoom - pageW).coerceAtLeast(0f)
                        val spareY = (pageH * zoom - pageH).coerceAtLeast(0f)
                        panX = panX.coerceIn(-spareX, 0f)
                        panY = panY.coerceIn(-spareY, 0f)
                    }

                    seen = toPage(Offset(viewW / 2f, viewH / 2f)).let { Offset(it.x / pageW, it.y / pageH) }

                    var drag by remember { mutableStateOf(MarkupDrag.NONE) }
                    var corner by remember { mutableStateOf(Offset.Zero) }
                    var before by remember { mutableStateOf<List<PageAnnotation>>(emptyList()) }
                    var rawTurn by remember { mutableFloatStateOf(0f) }

                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .testTag(MARKUP_PAGE_TAG)
                            .semantics { contentDescription = pagePreview; stateDescription = zoomState }
                            .pointerInput(pageW, pageH) {
                                detectTapGestures { tap ->
                                    val at = toPage(tap)
                                    selectedId = latestStack.current.lastOrNull { hit(it, at, pageW, pageH) }?.id
                                }
                            }
                            .pointerInput(pageW, pageH) {
                                detectEditorGestures(
                                    onStart = { start ->
                                        val at = toPage(start)
                                        val list = latestStack.current
                                        val selected = list.firstOrNull { it.id == latestSelected }
                                        before = list
                                        val handle = selected?.let { nearCorner(it, at, pageW, pageH, handleReach / zoom) }
                                        drag = when {
                                            selected != null && handle != null -> { corner = handle; MarkupDrag.RESIZE }
                                            else -> {
                                                val target = list.lastOrNull { hit(it, at, pageW, pageH) }
                                                if (target != null) { selectedId = target.id; rawTurn = target.rotationDegrees; MarkupDrag.ITEM } else MarkupDrag.PAGE
                                            }
                                        }
                                        if (drag == MarkupDrag.RESIZE) rawTurn = selected?.rotationDegrees ?: 0f
                                    },
                                    onEnd = {
                                        if (drag == MarkupDrag.ITEM || drag == MarkupDrag.RESIZE) stack = stack.commitFrom(before)
                                        drag = MarkupDrag.NONE
                                    }
                                ) { centroid, pan, gestureZoom, rotation, fingers ->
                                    when (drag) {
                                        MarkupDrag.PAGE -> {
                                            val next = (zoom * gestureZoom).coerceIn(1f, MAX_ZOOM)
                                            // The point under the fingers stays under them.
                                            val k = next / zoom
                                            panX = (centroid.x - originX) - (centroid.x - originX - panX) * k + pan.x
                                            panY = (centroid.y - originY) - (centroid.y - originY - panY) * k + pan.y
                                            zoom = next
                                            clampPan()
                                        }
                                        MarkupDrag.ITEM -> {
                                            val index = stack.current.indexOfFirst { it.id == selectedId }
                                            if (index >= 0) {
                                                val item = stack.current[index]
                                                val (cw, ch) = MarkupGeometry.contentSize(item, pageW, pageH)
                                                val pose = StampGesture.Pose(item.x + item.width / 2f, item.y + item.height / 2f, cw / pageW, item.rotationDegrees)
                                                // Content that hides words is never turned: its footprint is what the text search leaves out.
                                                val canTurn = fingers >= 2 && !item.hidesContent
                                                val step = StampGesture.step(
                                                    pose, rawTurn,
                                                    dx = pan.x / zoom / pageW, dy = pan.y / zoom / pageH,
                                                    zoom = if (fingers >= 2) gestureZoom else 1f,
                                                    rotationDelta = if (canTurn) rotation else 0f,
                                                    minWidth = MIN_SIZE, maxWidth = 1f
                                                )
                                                rawTurn = step.raw
                                                val turn = if (canTurn) step.pose.rotation else item.rotationDegrees
                                                val newW = step.pose.width * pageW
                                                val newH = (ch * newW / cw).coerceAtLeast(MIN_SIZE * pageH)
                                                val placed = MarkupGeometry.place(item, step.pose.centreX, step.pose.centreY, newW, newH, turn, pageW, pageH, MIN_SIZE)
                                                stack = stack.replace(changed(stack.current, index) { placed })
                                            }
                                        }
                                        MarkupDrag.RESIZE -> {
                                            val index = stack.current.indexOfFirst { it.id == selectedId }
                                            if (index >= 0) {
                                                stack = stack.replace(changed(stack.current, index) { resizedFromCorner(it, corner, pan / zoom, pageW, pageH) })
                                            }
                                        }
                                        MarkupDrag.NONE -> Unit
                                    }
                                }
                            }
                    ) {
                        withTransform({
                            translate(originX + panX, originY + panY)
                            scale(zoom, zoom, pivot = Offset.Zero)
                        }) {
                            drawImage(image.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(pageW.roundToInt(), pageH.roundToInt()))
                            items.filter { it.onPage }.forEach { item ->
                                val (cw, ch) = MarkupGeometry.contentSize(item, pageW, pageH)
                                val centre = Offset((item.x + item.width / 2f) * pageW, (item.y + item.height / 2f) * pageH)
                                val fill = when (item.type) {
                                    AnnotationType.REDACT -> Color.Black
                                    AnnotationType.HIGHLIGHT -> Color(item.highlightArgb)
                                    AnnotationType.TEXT -> Color(0x332F7BFF)
                                    AnnotationType.ERASE -> Color(0x33FF5252)
                                    AnnotationType.INK -> Color(0x221A49C9)
                                    else -> Color(0x3300A86B)
                                }
                                val selected = item.id == selectedId
                                // A mark cut by a crop reaches past the page: only its part on the page is drawn.
                                val edge = 2.dp.toPx()
                                clipRect(-edge, -edge, pageW + edge, pageH + edge) {
                                rotate(item.rotationDegrees, pivot = centre) {
                                    val topLeft = Offset(centre.x - cw / 2f, centre.y - ch / 2f)
                                    drawRect(fill, topLeft, Size(cw, ch))
                                    drawRect(
                                        if (selected) Blue else Color.White.copy(alpha = 0.8f),
                                        topLeft, Size(cw, ch),
                                        style = Stroke(width = (if (selected) 3.dp.toPx() else 1.dp.toPx()) / zoom)
                                    )
                                }
                                }
                                if (selected) {
                                    corners(item, pageW, pageH).forEach { (_, at) -> drawCircle(Blue, 9.dp.toPx() / zoom, at) }
                                }
                            }
                        }
                    }
                    // Once, for someone new (F1017): the mark can be moved, then the page can be zoomed.
                    val hintContext = androidx.compose.ui.platform.LocalContext.current
                    var hint by rememberSaveable { mutableIntStateOf(if (items.isNotEmpty() && FirstRunHints.isUnseen(hintContext, FirstRunHints.MARKUP_MOVE)) 1 else 0) }
                    if (hint > 0) {
                        LaunchedEffect(Unit) { FirstRunHints.markSeen(hintContext, FirstRunHints.MARKUP_MOVE) }
                        val mark = items.firstOrNull { it.id == selectedId }
                        androidx.compose.runtime.key(hint) {
                            GestureHint(
                                if (hint == 1) HandMove.DRAG else HandMove.PINCH, stringResource(if (hint == 1) R.string.hand_move_mark else R.string.hand_zoom),
                                onEnd = { hint = if (hint == 1) 2 else 0 },
                                at = if (hint == 1 && mark != null) ({ Offset(originX + panX + (mark.x + mark.width / 2f) * pageW * zoom, originY + panY + (mark.y + mark.height / 2f) * pageH * zoom) }) else null
                            )
                        }
                    }
                }

                val enabled = selectedIndex >= 0
                val step = 0.01f
                // The arrows nudge the box on the page itself (physical directions), so they are not mirrored in RTL;
                // the glyphs say nothing to a screen reader, hence the spoken labels.
                val moveLeft = stringResource(R.string.doc_move_left)
                val moveRight = stringResource(R.string.doc_move_right)
                val moveUp = stringResource(R.string.a11y_move_up)
                val moveDown = stringResource(R.string.a11y_move_down)
                // Their own row, always there, so the page does not jump; with no highlight chosen the colour is for the next one.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val marked = items.getOrNull(selectedIndex)?.takeIf { it.type == AnnotationType.HIGHLIGHT }
                    HIGHLIGHT_COLOURS.forEach { (argb, name) ->
                        val chosen = ((marked?.highlightArgb ?: colour) xor argb) and 0xFFFFFF == 0
                        val label = stringResource(name)
                        Box(
                            Modifier.requiredSize(48.dp).clip(CircleShape)
                                .selectable(chosen, role = Role.RadioButton) { colour = argb; if (marked != null && !chosen) update(selectedIndex) { it.copy(color = argb) } }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.requiredSize(30.dp).background(Color(argb), CircleShape).border(if (chosen) 3.dp else 1.dp, if (chosen) Blue else Color.White.copy(alpha = 0.5f), CircleShape))
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // First in the row, and always there: with every mark deleted there was no way to add one (F1017).
                    DarkOutlinedButton("+ " + stringResource(R.string.doc_highlight), onClick = { add(AnnotationType.HIGHLIGHT) }, modifier = Modifier.testTag(MARKUP_ADD_TAG))
                    if (initial.any { it.type == AnnotationType.REDACT }) {
                        DarkOutlinedButton("+ " + stringResource(R.string.doc_redact), onClick = { add(AnnotationType.REDACT) })
                    }
                    DarkOutlinedButton(stringResource(R.string.common_delete), enabled = enabled, onClick = {
                        stack = stack.push(stack.current.filterIndexed { i, _ -> i != selectedIndex })
                        selectedId = stack.current.lastOrNull()?.id
                    })
                    DarkOutlinedButton("←", enabled = enabled, onClick = { update(selectedIndex) { it.copy(x = it.x - step) } }, modifier = Modifier.semantics { contentDescription = moveLeft })
                    DarkOutlinedButton("→", enabled = enabled, onClick = { update(selectedIndex) { it.copy(x = it.x + step) } }, modifier = Modifier.semantics { contentDescription = moveRight })
                    DarkOutlinedButton("↑", enabled = enabled, onClick = { update(selectedIndex) { it.copy(y = it.y - step) } }, modifier = Modifier.semantics { contentDescription = moveUp })
                    DarkOutlinedButton("↓", enabled = enabled, onClick = { update(selectedIndex) { it.copy(y = it.y + step) } }, modifier = Modifier.semantics { contentDescription = moveDown })
                    DarkOutlinedButton(stringResource(R.string.doc_smaller), enabled = enabled, onClick = { update(selectedIndex) { it.scaledAboutCentre(0.92f) } })
                    DarkOutlinedButton(stringResource(R.string.doc_larger), enabled = enabled, onClick = { update(selectedIndex) { it.scaledAboutCentre(1.08f) } })
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    DarkTextButton(stringResource(R.string.common_cancel), onClick = close)
                    AccentButton(stringResource(R.string.common_apply), onClick = { onApply(stack.current) })
                }
            }
        }
    }
}

/** False for a mark that hides something a crop has cut away: it is kept, but there is nothing of it to see or move. */
internal val PageAnnotation.onPage: Boolean get() = x < 1f && y < 1f && x + width > 0f && y + height > 0f

/** Kept on the page; one that already reached past an edge ([was]) may reach as far, so moving it does not cut or shift it. */
internal fun PageAnnotation.keptWithin(was: PageAnnotation): PageAnnotation {
    val left = minOf(0f, was.x); val right = maxOf(1f, was.x + was.width)
    val top = minOf(0f, was.y); val bottom = maxOf(1f, was.y + was.height)
    val w = width.coerceIn(MIN_SIZE, right - left)
    val h = height.coerceIn(MIN_SIZE, bottom - top)
    return copy(width = w, height = h, x = x.coerceIn(left, right - w), y = y.coerceIn(top, bottom - h))
}

private fun PageAnnotation.scaledAboutCentre(factor: Float): PageAnnotation {
    val w = width * factor
    val h = height * factor
    return copy(x = x + (width - w) / 2f, y = y + (height - h) / 2f, width = w, height = h)
}

/** The selected box's four corners on the page (pixels), each with its side in the box's own frame (-1 or 1 on each axis). */
private fun corners(item: PageAnnotation, pageW: Float, pageH: Float): List<Pair<Offset, Offset>> {
    val (cw, ch) = MarkupGeometry.contentSize(item, pageW, pageH)
    val centre = Offset((item.x + item.width / 2f) * pageW, (item.y + item.height / 2f) * pageH)
    return listOf(Offset(-1f, -1f), Offset(1f, -1f), Offset(-1f, 1f), Offset(1f, 1f)).map { side ->
        side to centre + turn(Offset(side.x * cw / 2f, side.y * ch / 2f), item.rotationDegrees)
    }
}

private fun turn(v: Offset, degrees: Float): Offset {
    val r = Math.toRadians(degrees.toDouble())
    val c = cos(r).toFloat()
    val s = sin(r).toFloat()
    return Offset(v.x * c - v.y * s, v.x * s + v.y * c)
}

/**
 * [item] resized by dragging its [side] corner by [delta] (page pixels): both sides change freely and the opposite
 * corner stays put, also on a turned box.
 */
internal fun resizedFromCorner(item: PageAnnotation, side: Offset, delta: Offset, pageW: Float, pageH: Float): PageAnnotation {
    val (cw, ch) = MarkupGeometry.contentSize(item, pageW, pageH)
    val local = turn(delta, -item.rotationDegrees)
    val minW = MIN_SIZE * pageW
    val minH = MIN_SIZE * pageH
    val newW = (cw + side.x * local.x).coerceAtLeast(minW)
    val newH = (ch + side.y * local.y).coerceAtLeast(minH)
    val shift = turn(Offset(side.x * (newW - cw) / 2f, side.y * (newH - ch) / 2f), item.rotationDegrees)
    val cx = item.x + item.width / 2f + shift.x / pageW
    val cy = item.y + item.height / 2f + shift.y / pageH
    return MarkupGeometry.place(item, cx, cy, newW, newH, item.rotationDegrees, pageW, pageH, MIN_SIZE)
}

/** Keeps the editor's boxes and their Undo steps through a recreation as JSON, the same form they are stored in. */
private fun annotationStackSaver() = Saver<androidx.compose.runtime.MutableState<UndoStack<List<PageAnnotation>>>, ArrayList<String>>(
    save = { state ->
        val (snapshots, index) = state.value.snapshots()
        ArrayList<String>().apply { add(index.toString()); snapshots.forEach { add(JsonCodec.encodeAnnotations(it)) } }
    },
    restore = { saved ->
        val index = saved.firstOrNull()?.toIntOrNull() ?: 0
        val snapshots = saved.drop(1).map { JsonCodec.decodeAnnotations(it) }
        mutableStateOf(if (snapshots.isEmpty()) UndoStack(emptyList()) else UndoStack.restore(snapshots, index.coerceIn(0, snapshots.size - 1)))
    }
)

/** Whether [point] (page pixels) is on [item], turned or not. */
private fun hit(item: PageAnnotation, point: Offset, width: Float, height: Float): Boolean {
    val (cw, ch) = MarkupGeometry.contentSize(item, width, height)
    val centre = Offset((item.x + item.width / 2f) * width, (item.y + item.height / 2f) * height)
    val local = turn(point - centre, -item.rotationDegrees)
    return abs(local.x) <= cw / 2f && abs(local.y) <= ch / 2f
}

/** The side of the corner of [item] within [reach] of [point], or null. */
private fun nearCorner(item: PageAnnotation, point: Offset, width: Float, height: Float, reach: Float): Offset? =
    corners(item, width, height).firstOrNull { (_, at) -> hypot(point.x - at.x, point.y - at.y) <= reach }?.first
