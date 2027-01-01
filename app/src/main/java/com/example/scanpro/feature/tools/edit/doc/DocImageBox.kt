package com.example.scanpro.feature.tools.edit.doc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.doc.DocRect
import java.io.File
import java.util.UUID
import com.example.scanpro.imaging.doc.image
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val DOC_IMAGE_TAG = "doc_image_"
internal const val DOC_IMAGE_FRAME_TAG = "doc_image_frame"
internal const val DOC_IMAGE_HANDLE_TAG = "doc_image_handle_"
internal const val DOC_IMAGE_BAR_TAG = "doc_image_bar"

/** Where a picture in hand may go (display points on a page [pageWidth] by [pageHeight]): plain arithmetic, tested by itself. */
internal object DocImageMove {
    /** No side of a picture is made shorter than this. */
    const val MIN_SIDE = 12f

    /** The corners, as the handles are numbered: top left, top right, bottom left, bottom right. */
    const val TOP_LEFT = 0
    const val TOP_RIGHT = 1
    const val BOTTOM_LEFT = 2
    const val BOTTOM_RIGHT = 3

    /** [rect] moved by [dx], [dy], kept whole on the page. */
    fun moved(rect: DocRect, dx: Float, dy: Float, pageWidth: Float, pageHeight: Float): DocRect {
        val left = (rect.left + dx).coerceIn(0f, max(0f, pageWidth - rect.width))
        val top = (rect.top + dy).coerceIn(0f, max(0f, pageHeight - rect.height))
        return DocRect(left, top, left + rect.width, top + rect.height)
    }

    /**
     * [rect] with its [corner] dragged by [dx], [dy]: the opposite corner stays where it is and the proportions are
     * kept (the drag counts along the diagonal). Not smaller than [MIN_SIDE] on its shorter side, not past the page.
     */
    fun resized(rect: DocRect, corner: Int, dx: Float, dy: Float, pageWidth: Float, pageHeight: Float): DocRect {
        val w = rect.width
        val h = rect.height
        if (w <= 0f || h <= 0f) return rect
        val left = corner == TOP_LEFT || corner == BOTTOM_LEFT
        val top = corner == TOP_LEFT || corner == TOP_RIGHT
        val anchorX = if (left) rect.right else rect.left
        val anchorY = if (top) rect.bottom else rect.top
        // The diagonal from the fixed corner to the dragged one, and how far along it the finger now is.
        val vx = if (left) -w else w
        val vy = if (top) -h else h
        var s = ((vx + dx) * vx + (vy + dy) * vy) / (vx * vx + vy * vy)
        val roomX = if (left) anchorX else pageWidth - anchorX
        val roomY = if (top) anchorY else pageHeight - anchorY
        val least = MIN_SIDE / min(w, h)
        s = s.coerceIn(min(least, 1f), max(min(roomX / w, roomY / h), min(least, 1f)))
        val nw = w * s
        val nh = h * s
        val x0 = if (left) anchorX - nw else anchorX
        val y0 = if (top) anchorY - nh else anchorY
        return DocRect(x0, y0, x0 + nw, y0 + nh)
    }

    /** The box of a picture [aspect] wide for its height put in place of the one in [rect]: as large as fits in it, in its middle. */
    fun fitted(rect: DocRect, aspect: Float): DocRect {
        if (aspect <= 0f || rect.width <= 0f || rect.height <= 0f) return rect
        val w = min(rect.width, rect.height * aspect)
        val h = w / aspect
        val x = rect.centreX - w / 2f
        val y = rect.centreY - h / 2f
        return DocRect(x, y, x + w, y + h)
    }
}

private val HANDLE_TARGET = 48.dp
private val HANDLE_DOT = 14.dp
/** How far a handle's touch target reaches over the picture's corner: the rest lies outside, so a small picture can still be moved by its middle. */
private val HANDLE_INSIDE = 12.dp

/**
 * The frame round the picture in hand, over the page ([scale]: pixels to the point): a drag inside moves it, a drag on
 * a corner dot resizes it with its proportions kept. [box] is where the frame is now and [onBox] follows the finger;
 * [onPlace] is called once when it lifts, with the picture's new place. The outline and dots are in the accent that
 * shows on white paper in both themes.
 */
