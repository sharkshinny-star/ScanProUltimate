package com.example.scanpro.feature.tools.edit

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import android.graphics.Bitmap
import com.example.scanpro.core.ui.rememberAppHaptics
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.detectEditorGestures
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.SignPlacement
import com.example.scanpro.imaging.StampGesture
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val SIGN_STAMP_TAG = "edit_sign_stamp"
internal const val SIGN_DELETE_CHIP_TAG = "edit_sign_delete_chip"
internal const val SIGN_HANDLE_TAG = "edit_sign_handle"

/** What a finger does to the stamps on a [SignEditSurface]; indices are into the whole placement list. */
internal class SignStampActions(
    val onSelect: (Int) -> Unit,
    val onMove: (index: Int, dx: Float, dy: Float) -> Unit,
    val onGestureStart: (Int) -> Unit,
    val onGestureEnd: (Int) -> Unit,
    /** Two fingers: grow by zoom and turn by twist degrees from the angle before the cling; true when it clung (a tick). */
    val onPinch: (index: Int, zoom: Float, twist: Float, rawTurn: Float) -> Boolean,
    /** A corner handle: the new width as a share of the page's width. */
    val onResize: (index: Int, width: Float) -> Unit,
    val onDelete: (Int) -> Unit
)

/** The smallest a stamp's touch area is, whatever its size on screen (E5). */
private val HALO = 48.dp
private val HANDLE_TOUCH = 48.dp
private val HANDLE_DOT = 14.dp
/** The delete chip's touch area, and the circle seen in it (F943). */
private val CHIP = 48.dp
private val CHIP_CIRCLE = 40.dp

/** Tells [onZoomedIn] when the page [page], shown [zoom] times as large, starts to need more detail, and when it no longer does. */
@Composable
internal fun ZoomedInEffect(page: Int, zoom: () -> Float, onZoomedIn: (Boolean) -> Unit) {
    val told by rememberUpdatedState(onZoomedIn)
    LaunchedEffect(page) { snapshotFlow { zoom() > 1.4f }.distinctUntilChanged().collectLatest { if (it) delay(200); told(it) } }
}

/** The pixels in one detailed page picture: about 24 MB, however long the page is. */
private const val SHARP_PAGE_PIXELS = 6_000_000f

/** How wide a page [aspect] times as wide as high is drawn in detail: up to 2,048 px, and never less than [least]. */
internal fun sharpPageWidth(aspect: Float, least: Int): Int =
    minOf(2048f, kotlin.math.sqrt(SHARP_PAGE_PIXELS * aspect.coerceAtLeast(0f))).toInt().coerceAtLeast(least)

/**
 * Sign mode's page (E5): the page picture with the stamps on [page]. Two fingers on the page zoom and pan it (one
 * finger pans while zoomed); a sideways swipe on the page at normal size turns the page ([onSwipe] gets +1 for the next
 * page). One finger on a stamp moves it, two pinch and twist it, its corner handles resize it and the chip above it
 * deletes it; every stamp can be touched over at least 48 dp. [onBackground] gets a tap on the page as shares of it.
 */
