package com.example.scanpro.feature.document

import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.AccentButton
import com.example.scanpro.core.designsystem.DarkChrome
import com.example.scanpro.core.designsystem.DarkTextButton
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.ui.DarkDialogBars
import com.example.scanpro.core.ui.detectEditorGestures
import com.example.scanpro.imaging.BlankAreaFinder
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.TEXT_SIZE_SHARE
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.TextPlacement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal const val TEXT_PLACE_PAGE_TAG = "text_place_page"
internal const val TEXT_PLACE_BOX_TAG = "text_place_box"
internal const val TEXT_PLACE_FIELD_TAG = "text_place_field"
internal const val TEXT_PLACE_ADD_TAG = "text_place_add"

/** The text colours offered, with their spoken names. */
internal val TEXT_COLOURS = listOf(
    PageAnnotation.DEFAULT_TEXT_COLOR to R.string.doc_pen_black,
    0xFF1A49C9.toInt() to R.string.doc_pen_blue,
    0xFFC62828.toInt() to R.string.doc_pen_red
)

/** A new text box's height as a share of the page's: text about 2.3% of the page tall. */
private const val START_HEIGHT = 0.045f
private const val MIN_HEIGHT = 0.015f
private const val MAX_HEIGHT = 0.25f
private const val START_WIDTH = 0.4f

/** The page, what is on it, and where new text fits best. Loaded once, off the main thread. */
private class PlacementPage(
    val image: Bitmap?,
    /** The rendered page's own size in pixels: the preview draws the text at this size, as the renderer will. */
    val width: Int,
    val height: Int,
    val ink: BooleanArray?,
    val occupied: List<BlankAreaFinder.Area>
)

/**
 * Add text on a page (S3): the page is shown with a text box already dropped in its largest blank area (never over
 * words, ink or mark-up); the user types straight into the box, drags or pinches it to move and size it, and picks a
 * size and colour. The preview is drawn by the page renderer's own text code at the page's real size, so the saved
 * text is exactly what was placed.
 */
