package com.example.scanpro.scanner.ui

import com.example.scanpro.core.ui.AddMoreThumb
import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.scanner.DocumentDetection
import com.example.scanpro.scanner.DocumentMlRuntime
import com.example.scanpro.scanner.PageIssue
import com.example.scanpro.scanner.QuadGeometry
import com.example.scanpro.scanner.REVIEW_SLIDER_MAX
import com.example.scanpro.scanner.REVIEW_SLIDER_MIN
import com.example.scanpro.scanner.cachedThumbnail
import com.example.scanpro.scanner.reviewAdjustments
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.core.designsystem.cappedFontScale
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import com.example.scanpro.model.PageFilter
import com.example.scanpro.core.util.formatBytes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.draw.drawBehind
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.scanpro.core.ui.at
import com.example.scanpro.core.ui.inView
import com.example.scanpro.core.ui.rememberCropPlace
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.imaging.ImageProcessor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.LruCache
import androidx.compose.material3.SwitchDefaults
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.memory.MemoryTrim

/** A 48 dp round outlined icon button, the shape of Rotate, for the bottom row (U6). */
@Composable
internal fun RoundOutlineButton(icon: ImageVector, label: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .requiredSize(48.dp)
            .clip(RoundedCornerShape(50))
            .border(BorderStroke(1.dp, if (enabled) outline else outline.copy(alpha = 0.38f)), RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }
}

/**
 * Thumbnails of every page: tap one to adjust it, long-press and drag one to put the pages in order (the strip scrolls
 * when the thumbnail is held at either end), swipe one up to remove that page ([onRemove]; never the last page left),
 * "+" at the end takes another page. Screen readers get "Move earlier", "Move later" and "Remove page" actions on each
 * thumbnail instead of the gestures.
 */
