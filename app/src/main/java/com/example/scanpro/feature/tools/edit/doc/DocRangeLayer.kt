package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.feature.tools.edit.fits
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.designsystem.onPaperAccent
import com.example.scanpro.imaging.doc.DocLayout

internal const val DOC_RANGE_BAR_TAG = "doc_range_bar"
internal const val DOC_RANGE_ALL_TAG = "doc_range_all"
internal const val DOC_RANGE_COPY_TAG = "doc_range_copy"
internal const val DOC_RANGE_CUT_TAG = "doc_range_cut"
internal const val DOC_RANGE_DELETE_TAG = "doc_range_delete"

/** From this width the selection's buttons and the format bar are side by side (a phone on its side, a tablet). */
private val ONE_ROW = 700.dp
private val HANDLE = 9.dp
private val HANDLE_REACH = 28.dp
private val EDGE = 56.dp

/** Words marked on a page: selected, found, or the found ones that are next. */
internal data class DocMark(val block: Int, val from: Int, val to: Int, val kind: Kind) { enum class Kind { SELECTED, FOUND, CURRENT } }

/** The boxes (points) behind characters [from] until [to] on [lines]. */
internal fun docMarkBoxes(lines: List<FieldLine>, from: Int, to: Int, measure: DocLayout.TextShaper): List<Rect> = lines.mapNotNull { l ->
    val a = maxOf(from, l.start); val z = minOf(to, l.end)
    if (z <= a) return@mapNotNull null
    val left = docPlaceOn(l, a, measure); val right = docPlaceOn(l, z, measure)
    Rect(minOf(left, right), l.top, maxOf(left, right), l.bottom)
}

@Composable
internal fun DocMark.Kind.colour(): Color = when (this) {
    DocMark.Kind.SELECTED -> onPaperAccent().copy(alpha = 0.3f)
    DocMark.Kind.FOUND -> Color(0x66FFD54F)
    DocMark.Kind.CURRENT -> Color(0x99FF9800)
}

/**
 * Selecting over blocks and pages with a finger (F1031). The pages only know themselves, so what a touch is on and where the
 * two handles are is worked out here, over the whole list: a selection can go on over a page that scrolls by.
 */
internal class DocRanger(private val vm: DocEditViewModel, private val list: LazyListState, private val panX: () -> Float) {
    /** Where each page in the list has its text, as last drawn. */
    val layouts = mutableStateMapOf<Int, DocPageLayout>()

    /** A word being held, before the finger moves or lifts: its page, block and letters, and what a hold alone does. */
    private class Held(val page: Int, val block: Int, val word: TextRange, val then: () -> Unit)
    private var held: Held? = null

    /** Where the finger is while it drags a selection, from the top left of the list. */
    var finger: Offset? by mutableStateOf(null)
        private set

    /** From the finger to the line it stands for: a handle hangs below its line. */
    private var aim = Offset.Zero

    /** The held word, or the end of the selection that is not in hand. */
    private var fixed: Pair<DocPos, DocPos>? = null