@Composable
internal fun TextPlacementDialog(
    loadPage: suspend () -> File,
    words: List<OcrWord>,
    annotations: List<PageAnnotation>,
    onDismiss: () -> Unit,
    onAdd: (String, TextPlacement) -> Unit
) {
    var text by rememberSaveable { mutableStateOf("") }
    var x by rememberSaveable { mutableFloatStateOf(-1f) }
    var y by rememberSaveable { mutableFloatStateOf(-1f) }
    var w by rememberSaveable { mutableFloatStateOf(START_WIDTH) }
    var h by rememberSaveable { mutableFloatStateOf(START_HEIGHT) }
    var colour by rememberSaveable { mutableIntStateOf(PageAnnotation.DEFAULT_TEXT_COLOR) }
    // Until the box is moved by hand it follows the text: it widens as words are typed and finds blank space again.
    var placedByHand by rememberSaveable { mutableStateOf(false) }
    var sizedByHand by rememberSaveable { mutableStateOf(false) }
    val page by produceState<PlacementPage?>(null) {
        value = withContext(Dispatchers.IO) { loadPlacementPage(loadPage, words, annotations) }
    }
    val add = { onAdd(text.trim(), TextPlacement(x, y, w, h, colour)) }
    val guard = rememberLeaveGuard({ text.isNotBlank() }, onDismiss, onSave = add.takeIf { page != null })
    val close = guard::close

    fun clampBox() {
        h = h.coerceIn(MIN_HEIGHT, MAX_HEIGHT)
        w = w.coerceIn(0.08f, 1f)
        x = x.coerceIn(0f, 1f - w)
        y = y.coerceIn(0f, 1f - h)
    }

    /** Puts the box where the finder says, shrinking it to the blank area found. */
    fun autoPlace(p: PlacementPage) {
        val spot = BlankAreaFinder.find(p.occupied, p.ink, w, h) ?: run { if (x < 0f) { x = 0.08f; y = 0.08f }; clampBox(); return }
        x = spot.left; y = spot.top; w = spot.width; h = spot.height
        clampBox()
    }

    // Width that fits the typed words on one line at the box's text size (within the page), as the renderer sizes it.
    fun fitWidth(p: PlacementPage) {
        if (sizedByHand) return
        val box = RectF(0f, 0f, 1f, h * p.height)
        val paint = ImageProcessor.textPaint(PageAnnotation(type = AnnotationType.TEXT, x = 0f, y = 0f, width = 1f, height = h), box)
        val needed = (paint.measureText(text.ifBlank { " " }) + paint.textSize * 0.6f) / p.width
        w = max(needed, if (text.isBlank()) START_WIDTH else 0.12f).coerceAtMost(0.92f)
    }

    // First drop, and again as words are typed until the box is moved by hand.
    LaunchedEffect(text, page) {
        val p = page ?: return@LaunchedEffect
        fitWidth(p)
        if (!placedByHand || x < 0f) autoPlace(p) else clampBox()
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LeaveQuestion(guard)
        DarkDialogBars()
        Surface(Modifier.fillMaxSize(), color = DarkChrome.backdrop) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.Default.Close, stringResource(R.string.common_cancel), tint = DarkChrome.text)
                    }
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(stringResource(R.string.doc_add_text_to_page), color = DarkChrome.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(stringResource(R.string.r5a_text_place_hint), color = DarkChrome.mutedText, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    val p = page
                    if (p == null || x < 0f) {
                        FileLoadingAnimation(onDark = true)
                        return@BoxWithConstraints
                    }
                    val density = LocalDensity.current
                    val scale = minOf(constraints.maxWidth.toFloat() / p.width, constraints.maxHeight.toFloat() / p.height)
                    val shownW = p.width * scale
                    val shownH = p.height * scale
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    val pageLabel = stringResource(R.string.a11y_page_preview)
                    Box(
                        Modifier
                            .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                            .testTag(TEXT_PLACE_PAGE_TAG)
                            .semantics { contentDescription = pageLabel }
                            // Seen before the text field: a drag or pinch anywhere moves or sizes the box, a tap still
                            // reaches the field.
                            .pointerInput(shownW, shownH) {
                                detectEditorGestures(pass = PointerEventPass.Initial, onStart = { placedByHand = true }) { _, pan, zoom, _, fingers ->
                                    if (fingers >= 2 && zoom != 1f) {
                                        val cx = x + w / 2f
                                        val cy = y + h / 2f
                                        h = (h * zoom).coerceIn(MIN_HEIGHT, MAX_HEIGHT)
                                        w = (w * zoom).coerceIn(0.08f, 1f)
                                        sizedByHand = true
                                        x = cx - w / 2f
                                        y = cy - h / 2f
                                    }
                                    x += pan.x / shownW
                                    y += pan.y / shownH
                                    clampBox()
                                }
                            }
                            .pointerInput(shownW, shownH) {
                                // A tap off the box moves it there.
                                detectTapGestures { tap ->
                                    placedByHand = true
                                    x = tap.x / shownW - w / 2f
                                    y = tap.y / shownH - h / 2f
                                    clampBox()
                                }
                            }
                    ) {
                        val image = p.image
                        val item = PageAnnotation(type = AnnotationType.TEXT, x = x, y = y, width = w, height = h, text = text.takeWhole(400), color = colour)
                        Canvas(Modifier.fillMaxSize()) {
                            if (image != null) {
                                drawImage(image.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                            } else {
                                drawRect(Color.White)
                            }
                            // Drawn at the page's real size by the renderer's own code, then scaled to the screen.
                            drawIntoCanvas { canvas ->
                                val native = canvas.nativeCanvas
                                native.save()
                                native.scale(size.width / p.width, size.height / p.height)
                                ImageProcessor.drawTextAnnotation(native, item, RectF(x * p.width, y * p.height, (x + w) * p.width, (y + h) * p.height))
                                native.restore()
                            }
                        }
                        val boxModifier = Modifier
                            .offset { IntOffset((x * shownW).roundToInt(), (y * shownH).roundToInt()) }
                            .size(with(density) { (w * shownW).toDp() }, with(density) { (h * shownH).toDp() })
                            .border(2.dp, Color(0xFF2FD6A6))
                            .testTag(TEXT_PLACE_BOX_TAG)
                        Box(boxModifier) {
                            if (text.isEmpty()) {
                                Text(
                                    stringResource(R.string.r5a_text_place_type_here),
                                    color = Color(0xFF6B7280),
                                    style = TextStyle(fontSize = with(density) { (h * shownH * TEXT_SIZE_SHARE).coerceAtLeast(10f).toSp() }),
                                    maxLines = 1,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                            // Typed straight into the box: the field's own glyphs are hidden and the renderer's preview
                            // underneath shows the words, so what is seen is what is saved.
                            BasicTextField(
                                value = text,
                                onValueChange = { text = it.takeWhole(400) },
                                textStyle = TextStyle(color = Color.Transparent),
                                cursorBrush = SolidColor(Color.Transparent),
                                modifier = Modifier.fillMaxSize().focusRequester(focus).testTag(TEXT_PLACE_FIELD_TAG)
                            )
                        }
                    }
                }
                // Size and colour.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    fun resize(factor: Float) {
                        val cx = x + w / 2f
                        val cy = y + h / 2f
                        h = (h * factor).coerceIn(MIN_HEIGHT, MAX_HEIGHT)
                        w = (w * factor).coerceIn(0.08f, 1f)
                        sizedByHand = true
                        x = cx - w / 2f
                        y = cy - h / 2f
                        clampBox()
                    }
                    IconButton(onClick = { resize(1f / 1.15f) }, enabled = page != null, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.Default.TextDecrease, stringResource(R.string.doc_smaller), tint = DarkChrome.text)
                    }
                    IconButton(onClick = { resize(1.15f) }, enabled = page != null, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.Default.TextIncrease, stringResource(R.string.doc_larger), tint = DarkChrome.text)
                    }
                    TEXT_COLOURS.forEach { (argb, name) ->
                        val label = stringResource(name)
                        val chosen = argb == colour
                        Box(
                            Modifier
                                .requiredSize(48.dp)
                                .clip(CircleShape)
                                .selectable(selected = chosen, role = Role.RadioButton, onClick = { colour = argb })
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .background(Color(argb), CircleShape)
                                    .border(if (chosen) 3.dp else 1.dp, if (chosen) Color(0xFF2FD6A6) else Color.White.copy(alpha = 0.5f), CircleShape)
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    DarkTextButton(stringResource(R.string.common_cancel), onClick = close)
                    AccentButton(
                        stringResource(R.string.doc_add),
                        enabled = page != null && text.isNotBlank(),
                        modifier = Modifier.testTag(TEXT_PLACE_ADD_TAG),
                        onClick = add
                    )
                }
            }
        }
    }
}

