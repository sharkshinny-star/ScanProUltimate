package com.example.scanpro.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.readMotionEnabled
import kotlin.math.max

/** One stop of a tour: the [message] (and optional [secondary] line), an optional [extra] block, and the [targetKey] to spotlight. */
class CoachStep(
    val targetKey: String,
    val message: String,
    val secondary: String? = null,
    val extra: (@Composable () -> Unit)? = null
)

/** Where the spotlight targets are, and which step is showing. Create one per screen with [rememberCoachMarksState]. */
@Stable
class CoachMarksState {
    internal val rects = mutableStateMapOf<String, Rect>()
    internal val requesters = mutableMapOf<String, BringIntoViewRequester>()
    var index by mutableIntStateOf(0)
        internal set
}

@Composable
fun rememberCoachMarksState(): CoachMarksState = remember { CoachMarksState() }

/** Marks a composable as something a [CoachMarks] step can spotlight: its window bounds are tracked, and it is scrolled into view on demand. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.coachTarget(state: CoachMarksState, key: String): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    DisposableEffect(state, key) {
        state.requesters[key] = requester
        onDispose { state.requesters.remove(key); state.rects.remove(key) }
    }
    this.bringIntoViewRequester(requester).onGloballyPositioned { state.rects[key] = it.boundsInWindow() }
}

/**
 * A reusable guided tour. Dims the area it is drawn over (give it the size of that area, for example [androidx.compose.foundation.layout.BoxScope.matchParentSize]),
 * cuts a hole round the current step's target and shows a bubble with an arrow, above or below, wherever it fits. Taps outside
 * the hole are swallowed; taps in the hole reach the target. Back, "Skip" and the last step's button call [onFinish].
 *
 * With [talkBack] on, nothing is drawn (an overlay would trap focus): the messages are handed to [announce] once and [onFinish] is called.
 * Motion is a fade only, and none at all when the system has animations off.
 */
@Composable
fun CoachMarks(
    state: CoachMarksState,
    steps: List<CoachStep>,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    talkBack: Boolean = false,
    announce: (String) -> Unit = {}
) {
    if (steps.isEmpty()) return
    if (talkBack) {
        LaunchedEffect(Unit) {
            announce(steps.joinToString(" ") { listOfNotNull(it.message, it.secondary).joinToString(" ") })
            onFinish()
        }
        return
    }
    BackHandler(onBack = onFinish)
    val step = steps[state.index.coerceIn(0, steps.lastIndex)]
    val context = LocalContext.current
    val motion = remember { readMotionEnabled(context) }
    val fade by animateFloatAsState(1f, tween(if (motion) 220 else 0), label = "coachFade")
    LaunchedEffect(step.targetKey) { state.requesters[step.targetKey]?.bringIntoView() }

    var origin by remember { mutableStateOf(Offset.Zero) }
    var container by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier.testTag("coach-overlay").alpha(fade)
            .onGloballyPositioned { origin = it.positionInWindow(); container = it.size }
    ) {
        val target = state.rects[step.targetKey] ?: return@Box
        if (container == IntSize.Zero) return@Box
        val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 5.dp.toPx() }
        val hole = Rect(target.left - origin.x - pad, target.top - origin.y - pad, target.right - origin.x + pad, target.bottom - origin.y + pad)
            .intersect(Rect(0f, 0f, container.width.toFloat(), container.height.toFloat()))
        val density = androidx.compose.ui.platform.LocalDensity.current
        val dim = Color.Black.copy(alpha = 0.62f)
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(dim)
            drawRoundRect(Color.Black, hole.topLeft, hole.size, CornerRadius(14.dp.toPx()), blendMode = BlendMode.Clear)
        }
        // Four blockers round the hole: the hole itself stays free so the real button underneath gets the tap.
        val blockers = listOf(
            Rect(0f, 0f, container.width.toFloat(), hole.top),
            Rect(0f, hole.bottom, container.width.toFloat(), container.height.toFloat()),
            Rect(0f, hole.top, hole.left, hole.bottom),
            Rect(hole.right, hole.top, container.width.toFloat(), hole.bottom)
        )
        blockers.forEach { r ->
            if (r.width > 0f && r.height > 0f) with(density) {
                Box(
                    Modifier.offset(r.left, r.top).size(r.width.toDp(), r.height.toDp())
                        .pointerInput(Unit) { detectTapGestures { } }
                )
            }
        }
        CoachBubble(hole, container) {
            val last = state.index >= steps.lastIndex
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (steps.size > 1) {
                        Text(
                            stringResource(R.string.coach_step_of, state.index + 1, steps.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.size(4.dp))
                    }
                    Text(step.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    step.secondary?.let {
                        Spacer(Modifier.size(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    step.extra?.let { Spacer(Modifier.size(10.dp)); it() }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                    if (!last) TextButton(onClick = onFinish, modifier = Modifier.heightIn(min = 48.dp).testTag("coach-skip")) {
                        Text(stringResource(R.string.coach_skip))
                    }
                    TextButton(
                        onClick = { if (last) onFinish() else state.index = state.index + 1 },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("coach-next")
                    ) { Text(stringResource(if (last) R.string.coach_got_it else R.string.coach_next)) }
                }
            }
        }
    }
}

private fun Modifier.offset(x: Float, y: Float): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    layout(p.width, p.height) { p.place(IntOffset(x.toInt(), y.toInt())) }
}

