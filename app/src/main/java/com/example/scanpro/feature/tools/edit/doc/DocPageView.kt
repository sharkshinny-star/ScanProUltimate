package com.example.scanpro.feature.tools.edit.doc

import kotlin.math.roundToInt
import com.example.scanpro.imaging.doc.DocSaver
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableFloatStateOf
import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.core.designsystem.onPaperSelectionColours
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanpro.core.ui.coachTarget
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.BlockKind
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.key.isShiftPressed
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.ImageLock
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocScanPatch
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest

internal const val DOC_MORE_SHEETS_TAG = "doc_more_sheets"
internal const val DOC_PAGE_TAG = "doc_page_"
internal const val DOC_BLOCK_TAG = "doc_block_"
internal const val DOC_FIELD_TAG = "doc_field"
internal const val DOC_MOVE_LINE_TAG = "doc_move_line"
internal const val DOC_SPLIT_TAG = "doc_split_here"
internal const val DOC_SELECT_MORE_TAG = "doc_select_more"
internal const val DOC_JOIN_TAG = "doc_join_next"

/** The room kept above and below the cursor's line when it is brought into view. */
private val CURSOR_ROOM = 12.dp

/** How far from a block a tap still counts as on it, in dp. */
private const val TAP_SLACK_DP = 8f

/** How long typing pauses before the page is cut again as the save does it: with no block in hand, and with one. */
private const val RECUT_AFTER_MS = 150L
private const val RECUT_TYPING_MS = 600L

/** The room between the text in hand and its outline. */
private val OUTLINE_GAP = 3.dp