/** Reads the page and works out what is on it: OCR word boxes, mark-up boxes and inked cells of the image. */
private suspend fun loadPlacementPage(loadPage: suspend () -> File, words: List<OcrWord>, annotations: List<PageAnnotation>): PlacementPage {
    val file = runCatching { loadPage() }.getOrNull()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (file != null && file.isFile) BitmapFactory.decodeFile(file.absolutePath, bounds)
    val image = file?.takeIf { it.isFile }?.let { runCatching { ImageProcessor.decodeScaled(it.absolutePath, 1600) }.getOrNull() }
    val width = if (bounds.outWidth > 0) bounds.outWidth else image?.width ?: 1240
    val height = if (bounds.outHeight > 0) bounds.outHeight else image?.height ?: 1754
    val ink = image?.let { inkOf(it) }
    val occupied = words.map { BlankAreaFinder.Area(it.left, it.top, it.right, it.bottom) } +
        annotations.map { BlankAreaFinder.Area(it.x, it.y, it.x + it.width, it.y + it.height) }
    return PlacementPage(image, width, height, ink, occupied)
}

/** Inked cells of [image], read from a small copy (a few hundred pixels across is plenty for a 64-cell grid). */
private fun inkOf(image: Bitmap): BooleanArray? = runCatching {
    val longest = max(image.width, image.height)
    val factor = (320f / longest).coerceAtMost(1f)
    val small = Bitmap.createScaledBitmap(image, (image.width * factor).roundToInt().coerceAtLeast(1), (image.height * factor).roundToInt().coerceAtLeast(1), true)
    try {
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        BlankAreaFinder.inkCells(BlankAreaFinder.luma(pixels), small.width, small.height)
    } finally {
        if (small !== image) small.recycle()
    }
}.getOrNull()
