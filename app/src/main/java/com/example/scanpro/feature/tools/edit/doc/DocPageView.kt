package com.example.scanpro.feature.tools.edit.doc

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocScanPatch
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal const val DOC_PAGE_TAG = "doc_page_"
internal const val DOC_BLOCK_TAG = "doc_block_"
internal const val DOC_FIELD_TAG = "doc_field"
internal const val DOC_MOVE_LINE_TAG = "doc_move_line"
internal const val DOC_SPLIT_TAG = "doc_split_here"
internal const val DOC_JOIN_TAG = "doc_join_next"

/** The room kept above and below the cursor's line when it is brought into view. */
private val CURSOR_ROOM = 12.dp

/** How far from a block a tap still counts as on it, in dp. */
private const val TAP_SLACK_DP = 8f

private fun RunStyle.fontFamily() = when (family) {
    PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO -> FontFamily.Serif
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
    ).let { if (it.isEmpty()) null else TextDecoration.combine(it) }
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

/**
 * The offset in [layout] (a block as shown, [docDisplay]) for a touch at [at]. A paragraph in its own alignment is a line
 * of its own that ends in [DOC_BREAK], and a touch at its far end comes back as the place after the break, which is the
 * start of the next paragraph: it is put before the break, where the line the touch is on ends.
 */
