package com.example.scanpro.core.ui

import com.example.scanpro.core.designsystem.cappedFontScale
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.memory.MemoryTrim
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Where a dragged page lands: [from] moved by [offsetPx] over cells [stepPx] wide, kept inside [count] pages. Pure, for tests. */
fun dragTarget(from: Int, offsetPx: Float, stepPx: Float, count: Int): Int =
    if (stepPx <= 0f || count <= 0) from else (from + Math.round(offsetPx / stepPx)).coerceIn(0, count - 1)

/** A cache for the strip's pictures: at most 6 MB, given up when the phone is short of memory. */
fun pageThumbCache(): LruCache<Int, Bitmap> = MemoryTrim.track(object : LruCache<Int, Bitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
})

/**
 * The strip of small page pictures shared by the viewer, Annotate, Sign and Fill scan (A6). [currentPage] is 0-based and
 * ringed and kept in view; [marked] pages carry a dot (annotations, stamps, filled fields); [selected], when given, shows a
 * tick badge on those pages; [onReorder] (from, to), when given, lets a long press and drag move a page, with the
 * earlier and later moves also offered as TalkBack actions. Pictures come from [thumbnail] (called off the main thread)
 * and are cached per [cacheKey], so scrolling back does not draw them again. The strip is bounded in width and each cell
 * is a fixed 48 dp, so it never stretches inside a bar.
 *
 * [drawsAtOnce] pictures are drawn at a time, however many cells are waiting. A PDF draws one page at a time, so the
 * others would only wait for its lock, where they cannot be stopped: a fling through a long PDF's strip used to put a
 * drawing for every page it passed in front of the page being read. A cell scrolled away before its turn is dropped.
 */
@Composable
fun PageThumbStrip(
    pageCount: Int,
    currentPage: Int,
    onJump: (Int) -> Unit,
    cacheKey: Any?,
    thumbnail: suspend (Int) -> Bitmap?,
    modifier: Modifier = Modifier,
    marked: Set<Int> = emptySet(),
    selected: Set<Int>? = null,
    enabled: Boolean = true,
    onReorder: ((from: Int, to: Int) -> Unit)? = null,
    floating: Boolean = true,
    /** The pictures, when the caller keeps them longer than the strip is on screen ([pageThumbCache]); else the strip's own. */
    cache: LruCache<Int, Bitmap>? = null,
    drawsAtOnce: Int = 1
) {
    val turns = remember(cacheKey, drawsAtOnce) { Semaphore(drawsAtOnce) }
    val own = remember(cacheKey, cache == null) { if (cache == null) pageThumbCache() else null }
    val thumbs = cache ?: own!!
    val stripState = rememberLazyListState()
    LaunchedEffect(currentPage) {
        val visible = stripState.layoutInfo.visibleItemsInfo.map { it.index }
        if (currentPage !in visible) stripState.animateScrollToItem((currentPage - 1).coerceAtLeast(0))
    }
    val step = with(LocalDensity.current) { 48.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragging by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val latestReorder by rememberUpdatedState(onReorder)
    val earlier = stringResource(R.string.doc_move_earlier)
    val later = stringResource(R.string.doc_move_later)
    val row = @Composable {
        LazyRow(
            state = stripState,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            userScrollEnabled = dragging < 0
        ) {
            items(count = pageCount, key = { it }) { index ->
                var thumb by remember(cacheKey, index) { mutableStateOf(thumbs[index]) }
                LaunchedEffect(cacheKey, index) {
                    if (thumb != null) return@LaunchedEffect
                    thumb = turns.withPermit {
                        withContext(BackgroundWork.thumbnails) {
                            val drawn = try {
                                thumbnail(index)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                null
                            }
                            drawn?.also { thumbs.put(index, it) }
                        }
                    }
                }
                val isMarked = index in marked
                val label = stringResource(if (isMarked) R.string.strip_page_marked else R.string.viewer_page_of, index + 1, pageCount)
                val isDragging = dragging == index
                val reorder = onReorder
                Box(
                    Modifier
                        .then(if (isDragging) Modifier.zIndex(1f) else Modifier)
                        .then(
                            if (reorder != null && enabled) Modifier.pointerInput(index, pageCount) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = index; dragOffset = 0f },
                                    onDrag = { change, amount -> change.consume(); dragOffset += amount.x },
                                    onDragEnd = {
                                        val to = dragTarget(index, if (rtl) -dragOffset else dragOffset, step, pageCount)
                                        dragging = -1; dragOffset = 0f
                                        if (to != index) latestReorder?.invoke(index, to)
                                    },
                                    onDragCancel = { dragging = -1; dragOffset = 0f }
                                )
                            } else Modifier
                        )
                        .graphicsLayer { if (isDragging) { translationX = dragOffset; scaleX = 1.08f; scaleY = 1.08f } }
                ) {
                    PageThumbCell(
                        label = label,
                        current = index == currentPage,
                        thumb = thumb,
                        marked = isMarked,
                        badge = selected?.contains(index),
                        enabled = enabled,
                        actions = if (reorder != null && enabled) buildList {
                            if (index > 0) add(CustomAccessibilityAction(earlier) { reorder(index, index - 1); true })
                            if (index < pageCount - 1) add(CustomAccessibilityAction(later) { reorder(index, index + 1); true })
                        } else emptyList(),
                        onJump = { onJump(index) }
                    )
                }
            }
        }
    }
    if (floating) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            shadowElevation = 6.dp,
            modifier = modifier.widthIn(max = 360.dp)
        ) { row() }
    } else {
        Box(modifier) { row() }
    }
}

/**
 * One cell: a 48 dp touch target around a 34 x 46 dp page. The ring marks the current page, a small dot the pages that
 * have marks, and [badge] (null: none, true: ticked, false: empty circle) a selection.
 */
@Composable
internal fun PageThumbCell(
    label: String,
    current: Boolean,
    thumb: Bitmap?,
    marked: Boolean = false,
    badge: Boolean? = null,
    enabled: Boolean = true,
    actions: List<CustomAccessibilityAction> = emptyList(),
    onJump: () -> Unit
) {
    Box(
        modifier = Modifier
            .requiredSize(48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label) { onJump() }
            .semantics { contentDescription = label; this.selected = current; if (actions.isNotEmpty()) customActions = actions },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 46.dp)
                .background(Color.White, RoundedCornerShape(4.dp))
                .border(
                    width = if (current) 2.dp else 0.5.dp,
                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(4.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(1.dp)
                )
            } else if (rememberOutlineVisible(true)) {
                // The page is still being drawn: a grey block the size of the picture (inside the fixed 34 x 46 dp
                // cell), once that has taken 150 ms. It stands still: a strip can hold dozens.
                OutlineBlock(Modifier.fillMaxSize().padding(4.dp), corner = 3.dp)
            }
        }
        if (marked) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 4.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.tertiary, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
        if (badge != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .background(if (badge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (badge) Text("\u2713", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall.cappedFontScale(1f)) // The circle does not grow with the font size (F944).
            }
        }
    }
}