@Composable
internal fun DocImageFrame(
    image: DocImage, box: DocRect, pageWidth: Float, pageHeight: Float, scale: Float,
    onBox: (DocRect) -> Unit, onPlace: (DocRect) -> Unit
) {
    val density = LocalDensity.current
    val accent = onPaperAccent()
    val now by rememberUpdatedState(box)
    val follow by rememberUpdatedState(onBox)
    val place by rememberUpdatedState(onPlace)
    val description = stringResource(R.string.doc_image_selected)
    Box(
        Modifier
            .offset { IntOffset((box.left * scale).roundToInt(), (box.top * scale).roundToInt()) }
            .size(with(density) { (box.width * scale).toDp() }, with(density) { (box.height * scale).toDp() })
            .border(2.dp, accent)
            .testTag(DOC_IMAGE_FRAME_TAG)
            .semantics { contentDescription = description }
            .pointerInput(image.id, scale, pageWidth, pageHeight) {
                // Where the drag has brought it, kept here: several moves can come before the frame is drawn again.
                var at = now
                detectDragGestures(
                    onDragStart = { at = now }, onDragEnd = { place(at) }, onDragCancel = { place(at) }
                ) { change, drag ->
                    change.consume()
                    at = DocImageMove.moved(at, drag.x / scale, drag.y / scale, pageWidth, pageHeight)
                    follow(at)
                }
            }
    )
    val target = with(density) { HANDLE_TARGET.toPx() }
    val inside = with(density) { HANDLE_INSIDE.toPx() }
    val handle = stringResource(R.string.doc_image_resize)
    for (corner in 0..3) {
        val left = corner == DocImageMove.TOP_LEFT || corner == DocImageMove.BOTTOM_LEFT
        val top = corner == DocImageMove.TOP_LEFT || corner == DocImageMove.TOP_RIGHT
        val cx = (if (left) box.left else box.right) * scale
        val cy = (if (top) box.top else box.bottom) * scale
        // The target's own corner nearest the picture lies [HANDLE_INSIDE] inside the picture's corner.
        val x = if (left) cx + inside - target else cx - inside
        val y = if (top) cy + inside - target else cy - inside
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .requiredSize(HANDLE_TARGET)
                .testTag(DOC_IMAGE_HANDLE_TAG + corner)
                .semantics { contentDescription = handle }
                .pointerInput(image.id, corner, scale, pageWidth, pageHeight) {
                    var start = now
                    var at = now
                    var dragged = Offset.Zero
                    detectDragGestures(
                        onDragStart = { start = now; at = now; dragged = Offset.Zero },
                        onDragEnd = { place(at) }, onDragCancel = { place(at) }
                    ) { change, drag ->
                        change.consume()
                        dragged += drag
                        at = DocImageMove.resized(start, corner, dragged.x / scale, dragged.y / scale, pageWidth, pageHeight)
                        follow(at)
                    }
                },
            contentAlignment = when (corner) {
                DocImageMove.TOP_LEFT -> Alignment.BottomEnd
                DocImageMove.TOP_RIGHT -> Alignment.BottomStart
                DocImageMove.BOTTOM_LEFT -> Alignment.TopEnd
                else -> Alignment.TopStart
            }
        ) {
            // The dot sits on the picture's corner itself.
            val nudge = with(density) { (inside - HANDLE_DOT.toPx() / 2f).roundToInt() }
            Box(
                Modifier.offset { IntOffset(if (left) -nudge else nudge, if (top) -nudge else nudge) }
                    .requiredSize(HANDLE_DOT).clip(CircleShape).background(Color.White).border(2.dp, accent, CircleShape)
            )
        }
    }
}

private val BAR_TARGET = 48.dp

/**
 * The bar shown while a picture is in hand, where the formatting bar is while typing: one row 48 dp high, never taller
 * at large text sizes, with Replace, Delete and Done as 48 dp buttons that say what they are to a screen reader.
 */
@Composable
internal fun DocImageBar(onReplace: () -> Unit, onDelete: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().requiredHeight(BAR_TARGET).testTag(DOC_IMAGE_BAR_TAG),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarButton(Icons.Default.AddPhotoAlternate, R.string.doc_image_replace, onReplace)
                BarButton(Icons.Default.Delete, R.string.doc_image_delete, onDelete)
            }
            BarButton(Icons.Default.Check, R.string.common_done, onDone)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, description: Int, onClick: () -> Unit) {
    val text = stringResource(description)
    Box(
        Modifier.requiredSize(BAR_TARGET).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = text },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
}

/** A picture not yet in the page's own picture: [shown] is how that has it, in the box it is seen in there (null: not at all), [now] how it is to be, [at] where (the frame's box while it is dragged). */
internal class PendingImage(val shown: DocImage?, val now: DocImage, val at: DocRect)

/**
 * Pictures moved, resized, replaced or deleted since the picture of the page was made, painted over it until the
 * re-cut page arrives: paper where each one was, and the picture itself where it is now, taken from the page as it was
 * first drawn ([first], in which it lies at [firstRects]) or, for a replacement, from its file.
 */