    private fun scale(l: DocPageLayout) = list.layoutInfo.viewportSize.width / l.page.width
    private fun item(page: Int) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == page }
    private fun top(page: Int): Float? = item(page)?.let { (it.offset - list.layoutInfo.viewportStartOffset).toFloat() }
    private fun lines(l: DocPageLayout, block: Int) = runCatching { l.laid(block)?.let { docFieldLines(it, l.sheetStep) } }.getOrNull().orEmpty()

    fun hold(page: Int, block: Int, word: TextRange, then: () -> Unit) {
        held = Held(page, block, word, then)
        vm.select(DocSelection(DocPos(page, block, word.min), DocPos(page, block, word.max)), letGo = false)
    }

    /** The place in the text nearest to [at] (pixels from the list's top left), on the page there or the nearest one. */
    fun locate(at: Offset): DocPos? {
        val page = list.layoutInfo.visibleItemsInfo.filter { layouts[it.key] != null }
            .minByOrNull { val y = at.y + list.layoutInfo.viewportStartOffset; if (y < it.offset) it.offset - y else if (y > it.offset + it.size) y - it.offset - it.size else 0f } ?: return null
        val l = layouts[page.key as Int] ?: return null
        val s = scale(l)
        val x = (at.x + panX()) / s
        val y = (at.y + list.layoutInfo.viewportStartOffset - page.offset) / s
        val block = DocRange.order(l.page).filter { it.kind != com.example.scanpro.imaging.doc.BlockKind.HEADER_FOOTER }.minByOrNull { b ->
            val r = l.region(b)
            val dx = maxOf(r.left - x, x - r.right, 0f); val dy = maxOf(r.top - y, y - r.bottom, 0f)
            dx * dx + dy * dy
        } ?: return null
        return DocPos(l.page.index, block.id, docOffsetAt(lines(l, block.id), x, y, l.screen.measure).coerceIn(0, block.text.length))
    }

    /** The line end the handle at [pos] hangs on, in pixels from the list's top left: its foot, and how high the line is. */
    private fun foot(pos: DocPos, end: Boolean): Pair<Offset, Float>? {
        val l = layouts[pos.page] ?: return null
        val top = top(pos.page) ?: return null
        val lines = lines(l, pos.block)
        val line = (if (end) lines.lastOrNull { it.start < pos.offset } else lines.firstOrNull { pos.offset < it.end }) ?: lines.firstOrNull() ?: return null
        val s = scale(l)
        return Offset(docPlaceOn(line, pos.offset, l.screen.measure) * s - panX(), top + line.bottom * s) to (line.bottom - line.top) * s
    }

    /** The two ends of what is selected in reading order, and whether the anchor is the first. */
    private fun ends(): Pair<DocPos, DocPos>? {
        val parts = vm.parts().ifEmpty { return null }
        val a = parts.first(); val z = parts.last()
        return DocPos(a.page, a.block.id, a.from) to DocPos(z.page, z.block.id, z.to)
    }

    /** Where the two handles hang, for those on the screen. */
    fun handles(): List<Offset> = ends()?.let { (a, z) -> listOfNotNull(foot(a, false)?.first, foot(z, true)?.first) }.orEmpty()

    /** Takes the handle under [at] in hand, if there is one within [reach]. */
    private fun grab(at: Offset, radius: Float, reach: Float): Boolean {
        val (a, z) = ends() ?: return false
        val near = listOfNotNull(foot(a, false)?.let { Triple(it, a, z) }, foot(z, true)?.let { Triple(it, z, a) })
            .map { it to (it.first.first + Offset(0f, radius) - at).getDistance() }.filter { it.second <= reach }.minByOrNull { it.second }?.first ?: return false
        val (foot, high) = near.first
        aim = foot - Offset(0f, high / 2f) - at
        fixed = near.third to near.third
        return true
    }

    private fun before(a: DocPos, b: DocPos): Boolean {
        if (a.page != b.page) return a.page < b.page
        if (a.block == b.block) return a.offset < b.offset
        val order = layouts[a.page]?.let { DocRange.order(it.page) } ?: return false
        return order.indexOfFirst { it.id == a.block } < order.indexOfFirst { it.id == b.block }
    }

    /** The selection reaches to where the finger is now (also called while the pages scroll under a still finger). */
    fun follow() {
        val at = locate((finger ?: return) + aim) ?: return
        val (start, end) = fixed ?: return
        // The held word stays selected whichever way the finger goes; a selection never closes up to nothing.
        val next = if (before(at, start)) DocSelection(end, at) else if (before(end, at)) DocSelection(start, at) else if (start != end) DocSelection(start, end) else return
        if (next != vm.range || vm.focus != null) vm.select(next)
    }

    /** One finger's way from touch to lift; true when it was taken for the selection. */
    fun gestures(radius: Float, reach: Float): suspend androidx.compose.ui.input.pointer.PointerInputScope.() -> Unit = {
        awaitEachGesture {
            held = null
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var dragging = vm.range != null && grab(down.position, radius, reach)
            if (dragging) down.consume()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val now = event.changes.firstOrNull { it.id == down.id } ?: break
                    val word = held
                    if (!dragging && word != null && now.pressed && (now.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        dragging = true
                        aim = Offset.Zero
                        fixed = DocPos(word.page, word.block, word.word.min) to DocPos(word.page, word.block, word.word.max)
                    }
                    if (dragging) { finger = now.position; follow(); event.changes.forEach { it.consume() } }
                } while (event.changes.any { it.pressed })
                // Held and let go in the same place: the word is in the text field, with the menu, as ever.
                if (!dragging) held?.then?.invoke()
            } finally { finger = null; fixed = null; held = null }
        }
    }
}

