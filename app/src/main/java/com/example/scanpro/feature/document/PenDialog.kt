package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.material3.minimumInteractiveComponentSize
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.scanpro.core.ui.StrokeShapes
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.imaging.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.hypot

/** Test tag on the Pen dialog's swatch and width row. */
internal const val PEN_TOOLS_TAG = "pen_tools"

/** Pen colours: ink black, ballpoint blue and correction red. */
private enum class PenColour(val labelRes: Int, val color: Color) {
    BLACK(R.string.doc_pen_black, Color(0xFF1B1B1F)),
    BLUE(R.string.doc_pen_blue, Color(0xFF1A49C9)),
    RED(R.string.doc_pen_red, Color(0xFFD32F2F))
}

/** Pen widths as a fraction of the page width. */
private enum class PenWidth(val labelRes: Int, val size: Float) {
    FINE(R.string.doc_brush_fine, 0.004f),
    MEDIUM(R.string.doc_brush_medium, 0.008f),
    BOLD(R.string.doc_pen_bold, 0.014f)
}

/** One finished stroke: points as fractions of the page, with the pen it was drawn with. */
data class InkStroke(val points: List<NormalizedPoint>, val color: Int, val width: Float)

/**
 * Freehand pen: draw on the page with a finger in one of three colours and widths, then Add. Each colour and width
 * becomes one mark-up box (see [inkAnnotations]), so it can be moved, resized or removed later like any other mark-up.
 */