internal fun docOffsetAt(layout: androidx.compose.ui.text.TextLayoutResult, at: Offset): Int {
    val o = layout.getOffsetForPosition(at)
    val text = layout.layoutInput.text
    return if (o in 1..text.length && text[o - 1] == DOC_BREAK && layout.getLineForOffset(o - 1) == layout.getLineForVerticalPosition(at.y)) o - 1 else o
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
/** OCR words can be edited on a scan (R6, [DocScanPatch]); elsewhere they stay as they are. */
internal fun editableKind(page: DocPage, block: TextBlock): Boolean = block.kind != BlockKind.OCR || DocScanPatch.editable(page)

internal fun blockAt(page: DocPage, x: Float, y: Float, slack: Float): TextBlock? =
    page.editBlocks.filter { editableKind(page, it) && it.region.contains(x, y, slack) }
        .minByOrNull { b -> val dx = x - b.region.centreX; val dy = y - b.region.centreY; dx * dx + dy * dy }

/** The column a touch at [x] on blank space is in: the page's column band, or the extent of its text; null off the text. */
internal fun columnAt(page: DocPage, x: Float): Pair<Float, Float>? {
    page.columns.firstOrNull { x >= it.left && x <= it.right }?.let { return it.left to it.right }
    val text = page.textBlocks.filter { it.kind == BlockKind.BODY || it.kind == BlockKind.CELL }
    if (text.isEmpty()) return null
    val left = text.minOf { it.region.left }
    val right = text.maxOf { it.region.right }
    return if (x in left..right) left to right else null
}

/**
 * One page of the editor (plan §3): the page's own picture at full width, a patch of paper under the one block being typed in
 * with the text field over it, and a Canvas drawing the changed blocks until the page's re-cut picture arrives. No
 * outlines or pills over the text: only the block in hand has a faint outline.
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
    /** A tap on a scan with no words (R6): the screen says it can't be edited until it is made searchable. */
    onScanWithoutText: () -> Unit = {},
    /** The height the pages are seen through, in pixels: when it changes (the keyboard, the bars) the cursor's line is kept in view. */
    viewportHeight: () -> Int = { 0 },
    /** How many pixels the block in hand reaches below the page's foot. */
    onOverhang: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        // Not clipped while a block of the page is in hand: a line typed past the page's foot must still be seen.
        modifier.aspectRatio(page.width / page.height).background(Color.White)
            .then(if (focus?.page == page.index) Modifier else Modifier.clipToBounds()).testTag(DOC_PAGE_TAG + page.index)
    ) {
        val widthPx = constraints.maxWidth
        val scale = widthPx / page.width
        val renderWidth = ((widthPx + 255) / 256 * 256).coerceIn(256, 2048)
        val current = model.pages.firstOrNull { it.index == page.index } ?: page
        val dirty = current.editBlocks.filter { it.dirty }
        val focused = focus?.takeIf { it.page == page.index }
        var original0 by remember(page.index) { mutableStateOf<Bitmap?>(null) }
        var edited by remember(page.index) { mutableStateOf<Pair<List<TextBlock>, Bitmap>?>(null) }
        LaunchedEffect(page.index, renderWidth) { source.original(page.index, renderWidth)?.let { original0 = it } }
        // The re-cut picture: after the block is let go of, once typing has paused (about 150 ms), by the save's own code.
        LaunchedEffect(dirty, focused == null, renderWidth) {
            if (focused != null || dirty.isEmpty()) return@LaunchedEffect
            delay(150)
            source.edited(page.index, model, original, renderWidth)?.let { edited = dirty to it }
        }
        // The changed blocks laid out with the save's fonts and shaper (R5), off the main thread, for drawing them below.
        var screenFonts by remember(page.index) { mutableStateOf<DocScreenFonts?>(null) }
        var laidOut by remember(page.index) { mutableStateOf<Pair<List<TextBlock>, Map<Int, DocLayout.Laid>>?>(null) }
        LaunchedEffect(dirty) {
            if (dirty.isEmpty()) return@LaunchedEffect
            val fonts = source.fonts() ?: return@LaunchedEffect
            val laid = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { fonts.layout(current, original.pages.firstOrNull { it.index == page.index }) }.getOrNull() }
            if (laid != null) { screenFonts = fonts; laidOut = dirty to laid }
        }
        val cut = edited?.takeIf { it.first == dirty && dirty.isNotEmpty() }?.second
        val picture: ImageBitmap? = (cut ?: original0)?.asImageBitmap()
        if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())

        val onTap by rememberUpdatedState(onTapBlock)
        val onLong by rememberUpdatedState(onLongPressBlock)
        val onBlank by rememberUpdatedState(onTapBlank)
        val onBlurNow by rememberUpdatedState(onBlur)
        val onNoText by rememberUpdatedState(onScanWithoutText)
        val onReset by rememberUpdatedState(onResetZoom)
        var menuFor by remember(page.index) { mutableStateOf<Triple<Int, Offset, Int>?>(null) }
        val slack = TAP_SLACK_DP * density.density / scale
        // The block measured as the field shows it (markers, run styles, paragraph alignments), so a touch finds its letter.
        fun layoutOf(block: TextBlock): Pair<androidx.compose.ui.text.TextLayoutResult, (Int) -> Int> {
            val (shown, markers) = docDisplay(block, scale, density)
            val width = (block.region.width * scale).toInt().coerceAtLeast(1)
            val layout = measurer.measure(shown, docTextStyle(block, scale, density), constraints = Constraints(minWidth = width, maxWidth = width))
            return layout to { display -> docModelOffset(markers, display, block.text.length) }
        }
        Box(
            Modifier.fillMaxSize().pointerInput(page.index, current, zoom > 1f) {
                detectTapGestures(
                    onDoubleTap = if (zoom > 1f) ({ onReset() }) else null,
                    onTap = { at ->
                        val x = at.x / scale; val y = at.y / scale
                        val hit = blockAt(current, x, y, slack)
                        if (hit != null) {
                            val local = Offset(at.x - hit.region.left * scale, at.y - hit.region.top * scale)
                            val (layout, toModel) = layoutOf(hit)
                            onTap(hit.id, toModel(docOffsetAt(layout, local)))
                        } else {
                            val column = if (current.kind == PageKind.SCANNED) null else columnAt(current, x)
                            if (column != null) onBlank(x, y, column.first, column.second) else onBlurNow()
                            if (DocScanPatch.scanWithoutText(current)) onNoText()
                        }
                    },
                    onLongPress = { at ->
                        val hit = blockAt(current, at.x / scale, at.y / scale, slack) ?: return@detectTapGestures
                        val (layout, toModel) = layoutOf(hit)
                        val shown = docOffsetAt(layout, Offset(at.x - hit.region.left * scale, at.y - hit.region.top * scale))
                        val word = layout.getWordBoundary(shown.coerceIn(0, layout.layoutInput.text.length))
                        onLong(hit.id, TextRange(toModel(word.start), toModel(word.end)))
                        menuFor = Triple(hit.id, at, toModel(shown))
                    }
                )
            }
        )
        // Changed blocks drawn by the layout until the page's re-cut picture is in (and as a fallback when it cannot be made).
        if (cut == null && dirty.isNotEmpty()) {
            val shown = dirty.filter { it.id != focused?.blockId }
            val laid = laidOut?.takeIf { it.first == dirty }?.second
            val fonts = screenFonts
            Canvas(Modifier.fillMaxSize()) { drawChanged(page, shown, original, scale, laid, fonts) }
        }
        // One TalkBack node per block, with Edit and Delete.
        val edit = stringResource(R.string.doc_edit_action_edit)
        val delete = stringResource(R.string.doc_edit_action_delete)
        for (block in current.editBlocks) {
            if (!editableKind(current, block)) continue
            val description = stringResource(R.string.doc_edit_block_desc, block.text)
            Box(
                Modifier
                    .offset { IntOffset((block.region.left * scale).toInt(), (block.region.top * scale).toInt()) }
                    .size(with(density) { (block.region.width * scale).toDp() }, with(density) { (block.region.height * scale).toDp() })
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
        val box = focused?.let { f -> current.editBlocks.firstOrNull { it.id == f.blockId }?.let { f to it } }
        if (box != null) {
            val (f, block) = box
            val top = (block.region.top * scale).toInt()
            val foot = (widthPx * page.height / page.width).toInt()
            DocField(
                f, block, scale, onType = onType, onBackspaceAtStart = onBackspaceAtStart, viewportHeight = viewportHeight,
                modifier = Modifier.onSizeChanged { onOverhang((top + it.height - foot).coerceAtLeast(0)) }
            )
        }
        menuFor?.let { (id, at, offset) ->
            Box(Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }) {
                DropdownMenu(expanded = true, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.doc_edit_move_line)) },
                        onClick = { menuFor = null; onMoveLine() },
                        modifier = Modifier.testTag(DOC_MOVE_LINE_TAG)
                    )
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