private fun RunStyle.fontFamily() = when (family) {
    PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO, PdfTextEditor.Family.TINOS, PdfTextEditor.Family.CALADEA -> FontFamily.Serif
    PdfTextEditor.Family.MONO -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

/**
 * The text style a block is typed in on the screen: its first run's size scaled to the page's size on screen
 * ([scale] pixels per point), family, weight and colour. The field and the tap's cursor placement both use it, so the
 * cursor lands on the letter that was touched.
 */
internal fun docTextStyle(block: TextBlock, scale: Float, density: androidx.compose.ui.unit.Density): TextStyle {
    val style = block.paragraphs.firstOrNull()?.runs?.firstOrNull { it.text.isNotEmpty() }?.style ?: block.paragraphs.firstOrNull()?.runs?.firstOrNull()?.style ?: RunStyle.PLAIN
    val spacing = block.paragraphs.firstOrNull()?.lineSpacing ?: 1.2f
    return with(density) {
        TextStyle(
            fontSize = (style.size * scale).toSp(), lineHeight = (style.size * spacing * scale).toSp(),
            fontFamily = style.fontFamily(), fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal, color = Color(0xFF000000.toInt() or style.colour),
            textAlign = (block.paragraphs.firstOrNull()?.align ?: DocAlign.LEFT).textAlign()
        )
    }
}

private fun DocAlign.textAlign() = when (this) {
    DocAlign.CENTRE -> TextAlign.Center; DocAlign.RIGHT -> TextAlign.End; DocAlign.JUSTIFY -> TextAlign.Justify; else -> TextAlign.Start
}

private fun docSpanStyle(s: RunStyle, scale: Float, density: androidx.compose.ui.unit.Density) = SpanStyle(
    fontSize = with(density) { (s.size * scale).toSp() }, fontWeight = if (s.bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (s.italic) FontStyle.Italic else FontStyle.Normal, color = Color(0xFF000000.toInt() or s.colour),
    textDecoration = listOfNotNull(
        TextDecoration.Underline.takeIf { s.underline }, TextDecoration.LineThrough.takeIf { s.strike }
    ).let { if (it.isEmpty()) null else TextDecoration.combine(it) },
    // Counted in the letters' own height above the baseline; raised letters are about two thirds as large as the others.
    baselineShift = DocLayout.rise(s, s.size * 1.5f).let { if (it == 0f) null else BaselineShift(it / (0.93f * s.size)) }
)

/** Shown in place of the new line that ends a paragraph with its own alignment: a paragraph style breaks the line itself. */
internal const val DOC_BREAK = '\u200B'

/** How many marker letters are shown before the text offset [pos] ([inclusive]: a marker at [pos] itself counts). */
private fun markerShift(markers: List<Pair<Int, String>>, pos: Int, inclusive: Boolean) =
    markers.filter { if (inclusive) it.first <= pos else it.first < pos }.sumOf { it.second.length }

/** [text] (a block's text) as the field shows it: each list item's marker before it. */
internal fun docDisplayText(text: CharSequence, markers: List<Pair<Int, String>>): String {
    val out = StringBuilder(text)
    for ((at, marker) in markers.asReversed()) if (at <= out.length) out.insert(at, marker)
    return out.toString()
}

/**
 * The offset in a block's text for [display], an offset in the text as shown with [markers] before the list items: the
 * markers are not letters of the block, so they are counted out, and a touch on a marker is the start of its item.
 */
internal fun docModelOffset(markers: List<Pair<Int, String>>, display: Int, length: Int): Int {
    var shift = 0
    for ((at, marker) in markers) {
        val start = at + shift
        if (display < start) break
        if (display <= start + marker.length) return at.coerceIn(0, length)
        shift += marker.length
    }
    return (display - shift).coerceIn(0, length)
}

/**
 * Each paragraph of [display] (a block's text as shown) with its own alignment, as ranges that hold the new line after
 * them; empty when [aligns] are all alike (the field's one alignment is right then). The new line that ends a range
 * is to be shown as [DOC_BREAK] ([docBreaks]): with a real one the paragraph would end in an empty line. Only a new line
 * that is the text's last letter stays real, so the empty line after it is still there to put the cursor on.
 */
internal fun docAlignRanges(display: CharSequence, aligns: List<DocAlign>): List<Triple<Int, Int, DocAlign>> {
    if (aligns.distinct().size < 2) return emptyList()
    val out = ArrayList<Triple<Int, Int, DocAlign>>()
    var start = 0
    var k = 0
    while (start < display.length) {
        val nl = display.indexOf('\n', start)
        val end = if (nl < 0) display.length else nl + 1
        out += Triple(start, end, aligns.getOrElse(k) { aligns.last() })
        start = end
        k++
    }
    return out
}

/** The new lines of [display] that [ranges] show as [DOC_BREAK]: the one ending each range, but not the text's very last letter. */
internal fun docBreaks(display: CharSequence, ranges: List<Triple<Int, Int, DocAlign>>): List<Int> =
    ranges.map { it.second - 1 }.filter { it >= 0 && it < display.length - 1 && display[it] == '\n' }

/**
 * [block]'s text as the field shows it, for placing a touch (the same markers, run styles and paragraph alignments as
 * the field's output transformation), with the markers to count out of an offset in it ([docModelOffset]).
 */
internal fun docDisplay(block: TextBlock, scale: Float, density: androidx.compose.ui.unit.Density): Pair<AnnotatedString, List<Pair<Int, String>>> {
    val markers = docMarkers(block)
    val shown = StringBuilder(docDisplayText(block.text, markers))
    val aligned = docAlignRanges(shown, block.paragraphs.map { it.align })
    for (b in docBreaks(shown, aligned)) shown.setCharAt(b, DOC_BREAK)
    val spans = docRunRanges(block).mapNotNull { (from, to, s) ->
        val a = from + markerShift(markers, from, true)
        val z = to + markerShift(markers, to, false)
        if (z > shown.length || z <= a) null else AnnotatedString.Range(docSpanStyle(s, scale, density), a, z)
    }
    val paragraphs = aligned.map { (a, z, align) -> AnnotatedString.Range(ParagraphStyle(textAlign = align.textAlign()), a, z) }
    return AnnotatedString(shown.toString(), spans, paragraphs) to markers
}

/** The spans of [block]'s text (paragraphs joined by a new line) in their own styles, for the field's output transformation. */
internal fun docRunRanges(block: TextBlock): List<Triple<Int, Int, RunStyle>> {
    val out = ArrayList<Triple<Int, Int, RunStyle>>()
    var at = 0
    block.paragraphs.forEachIndexed { i, p ->
        if (i > 0) at += 1
        for (r in p.runs) { if (r.text.isNotEmpty()) out += Triple(at, at + r.text.length, r.style); at += r.text.length }
    }
    return out
}

/** Where each list item starts in the block's text and the marker shown before it on screen ("• " or "1. "). */
internal fun docMarkers(block: TextBlock): List<Pair<Int, String>> {
    val out = ArrayList<Pair<Int, String>>()
    var at = 0
    for (p in block.paragraphs) {
        val m = RichFormat.markerOf(p)
        if (m.isNotEmpty()) out += at to "$m "
        at += p.text.length + 1
    }
    return out
}

/** The block of [page] under a touch at [x],[y] points (within [slack]), the nearest when several; OCR text only on a scan (R6). */
/** OCR words can be edited on a scan (R6, [DocScanPatch]); elsewhere they stay as they are, as words that do not read across the page do (F976). */
internal fun editableKind(page: DocPage, block: TextBlock): Boolean = when (block.kind) {
    BlockKind.OCR -> DocScanPatch.editable(page)
    BlockKind.TURNED -> false
    else -> true
}

/** The words up, down or upside down on [page] under a touch at [x],[y] points: the line editor can change those, this one cannot. */
internal fun turnedAt(page: DocPage, x: Float, y: Float, slack: Float, region: (TextBlock) -> DocRect = { it.region }): TextBlock? =
    page.textBlocks.filter { it.turn > 0 && region(it).contains(x, y, slack) }.minByOrNull { it.region.width * it.region.height }

/**
 * The picture of [page] under a touch at [x],[y] points: one that can be changed before one that cannot, the one drawn
 * last when several. A picture as large as the page and one taken off are passed over. [region]: where a picture is seen.
 */
internal fun imageAt(page: DocPage, x: Float, y: Float, region: (DocImage) -> DocRect = { it.rect }): DocImage? {
    val under = page.images.filter { !it.deleted && it.lock != ImageLock.WHOLE_PAGE && region(it).contains(x, y) }
    return under.lastOrNull { it.lock == null } ?: under.lastOrNull()
}

internal fun blockAt(page: DocPage, x: Float, y: Float, slack: Float, region: (TextBlock) -> DocRect = { it.region }): TextBlock? =
    page.editBlocks.filter { editableKind(page, it) && region(it).contains(x, y, slack) }
        .minByOrNull { b -> val at = region(b); val dx = x - at.centreX; val dy = y - at.centreY; dx * dx + dy * dy }

/**
 * The column a touch at [x] on blank space is in: the page's column band, or the extent of its text; null off the text. A page with no
 * text at all is one wide column between margins of a tenth of its width (F923).
 */
internal fun columnAt(page: DocPage, x: Float): Pair<Float, Float>? {
    page.columns.firstOrNull { x >= it.left && x <= it.right }?.let { return it.left to it.right }
    val text = page.textBlocks.filter { it.kind == BlockKind.BODY || it.kind == BlockKind.CELL }
    if (text.isEmpty()) return (page.width * 0.1f to page.width * 0.9f).takeIf { x >= it.first && x <= it.second && page.textBlocks.isEmpty() && page.tables.isEmpty() }
    val left = text.minOf { it.region.left }
    val right = text.maxOf { it.region.right }
    return if (x in left..right) left to right else null
}

/**
 * One page of the editor (plan §3): the page's own picture at full width, a Canvas over it drawing what changed until the
 * page's re-cut picture arrives, and the text field over the one block being typed in. The field's letters are clear, so
 * putting the cursor in a block changes nothing on the page. No outlines or pills over the text: only the block in hand
 * has a faint outline.
 */
@Composable
internal fun DocPageView(
    page: DocPage,
    model: DocModel,
    original: DocModel,
    source: DocPageSource,
    focus: RichBlockState?,
    zoom: Float,
    onTapBlock: (blockId: Int, offset: Int) -> Unit,
    onLongPressBlock: (blockId: Int, selection: TextRange) -> Unit,
    onTapBlank: (x: Float, y: Float, left: Float, right: Float) -> Unit,
    onBlur: () -> Unit,
    onType: (blockId: Int, text: String) -> Unit,
    onDelete: (blockId: Int) -> Unit,
    onSplit: (blockId: Int, offset: Int) -> Unit,
    onJoinNext: (blockId: Int) -> Unit,
    hasNext: (blockId: Int) -> Boolean,
    onBackspaceAtStart: (blockId: Int) -> Boolean,
    onMoveLine: () -> Unit,
    onResetZoom: () -> Unit,
    /** The picture of this page that is in hand (its id), or null. */
    imageInHand: Int? = null,
    onTapImage: (id: Int) -> Unit = {},
    /** A tap on a picture that cannot be changed (inside a drawing, cropped, turned): the screen says so. */
    onImageLocked: () -> Unit = {},
    onPlaceImage: (id: Int, rect: DocRect) -> Unit = { _, _ -> },
    onDeleteImage: (id: Int) -> Unit = {},
    /** A tap on a scan with no words (R6): the screen says it can't be edited until it is made searchable. */
    onScanWithoutText: () -> Unit = {},
    /** Words marked on this page: selected over several blocks, or found. */
    marks: List<DocMark> = emptyList(),
    /** Where the page's text is, each time that changes. */
    onLive: (DocPageLayout) -> Unit = {},
    /** A word is held: the screen does [then] when the finger lifts without having moved on to select more. */
    onHold: (blockId: Int, word: TextRange, then: () -> Unit) -> Unit = { _, _, then -> then() },
    onSelectMore: (blockId: Int, word: TextRange) -> Unit = { _, _ -> },
    onSelectAll: () -> Unit = {},
    /** The cursor leaves the block by its start (-1) or its end (1); false when there is nothing there. */
    onStep: (blockId: Int, by: Int) -> Boolean = { _, _ -> false },
    onDeleteAtEnd: (blockId: Int) -> Boolean = { false },
    /** What the pages are seen through, as a number: when it changes (the keyboard, the bars, the zoom) the cursor's line is kept in view. */
    viewportHeight: () -> Int = { 0 },
    /** How many pixels the block in hand reaches below the page's foot. */
    onOverhang: (Int) -> Unit = {},
    /** How many sheets the page is shown on: 1, and one for each page the save will insert after it (F1002). */
    onSheets: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    // The page and the sheets below it for text that no longer fits are one tall page here.
    var tall by remember(page.index) { mutableFloatStateOf(page.height) }
    BoxWithConstraints(
        // Not clipped while a block of the page is in hand: a line typed past the page's foot must still be seen.
        modifier.aspectRatio(page.width / tall).background(Color.White)
            .then(if (focus?.page == page.index) Modifier else Modifier.clipToBounds()).testTag(DOC_PAGE_TAG + page.index)
    ) {
        val widthPx = constraints.maxWidth
        val scale = widthPx / page.width
        val renderWidth = ((widthPx + 255) / 256 * 256).coerceIn(256, 2048)
        val current = model.pages.firstOrNull { it.index == page.index } ?: page
        val dirty = current.editBlocks.filter { it.dirty }
        val focused = focus?.takeIf { it.page == page.index }
        val before = original.pages.firstOrNull { it.index == page.index }
        var original0 by remember(page.index) { mutableStateOf<Bitmap?>(null) }
        var recut by remember(page.index) { mutableStateOf<DocPicture?>(null) }
        LaunchedEffect(page.index, renderWidth) { source.original(page.index, renderWidth)?.let { original0 = it } }
        // The re-cut picture, by the save's own code, once typing has paused: soon after the block is let go of, a little
        // later while it is in hand. Until then what changed is drawn over the picture there is ([DocPageLayout.draw]).
        // The pictures that are not as the PDF has them: the re-cut picture is made for them as for changed text.
        // (Looked up by number in a map kept for the page: this runs on every frame of a drag.)
        val firstImages = remember(before) { before?.images.orEmpty().associateBy { it.id } }
        val firstRects = remember(before) { before?.images.orEmpty().associate { it.id to it.rect } }
        val pictures = current.images.filter { i -> i.lock == null && if (i.isNew) !i.deleted else firstImages[i.id].let { it != null && it != i } }
        LaunchedEffect(dirty, pictures, focused == null, renderWidth) {
            if (dirty.isEmpty() && pictures.isEmpty()) { recut = null; return@LaunchedEffect }
            if (recut?.changed == dirty.associateBy { it.id } && recut?.images == pictures) return@LaunchedEffect
            delay(if (focused == null) RECUT_AFTER_MS else RECUT_TYPING_MS)
            source.editedPage(page.index, model, original, renderWidth)?.let { recut = DocPicture(it.picture, dirty.associateBy { b -> b.id }, it.moved, pictures, it.movedImages, it.more, it.jumps) }
        }
        // The PDF's letter widths and typefaces (R5), read off the main thread, so the text is laid out as it is typed.
        var letters by remember(page.index) { mutableStateOf(DocScreenText.plain()) }
        val styles = if (focused == null && dirty.isEmpty()) emptySet() else current.editBlocks.flatMap { b -> b.paragraphs.flatMap { p -> p.runs.map { DocScreenText.Face(it.style) } } }.toSet()
        LaunchedEffect(page.index, styles) {
            if (styles.isEmpty()) return@LaunchedEffect
            val fonts = source.fonts() ?: return@LaunchedEffect
            withContext(Dispatchers.Default) { runCatching { fonts.ready(current) }.getOrNull() }?.let { letters = it }
        }
        val shown = remember(original0, recut, dirty.isEmpty(), pictures.isEmpty()) { recut?.takeIf { dirty.isNotEmpty() || pictures.isNotEmpty() } ?: DocPicture(original0) }
        val margin = remember(original) { DocSaver.bottomMargin(original) }
        val live = remember(current, before, shown, letters, margin) { DocPageLayout(current, before, shown, letters, margin) }
        val onSheetsNow by rememberUpdatedState(onSheets)
        val onLiveNow by rememberUpdatedState(onLive)
        LaunchedEffect(live) { tall = live.height; onSheetsNow(live.sheets); onLiveNow(live) }
        val drawn: List<ImageBitmap> = remember(shown) { shown.sheets.map { it.asImageBitmap() } }
        drawn.forEachIndexed { n, sheet ->
            if (n < live.sheets) Image(
                sheet, contentDescription = null, contentScale = ContentScale.FillBounds,
                modifier = Modifier.offset { IntOffset(0, (n * live.sheetStep * scale).roundToInt()) }.fillMaxWidth().aspectRatio(page.width / page.height)
            )
        }
        // The picture in hand and where its frame is (it follows the finger; the model follows when the finger lifts).
        val inHand = imageInHand?.let { id -> current.images.firstOrNull { it.id == id && it.lock == null && !it.deleted } }
        val handBox = inHand?.let { live.region(it) }
        var frameBox by remember(page.index, inHand, handBox) { mutableStateOf(handBox) }
        val shownImages = remember(shown) { shown.images.associateBy { it.id } }
        val pending = current.images.mapNotNull { now ->
            if (now.lock != null) return@mapNotNull null
            val was = shownImages[now.id] ?: firstImages[now.id]
            if (was == null && (!now.isNew || now.deleted)) return@mapNotNull null
            val rest = live.region(now)
            val at = if (now.id == inHand?.id) frameBox ?: rest else rest
            if (was == now && at == rest) null else PendingImage(was?.let { it.copy(rect = live.region(it)) }, now, at)
        }
        if (pending.isNotEmpty()) DocImagesPending(pending, original0, firstRects, page.width, scale)

        val onTap by rememberUpdatedState(onTapBlock)
        val onLong by rememberUpdatedState(onLongPressBlock)
        val onBlank by rememberUpdatedState(onTapBlank)
        val onBlurNow by rememberUpdatedState(onBlur)
        val onNoText by rememberUpdatedState(onScanWithoutText)
        val onImage by rememberUpdatedState(onTapImage)
        val onLocked by rememberUpdatedState(onImageLocked)
        val onReset by rememberUpdatedState(onResetZoom)
        val onHoldNow by rememberUpdatedState(onHold)
        var menuFor by remember(page.index) { mutableStateOf<Triple<Int, Offset, Int>?>(null) }
        val slack = TAP_SLACK_DP * density.density / scale
        val seen by rememberUpdatedState(live)
        // Where a touch at [x],[y] points is in [block]'s text: the letters are where the page has them ([docFieldLines]).
        fun offsetIn(block: TextBlock, x: Float, y: Float): Int = runCatching {
            docOffsetAt(seen.laid(block.id)?.let { docFieldLines(it, seen.sheetStep) }.orEmpty(), x, y, seen.screen.measure)
        }.getOrDefault(0).coerceIn(0, block.text.length)
        Box(
            Modifier.fillMaxSize().pointerInput(page.index, scale, zoom > 1f) {
                detectTapGestures(
                    onDoubleTap = if (zoom > 1f) ({ onReset() }) else null,
                    onTap = { at ->
                        val x = at.x / scale; val y = at.y / scale
                        val hit = blockAt(seen.page, x, y, slack, seen::region)
                        val image = if (hit == null) imageAt(seen.page, x, y, seen::region) else null
                        if (hit != null) {
                            onTap(hit.id, offsetIn(hit, x, y))
                        } else if (image != null) {
                            // A picture: taken in hand, or (inside a drawing, cropped, turned) said to be out of reach.
                            if (image.lock == null) onImage(image.id) else onLocked()
                        } else if (turnedAt(seen.page, x, y, slack, seen::region)?.also { menuFor = Triple(it.id, at, 0) } == null) {
                            val column = if (seen.page.kind == PageKind.SCANNED || y > seen.page.height) null else columnAt(seen.page, x)
                            if (column != null) onBlank(x, y, column.first, column.second) else onBlurNow()
                            if (DocScanPatch.scanWithoutText(seen.page)) onNoText()
                        }
                    },
                    onLongPress = { at ->
                        val hit = blockAt(seen.page, at.x / scale, at.y / scale, slack, seen::region)
                        if (hit == null) {
                            turnedAt(seen.page, at.x / scale, at.y / scale, slack, seen::region)?.let { menuFor = Triple(it.id, at, 0) }
                            return@detectTapGestures
                        }
                        val offset = offsetIn(hit, at.x / scale, at.y / scale)
                        val word = docWordAt(hit.text, offset)
                        onHoldNow(hit.id, word) { onLong(hit.id, word); menuFor = Triple(hit.id, at, offset) }
                    }
                )
            }
        )
        // What changed since the picture was made, the block in hand included: the field over it only adds the cursor.
        if (live.changed.isNotEmpty()) Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                val c = canvas.nativeCanvas
                c.save(); c.scale(scale, scale)
                live.draw(c)
                c.restore()
            }
        }
        if (marks.isNotEmpty()) {
            val boxes = remember(marks, live) {
                marks.map { m -> m.kind to runCatching { live.laid(m.block)?.let { docMarkBoxes(docFieldLines(it, live.sheetStep), m.from, m.to, live.screen.measure) } }.getOrNull().orEmpty() }
            }
            val colours = DocMark.Kind.entries.associateWith { it.colour() }
            Canvas(Modifier.fillMaxSize()) {
                for ((kind, found) in boxes) for (b in found) drawRect(colours.getValue(kind), Offset(b.left * scale, b.top * scale), Size(b.width * scale, b.height * scale))
            }
        }
        // The desk between the page and the pages inserted after it.
        val desk = MaterialTheme.colorScheme.surfaceContainerHigh
        if (live.sheets > 1) Canvas(Modifier.fillMaxSize().testTag(DOC_MORE_SHEETS_TAG)) {
            for (n in 1 until live.sheets) drawRect(desk, Offset(0f, (n * live.sheetStep - SHEET_GAP) * scale), Size(size.width, SHEET_GAP * scale))
        }
        // One TalkBack node per block, with Edit and Delete.
        val edit = stringResource(R.string.doc_edit_action_edit)
        val delete = stringResource(R.string.doc_edit_action_delete)
        val firstWords = current.editBlocks.firstOrNull { editableKind(current, it) }
        for (block in current.editBlocks) {
            if (!editableKind(current, block)) continue
            val description = stringResource(R.string.doc_edit_block_desc, block.text)
            val at = live.region(block)
            Box(
                Modifier
                    .offset { IntOffset((at.left * scale).toInt(), (at.top * scale).toInt()) }
                    .then(if (page.index == 0 && block === firstWords) Modifier.coachTarget("edit-words") else Modifier)
                    .size(with(density) { (at.width * scale).toDp() }, with(density) { (at.height * scale).toDp() })
                    .testTag(DOC_BLOCK_TAG + page.index + "_" + block.id)
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        customActions = listOf(
                            CustomAccessibilityAction(edit) { onTap(block.id, block.text.length); true },
                            CustomAccessibilityAction(delete) { onDelete(block.id); true }
                        )
                    }
            )
        }
        // Words up or down the page: read out, with the way to the editor that can change them (F976).
        val moveLine = stringResource(R.string.doc_edit_move_line)
        for (block in current.textBlocks) if (block.turn > 0) {
            val description = stringResource(R.string.doc_edit_block_desc, block.text)
            val at = live.region(block)
            Box(
                Modifier
                    .offset { IntOffset((at.left * scale).toInt(), (at.top * scale).toInt()) }
                    .size(with(density) { (at.width * scale).toDp() }, with(density) { (at.height * scale).toDp() })
                    .testTag(DOC_BLOCK_TAG + page.index + "_" + block.id)
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        customActions = listOf(CustomAccessibilityAction(moveLine) { onMoveLine(); true })
                    }
            )
        }
        // One TalkBack node per picture that can be changed, and the frame round the one in hand.
        val pictureWord = stringResource(R.string.doc_image_desc)
        val deletePicture = stringResource(R.string.doc_image_delete)
        for (image in current.images) {
            if (image.lock != null || image.deleted || image.id == inHand?.id) continue
            val at = live.region(image)
            Box(
                Modifier
                    .offset { IntOffset((at.left * scale).toInt(), (at.top * scale).toInt()) }
                    .size(with(density) { (at.width * scale).toDp() }, with(density) { (at.height * scale).toDp() })
                    .testTag(DOC_IMAGE_TAG + page.index + "_" + image.id)
                    .semantics {
                        contentDescription = pictureWord
                        onClick { onImage(image.id); true }
                        customActions = listOf(CustomAccessibilityAction(deletePicture) { onDeleteImage(image.id); true })
                    }
            )
        }
        if (inHand != null) DocImageFrame(
            inHand, frameBox ?: live.region(inHand), current.width, current.height, scale,
            onBox = { frameBox = it }, onPlace = { onPlaceImage(inHand.id, it) }
        )
        val box = focused?.let { f -> current.editBlocks.firstOrNull { it.id == f.blockId }?.let { f to it } }
        if (box != null) {
            val (f, block) = box
            val shape = remember(live, block.id, scale, density) { runCatching { live.laid(block.id)?.let { DocFieldShape.of(block, it, live.region(block), scale, density, letters, live.sheetStep) } }.getOrNull() }
            val top = shape?.top ?: (block.region.top * scale).toInt()
            val foot = (widthPx * tall / page.width).toInt()
            // The page's letters are as large as the page is shown: the phone's text size setting has no say in them.
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1f), LocalTextSelectionColors provides onPaperSelectionColours()) { DocField(
                f, block, shape, scale, onType = onType, onBackspaceAtStart = onBackspaceAtStart, onStep = onStep, onDeleteAtEnd = onDeleteAtEnd, viewportHeight = viewportHeight,
                modifier = Modifier.onSizeChanged { onOverhang((top + it.height - foot).coerceAtLeast(0)) }
            ) }
        }
        menuFor?.let { (id, at, offset) ->
            Box(Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }) {
                DropdownMenu(expanded = true, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_edit_move_line)) },
                        onClick = { menuFor = null; onMoveLine() },
                        modifier = Modifier.testTag(DOC_MOVE_LINE_TAG)
                    )
                    // Words that do not read across the page: this editor can do no more with them.
                    if (current.textBlocks.any { it.id == id && it.kind == BlockKind.TURNED }) return@DropdownMenu
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_range_more)) },
                        onClick = {
                            menuFor = null
                            val word = focused?.takeIf { it.blockId == id }?.field?.selection?.takeIf { !it.collapsed }
                                ?: current.editBlocks.firstOrNull { it.id == id }?.let { docWordAt(it.text, offset) }
                            if (word != null) onSelectMore(id, word)
                        },
                        modifier = Modifier.testTag(DOC_SELECT_MORE_TAG)
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.ux3_org_select_all)) }, onClick = { menuFor = null; onSelectAll() })
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_fmt_split)) },
                        onClick = { menuFor = null; onSplit(id, offset) },
                        modifier = Modifier.testTag(DOC_SPLIT_TAG)
                    )
                    if (hasNext(id)) DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_fmt_join)) },
                        onClick = { menuFor = null; onJoinNext(id) },
                        modifier = Modifier.testTag(DOC_JOIN_TAG)
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_edit_action_delete)) },
                        onClick = { menuFor = null; onDelete(id) }
                    )
                }
            }
        }
    }
}

