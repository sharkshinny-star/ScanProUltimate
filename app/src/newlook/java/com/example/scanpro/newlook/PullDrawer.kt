package com.example.scanpro.newlook

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Where the camera-first drawer rests: 0 is the peek (the fan of papers under the camera), 1 is fully pulled up.
 * Kept apart from the composable so its settling rule can be tested without a screen.
 */
@Stable
class PullDrawerState(open: Boolean = false) {
    internal val fraction = Animatable(if (open) 1f else 0f)
    /** 0 at the peek, 1 when open; between the two while it moves. */
    val progress: Float get() = fraction.value
    val isOpen: Boolean get() = fraction.targetValue >= 0.5f

    suspend fun open() = settle(true)
    suspend fun close() = settle(false)
    internal suspend fun settle(open: Boolean) { fraction.animateTo(if (open) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 320f)) }
    internal suspend fun dragBy(deltaFraction: Float) { fraction.snapTo((fraction.value + deltaFraction).coerceIn(0f, 1f)) }

    companion object {
        /** Speed, in dp a second, beyond which a flick decides on its own. */
        const val FLICK = 320f

        /** Where a released drawer goes: a clear flick wins (up is negative), otherwise the nearer rest. */
        fun settlesOpen(progress: Float, velocityDp: Float): Boolean = when {
            velocityDp < -FLICK -> true
            velocityDp > FLICK -> false
            else -> progress >= 0.5f
        }
    }
}

@Composable
fun rememberPullDrawerState(open: Boolean = false): PullDrawerState = remember { PullDrawerState(open) }

/**
 * The sheet under the camera. At rest it shows [peekHeight] of itself ([header] and [peek]); pulled up it stops
 * [topGap] under the top of the screen and shows [full] in place of [peek]. Its height is fixed by the screen, so
 * nothing inside can stretch it (rule after F294).
 */
@Composable
fun PullDrawer(
    state: PullDrawerState,
    colour: Color,
    modifier: Modifier = Modifier,
    peekHeight: Dp = NewLookDimens.PEEK,
    topGap: Dp = NewLookDimens.TOP_GAP,
    header: @Composable () -> Unit,
    peek: @Composable () -> Unit,
    full: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val sheet = (maxHeight - topGap).coerceAtLeast(peekHeight)
        val travel = (sheet - peekHeight).coerceAtLeast(1.dp)
        val travelPx = with(density) { travel.toPx() }
        val drag = rememberDraggableState { delta -> scope.launch { state.dragBy(-delta / travelPx) } }
        val pull = Modifier.draggable(
            state = drag, orientation = Orientation.Vertical,
            onDragStopped = { velocity -> state.settle(PullDrawerState.settlesOpen(state.progress, velocity / density.density)) }
        )
        Surface(
            color = colour, contentColor = Color.White, shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, with(density) { (topGap + travel * (1f - state.progress)).toPx() }.roundToInt()) }
                .fillMaxWidth()
                .requiredHeight(sheet)
                .testTag(NewLookTags.DRAWER)
        ) {
            Column {
                Box(pull) { header() }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    val p = state.progress
                    // Only one of the two takes touches, so a tap can never land on the hidden one.
                    if (p < 0.98f) Box(pull.graphicsLayer { alpha = (1f - p * 2.5f).coerceIn(0f, 1f) }) { if (p < 0.5f) peek() }
                    if (p > 0.02f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((p - 0.4f) / 0.6f).coerceIn(0f, 1f) }) { if (p >= 0.5f) full() }
                }
            }
        }
    }
}

object NewLookDimens {
    /** How much of the drawer shows under the camera, before the room the phone's own bar at the bottom needs. */
    val PEEK = 232.dp
    /** The peek on a short screen (a phone on its side, a split window): the name and Open, without the fan. */
    val PEEK_COMPACT = 124.dp
    /** Below this height the peek is the compact one. */
    val COMPACT_BELOW = 560.dp
    /** What stays of the camera above the open drawer. */
    val TOP_GAP = 84.dp
    val FAN_HEIGHT = 112.dp
    val FAN_CARD_WIDTH = 72.dp
    val FAN_CARD_HEIGHT = 92.dp
    val FAN_STEP = 62.dp
}

object NewLookTags {
    const val DRAWER = "newlook_drawer"
    const val FAN = "newlook_fan"
    const val OPEN = "newlook_open"
    const val SEARCH = "newlook_search"
    const val TABS = "newlook_tabs"
    const val CAMERA = "newlook_camera"
    const val SEE_ALL = "newlook_see_all"
    const val BACK_TO_CAMERA = "newlook_back_to_camera"
}