/** The one text field of the page: laid out at the block's width over an opaque patch of paper, with a faint outline. */
@Composable
private fun DocField(
    f: RichBlockState, block: TextBlock, scale: Float, onType: (Int, String) -> Unit, onBackspaceAtStart: (Int) -> Boolean,
    viewportHeight: () -> Int, modifier: Modifier
) {
    val density = LocalDensity.current
    val style = docTextStyle(block, scale, density)
    val requester = remember(f) { FocusRequester() }
    val ranges = docRunRanges(block)
    val markers = docMarkers(block)
    val aligns = block.paragraphs.map { it.align }
    val transformation = remember(ranges, markers, aligns, scale) {
        OutputTransformation {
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
            f.field.edit { replace(0, length, modelText); placeCursorAtEnd() }
        }
    }
    LaunchedEffect(f) {
        snapshotFlow { f.field.text.toString() }.collect { text -> pushed = text; onType(block.id, text) }
    }
    LaunchedEffect(f) { runCatching { requester.requestFocus() } }
    val w = with(density) { (block.region.width * scale).toDp() }
    val h = with(density) { (block.region.height * scale).toDp() }
    val measurer = rememberTextMeasurer()
    val shownBlock by rememberUpdatedState(block)
    val shownScale by rememberUpdatedState(scale)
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
            val at = (selection.end + markerShift(marks, selection.end, true)).coerceIn(0, layout.layoutInput.text.length)
            val line = layout.getCursorRect(at)
            bringer.bringIntoView(Rect(line.left, line.top - room, line.right, line.bottom + room))
        }
    }
    BasicTextField(
        state = f.field,
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        lineLimits = TextFieldLineLimits.MultiLine(),
        outputTransformation = transformation,
        onTextLayout = { laid[0] = it },
        modifier = modifier
            .offset { IntOffset((block.region.left * scale).toInt(), (block.region.top * scale).toInt()) }
            .width(w).heightIn(min = h)
            .bringIntoViewRequester(bringer)
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            .focusRequester(requester)
            .pointerInput(f) {
                // A touch at the far end of a paragraph shown in its own alignment: the field puts the cursor after the
                // paragraph's break, at the start of the next one. Once it has, the cursor goes back before the break
                // ([docOffsetAt]). Nothing is consumed: the field handles the touch as always.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    var last: Offset
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                        last = event.changes.first().position
                    } while (event.changes.any { it.pressed })
                    val b = shownBlock
                    val sel = f.field.selection
                    if (!sel.collapsed || sel.start < 1 || b.paragraphs.map { it.align }.distinct().size < 2) return@awaitEachGesture
                    val (shown, marks) = docDisplay(b, shownScale, density)
                    val at = sel.start + markerShift(marks, sel.start, false)
                    if (at !in 1..shown.length || shown[at - 1] != DOC_BREAK) return@awaitEachGesture
                    val width = (b.region.width * shownScale).toInt().coerceAtLeast(1)
                    val layout = measurer.measure(shown, docTextStyle(b, shownScale, density), constraints = Constraints(minWidth = width, maxWidth = width))
                    if (layout.getLineForOffset(at - 1) == layout.getLineForVerticalPosition(last.y)) f.field.edit { selection = TextRange(sel.start - 1) }
                }
            }
            .onPreviewKeyEvent { e ->
                // Backspace with the cursor at the very start joins the block with the one before it (or drops its bullet).
                e.type == KeyEventType.KeyDown && e.key == Key.Backspace && f.field.selection.collapsed && f.field.selection.start == 0 &&
                    onBackspaceAtStart(block.id)
            }
            .testTag(DOC_FIELD_TAG)
    )
}