@Composable
internal fun ReviewFilmstrip(
    pages: List<Uri>,
    quality: Map<String, Set<PageIssue>>,
    /** Keys of pages that look like an earlier one (and have not been kept): marked like a flagged page. */
    duplicates: Set<String> = emptySet(),
    current: Int,
    refresh: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    /** Removes the page at this position and offers Undo; null leaves the strip without the swipe. */
    onRemove: ((Int) -> Unit)? = null
) {
    // Bounded (8 MB, about a hundred thumbnails): the strip lives as long as the review, and a plain map kept every
    // thumbnail of every earlier rotation and of every page since deleted.
    val cache = remember {
        MemoryTrim.track(object : LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        })
    }
    // Entries of an older rotation, or of a page that is gone, can never be asked for again: let go of them now.
    LaunchedEffect(refresh, pages.size) {
        val live = pages.mapTo(HashSet()) { "$it#$refresh" }
        cache.snapshot().keys.forEach { if (it !in live) cache.remove(it) }
    }
    val listState = rememberLazyListState()
    // Not while dragging: scrolling to the selected page would pull the strip out from under the finger.
    var draggingKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(current, pages.size) {
        if (draggingKey == null && current in pages.indices) listState.animateScrollToItem(current)
    }
    val addLabel = stringResource(R.string.scan_review_add_another_page)
    val moveEarlierLabel = stringResource(R.string.scan_review_move_earlier)
    val moveLaterLabel = stringResource(R.string.scan_review_move_later)
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // One thumbnail plus the gap: dragging this far past a neighbour swaps the two.
    val step = with(LocalDensity.current) { (48.dp + 8.dp).toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRemove by rememberUpdatedState(onRemove)
    val latestPages by rememberUpdatedState(pages)
    val removeLabel = stringResource(R.string.tools_page_remove)
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Swipe up to remove: one thumbnail at a time follows the finger up and fades; past this far it goes on release.
    val canRemove = enabled && onRemove != null && pages.size > 1
    val removeAt = with(density) { 40.dp.toPx() }
    var swipingKey by remember { mutableStateOf<String?>(null) }
    var swipeUp by remember { mutableFloatStateOf(0f) }
    var settle by remember { mutableStateOf<Job?>(null) }
    fun settleBack() {
        settle?.cancel()
        if (!motion) { swipeUp = 0f; swipingKey = null; return }
        settle = scope.launch {
            animate(swipeUp, 0f, animationSpec = spring(stiffness = 700f)) { value, _ -> swipeUp = value }
            swipingKey = null
        }
    }

    /** Swaps the dragged page with its neighbour once it has been carried a whole thumbnail past it. */
    fun swapIfPast(key: String) {
        // Found by key at every step, so another change to the pages mid-drag can't move the wrong one.
        val from = latestPages.indexOfFirst { it.toString() == key }
        if (from < 0) return
        // Towards the end of the row is right in left-to-right layouts and left in right-to-left ones.
        val forward = if (isRtl) -dragOffset else dragOffset
        val to = when {
            forward > step && from < latestPages.lastIndex -> from + 1
            forward < -step && from > 0 -> from - 1
            else -> return
        }
        // The strip keeps its scroll on the first visible item's key; when that item is the one
        // moving, pin the position first, or the strip would jump along with it.
        val first = listState.firstVisibleItemIndex
        if (first == from || first == to) listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
        latestOnMove(from, to)
        // A tick for each place the page moves. The platform call: the scanner package does not import core.ui (architecture rule).
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        dragOffset += if ((to > from) != isRtl) -step else step
    }
    // Held at an end of the strip while dragging: the strip scrolls under the thumbnail, which keeps swapping along.
    var edgeScroll by remember { mutableIntStateOf(0) }
    val edgeZone = with(density) { 16.dp.toPx() }
    val edgeSpeed = with(density) { 5.dp.toPx() }
    LaunchedEffect(edgeScroll, draggingKey) {
        val key = draggingKey ?: return@LaunchedEffect
        if (edgeScroll == 0) return@LaunchedEffect
        while (true) {
            val moved = listState.scrollBy(edgeScroll * edgeSpeed)
            if (moved == 0f) break
            dragOffset += if (isRtl) -moved else moved
            swapIfPast(key)
            withFrameNanos { }
        }
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
    ) {
        itemsIndexed(pages, key = { _, uri -> uri.toString() }, contentType = { _, _ -> "review_thumb" }) { index, uri ->
            // A turned page is decoded again: the refresh counter is part of the cache key.
            val cacheKey = "$uri#$refresh"
            val thumbnail by produceState<Bitmap?>(initialValue = cache.get(cacheKey), cacheKey) {
                // Looked up on every new key (a turned page), not only while empty: the old picture stays until the new is ready (R102).
                cachedThumbnail(cache, cacheKey) {
                    withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeOrientedScaled(uri.path.orEmpty(), 160) }.getOrNull() }
                }?.let { value = it }
            }
            val isCurrent = index == current
            val key = uri.toString()
            val flagged = quality[key].orEmpty().isNotEmpty()
            val repeated = key in duplicates
            val label = stringResource(
                when { flagged -> R.string.scan_quality_page_flagged; repeated -> R.string.scan_duplicate_page_flagged; else -> R.string.scan_review_page_n },
                index + 1
            )
            val dragging = draggingKey == key
            Box(
                Modifier
                    .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                    // Outside the lift layer below: inside it, finger movement would be scaled down by the 1.08x lift.
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingKey = key
                                dragOffset = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount.x
                                swapIfPast(key)
                                val info = listState.layoutInfo
                                val slot = info.visibleItemsInfo.firstOrNull { it.key == key }
                                val forward = if (isRtl) -dragOffset else dragOffset
                                edgeScroll = when {
                                    slot == null -> 0
                                    forward > 0f && slot.offset + forward + slot.size > info.viewportEndOffset - edgeZone -> 1
                                    forward < 0f && slot.offset + forward < info.viewportStartOffset + edgeZone -> -1
                                    else -> 0
                                }
                            },
                            onDragEnd = { draggingKey = null; dragOffset = 0f; edgeScroll = 0 },
                            onDragCancel = { draggingKey = null; dragOffset = 0f; edgeScroll = 0 }
                        )
                    }
                    .pointerInput(canRemove) {
                        if (!canRemove) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var travel = Offset.Zero
                            var started = false
                            var armed = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    // The long-press drag (reorder) has this finger: an upward wobble there removes nothing.
                                    if (draggingKey != null) break
                                    if (!change.pressed) {
                                        // A touch the system took away (a system gesture, the palm) also ends without the
                                        // finger down, already consumed: nobody let go, so nothing is removed.
                                        if (!started || change.isConsumed) break
                                        val at = latestPages.indexOfFirst { it.toString() == key }
                                        // Never the last page left: removing it would close the review with no Undo to offer.
                                        if (-swipeUp > removeAt && at >= 0 && latestPages.size > 1) {
                                            swipingKey = null
                                            swipeUp = 0f
                                            latestOnRemove?.invoke(at)
                                        }
                                        break
                                    }
                                    val moved = change.positionChange()
                                    if (!started) {
                                        if (change.isConsumed) break
                                        travel += moved
                                        if (travel.getDistance() <= viewConfiguration.touchSlop) continue
                                        // Decided once, as the strip decides to scroll: only a drag that sets off upwards is a swipe.
                                        if (-travel.y <= abs(travel.x)) break
                                        settle?.cancel()
                                        started = true
                                        swipingKey = key
                                        swipeUp = 0f
                                    } else {
                                        swipeUp = (swipeUp + moved.y).coerceAtMost(0f)
                                        val over = -swipeUp > removeAt
                                        // A tick as it passes the point of no return (and back). The platform call: the scanner package does not import core.ui (architecture rule).
                                        if (over != armed) { armed = over; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                    }
                                    change.consume()
                                }
                            } finally {
                                // Let go too early, taken over by the reorder drag, or cut short (a save started, so
                                // removing stopped being possible): the thumbnail goes back to its place either way.
                                if (started && swipingKey == key) settleBack()
                            }
                        }
                    }
                    .graphicsLayer {
                        if (swipingKey == key) {
                            translationY = swipeUp
                            alpha = 1f - 0.6f * (-swipeUp / removeAt).coerceIn(0f, 1f)
                        }
                        if (dragging) {
                            translationX = dragOffset
                            scaleX = 1.08f
                            scaleY = 1.08f
                            shadowElevation = 8.dp.toPx()
                        }
                    }
                    .size(48.dp, 56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        if (isCurrent) 2.dp else 1.dp,
                        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(6.dp)
                    )
                    .clickable(enabled = enabled, role = Role.Tab, onClick = { onSelect(index) })
                    .semantics {
                        contentDescription = label
                        selected = isCurrent
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(moveEarlierLabel) { latestOnMove(index, index - 1); true })
                            if (index < pages.lastIndex) add(CustomAccessibilityAction(moveLaterLabel) { latestOnMove(index, index + 1); true })
                            if (canRemove) add(CustomAccessibilityAction(removeLabel) { latestOnRemove?.invoke(index); true })
                        }
                    }
            ) {
                thumbnail?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (flagged || repeated) {
                    // A small amber dot (it was a warning triangle in a dark disc): the chip in the top bar has the words.
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .size(12.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(2.dp)
                            .background(QualityAmber, CircleShape)
                    )
                }
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp))
                        .padding(horizontal = 4.dp)
                )
            }
        }
        item(key = "add-page") {
            AddMoreThumb(addLabel, enabled, onAdd, width = 48.dp, height = 56.dp)
        }
    }
}

