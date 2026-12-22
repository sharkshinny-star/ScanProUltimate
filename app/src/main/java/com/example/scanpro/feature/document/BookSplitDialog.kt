package com.example.scanpro.feature.document

import androidx.compose.foundation.layout.displayCutoutPadding
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.ui.LeaveQuestion
import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.imaging.ImageProcessor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The brightness of [bitmap] on a small grid, for the gutter search. */
private fun lumaOf(bitmap: Bitmap): Triple<IntArray, Int, Int> {
    val scale = min(1f, 400f / bitmap.width)
    val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    val small = if (w == bitmap.width) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    val luma = IntArray(w * h) { i -> val c = px[i]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
    return Triple(luma, w, h)
}

/** Where [image] sits inside a [canvas] when scaled to fit it. */
internal fun fitInside(canvas: Size, image: Size): Rect {
    if (canvas.width <= 0f || canvas.height <= 0f || image.width <= 0f || image.height <= 0f) return Rect.Zero
    val scale = min(canvas.width / image.width, canvas.height / image.height)
    val w = image.width * scale
    val h = image.height * scale
    return Rect(Offset((canvas.width - w) / 2f, (canvas.height - h) / 2f), Size(w, h))
}

private fun DrawScope.drawPart(image: Bitmap, fromX: Int, toX: Int, target: Rect) {
    drawImage(
        image.asImageBitmap(),
        srcOffset = IntOffset(fromX, 0), srcSize = IntSize((toX - fromX).coerceAtLeast(1), image.height),
        dstOffset = IntOffset(target.left.roundToInt(), target.top.roundToInt()), dstSize = IntSize(target.width.roundToInt().coerceAtLeast(1), target.height.roundToInt().coerceAtLeast(1))
    )
}

/**
 * Choose where a two-page spread is cut (S14): the line starts at the fold the app finds, drag it or use the slider,
 * and the two pages it will make are shown beside each other as it moves.
 */
@Composable
fun BookSplitDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    // Three states: still loading (null, not failed), loaded, or failed. Without the third, a page that cannot be
    // decoded left "Loading page" on screen for ever.
    var decodeFailed by remember(imagePath) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(initialValue = null, imagePath) {
        value = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(imagePath, 1400) }.getOrNull() }
        if (value == null) decodeFailed = true
    }
    val found by produceState<Float?>(initialValue = null, bitmap) {
        val image = bitmap ?: return@produceState
        value = withContext(Dispatchers.Default) { runCatching { lumaOf(image).let { (l, w, h) -> BookGutter.find(l, w, h) } }.getOrNull() }
    }
    BookSplitEditor(bitmap, decodeFailed, found, onDismiss, onConfirm)
}

@Composable
internal fun BookSplitEditor(
    bitmap: Bitmap?,
    decodeFailed: Boolean,
    /** The fold the finder saw, as a fraction of the width; the line starts there unless the user has moved it. */
    found: Float?,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    val splitPosition = stringResource(R.string.doc_split_position)
    var fraction by rememberSaveable { mutableFloatStateOf(0.5f) }
    var moved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(found) { if (found != null && !moved) fraction = found }
    val pagePreview = stringResource(R.string.a11y_page_preview)
    val lineColour = Color(0xFF2FD6A6)
    // The line moved away from where it started (the fold found, or the middle) is asked about, as in every other editor.
    val split = { onConfirm(fraction) }
    val guard = rememberLeaveGuard({ moved && fraction != (found ?: 0.5f) }, onDismiss, onSave = split.takeIf { bitmap != null })

    Dialog(onDismissRequest = guard::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = guard::close, modifier = Modifier.size(48.dp).testTag("split-close")) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                    }
                    Text(
                        stringResource(R.string.doc_split_book_spread),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }
                    )
                }
                Text(
                    stringResource(if (found != null && !moved) R.string.doc_split_gutter_found else R.string.doc_split_book_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
                // The whole spread with its draggable line fills what is left; the halves and the button have fixed sizes.
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 120.dp)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .testTag("split-spread"),
                    contentAlignment = Alignment.Center
                ) {
                    val image = bitmap
                    if (image != null) {
                        Canvas(
                            Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                                .semantics { contentDescription = pagePreview }
                                // The line follows the finger across the picture itself, so no RTL flip here; the slider is the non-drag way.
                                .pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, amount ->
                                        change.consume()
                                        val fit = fitInside(Size(size.width.toFloat(), size.height.toFloat()), Size(image.width.toFloat(), image.height.toFloat()))
                                        if (fit.width > 0f) {
                                            moved = true
                                            fraction = (fraction + amount / fit.width).coerceIn(0.1f, 0.9f)
                                        }
                                    }
                                }
                        ) {
                            val fit = fitInside(size, Size(image.width.toFloat(), image.height.toFloat()))
                            drawPart(image, 0, image.width, fit)
                            val x = fit.left + fit.width * fraction
                            drawLine(Color.Black.copy(alpha = 0.6f), Offset(x, fit.top), Offset(x, fit.bottom), strokeWidth = 7.dp.toPx())
                            drawLine(lineColour, Offset(x, fit.top), Offset(x, fit.bottom), strokeWidth = 3.dp.toPx())
                        }
                    } else if (decodeFailed) {
                        Text(stringResource(R.string.err_could_not_decode_page), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                    } else {
                        FileLoadingAnimation(Modifier.padding(16.dp))
                    }
                }
                Slider(
                    value = fraction,
                    onValueChange = { moved = true; fraction = it },
                    valueRange = 0.1f..0.9f,
                    modifier = Modifier.semantics { contentDescription = splitPosition }
                )
                // The two pages the cut will make, live.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(R.string.doc_split_page_a to true, R.string.doc_split_page_b to false).forEach { (label, left) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = TextAlign.Center)
                            Canvas(
                                Modifier
                                    .fillMaxWidth()
                                    .requiredHeight(96.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .testTag(if (left) "split-half-a" else "split-half-b")
                            ) {
                                val image = bitmap ?: return@Canvas
                                val cut = (image.width * fraction).roundToInt().coerceIn(1, image.width - 1)
                                val from = if (left) 0 else cut
                                val to = if (left) cut else image.width
                                val fit = fitInside(size, Size((to - from).toFloat(), image.height.toFloat()))
                                drawPart(image, from, to, fit)
                            }
                        }
                    }
                }
                Button(
                    enabled = bitmap != null,
                    onClick = split,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp).testTag("split-confirm")
                ) { Text(stringResource(R.string.doc_split_into_two), textAlign = TextAlign.Center) }
            }
        }
    }
}