private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

private fun typefaceOf(s: RunStyle): Typeface {
    val base = when (s.family) {
        PdfTextEditor.Family.SERIF, PdfTextEditor.Family.GELASIO -> Typeface.SERIF
        PdfTextEditor.Family.MONO -> Typeface.MONOSPACE
        else -> Typeface.SANS_SERIF
    }
    val style = when {
        s.bold && s.italic -> Typeface.BOLD_ITALIC
        s.bold -> Typeface.BOLD
        s.italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }
    return Typeface.create(base, style)
}

/**
 * Draws [blocks] as [DocLayout] lays them out over a patch of paper where they were: what the save will put on the
 * page. [laid] holds the blocks laid out with the save's own fonts and shaper (R5), so the lines break where the save
 * breaks them; until it is in, a Paint measures. Each piece is drawn by the links of the shared font chain ([fonts]):
 * the PDF's own embedded font, a standard family, or the script typeface the save's shaper uses.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChanged(
    page: DocPage, blocks: List<TextBlock>, original: DocModel, scale: Float, laidFor: Map<Int, DocLayout.Laid>?, fonts: DocScreenFonts?
) {
    val measure = DocLayout.TextShaper { text, s -> paint.typeface = typefaceOf(s); paint.textSize = s.size; paint.measureText(text) }
    fun drawPiece(c: android.graphics.Canvas, piece: DocLayout.Piece, baseline: Float) {
        paint.textSize = piece.style.size; paint.color = 0xFF000000.toInt() or piece.style.colour
        val runs = fonts?.runsOf(page.index, piece.text, piece.style)
        if (runs == null || fonts == null) {
            paint.typeface = typefaceOf(piece.style)
            c.drawText(piece.text, piece.x, baseline, paint)
            return
        }
        // Each link's part at its own width, all scaled to the width the layout gave the piece.
        val faces = runs.map { (range, link) -> fonts.typeface(link, piece.style) }
        val widths = runs.mapIndexed { k, (range, _) -> paint.typeface = faces[k]; paint.measureText(piece.text, range.first, range.last + 1) }
        val total = widths.sum()
        val factor = if (total > 0f && piece.width > 0f) piece.width / total else 1f
        var x = piece.x
        runs.forEachIndexed { k, (range, _) ->
            paint.typeface = faces[k]
            c.save(); c.translate(x, baseline); c.scale(factor, 1f)
            c.drawText(piece.text, range.first, range.last + 1, 0f, 0f, paint)
            c.restore()
            x += widths[k] * factor
        }
    }
    drawIntoCanvas { canvas ->
        val c = canvas.nativeCanvas
        for (block in blocks) {
            val was = original.pages.firstOrNull { it.index == page.index }?.editBlocks?.firstOrNull { it.id == block.id }?.region ?: block.region
            val laid = laidFor?.get(block.id)?.takeIf { it.block == block } ?: runCatching { DocLayout.block(block, measure) }.getOrNull()
            val area = laid?.let { DocRect(minOf(was.left, block.region.left), minOf(was.top, laid.top), maxOf(was.right, block.region.right), maxOf(was.bottom, laid.bottom)) } ?: was
            c.save(); c.scale(scale, scale)
            paint.color = android.graphics.Color.WHITE
            paint.style = Paint.Style.FILL
            c.drawRect(area.left, area.top, area.right, area.bottom, paint)
            laid?.paragraphs?.forEach { p ->
                p.marker?.let { drawPiece(c, it, p.firstBaseline) }
                for (line in p.lines) for (piece in line.pieces) drawPiece(c, piece, line.baseline)
            }
            c.restore()
        }
    }
}