/**
 * The one text field of the page, over the block in hand with a faint outline round it: its letters are laid out where the
 * page has them and are clear ([shape]). Without a shape (the block could not be laid out) it shows its own text on paper.
 */
@Composable
private fun DocField(
    f: RichBlockState, block: TextBlock, shape: DocFieldShape?, scale: Float, onType: (Int, String) -> Unit, onBackspaceAtStart: (Int) -> Boolean,
    onStep: (Int, Int) -> Boolean, onDeleteAtEnd: (Int) -> Boolean, viewportHeight: () -> Int, modifier: Modifier
) {
    val density = LocalDensity.current
    val own = docTextStyle(block, scale, density)
    val style = if (shape == null) own else own.copy(color = Color.Transparent, lineHeight = shape.lineHeight(shape.firstLine), textAlign = TextAlign.Start)
    val requester = remember(f) { FocusRequester() }
    val ranges = docRunRanges(block)
    val markers = docMarkers(block)
    val aligns = block.paragraphs.map { it.align }
    val transformation = remember(shape, ranges, markers, aligns, scale) {
        shape?.transformation() ?: OutputTransformation {
            // List markers are not in the text: they are shown before each item, and the styles are moved past them.
            for ((at, marker) in markers.asReversed()) if (at <= length) replace(at, at, marker)
            for ((from, to, s) in ranges) {
                val a = from + markerShift(markers, from, true)
                val z = to + markerShift(markers, to, false)
                if (z > length) continue
                addStyle(docSpanStyle(s, scale, density), a, z)
            }
            // Each paragraph in its own alignment (read from the text as it is now, so the ranges always fit it).
            val shown = asCharSequence().toString()
            val aligned = docAlignRanges(shown, aligns)
            for (b in docBreaks(shown, aligned)) replace(b, b + 1, DOC_BREAK.toString())
            for ((a, z, align) in aligned) addStyle(ParagraphStyle(textAlign = align.textAlign()), a, z)
        }
    }
    // The text last pushed to the model: a model text that differs from it was changed by Undo or Redo, so the field follows.
    var pushed by remember(f) { mutableStateOf(f.field.text.toString()) }
    val modelText = block.text
    LaunchedEffect(modelText) {
        if (modelText != pushed) {
            pushed = modelText
            // The cursor goes to what Undo or Redo changed, not to the end of the block (F923).
            f.field.edit {
                val at = RichText.changeEnd(toString(), modelText)
                replace(0, length, modelText)
                selection = TextRange(at)
            }
        }
    }
    LaunchedEffect(f) {
        snapshotFlow { f.field.text.toString() }.collect { text -> pushed = text; onType(block.id, text) }
    }
    LaunchedEffect(f, f.focusTick) { runCatching { requester.requestFocus() } }
    val left = shape?.left ?: (block.region.left * scale).toInt()
    val top = shape?.top ?: (block.region.top * scale).toInt()
    val w = with(density) { (shape?.width ?: (block.region.width * scale).toInt()).toDp() }
    val h = with(density) { (shape?.height ?: (block.region.height * scale).toInt()).toDp() }
    val shapeNow by rememberUpdatedState(shape)
    // The cursor's line is brought into view, with a little room round it, after each change of the text or the cursor and
    // whenever the height the page is seen through changes: the keyboard opens or grows, or the bars slide.
    val bringer = remember(f) { BringIntoViewRequester() }
    val laid = remember(f) { arrayOfNulls<() -> androidx.compose.ui.text.TextLayoutResult?>(1) }
    val marks by rememberUpdatedState(markers)
    val seen by rememberUpdatedState(viewportHeight)
    LaunchedEffect(f) {
        val room = with(density) { CURSOR_ROOM.toPx() }
        snapshotFlow { Triple(f.field.selection, f.field.text.length, seen()) }.collectLatest { (selection, _, _) ->
            // The frame that lays the new text out.
            withFrameNanos { }
            val layout = laid[0]?.invoke() ?: return@collectLatest
            val at = (shapeNow?.shown(selection.end) ?: (selection.end + markerShift(marks, selection.end, true))).coerceIn(0, layout.layoutInput.text.length)
            val line = layout.getCursorRect(at)
            bringer.bringIntoView(Rect(line.left, line.top - room, line.right, line.bottom + room))
        }
    }
    val outline = onPaperAccent().copy(alpha = 0.4f)
    BasicTextField(
        state = f.field,
        textStyle = style,
        cursorBrush = SolidColor(onPaperAccent()), // On the page's white paper in dark mode too (F936).
        lineLimits = TextFieldLineLimits.MultiLine(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        outputTransformation = transformation,
        onTextLayout = { laid[0] = it },
        modifier = modifier
            .offset { IntOffset(left, top) }
            .width(w).heightIn(min = h)
            .bringIntoViewRequester(bringer)
            .then(if (shape == null) Modifier.background(Color.White) else Modifier)
            .drawBehind {
                // Round the text, not on it.
                val gap = OUTLINE_GAP.toPx()
                drawRect(outline, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), style = Stroke(1.dp.toPx()))
            }
            .focusRequester(requester)
            .pointerInput(f) {
                // A touch past the end of a line: the field puts the cursor at the start of the next one, as each line is
                // laid out on its own. Once it has, the cursor goes back to the end of the line touched. Nothing is
                // consumed: the field handles the touch as always.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var last: Offset
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        last = event.changes.first().position
                    } while (event.changes.any { it.pressed })
                    val sel = f.field.selection
                    if (!sel.collapsed) return@awaitEachGesture
                    shapeNow?.endOfTouchedLine(sel.start, last.y)?.let { end -> f.field.edit { selection = TextRange(end.coerceIn(0, length)) } }
                }
            }
            .onPreviewKeyEvent { e ->
                // Backspace with the cursor at the very start joins the block with the one before it (or drops its bullet).
                // The arrow keys and Delete go on past the block's edges too, as if it were all one text (F1033).
                val at = f.field.selection
                if (e.type != KeyEventType.KeyDown || !at.collapsed || e.isShiftPressed) return@onPreviewKeyEvent false
                val start = at.start == 0
                val end = at.start == f.field.text.length
                fun line() = laid[0]?.invoke()?.let { l ->
                    val shown = (shapeNow?.shown(at.start) ?: (at.start + markerShift(marks, at.start, true))).coerceIn(0, l.layoutInput.text.length)
                    l.getLineForOffset(shown) to l.lineCount
                }
                when (e.key) {
                    Key.Backspace -> start && onBackspaceAtStart(block.id)
                    Key.Delete -> end && onDeleteAtEnd(block.id)
                    Key.DirectionLeft -> start && onStep(block.id, -1)
                    Key.DirectionRight -> end && onStep(block.id, 1)
                    Key.DirectionUp -> line()?.let { it.first == 0 } == true && onStep(block.id, -1)
                    Key.DirectionDown -> line()?.let { it.first >= it.second - 1 } == true && onStep(block.id, 1)
                    else -> false
                }
            }
            .testTag(DOC_FIELD_TAG)
    )
}