/** Amber for "worth a look": readable on the dark thumbnail badge and as the notice's icon in both themes. */
internal val QualityAmber = Color(0xFFFFB13D)

/**
 * F515: the notice's lines, most serious first. Blurred and too dark together read as one sentence (they were two run-on
 * lines, "…hard to read" straight into "This page looks too dark"); several different issues each get a bullet.
 */
internal fun qualityMessages(issues: Set<PageIssue>): List<Int> {
    val both = PageIssue.BLURRY in issues && PageIssue.DARK in issues
    return PageIssue.entries.filter { it in issues }.mapNotNull { issue ->
        when {
            both && issue == PageIssue.BLURRY -> R.string.scan_quality_blurry_dark
            both && issue == PageIssue.DARK -> null
            else -> issue.messageRes
        }
    }
}

/** A labelled, tappable value above the Save button: the new document's name or folder. */
@Composable
internal fun SaveOptionCell(
    label: String,
    value: String,
    chosen: Boolean,
    icon: ImageVector,
    enabled: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClickLabel = onClickLabel, onClick = onClick)
            // At least 48 dp tall so the row is easy to hit with a thumb (two small lines alone are about 40 dp).
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                // Whole: a long folder name takes a second line (and a third at most) rather than an ellipsis (P4).
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** How far (px) a sideways swipe on the review stage must travel to turn the page; shorter swipes ease back. */
private const val SWIPE_TURN_PX = 120f

/**
 * Which way a sideways swipe of [travel] px (negative towards the end of the row) turns the review stage from page
 * [current] of 0..[lastIndex]: +1 forward, -1 back, 0 for none (too short, at either end, or while [blocked]); a 0
 * swipe eases back to rest.
 */
internal fun swipeTurn(travel: Float, current: Int, lastIndex: Int, blocked: Boolean): Int = when {
    blocked -> 0
    travel < -SWIPE_TURN_PX && current < lastIndex -> 1
    travel > SWIPE_TURN_PX && current > 0 -> -1
    else -> 0
}
/** Panels: the Filters editor's controls (step [STEP_EDITOR]); Crop and Reorder; and none (the plain review). */
internal const val PANEL_FILTERS = 0
internal const val PANEL_CROP = 2
internal const val PANEL_REORDER = 3
internal const val PANEL_MAIN = 4

/**
 * One slider row: label · slider · value, a whole number from −50 to 50 with its sign (+12, −8). Like the edge sliders,
 * it is centred on 0: nothing is filled at 0 and the fill grows from the middle (the stock track was filled from the left
 * to the centre and read as "50 %"); the phone ticks as the thumb crosses 0.
 */
