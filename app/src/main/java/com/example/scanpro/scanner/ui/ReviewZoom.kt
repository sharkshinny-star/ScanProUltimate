package com.example.scanpro.scanner.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/** Double-tap goes from fit to this, and back. */
internal const val REVIEW_ZOOM_DOUBLE_TAP = 2.5f
internal const val REVIEW_ZOOM_MAX = 5f

/** Below this the page counts as "at fit": the page swipe works and nothing pans. */
private const val ZOOMED_FROM = 1.05f

/**
 * The zoom of one big preview in the scan journey (main review page, Filters editor page, Save step page): a scale of
 * 1 to [REVIEW_ZOOM_MAX] about the centre of its box and an offset in px, kept so the picture never leaves the box by
 * more than the zoom added. Apply both in a `graphicsLayer` (the default, centred, transform origin).
 */
@Stable
internal class ReviewZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    val zoomed: Boolean get() = scale > ZOOMED_FROM

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private fun bounded(value: Offset, scale: Float, size: IntSize): Offset {
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    /** Fit ↔ [REVIEW_ZOOM_DOUBLE_TAP]; zooming in keeps the tapped point under the finger. */
    fun doubleTap(tap: Offset, size: IntSize) {
        if (zoomed) { reset(); return }
        val centre = Offset(size.width / 2f, size.height / 2f)
        scale = REVIEW_ZOOM_DOUBLE_TAP
        offset = bounded((tap - centre) * (1f - REVIEW_ZOOM_DOUBLE_TAP), REVIEW_ZOOM_DOUBLE_TAP, size)
    }

    /** A pinch step: the point under [centroid] stays under the fingers as they move by [pan] and spread by [zoom]. */
    fun transform(centroid: Offset, pan: Offset, zoom: Float, size: IntSize) {
        val next = (scale * zoom).coerceIn(1f, REVIEW_ZOOM_MAX)
        if (next <= ZOOMED_FROM && zoom <= 1f) { reset(); return }
        val fromCentre = centroid - Offset(size.width / 2f, size.height / 2f)
        offset = bounded(fromCentre + pan - (fromCentre - offset) * (next / scale), next, size)
        scale = next
    }

    /** A one-finger pan; true when the picture moved sideways (false at its edge, where the page swipe may take over). */
    fun panBy(pan: Offset, size: IntSize): Boolean {
        val before = offset
        offset = bounded(offset + pan, scale, size)
        return offset.x != before.x
    }
}

/** On the zoomable box of the review's page, and of each page of the Save step. */
internal const val REVIEW_ZOOM_TAG = "review_zoom"

/** The scale a preview is shown at, for tests (1 at fit). */
internal val ReviewZoomScale = SemanticsPropertyKey<Float>("ReviewZoomScale")

/**
 * Pinch (1× to 5×), double-tap (fit ↔ 2.5× on the tap) and, when zoomed, one-finger pan for the box this is on. At fit a
 * one-finger drag is left alone, so the page swipe or pager around it still turns the page; zoomed, the drag pans, and
 * only a sideways drag that begins with the picture already at that edge is left to the pager. [key] restarts it (a new
 * page).
 */
internal fun Modifier.reviewZoom(state: ReviewZoomState, key: Any?, enabled: Boolean = true): Modifier =
    if (!enabled) this else this
        .semantics { this[ReviewZoomScale] = state.scale }
        .pointerInput(state, key) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var travelled = Offset.Zero
                var panning = false
                var handedOver = false
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    val fingers = event.changes.count { it.pressed }
                    val pan = event.calculatePan()
                    if (fingers >= 2) {
                        state.transform(event.calculateCentroid(useCurrent = false), pan, event.calculateZoom(), size)
                        panning = true
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    } else if (state.zoomed && !handedOver) {
                        if (!panning) {
                            travelled += pan
                            if (travelled.getDistance() > viewConfiguration.touchSlop) {
                                // At the edge and pulling further that way: this drag is the pager's, to the next page.
                                val moved = state.panBy(travelled, size)
                                if (!moved && abs(travelled.x) > abs(travelled.y)) handedOver = true else panning = true
                            }
                        } else {
                            state.panBy(pan, size)
                        }
                        if (panning) event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .pointerInput(state, key) {
            detectTapGestures(onDoubleTap = { tap -> state.doubleTap(tap, size) })
        }