/** The two handles, and the pages going on by while a selection is dragged to the top or the foot of the screen. */
@Composable
internal fun DocRangeHandles(ranger: DocRanger, list: LazyListState) {
    val colour = onPaperAccent()
    Canvas(Modifier.fillMaxSize()) {
        for (foot in ranger.handles()) {
            drawLine(colour, foot, foot + Offset(0f, HANDLE.toPx()), 2.dp.toPx())
            drawCircle(colour, HANDLE.toPx(), foot + Offset(0f, HANDLE.toPx()))
        }
    }
    val edge = with(LocalDensity.current) { EDGE.toPx() }
    val by by remember(ranger, edge) {
        derivedStateOf {
            val y = ranger.finger?.y ?: return@derivedStateOf 0f
            val high = list.layoutInfo.viewportSize.height
            if (y < edge) (y - edge) / 4f else if (y > high - edge) (y - high + edge) / 4f else 0f
        }
    }
    val going = by != 0f
    LaunchedEffect(going) {
        while (by != 0f) {
            withFrameNanos { }
            if (list.dispatchRawDelta(by.coerceIn(-edge / 3f, edge / 3f)) == 0f) break
            ranger.follow()
        }
    }
}

/** Reads and takes the touches that select; goes on the box the pages are in. */
@Composable
internal fun Modifier.selecting(ranger: DocRanger): Modifier {
    val (radius, reach) = with(LocalDensity.current) { HANDLE.toPx() to HANDLE_REACH.toPx() }
    return pointerInput(ranger) { ranger.gestures(radius, reach)() }
}

/**
 * What can be done with text selected over several blocks: select all, copy, cut, delete, and [format] (the formatting bar) under
 * them, or beside them where the window is wide. All four are on the screen at every width and text size: each has a quarter of
 * the row, with its word under the icon where all four words fit.
 */
@Composable
internal fun DocRangeBar(onAll: () -> Unit, onCopy: () -> Unit, onCut: () -> Unit, onDelete: () -> Unit, format: @Composable (Modifier) -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val buttons: @Composable (Modifier) -> Unit = { modifier ->
                BoxWithConstraints(modifier.requiredHeight(48.dp).testTag(DOC_RANGE_BAR_TAG)) {
                    val acts = listOf(
                        RangeAct(Icons.Default.ContentCopy, stringResource(R.string.doc_copy), DOC_RANGE_COPY_TAG, onCopy),
                        RangeAct(Icons.Default.ContentCut, stringResource(R.string.doc_range_cut), DOC_RANGE_CUT_TAG, onCut),
                        RangeAct(Icons.Default.Delete, stringResource(R.string.common_delete), DOC_RANGE_DELETE_TAG, onDelete),
                        RangeAct(Icons.Default.SelectAll, stringResource(R.string.ux3_org_select_all), DOC_RANGE_ALL_TAG, onAll)
                    )
                    val style = MaterialTheme.typography.labelSmall.cappedFontScale(1f)
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val room = constraints.maxWidth / acts.size - with(LocalDensity.current) { 4.dp.roundToPx() }
                    val worded = remember(acts.map { it.words }, style, room) { acts.all { measurer.fits(it.words, style, room, lines = 1) } }
                    Row(Modifier.fillMaxWidth()) { acts.forEach { Act(it, style.takeIf { worded }, Modifier.weight(1f)) } }
                }
            }
            if (maxWidth >= ONE_ROW) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { buttons(Modifier.weight(0.45f)); format(Modifier.weight(0.55f)) }
            else androidx.compose.foundation.layout.Column { buttons(Modifier.fillMaxWidth()); format(Modifier.fillMaxWidth()) }
        }
    }
}

private class RangeAct(val icon: ImageVector, val words: String, val tag: String, val onClick: () -> Unit)

@Composable
private fun Act(act: RangeAct, style: androidx.compose.ui.text.TextStyle?, modifier: Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier.requiredHeight(48.dp).clickable(role = Role.Button, onClick = act.onClick)
            .semantics(mergeDescendants = true) { if (style == null) contentDescription = act.words }.testTag(act.tag),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(act.icon, contentDescription = null, modifier = Modifier.size(if (style == null) 24.dp else 20.dp), tint = MaterialTheme.colorScheme.primary)
        if (style != null) Text(act.words, style = style, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
    }
}
