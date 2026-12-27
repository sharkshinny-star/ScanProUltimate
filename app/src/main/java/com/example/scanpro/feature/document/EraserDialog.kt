package com.example.scanpro.feature.document

import com.example.scanpro.core.designsystem.scenes.PagePictureWait
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.foundation.layout.displayCutoutPadding
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.imaging.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import kotlin.math.hypot

private enum class Brush(val labelRes: Int, val size: Float) {
    SMALL(R.string.doc_brush_fine, 0.015f),
    MEDIUM(R.string.doc_brush_medium, 0.03f),
    LARGE(R.string.doc_brush_wide, 0.06f)
}

/**
 * Eraser: brush over stains, pen marks or handwriting, and on Apply they are filled in from the paper around
 * them. Strokes are kept as fractions of the page, so they land in the same place on the full-size page.
 */
internal const val ERASER_TOOLS_TAG = "eraser_tools"

@Composable
fun EraserDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    /** Strokes grouped by brush size (a fraction of the page width). */
    onApply: (Map<Float, List<List<NormalizedPoint>>>) -> Unit
) {
    var decodeFailed by remember(imagePath) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = null, imagePath) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeOrientedScaled(imagePath, 1600) }
        decodeFailed = value == null
    }
    // Each finished stroke with the brush it was drawn with; Apply sends one eraser per brush size.
    // Saved across rotation and theme changes, so the dialog never reopens with its strokes silently gone.
    val strokes = rememberSaveable(saver = StrokesSaver) { mutableStateListOf<Pair<Brush, List<NormalizedPoint>>>() }
    var current by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var brush by rememberSaveable { mutableStateOf(Brush.MEDIUM) }
    // Back, the arrow and any other way out ask first once something was painted.
    val apply = { onApply(strokes.groupBy({ it.first.size }, { it.second })) }
    val guard = rememberLeaveGuard({ strokes.isNotEmpty() }, onDismiss, onSave = apply)
    val close = guard::close
    val ink = Color(0xFFFF5252).copy(alpha = 0.55f)
    val pagePreview = stringResource(R.string.a11y_page_preview)

    // Edge to edge like the rest of the app: the editor draws behind the bars and pads its own content.
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_close)) }
                    Text(stringResource(R.string.doc_eraser), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    IconButton(enabled = strokes.isNotEmpty(), onClick = { strokes.removeAt(strokes.lastIndex) }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.doc_undo_last_stroke))
                    }
                }
                Text(
                    stringResource(R.string.doc_eraser_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                // The page sits on a tonal desk, like the editor's own preview.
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
                                    detectTapGestures { strokes += brush to listOf(at(it.x, it.y)) }
                                }
                                .pointerInput(Unit) {
                                    fun at(x: Float, y: Float) = NormalizedPoint(x / size.width, y / size.height).clamped()
                                    detectDragGestures(
                                        onDragStart = { current = listOf(at(it.x, it.y)) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            current = current + at(change.position.x, change.position.y)
                                        },
                                        onDragEnd = {
                                            if (current.isNotEmpty()) strokes += brush to simplify(current)
                                            current = emptyList()
                                        },
                                        onDragCancel = { current = emptyList() }
                                    )
                                }
                        ) {
                            drawImage(image.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                            fun draw(points: List<NormalizedPoint>, width: Float) {
                                val px = points.map { androidx.compose.ui.geometry.Offset(it.x * size.width, it.y * size.height) }
                                if (px.size == 1) {
                                    drawCircle(ink, radius = width / 2f, center = px[0])
                                } else {
                                    val path = Path().apply {
                                        moveTo(px[0].x, px[0].y)
                                        px.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(path, ink, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                            strokes.forEach { (b, points) -> draw(points, b.size * size.width) }
                            if (current.isNotEmpty()) draw(current, brush.size * size.width)
                        }
                    }
                }
                // A FlowRow: the label plus three chips is wider than a 360 dp phone at large text; it wraps instead of cutting (R147).
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag(ERASER_TOOLS_TAG),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.doc_brush), style = MaterialTheme.typography.labelLarge)
                    Brush.entries.forEach { option ->
                        FilterChip(selected = brush == option, onClick = { brush = option }, label = { Text(stringResource(option.labelRes)) }, colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ), shape = CircleShape)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    Button(
                        enabled = strokes.isNotEmpty(),
                        onClick = apply
                    ) { Text(stringResource(R.string.doc_erase)) }
                }
            }
        }
    }
}

/** Keeps the painted strokes through a recreation: one entry per stroke, "BRUSH|x,y;x,y;…". */
private val StrokesSaver = Saver<SnapshotStateList<Pair<Brush, List<NormalizedPoint>>>, List<String>>(
    save = { list -> list.map { (brush, points) -> brush.name + "|" + points.joinToString(";") { "${it.x},${it.y}" } } },
    restore = { saved ->
        mutableStateListOf<Pair<Brush, List<NormalizedPoint>>>().apply {
            saved.forEach { entry ->
                val brush = runCatching { Brush.valueOf(entry.substringBefore('|')) }.getOrNull() ?: return@forEach
                val points = entry.substringAfter('|').split(';').mapNotNull { pair ->
                    val x = pair.substringBefore(',').toFloatOrNull()
                    val y = pair.substringAfter(',').toFloatOrNull()
                    if (x != null && y != null) NormalizedPoint(x, y) else null
                }
                add(brush to points)
            }
        }
    }
)

/** Drops points closer than about half a percent of the page to the previous one; finger drags oversample. */
private fun simplify(points: List<NormalizedPoint>): List<NormalizedPoint> {
    if (points.size < 3) return points
    val out = mutableListOf(points.first())
    points.drop(1).forEach { p ->
        val last = out.last()
        if (hypot(p.x - last.x, p.y - last.y) >= 0.004f) out += p
    }
    if (out.last() != points.last()) out += points.last()
    return out
}