@Composable
internal fun DocImagesPending(pending: List<PendingImage>, first: Bitmap?, firstRects: Map<Int, DocRect>, pageWidth: Float, scale: Float) {
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    val files = pending.filter { !it.now.deleted }.mapNotNull { it.now.replacement }.distinct()
    LaunchedEffect(files) {
        for (path in files) if (path !in thumbs) withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }?.let { thumbs[path] = it }
    }
    val whole = remember(first) { first?.asImageBitmap() }
    val frame = onPaperAccent()
    Canvas(Modifier.fillMaxSize()) {
        fun topLeft(r: DocRect) = Offset(r.left * scale, r.top * scale)
        fun sizeOf(r: DocRect) = Size(r.width * scale, r.height * scale)
        for (p in pending) p.shown?.takeIf { !it.deleted }?.let { drawRect(Color.White, topLeft(it.rect), sizeOf(it.rect)) }
        for (p in pending) {
            if (p.now.deleted) continue
            val to = IntOffset((p.at.left * scale).roundToInt(), (p.at.top * scale).roundToInt())
            val toSize = IntSize((p.at.width * scale).roundToInt().coerceAtLeast(1), (p.at.height * scale).roundToInt().coerceAtLeast(1))
            val replaced = p.now.replacement?.let { thumbs[it] }
            val from = firstRects[p.now.id]
            if (replaced != null) drawImage(replaced, dstOffset = to, dstSize = toSize)
            else if (p.now.replacement == null && whole != null && from != null) {
                val k = whole.width / pageWidth
                val x = (from.left * k).roundToInt().coerceIn(0, whole.width - 1)
                val y = (from.top * k).roundToInt().coerceIn(0, whole.height - 1)
                val w = (from.width * k).roundToInt().coerceIn(1, whole.width - x)
                val h = (from.height * k).roundToInt().coerceIn(1, whole.height - y)
                drawImage(whole, srcOffset = IntOffset(x, y), srcSize = IntSize(w, h), dstOffset = to, dstSize = toSize)
            } else drawRect(frame.copy(alpha = 0.5f), topLeft(p.at), sizeOf(p.at), style = Stroke(2f))
        }
    }
}

/** A picture chosen on the phone to put in place of one in the PDF. */
internal object DocImagePick {
    /** The longer side a chosen picture is kept at, at most (a page is seldom printed finer than this). */
    const val MAX_EDGE = 2400

    /** How long a chosen picture waits for the document to be read. */
    const val MODEL_WAIT_MS = 30_000L

    /**
     * Puts the chosen picture [made] (from [copyIn]) in place of picture [id] of [page]. The app may have been ended
     * while the phone's chooser was open; the choice then arrives while the document is being read again, and this
     * waits for it ([ready]). False when there is nothing to put or no such picture to replace: the copy is
     * then deleted, so it does not stay in the session's folder.
     */
    suspend fun put(vm: DocEditViewModel, page: Int, id: Int, made: Pair<File, Float>?, waitMs: Long = MODEL_WAIT_MS, writing: () -> Boolean = { false }): Boolean {
        if (made == null) return false
        ready(vm, waitMs, writing)
        val now = vm.model?.image(page, id)?.takeIf { it.lock == null && !it.deleted }
        if (now == null) {
            withContext(Dispatchers.IO) { made.first.delete() }
            return false
        }
        vm.replaceImage(page, id, made.first.path, DocImageMove.fitted(now.rect, made.second))
        return true
    }

    /**
     * Waits (up to [waitMs]) until the document is read and no working copy is being [writing]: that copy then takes the place
     * of the changes so far, and a picture put in meanwhile went with them without a word (F1058).
     */
    suspend fun ready(vm: DocEditViewModel, waitMs: Long = MODEL_WAIT_MS, writing: () -> Boolean) {
        var waited = 0L
        while ((vm.model == null && !vm.failed || writing()) && waited < waitMs) { delay(50); waited += 50 }
    }

    /** A new PNG in [dir] as [write] makes it, and its width over its height; null when it cannot be made. */
    fun made(dir: File, write: (File) -> Unit): Pair<File, Float>? {
        val file = File(dir, UUID.randomUUID().toString() + ".png")
        return runCatching {
            dir.mkdirs()
            write(file)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            check(bounds.outWidth > 0 && bounds.outHeight > 0)
            file to bounds.outWidth.toFloat() / bounds.outHeight
        }.onFailure { file.delete() }.getOrNull()
    }

    /**
     * Copies the picture at [uri] into [dir] the right way up and no larger than [MAX_EDGE]: as a JPEG, or as a PNG
     * when it has see-through parts. Gives the file and its width over its height; null when it cannot be read.
     */
    suspend fun copyIn(context: Context, uri: Uri, dir: File): Pair<File, Float>? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = PdfAddImageTools.loadPicture(context, uri, MAX_EDGE) ?: return@runCatching null
            try {
                dir.mkdirs()
                val clear = PdfAddImageTools.hasSeeThroughPixels(bitmap)
                val file = File(dir, UUID.randomUUID().toString() + if (clear) ".png" else ".jpg")
                file.outputStream().use { bitmap.compress(if (clear) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }
                file to bitmap.width.toFloat() / bitmap.height
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }
}