@Composable
internal fun AdjustmentRow(label: String, value: Int, enabled: Boolean, onValueChange: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val active = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f)
    val rest = scheme.onSurface.copy(alpha = if (enabled) 0.3f else 0.12f)
    // At least 48 dp tall so the slider takes taps on a full target; the label wraps to two lines and the value box
    // grows at large font sizes rather than clipping (a11y-adaptive-2).
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 88.dp, max = 120.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = {
                val next = it.roundToInt().coerceIn(REVIEW_SLIDER_MIN, REVIEW_SLIDER_MAX)
                if (next != value) {
                    if (next == 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueChange(next)
                }
            },
            valueRange = REVIEW_SLIDER_MIN.toFloat()..REVIEW_SLIDER_MAX.toFloat(),
            enabled = enabled,
            // The stock track is hidden and the centred one drawn behind the thumb (this Slider has no track slot for a plain value).
            colors = SliderDefaults.colors(
                activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
                disabledActiveTrackColor = Color.Transparent, disabledInactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
            ),
            modifier = Modifier.weight(1f)
                .drawBehind {
                    val y = size.height / 2f
                    val stroke = 4.dp.toPx()
                    // The thumb's centre travels between these two ends (half the 4 dp thumb in from each side).
                    val start = 2.dp.toPx()
                    val end = size.width - 2.dp.toPx()
                    val mid = (start + end) / 2f
                    val at = start + (value - REVIEW_SLIDER_MIN) / (REVIEW_SLIDER_MAX - REVIEW_SLIDER_MIN).toFloat() * (end - start)
                    val shown = if (layoutDirection == LayoutDirection.Rtl) size.width - at else at
                    drawLine(rest, Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
                    if (abs(shown - mid) > 0.5f) drawLine(active, Offset(mid, y), Offset(shown, y), stroke, StrokeCap.Round)
                    // The neutral mark at 0.
                    drawLine(rest.copy(alpha = 0.8f), Offset(mid, y - 7.dp.toPx()), Offset(mid, y + 7.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                }
                .semantics { contentDescription = label; stateDescription = value.toString() }
        )
        Text(
            sideSliderText(value),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 36.dp)
        )
    }
}

/**
 * The page with a draggable four-corner outline. Dragging moves whichever handle is nearest the touch. In
 * [curveMode] the handle in the middle of each edge bends that edge; otherwise it moves the whole edge (both its corners)
 * straight in or out, as in other scanner apps (S5). A side handle is hidden on an edge shorter than
 * [SIDE_HANDLE_MIN_EDGE], so it never crowds the corner handles of a small page.
 *
 * While a handle is dragged the outline is kept here and only this canvas is drawn again; [onCropChange] is told when the
 * finger lifts. It used to be told of every movement, and the whole review screen was put together again for each (F887).
 */
