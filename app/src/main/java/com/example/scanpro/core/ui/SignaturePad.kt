package com.example.scanpro.core.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.Eyebrow
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.imaging.ImageProcessor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.platform.LocalDensity

/** Ink name resource and colour. */
val InkColors = listOf(
    R.string.doc_ink_black to Color(0xFF111111),
    R.string.doc_ink_blue to Color(0xFF1A3FB8),
    R.string.tools_watermark_color_red to Color(0xFFD32F2F),
    R.string.tools_watermark_color_grey to Color(0xFF757575)
)

/**
 * Draw a signature, or tap one saved earlier. New signatures are kept for next time unless unticked;
 * long-press a saved one to delete it.
 */
@Composable
fun SignaturePadDialog(
    saved: List<File> = emptyList(),
    onUseSaved: (File) -> Unit = {},
    onDeleteSaved: (File) -> Unit = {},
    onDismiss: () -> Unit,
    onConfirm: (signature: Bitmap, keep: Boolean) -> Unit
) {
    // Saved: turning the phone used to wipe a signature being drawn (F293).
    var strokes by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = StrokesSaver) { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var ink by remember { mutableStateOf(InkColors.first().second) }
    var keep by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<File?>(null) }
    val padDescription = stringResource(R.string.a11y_signature_pad)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.doc_add_signature)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (saved.isNotEmpty()) {
                    Eyebrow(stringResource(R.string.doc_saved_signatures), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                    ) {
                        items(saved, key = { it.absolutePath }, contentType = { "signature_item" }) { file ->
                            SavedSignature(file, onClick = { onUseSaved(file) }, onLongClick = { deleting = file })
                        }
                    }
                }
                Text(
                    if (saved.isEmpty()) stringResource(R.string.doc_sign_below)
                    else stringResource(R.string.doc_or_draw_new),
                    style = MaterialTheme.typography.bodySmall
                )
                Canvas(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .semantics { contentDescription = padDescription }
                        .onSizeChanged { padSize = it }
                        // A tap is a dot (the dot on an i, a full stop): shorter than the touch slop, it used to vanish.
                        .pointerInput(Unit) {
                            detectTapGestures { point ->
                                strokes = strokes + listOf(listOf(point, point))
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    strokes = strokes + listOf(listOf(start))
                                },
                                onDrag = { change, _ ->
                                    if (strokes.isNotEmpty()) {
                                        val updated = strokes.toMutableList()
                                        updated[updated.lastIndex] = updated.last() + change.position
                                        strokes = updated
                                    }
                                }
                            )
                        }
                ) {
                    strokes.forEach { stroke ->
                        for (i in 1 until stroke.size) {
                            drawLine(
                                color = ink,
                                start = stroke[i - 1],
                                end = stroke[i],
                                strokeWidth = 4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
                InkColourRow(
                    presets = InkColors,
                    selected = ink,
                    onSelect = { ink = it },
                    modifier = Modifier.padding(top = 8.dp)
                )
                // Its own full-width row: squeezed beside the swatches the label wrapped one letter per line.
                Row(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(value = keep, role = Role.Checkbox, onValueChange = { keep = it })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = keep, onCheckedChange = null, modifier = Modifier.padding(end = 4.dp))
                    Column {
                        Text(stringResource(R.string.doc_save_for_next_time), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.doc_save_for_next_time_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            val strokePx = with(LocalDensity.current) { 4.dp.toPx() }
            TextButton(
                enabled = strokes.any { it.size > 1 } && padSize.width > 0,
                onClick = {
                    // The same width as drawn on the pad: a fixed 6px made the placed signature half as thick on a 3x phone.
                    onConfirm(signatureBitmap(strokes, padSize, ink.toArgb(), strokePx), keep)
                }
            ) { Text(stringResource(R.string.doc_place_signature)) }
        },
        dismissButton = {
            TextButton(onClick = {
                if (strokes.isEmpty()) onDismiss() else strokes = emptyList()
            }) {
                Text(if (strokes.isEmpty()) stringResource(R.string.common_cancel) else stringResource(R.string.doc_clear))
            }
        }
    )

    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.doc_delete_saved_signature)) },
            text = {
                Column(
                    Modifier.verticalScroll(
                    rememberScrollState()
                )) { Text(stringResource(R.string.doc_delete_saved_signature_message)) }
            },
            confirmButton = { TextButton(onClick = { onDeleteSaved(file); deleting = null }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun SavedSignature(file: File, onClick: () -> Unit, onLongClick: () -> Unit) {
    val image by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeScaled(file.absolutePath, 400) }
    }
    Box(
        modifier = Modifier
            .size(width = 110.dp, height = 56.dp)
            .background(Color.White, RoundedCornerShape(10.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClickLabel = stringResource(R.string.doc_place_this_signature), onLongClickLabel = stringResource(R.string.common_delete), onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        image?.let {
            Image(it.asImageBitmap(), contentDescription = stringResource(R.string.doc_saved_signature), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun signatureBitmap(strokes: List<List<Offset>>, size: IntSize, inkColor: Int, strokePx: Float = 6f): Bitmap {
    val width = size.width.coerceAtLeast(1)
    val height = size.height.coerceAtLeast(1)
    val bitmap = createBitmap(width, height)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(AndroidColor.TRANSPARENT)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
        strokeWidth = strokePx
    }
    strokes.forEach { stroke ->
        for (i in 1 until stroke.size) {
            canvas.drawLine(
                stroke[i - 1].x,
                stroke[i - 1].y,
                stroke[i].x,
                stroke[i].y,
                paint
            )
        }
    }
    // Crop to the ink plus a margin, so blank pad space doesn't shrink the signature on the page.
    val points = strokes.flatten()
    if (points.isEmpty()) return bitmap
    val margin = paint.strokeWidth * 2
    val left = (points.minOf { it.x } - margin).toInt().coerceIn(0, width - 1)
    val top = (points.minOf { it.y } - margin).toInt().coerceIn(0, height - 1)
    val right = (points.maxOf { it.x } + margin).toInt().coerceIn(left + 1, width)
    val bottom = (points.maxOf { it.y } + margin).toInt().coerceIn(top + 1, height)
    val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    if (cropped !== bitmap) bitmap.recycle()
    return cropped
}

/** Strokes as one array: each stroke's point count, then its points' x and y. */
private val StrokesSaver = Saver<List<List<Offset>>, FloatArray>(
    save = { strokes ->
        val out = ArrayList<Float>()
        strokes.forEach { stroke ->
            out += stroke.size.toFloat()
            stroke.forEach { out += it.x; out += it.y }
        }
        out.toFloatArray()
    },
    restore = { a ->
        val strokes = ArrayList<List<Offset>>()
        var i = 0
        while (i < a.size) {
            val n = a[i].toInt(); i++
            if (n < 0 || i + n * 2 > a.size) break
            strokes += List(n) { k -> Offset(a[i + k * 2], a[i + k * 2 + 1]) }
            i += n * 2
        }
        strokes
    }
)