@Composable
fun PenDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    onApply: (List<PageAnnotation>) -> Unit
) {
    var decodeFailed by remember(imagePath) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = null, imagePath) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeOrientedScaled(imagePath, 1600) }
        decodeFailed = value == null
    }
    // Saved across rotation and theme changes; Back asks before throwing a drawing away.
    val strokes = rememberSaveable(saver = InkStrokesSaver) { mutableStateListOf<InkStroke>() }
    var current by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    val shapes = remember { StrokeShapes() }
    var colour by rememberSaveable { mutableStateOf(PenColour.BLUE) }
    var width by rememberSaveable { mutableStateOf(PenWidth.MEDIUM) }
    val apply = {
        val image = bitmap
        if (image != null) onApply(inkAnnotations(strokes.toList(), image.width.toFloat() / image.height.toFloat()))
    }
    val guard = rememberLeaveGuard({ strokes.isNotEmpty() }, onDismiss, onSave = apply.takeIf { bitmap != null })
    val close = guard::close
    val pagePreview = stringResource(R.string.a11y_page_preview)

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close)) }
                    Text(stringResource(R.string.doc_pen), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    IconButton(enabled = strokes.isNotEmpty(), onClick = { strokes.removeAt(strokes.lastIndex) }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.doc_undo_last_stroke))
                    }
                }
                Text(
                    stringResource(R.string.doc_pen_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val image = bitmap
                    if (image == null) {
                        PagePictureWait(decodeFailed)
                    } else {
                        Canvas(
                            Modifier
                                .aspectRatio(image.width.toFloat() / image.height.toFloat())
                                .semantics { contentDescription = pagePreview }
                                .pointerInput(Unit) {
                                    fun at(x: Float, y: Float) = NormalizedPoint(x / size.width, y / size.height).clamped()
                                    detectTapGestures { strokes += InkStroke(listOf(at(it.x, it.y)), colour.color.toArgb(), width.size) }
                                }
                                .pointerInput(Unit) {
                                    fun at(x: Float, y: Float) = NormalizedPoint(x / size.width, y / size.height).clamped()
                                    detectDragGestures(
                                        onDragStart = { current = listOf(at(it.x, it.y)) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            // A point barely moved from the last is dropped: each one copies the stroke
                                            // so far, which slowed long strokes down (F293).
                                            val point = at(change.position.x, change.position.y)
                                            val last = current.lastOrNull()
                                            if (last == null || hypot(point.x - last.x, point.y - last.y) > 0.002f) current = current + point
                                        },
                                        onDragEnd = {
                                            if (current.isNotEmpty()) strokes += InkStroke(thinPoints(current), colour.color.toArgb(), width.size)
                                            current = emptyList()
                                        },
                                        onDragCancel = { current = emptyList() }
                                    )
                                }
                        ) {
                            drawImage(image.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                            fun draw(points: List<NormalizedPoint>, ink: Color, w: Float, finished: Boolean) {
                                if (points.size == 1) {
                                    drawCircle(ink, radius = w / 2f, center = Offset(points[0].x * size.width, points[0].y * size.height))
                                    return
                                }
                                fun Path.trace() = points.forEachIndexed { i, it ->
                                    if (i == 0) moveTo(it.x * size.width, it.y * size.height) else lineTo(it.x * size.width, it.y * size.height)
                                }
                                val path = if (finished) shapes.of(points, size.width, size.height) { trace() } else Path().apply { trace() }
                                drawPath(path, ink, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                            strokes.forEach { draw(it.points, Color(it.color), it.width * size.width, finished = true) }
                            if (current.isNotEmpty()) draw(current, colour.color, width.size * size.width, finished = false)
                        }
                    }
                }
                // Colour swatches, then widths. A FlowRow: three swatches and three width chips are wider than a 360 dp
                // phone, and in a Row the last chip was cut off; the widths now move to a second line when needed (R61).
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag(PEN_TOOLS_TAG),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    PenColour.entries.forEach { option ->
                        val label = stringResource(option.labelRes)
                        Box(
                            Modifier
                                // The swatch stays 36 dp; the 48 dp minimum is invisible touch area around it.
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(option.color)
                                // A thin ring keeps the black swatch visible on a dark surface.
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .border(3.dp, if (colour == option) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                // selectable, not a bare tap detector: TalkBack's double tap needs a click action to
                                // choose a colour, and announces "selected" for the current one (R61).
                                .selectable(selected = colour == option, role = Role.RadioButton, onClick = { colour = option })
                                .semantics { contentDescription = label }
                        )
                    }
                    }
                    PenWidth.entries.forEach { option ->
                        FilterChip(
                            selected = width == option,
                            onClick = { width = option },
                            label = { Text(stringResource(option.labelRes)) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            shape = CircleShape
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    Button(
                        enabled = strokes.isNotEmpty() && bitmap != null,
                        onClick = apply
                    ) { Text(stringResource(R.string.doc_add)) }
                }
            }
        }
    }
}

/**
 * Turns pen strokes (points as fractions of the page) into INK mark-up: one box per colour and width, just large
 * enough for its strokes and the pen's width, with the points stored as fractions of that box so moving or resizing
 * the box carries the ink along. [pageAspect] is width / height, so the vertical margin matches the horizontal one.
 */
internal fun inkAnnotations(strokes: List<InkStroke>, pageAspect: Float): List<PageAnnotation> =
    strokes.groupBy { it.color to it.width }.map { (pen, group) ->
        val (color, width) = pen
        val padX = width / 2f
        val padY = width / 2f * pageAspect
        val all = group.flatMap { it.points }
        val left = (all.minOf { it.x } - padX).coerceIn(0f, 1f)
        val top = (all.minOf { it.y } - padY).coerceIn(0f, 1f)
        val right = (all.maxOf { it.x } + padX).coerceIn(0f, 1f)
        val bottom = (all.maxOf { it.y } + padY).coerceIn(0f, 1f)
        val w = (right - left).coerceAtLeast(0.01f)
        val h = (bottom - top).coerceAtLeast(0.01f)
        PageAnnotation(
            type = AnnotationType.INK,
            x = left,
            y = top,
            width = w,
            height = h,
            color = color,
            brushSize = width,
            strokes = group.map { stroke -> stroke.points.map { NormalizedPoint((it.x - left) / w, (it.y - top) / h) } }
        )
    }

/** Drops points closer than about a third of a percent of the page to the previous one; finger drags oversample. */
private fun thinPoints(points: List<NormalizedPoint>): List<NormalizedPoint> {
    if (points.size < 3) return points
    val out = mutableListOf(points.first())
    points.drop(1).forEach { p ->
        val last = out.last()
        if (hypot(p.x - last.x, p.y - last.y) >= 0.003f) out += p
    }
    if (out.last() != points.last()) out += points.last()
    return out
}

/** Keeps the pen strokes through a recreation: one entry per stroke, "argb|width|x,y;x,y;…". */
private val InkStrokesSaver = Saver<SnapshotStateList<InkStroke>, List<String>>(
    save = { list -> list.map { s -> "${s.color}|${s.width}|" + s.points.joinToString(";") { "${it.x},${it.y}" } } },
    restore = { saved ->
        mutableStateListOf<InkStroke>().apply {
            saved.forEach { entry ->
                val parts = entry.split('|', limit = 3)
                val color = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
                val width = parts.getOrNull(1)?.toFloatOrNull() ?: return@forEach
                val points = parts.getOrNull(2).orEmpty().split(';').mapNotNull { pair ->
                    val x = pair.substringBefore(',').toFloatOrNull()
                    val y = pair.substringAfter(',').toFloatOrNull()
                    if (x != null && y != null) NormalizedPoint(x, y) else null
                }
                add(InkStroke(points, color, width))
            }
        }
    }
)