@Composable
internal fun CropCanvas(
    image: Bitmap,
    display: Bitmap = image,
    crop: CropQuad,
    curveMode: Boolean,
    enabled: Boolean,
    /** The theme's primary colour: the outline fill and the handle rings. */
    accent: Color,
    onCropChange: (CropQuad) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var active by remember { mutableIntStateOf(0) }
    // The outline as it is being dragged; null when nothing is.
    var held by remember { mutableStateOf<CropQuad?>(null) }
    val latest by rememberUpdatedState(crop)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestCurveMode by rememberUpdatedState(curveMode)
    val pagePreview = stringResource(R.string.a11y_page_preview)
    // The page is fitted to both the width and the height with a safe gutter round it, so a handle on the page's
    // edge is drawn whole and can be grabbed from every side, not just from its inner half.
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val handleInset = minOf(18.dp, maxWidth / 10f, maxHeight / 10f)
        val insetPx = with(LocalDensity.current) { handleInset.toPx() }
        // F1014: the outlined page fills the view.
        val place by rememberCropPlace(
            crop, held != null, Size(image.width.toFloat(), image.height.toFloat()), Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
            insetPx, with(LocalDensity.current) { minOf(30.dp, maxWidth / 8f, maxHeight / 8f).toPx() }
        )
        Canvas(
            Modifier
                .fillMaxSize()
                .testTag(CROP_CANVAS_TAG)
                .semantics { contentDescription = pagePreview }
                .pointerInput(image) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val shown = place
                        val contentWidth = shown.width
                        val contentHeight = shown.height
                        val seen = shown.inView(Size(size.width.toFloat(), size.height.toFloat()))
                        val points = handles(latest, curveMode = true).map(shown::at)
                        // Corners always; edge middles to bend in curve mode, or to move a long enough edge in straight mode.
                        val minEdge = SIDE_HANDLE_MIN_EDGE.toPx()
                        val usable = points.indices.filter {
                            it < 4 || latestCurveMode || sideHandleShown(latest, it - 4, contentWidth, contentHeight, minEdge)
                        }
                        val nearest = usable.minByOrNull { hypot(points[it].x - down.position.x, points[it].y - down.position.y) } ?: 0
                        val reach = 48.dp.toPx()
                        val distance = hypot(points[nearest].x - down.position.x, points[nearest].y - down.position.y)
                        // Away from every corner the touch is left alone, so the page can be swiped.
                        if (distance > reach || !latestEnabled) return@awaitEachGesture
                        active = nearest
                        val before = latest
                        var quad = before
                        held = quad
                        var buzzed = false
                        // The last place counts however the drag ends: the finger lifts, or the picture goes away under it.
                        try { drag(down.id) { change ->
                            change.consume()
                            val delta = change.position - change.previousPosition
                            if (active >= 4) {
                                if (latestCurveMode) {
                                    quad = bend(quad, active - 4, delta.x / contentWidth, delta.y / contentHeight)
                                } else {
                                    val shifted = shiftEdge(quad, active - 4, delta.x, delta.y, contentWidth, contentHeight)
                                    // A buzz when the frame or the outline's shape stops the edge short of the finger.
                                    if (shifted.stopped && !buzzed) { buzzed = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                    quad = shifted.crop
                                }
                                held = quad
                                return@drag
                            }
                            val list = corners(quad).toMutableList()
                            val p = list[active]
                            val wanted = NormalizedPoint(
                                (p.x + delta.x / contentWidth).coerceIn(minOf(seen.left, p.x), maxOf(seen.right, p.x)),
                                (p.y + delta.y / contentHeight).coerceIn(minOf(seen.top, p.y), maxOf(seen.bottom, p.y))
                            )
                            // D01: a corner never crosses the outline's other sides or folds it inward; it stays at its
                            // last valid place (a page saved from a crossing outline used to come out as the whole photo).
                            val allowed = QuadGeometry.cornerKeepingConvex(
                                list.map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) }, active,
                                QuadGeometry.P(wanted.x.toDouble(), wanted.y.toDouble())
                            )
                            val moved = NormalizedPoint(allowed.x.toFloat(), allowed.y.toFloat())
                            if (moved != wanted && !buzzed) { buzzed = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            list[active] = moved
                            // copy() keeps any bends: they are stored relative to the corners, so they follow them.
                            quad = quad.copy(topLeft = list[0], topRight = list[1], bottomRight = list[2], bottomLeft = list[3])
                            held = quad
                        } } finally {
                            if (quad != before) onCropChange(quad)
                            held = null
                        }
                    }
                }
        ) {
            val contentWidth = place.width
            val contentHeight = place.height
            fun photo(picture: Bitmap) = drawImage(
                picture.asImageBitmap(),
                dstOffset = IntOffset(place.left.toInt(), place.top.toInt()),
                dstSize = IntSize(contentWidth.toInt(), contentHeight.toInt())
            )
            val shown = held ?: crop
            val all = handles(shown, curveMode = true).map(place::at)
            val points = all.take(4)
            // Each edge as the curve it will be flattened along (a straight edge's midpoint gives a straight line).
            fun control(a: Offset, b: Offset, mid: Offset) = Offset(2f * mid.x - (a.x + b.x) / 2f, 2f * mid.y - (a.y + b.y) / 2f)
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (edge in 0 until 4) {
                    val a = points[edge]
                    val b = points[(edge + 1) % 4]
                    val c = control(a, b, all[4 + edge])
                    quadraticTo(c.x, c.y, b.x, b.y)
                }
                close()
            }
            // The filter is shown on the page alone: made for paper, it turned the table round it into wild colours (F1014).
            photo(image)
            drawRect(Color.Black.copy(alpha = 0.28f))
            clipPath(path) { photo(display) }
            drawPath(path, PageOutlineBlue.copy(alpha = 0.06f))
            // 3x3 interior alignment grid (matching professional scanner crop tools)
            for (i in 1..2) {
                val t = i / 3f
                val topP = Offset(points[0].x + (points[1].x - points[0].x) * t, points[0].y + (points[1].y - points[0].y) * t)
                val botP = Offset(points[3].x + (points[2].x - points[3].x) * t, points[3].y + (points[2].y - points[3].y) * t)
                drawLine(Color.White.copy(alpha = 0.35f), topP, botP, strokeWidth = 1.dp.toPx())
                drawLine(PageOutlineBlue.copy(alpha = 0.55f), topP, botP, strokeWidth = 1.dp.toPx())

                val leftP = Offset(points[0].x + (points[3].x - points[0].x) * t, points[0].y + (points[3].y - points[0].y) * t)
                val rightP = Offset(points[1].x + (points[2].x - points[1].x) * t, points[1].y + (points[2].y - points[1].y) * t)
                drawLine(Color.White.copy(alpha = 0.35f), leftP, rightP, strokeWidth = 1.dp.toPx())
                drawLine(PageOutlineBlue.copy(alpha = 0.55f), leftP, rightP, strokeWidth = 1.dp.toPx())
            }
            drawPath(path, PageOutlineBlue, style = Stroke(width = 2.dp.toPx()))
            // Corner handles: 30 dp circles with a translucent primary fill, a white ring and a thin primary outer ring.
            points.forEach { centre ->
                drawCircle(PageOutlineBlue.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = centre)
                drawCircle(Color.White, radius = 13.dp.toPx(), center = centre, style = Stroke(width = 2.5.dp.toPx()))
                drawCircle(PageOutlineBlue, radius = 15.dp.toPx(), center = centre, style = Stroke(width = 1.5.dp.toPx()))
            }
            if (curveMode) {
                all.drop(4).forEach { drawCircle(Amber, radius = 9.dp.toPx(), center = it) }
            } else {
                // Side handles (S5): a short bar along each long enough edge, in the corner handles' colours.
                val minEdge = SIDE_HANDLE_MIN_EDGE.toPx()
                val half = 11.dp.toPx()
                for (edge in 0 until 4) {
                    if (!sideHandleShown(shown, edge, contentWidth, contentHeight, minEdge)) continue
                    val a = points[edge]
                    val b = points[(edge + 1) % 4]
                    val length = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                    val along = Offset((b.x - a.x) / length * half, (b.y - a.y) / length * half)
                    val centre = all[4 + edge]
                    drawLine(PageOutlineBlue, centre - along, centre + along, strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(Color.White, centre - along, centre + along, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            if (held != null && active < 4) {
                val corner = corners(shown)[active]
                val sample = 96
                val sx = (corner.x * image.width).toInt().coerceIn(0, image.width - 1)
                val sy = (corner.y * image.height).toInt().coerceIn(0, image.height - 1)
                val left = (sx - sample / 2).coerceIn(0, (image.width - sample).coerceAtLeast(0))
                val top = (sy - sample / 2).coerceIn(0, (image.height - sample).coerceAtLeast(0))
                val loupe = 120.dp.toPx()
                val dstLeft = if (corner.x < 0.5f) size.width - loupe - 8.dp.toPx() else 8.dp.toPx()
                val dstTop = 8.dp.toPx()
                drawRect(Color.Black.copy(alpha = 0.8f), Offset(dstLeft - 4.dp.toPx(), dstTop - 4.dp.toPx()), Size(loupe + 8.dp.toPx(), loupe + 8.dp.toPx()))
                drawImage(
                    image.asImageBitmap(),
                    srcOffset = IntOffset(left, top),
                    srcSize = IntSize(sample.coerceAtMost(image.width - left), sample.coerceAtMost(image.height - top)),
                    dstOffset = IntOffset(dstLeft.toInt(), dstTop.toInt()),
                    dstSize = IntSize(loupe.toInt(), loupe.toInt())
                )
                val c = Offset(dstLeft + loupe / 2f, dstTop + loupe / 2f)
                drawLine(Color.White, Offset(c.x - 14.dp.toPx(), c.y), Offset(c.x + 14.dp.toPx(), c.y), strokeWidth = 2f)
                drawLine(Color.White, Offset(c.x, c.y - 14.dp.toPx()), Offset(c.x, c.y + 14.dp.toPx()), strokeWidth = 2f)
            }
        }
    }
}

private fun corners(crop: CropQuad) = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)