@Composable
internal fun SignEditSurface(
    image: Bitmap,
    page: Int,
    placements: List<SignPlacement>,
    selected: Int,
    actions: SignStampActions,
    onBackground: (x: Float, y: Float) -> Unit,
    onSwipe: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** The selected stamp covers text (E23): its outline is drawn in the error colour. */
    warnSelected: Boolean = false,
    /** The page is shown enlarged, or no longer: it can be drawn in more detail then. */
    onZoomedIn: (Boolean) -> Unit = {}
) {
    val pageBitmap = remember(image) { image.asImageBitmap() }
    val density = LocalDensity.current
    val background by rememberUpdatedState(onBackground)
    val swipe by rememberUpdatedState(onSwipe)
    var scale by remember(page) { mutableFloatStateOf(1f) }
    var pan by remember(page) { mutableStateOf(Offset.Zero) }
    ZoomedInEffect(page, { scale }, onZoomedIn)
    val swipeDistance = with(density) { 64.dp.toPx() }
    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val aspect = image.width.toFloat() / image.height.toFloat()
        val pageWidth = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
        val pageHeight = pageWidth / aspect
        val pageWidthPx = with(density) { pageWidth.toPx() }
        val pageHeightPx = with(density) { pageHeight.toPx() }
        fun clamp(o: Offset, s: Float) = Offset(
            o.x.coerceIn(-pageWidthPx * (s - 1f) / 2f, pageWidthPx * (s - 1f) / 2f),
            o.y.coerceIn(-pageHeightPx * (s - 1f) / 2f, pageHeightPx * (s - 1f) / 2f)
        )
        val zoomHint = stringResource(R.string.r6_sign_page_zoom)
        Box(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = zoomHint }
                .pointerInput(pageWidthPx, pageHeightPx) {
                    var travelled = 0f
                    var fingersSeen = 1
                    detectEditorGestures(
                        onStart = { travelled = 0f; fingersSeen = 1 },
                        onEnd = {
                            // A one-finger sideways swipe at normal size turns the page, as the Sign tool's pager did.
                            if (scale <= 1.01f && fingersSeen == 1 && abs(travelled) > swipeDistance) swipe(if (travelled < 0f) 1 else -1)
                        }
                    ) { _, move, zoom, _, fingers ->
                        fingersSeen = maxOf(fingersSeen, fingers)
                        if (fingers >= 2) {
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            pan = clamp(pan + move, scale)
                        } else if (scale > 1.01f) {
                            pan = clamp(pan + move, scale)
                        } else {
                            travelled += move.x
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(pageWidth, pageHeight)
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }
                    .pointerInput(Unit) { detectTapGestures { at -> background(at.x / size.width, at.y / size.height) } }
            ) {
                Image(bitmap = pageBitmap, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                val description = stringResource(R.string.sign_stamp_description, page + 1)
                placements.forEachIndexed { index, placement ->
                    if (placement.pageIndex == page) {
                        EditStamp(
                            index = index,
                            placement = placement,
                            selected = index == selected,
                            warn = warnSelected && index == selected,
                            pageWidthPx = pageWidthPx,
                            pageHeightPx = pageHeightPx,
                            description = description,
                            actions = actions
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditStamp(
    index: Int,
    placement: SignPlacement,
    selected: Boolean,
    warn: Boolean,
    pageWidthPx: Float,
    pageHeightPx: Float,
    description: String,
    actions: SignStampActions
) {
    val picture by produceState<Bitmap?>(null, placement.imageFile) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeScaled(placement.imageFile.absolutePath, 600) }
    }
    val bitmap = picture ?: return
    val stampImage = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    val haptic = rememberAppHaptics()
    val act by rememberUpdatedState(actions)
    val currentTurn by rememberUpdatedState(placement.rotationDegrees)
    val currentWidth by rememberUpdatedState(placement.widthFraction)
    var rawTurn by remember { mutableFloatStateOf(placement.rotationDegrees) }
    val widthPx = placement.widthFraction * pageWidthPx
    val heightPx = widthPx * bitmap.height.toFloat() / bitmap.width.toFloat()
    val halo = with(density) { HALO.toPx() }
    // A handle's touch area is centred on its corner, but on a small stamp it reaches in over a quarter of the side at
    // most and further out instead, so the middle of the stamp can still be dragged.
    val touch = with(density) { HANDLE_TOUCH.toPx() }
    val inX = minOf(touch / 2f, widthPx / 4f)
    val inY = minOf(touch / 2f, heightPx / 4f)
    val padX = maxOf(if (selected) touch - inX else 0f, (halo - widthPx) / 2f)
    val padY = maxOf(if (selected) touch - inY else 0f, (halo - heightPx) / 2f)
    val left = placement.centerX * pageWidthPx - widthPx / 2f
    val top = placement.centerY * pageHeightPx - heightPx / 2f
    val outline = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val turnLeft = stringResource(R.string.stamp_rotate_left)
    val turnRight = stringResource(R.string.stamp_rotate_right)
    val bigger = stringResource(R.string.stamp_bigger)
    val smaller = stringResource(R.string.stamp_smaller)
    val remove = stringResource(R.string.sign_remove)
    Box(
        modifier = Modifier
            .offset { IntOffset((left - padX).roundToInt(), (top - padY).roundToInt()) }
            .size(with(density) { (widthPx + 2 * padX).toDp() }, with(density) { (heightPx + 2 * padY).toDp() })
            .testTag(SIGN_STAMP_TAG)
            .semantics {
                contentDescription = description
                onClick { act.onSelect(index); true }
                customActions = listOf(
                    CustomAccessibilityAction(turnLeft) { act.onPinch(index, 1f, -15f, currentTurn); true },
                    CustomAccessibilityAction(turnRight) { act.onPinch(index, 1f, 15f, currentTurn); true },
                    CustomAccessibilityAction(bigger) { act.onPinch(index, 1.1f, 0f, currentTurn); true },
                    CustomAccessibilityAction(smaller) { act.onPinch(index, 1f / 1.1f, 0f, currentTurn); true },
                    CustomAccessibilityAction(remove) { act.onDelete(index); true }
                )
            }
            .pointerInput(index) { detectTapGestures { act.onSelect(index) } }
            .pointerInput(index, pageWidthPx, pageHeightPx) {
                detectEditorGestures(
                    onStart = { rawTurn = currentTurn; act.onSelect(index); act.onGestureStart(index) },
                    onEnd = { act.onGestureEnd(index) }
                ) { _, move, zoom, twist, fingers ->
                    act.onMove(index, move.x / pageWidthPx, move.y / pageHeightPx)
                    if (fingers >= 2 && (zoom != 1f || twist != 0f)) {
                        if (act.onPinch(index, zoom, twist, rawTurn)) haptic.select()
                        rawTurn = StampGesture.normalise(rawTurn + twist)
                    }
                }
            }
    ) {
        Image(
            bitmap = stampImage,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .padding(horizontal = with(density) { padX.toDp() }, vertical = with(density) { padY.toDp() })
                .fillMaxSize()
                .graphicsLayer { rotationZ = placement.rotationDegrees }
                .then(if (selected) Modifier.border(1.5.dp, outline) else Modifier)
        )
        if (selected) {
            val resize = stringResource(R.string.r6_sign_resize)
            // Corner handles: dragging one outwards grows the stamp about its middle, inwards shrinks it.
            for ((sx, sy) in listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1)) {
                val areaLeft = padX + (if (sx < 0) inX - touch else widthPx - inX)
                val areaTop = padY + (if (sy < 0) inY - touch else heightPx - inY)
                Box(
                    Modifier
                        .offset { IntOffset(areaLeft.roundToInt(), areaTop.roundToInt()) }
                        .size(HANDLE_TOUCH)
                        .testTag(SIGN_HANDLE_TAG)
                        .semantics { contentDescription = resize }
                        .pointerInput(index, sx, sy, pageWidthPx) {
                            detectDragGestures(
                                onDragStart = { act.onGestureStart(index) },
                                onDragEnd = { act.onGestureEnd(index) },
                                onDragCancel = { act.onGestureEnd(index) }
                            ) { change, amount ->
                                change.consume()
                                val w = currentWidth * pageWidthPx
                                val ratio = if (heightPx > 0f) w / heightPx else 1f
                                val grow = amount.x * sx + amount.y * sy * ratio
                                act.onResize(index, (w + grow) / pageWidthPx)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.offset { IntOffset((-sx * (touch / 2f - inX)).roundToInt(), (-sy * (touch / 2f - inY)).roundToInt()) }.size(HANDLE_DOT).background(outline, CircleShape).border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
                }
            }
        }
    }
    if (selected) {
        // The delete chip, above the stamp's middle (below it when the stamp is at the top of the page).
        val chip = with(density) { CHIP.toPx() }
        val gap = with(density) { 2.dp.toPx() }
        val x = (placement.centerX * pageWidthPx - chip / 2f).coerceIn(0f, (pageWidthPx - chip).coerceAtLeast(0f))
        val above = top - padY - gap - chip
        val y = if (above >= 0f) above else (top + heightPx + padY + gap).coerceAtMost((pageHeightPx - chip).coerceAtLeast(0f))
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(CHIP)
                .testTag(SIGN_DELETE_CHIP_TAG)
                .semantics { contentDescription = remove; onClick { act.onDelete(index); true } }
                .pointerInput(index) { detectTapGestures { act.onDelete(index) } }
                .padding((CHIP - CHIP_CIRCLE) / 2)
                .background(MaterialTheme.colorScheme.errorContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
        }
    }
}