/** The bubble and its arrow, above or below [hole], inside [container]; the bubble scrolls its own text if neither side is tall enough. */
@Composable
private fun CoachBubble(hole: Rect, container: IntSize, content: @Composable () -> Unit) {
    var below by remember { mutableStateOf(true) }
    val bubbleColour = MaterialTheme.colorScheme.surfaceContainerHighest
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bubbleColour,
                shadowElevation = 6.dp,
                modifier = Modifier.testTag("coach-bubble")
            ) { content() }
            Canvas(Modifier.size(18.dp, 9.dp).testTag("coach-arrow")) {
                val p = Path().apply {
                    if (below) { moveTo(0f, size.height); lineTo(size.width / 2, 0f); lineTo(size.width, size.height) }
                    else { moveTo(0f, 0f); lineTo(size.width / 2, size.height); lineTo(size.width, 0f) }
                    close()
                }
                drawPath(p, bubbleColour)
            }
        }
    ) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val gap = 4.dp.roundToPx()
        val arrow = measurables[1].measure(androidx.compose.ui.unit.Constraints.fixed(18.dp.roundToPx(), 9.dp.roundToPx()))
        val spaceAbove = (hole.top - margin - gap - arrow.height).toInt().coerceAtLeast(0)
        val spaceBelow = (constraints.maxHeight - hole.bottom - margin - gap - arrow.height).toInt().coerceAtLeast(0)
        val width = minOf(constraints.maxWidth - 2 * margin, 320.dp.roundToPx()).coerceAtLeast(0)
        val bubble = measurables[0].measure(
            androidx.compose.ui.unit.Constraints(minWidth = width, maxWidth = width, maxHeight = max(spaceAbove, spaceBelow))
        )
        val placeBelow = bubble.height <= spaceBelow
        below = placeBelow
        val x = ((hole.center.x - width / 2).toInt()).coerceIn(margin, max(margin, constraints.maxWidth - margin - width))
        val bubbleY = if (placeBelow) (hole.bottom + gap + arrow.height).toInt() else (hole.top - gap - arrow.height - bubble.height).toInt()
        val arrowY = if (placeBelow) (hole.bottom + gap).toInt() else (hole.top - gap - arrow.height).toInt()
        val arrowX = (hole.center.x - arrow.width / 2).toInt().coerceIn(x + 12.dp.roundToPx(), max(x + 12.dp.roundToPx(), x + width - 12.dp.roundToPx() - arrow.width))
        layout(constraints.maxWidth, constraints.maxHeight) {
            bubble.place(x, bubbleY)
            arrow.place(arrowX, arrowY)
        }
    }
}

/** Whether TalkBack (touch exploration) is on. */
fun isTalkBackOn(context: android.content.Context): Boolean =
    (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)
        ?.isTouchExplorationEnabled == true

/** Speaks [text] politely through the accessibility services. */
@Composable
fun rememberPoliteAnnouncer(): (String) -> Unit {
    val view = LocalView.current
    return remember(view) { { text -> @Suppress("DEPRECATION") view.announceForAccessibility(text) } }
}