/** The crop canvas, for tests. */
internal const val CROP_CANVAS_TAG = "cropCanvas"

/** The corners, then (in curve mode) the middle of the top, right, bottom and left edges, bends included. */
internal fun handles(crop: CropQuad, curveMode: Boolean): List<NormalizedPoint> {
    val c = corners(crop)
    if (!curveMode) return c
    fun mid(a: NormalizedPoint, b: NormalizedPoint, bow: NormalizedPoint?) =
        NormalizedPoint((a.x + b.x) / 2f + (bow?.x ?: 0f), (a.y + b.y) / 2f + (bow?.y ?: 0f))
    return c + listOf(
        mid(c[0], c[1], crop.topBow), mid(c[1], c[2], crop.rightBow),
        mid(c[2], c[3], crop.bottomBow), mid(c[3], c[0], crop.leftBow)
    )
}

/** Shortest edge, on screen, that shows a straight-mode side handle: about three handle widths, two touch targets. */
internal val SIDE_HANDLE_MIN_EDGE = 96.dp

/** Whether edge [edge] (0 top, 1 right, 2 bottom, 3 left) is at least [minEdgePx] long on a [widthPx] x [heightPx] page. */
internal fun sideHandleShown(crop: CropQuad, edge: Int, widthPx: Float, heightPx: Float, minEdgePx: Float): Boolean {
    val c = corners(crop)
    val a = c[edge]
    val b = c[(edge + 1) % 4]
    return hypot((b.x - a.x) * widthPx, (b.y - a.y) * heightPx) >= minEdgePx
}

/** The outline after a side-handle drag, and whether the frame or the outline's shape held the edge back. */
internal data class EdgeShift(val crop: CropQuad, val stopped: Boolean)

/**
 * Moves edge [edge] (0 top, 1 right, 2 bottom, 3 left) as one piece by the part of a drag of ([dxPx], [dyPx]) screen
 * pixels that is square to the edge, on a page drawn [widthPx] x [heightPx]; the edge keeps its slant and length. Both
 * corners stay inside the frame (the move is shortened, not bent, at the border) and the outline never folds or crosses
 * ([QuadGeometry.limitMoveKeepingConvex]). Bends are kept: they are stored relative to the corners.
 */
internal fun shiftEdge(crop: CropQuad, edge: Int, dxPx: Float, dyPx: Float, widthPx: Float, heightPx: Float): EdgeShift {
    val list = corners(crop).toMutableList()
    val first = edge.mod(4)
    val second = (first + 1) % 4
    val a = list[first]
    val b = list[second]
    val ex = (b.x - a.x) * widthPx
    val ey = (b.y - a.y) * heightPx
    val length = hypot(ex, ey)
    if (length < 1e-3f || widthPx <= 0f || heightPx <= 0f || dxPx.isNaN() || dyPx.isNaN()) return EdgeShift(crop, false)
    // The unit normal on screen, the drag projected on it, then back to page fractions.
    val nx = -ey / length
    val ny = ex / length
    val along = dxPx * nx + dyPx * ny
    val mx = nx * along / widthPx
    val my = ny * along / heightPx
    if (mx == 0f && my == 0f) return EdgeShift(crop, false)
    // The largest share of the move that keeps both corners inside the frame.
    fun room(p: Float, m: Float) = when {
        m > 0f -> (1f - p) / m
        m < 0f -> -p / m
        else -> Float.POSITIVE_INFINITY
    }
    val share = minOf(1f, room(a.x, mx), room(b.x, mx), room(a.y, my), room(b.y, my)).coerceAtLeast(0f)
    list[first] = NormalizedPoint(a.x + mx * share, a.y + my * share)
    list[second] = NormalizedPoint(b.x + mx * share, b.y + my * share)
    val settled = QuadGeometry.limitMoveKeepingConvex(
        corners(crop).map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) },
        list.map { QuadGeometry.P(it.x.toDouble(), it.y.toDouble()) }
    ).map { NormalizedPoint(it.x.toFloat(), it.y.toFloat()) }
    val stopped = share < 1f || settled != list
    return EdgeShift(crop.copy(topLeft = settled[0], topRight = settled[1], bottomRight = settled[2], bottomLeft = settled[3]), stopped)
}

/** Bends edge [edge] (0 top, 1 right, 2 bottom, 3 left) by a drag of (dx, dy), within sensible limits. */
internal fun bend(crop: CropQuad, edge: Int, dx: Float, dy: Float): CropQuad {
    fun moved(bow: NormalizedPoint?) = NormalizedPoint(((bow?.x ?: 0f) + dx).coerceIn(-0.3f, 0.3f), ((bow?.y ?: 0f) + dy).coerceIn(-0.3f, 0.3f))
    return when (edge) {
        0 -> crop.copy(topBow = moved(crop.topBow))
        1 -> crop.copy(rightBow = moved(crop.rightBow))
        2 -> crop.copy(bottomBow = moved(crop.bottomBow))
        else -> crop.copy(leftBow = moved(crop.leftBow))
    }
}

/** Detected page outline, or the whole frame when nothing convincing is found. */
internal fun detectQuad(image: Bitmap): CropQuad {
    val detection = runCatching { DocumentMlRuntime.detect(image) }.getOrNull()
    val quad = detection?.quad
    return if (detection != null && quad != null && detection.isUsableOutline(DocumentDetection.MIN_PAGE_AREA)) quad else CropQuad.DEFAULT
}

/** Memory the review filmstrip may spend on page thumbnails. */
private const val THUMBNAIL_CACHE_BYTES = 8 * 1024 * 1024

/** Longest side of the review's finished-page preview (T52: previews are made from a copy of at most 1,280 px). */
internal const val REVIEW_PREVIEW_MAX_SIDE = 1280

/**
 * A page's adjustments after a review slider or clean-up chip, or null when they equal [newPage] (the page then keeps no
 * entry). [now] is what the page had: the pen-ink choice (set elsewhere) is carried through, a slider step used to drop it.
 */
internal fun nextReviewAdjustments(
    bri: Int, con: Int, sat: Int, removeShadows: Boolean, removeFingers: Boolean, now: PageAdjustments, newPage: PageAdjustments
): PageAdjustments? {
    val next = reviewAdjustments(bri, con, sat, removeShadows = removeShadows, removeFingers = removeFingers).copy(penInk = now.penInk)
    return next.takeIf { it != newPage }
}

/** Changes closer together than this are one burst: one Undo takes back all of a burst, and no more (R4). */
internal const val REVIEW_UNDO_BURST_MS = 1_500L


/**
 * The Save step's look at the result (S7, 2026-12-18): a pager of the final pages, each rendered as the saved page will
 * look (filter, sliders and outline), and under it "3 pages · about 1.2 MB". The size is the sum of the page files, which
 * the PDF keeps as JPEG, so it is an estimate and is worded as one.
 */
@Composable
internal fun ReviewSavePager(
    pages: List<Uri>,
    quads: Map<String, CropQuad>,
    filters: Map<String, PageFilter>,
    adjustments: Map<String, PageAdjustments>,
    defaultFilter: PageFilter,
    newPageAdjustments: PageAdjustments,
    startIndex: Int,
    /** Gives the height: the pictures take what the two lines under them leave. */
    modifier: Modifier = Modifier,
    /** Makes a page's picture; a parameter so a test can hold it. */
    render: (File, PageFilter, CropQuad, PageAdjustments) -> Bitmap = { file, filter, quad, adjusted ->
        ImageProcessor.renderPreview(file, filter, 0, quad, adjusted, maxDimension = 900)
    },
) {
    val context = LocalContext.current
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))) { pages.size }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            pageSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.fillMaxWidth().weight(1f).testTag(REVIEW_SAVE_PAGER_TAG)
        ) { index ->
            val uri = pages[index]
            val key = uri.toString()
            val look = Triple(quads[key], filters[key] ?: defaultFilter, adjustments[key] ?: newPageAdjustments)
            val bitmap by produceState<Bitmap?>(null, key, look) {
                // One low-priority thread: a page swiped away before its turn is dropped instead of rendering beside the page
                // in view.
                value = withContext(BackgroundWork.livePreview) {
                    runCatching { render(File(uri.path.orEmpty()), look.second, look.first ?: CropQuad.DEFAULT, look.third) }.getOrNull()
                }
            }
            // Each page has its own zoom, and is back at fit once another page has settled in its place.
            val zoom = remember(key) { ReviewZoomState() }
            LaunchedEffect(pager.settledPage) { if (pager.settledPage != index) zoom.reset() }
            Box(
                Modifier.fillMaxSize().padding(vertical = 8.dp).clipToBounds().testTag(REVIEW_ZOOM_TAG).reviewZoom(zoom, key),
                contentAlignment = Alignment.Center
            ) {
                val shown = bitmap
                if (shown != null) {
                    Image(
                        bitmap = remember(shown) { shown.asImageBitmap() },
                        contentDescription = stringResource(R.string.viewer_page_of, index + 1, pages.size),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom.scale
                                scaleY = zoom.scale
                                translationX = zoom.offset.x
                                translationY = zoom.offset.y
                            }
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            }
        }
        val bytes = remember(pages.toList()) { pages.sumOf { File(it.path.orEmpty()).length() } }
        Text(
            stringResource(
                R.string.scan_review_save_summary,
                androidx.compose.ui.res.pluralStringResource(R.plurals.pdf_outcome_pages, pages.size, pages.size),
                formatBytes(context, bytes)
            ),
            // 130 % at most, so at a 200 % text size the two lines here do not take the picture's height.
            style = MaterialTheme.typography.labelLarge.cappedFontScale(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp).testTag(REVIEW_SAVE_SUMMARY_TAG)
        )
        if (pages.size > 1) {
            Text(
                stringResource(R.string.viewer_page_of, pager.currentPage + 1, pages.size),
                style = MaterialTheme.typography.labelSmall.cappedFontScale(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal const val REVIEW_SAVE_PAGER_TAG = "review_save_pager"
internal const val REVIEW_SAVE_SUMMARY_TAG = "review_save_summary"
