package com.example.scanpro.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** What the hand of a first-time hint does. */
enum class HandMove { TAP, HOLD, TAP_THEN_HOLD, HOLD_AND_DRAG, SWIPE_SIDE, SWIPE_UP, DRAG, DRAG_CORNER, PINCH }

internal const val GESTURE_HINT_TAG = "gesture_hint"
internal const val GESTURE_HINT_LABEL_TAG = "gesture_hint_label"

/** The green of the camera's Done button: seen on white paper and on dark photos. */
private val GLOW = Color(0xFF2FD6A3)

/** One showing of the gesture, and how many of them before a hint goes by itself. */
private const val LOOP_MS = 2800
private const val LOOPS = 4

/** The pointing hand on a 24 by 24 grid, its fingertip at [TIP]. */
private const val HAND = "M18.84,15.87l-4.54,-2.26c-0.17,-0.07 -0.35,-0.11 -0.54,-0.11H13v-6C13,6.67 12.33,6 11.5,6S10,6.67 10,7.5v10.74l-3.43,-0.72" +
    "c-0.08,-0.01 -0.15,-0.03 -0.24,-0.03 -0.31,0 -0.59,0.13 -0.79,0.33l-0.79,0.8 4.94,4.94c0.27,0.27 0.65,0.44 1.06,0.44h6.79" +
    "c0.75,0 1.33,-0.55 1.44,-1.28l0.75,-5.27c0.01,-0.07 0.02,-0.14 0.02,-0.2 0,-0.62 -0.38,-1.16 -0.91,-1.38z"
private val TIP = Offset(11.5f, 6.8f)

/**
 * A white hand showing [move] over and over, its fingertip on [at] (the middle when null). Only drawn: no touches and no
 * words of its own, so the text beside it must say the same. A still picture when animations are off.
 */
@Composable
fun GestureHand(move: HandMove, modifier: Modifier = Modifier, handSize: Dp = 40.dp, at: ((Size) -> Offset)? = null) {
    val path = remember { PathParser().parsePathString(HAND).toPath() }
    val time: State<Float> = if (rememberMotionEnabled()) rememberInfiniteTransition(label = "hand").animateFloat(
        0f, 1f, infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing), RepeatMode.Restart), label = "hand"
    ) else remember { mutableFloatStateOf(STILL) }
    Canvas(modifier) { drawMove(move, time.value, at?.invoke(size) ?: Offset(size.width / 2f, size.height / 2f), handSize.toPx(), path) }
}

/** The moment of the loop shown when animations are off: the finger is down. */
private const val STILL = 0.3f

private fun shareOf(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(t: Float, from: Float, to: Float) = FastOutSlowInEasing.transform(shareOf(t, from, to))

private fun DrawScope.drawMove(move: HandMove, t: Float, spot: Offset, hand: Float, path: Path) {
    // In, out again at the end, and the finger down in between.
    val seen = smooth(t, 0f, 0.1f) * (1f - smooth(t, 0.92f, 1f))
    when (move) {
        HandMove.TAP -> { ripple(spot, hand, t, 0.24f, seen); hand(path, spot, hand, press(t, 0.18f, 0.3f), seen) }
        HandMove.HOLD -> { ring(spot, hand, shareOf(t, 0.22f, 0.8f), seen); hand(path, spot, hand, press(t, 0.15f, 0.86f), seen) }
        HandMove.TAP_THEN_HOLD -> {
            ripple(spot, hand, t, 0.17f, seen)
            ring(spot, hand, shareOf(t, 0.5f, 0.84f), seen)
            hand(path, spot, hand, maxOf(press(t, 0.12f, 0.24f), press(t, 0.44f, 0.88f)), seen)
        }
        HandMove.HOLD_AND_DRAG, HandMove.SWIPE_SIDE, HandMove.SWIPE_UP, HandMove.DRAG, HandMove.DRAG_CORNER -> {
            val way = when (move) {
                HandMove.SWIPE_UP -> Offset(0f, -0.7f)
                HandMove.SWIPE_SIDE -> Offset(-0.9f, 0f)
                HandMove.DRAG_CORNER, HandMove.DRAG -> Offset(0.55f, 0.45f)
                else -> Offset(0.9f, 0f)
            } * hand
            val start = if (move == HandMove.DRAG_CORNER || move == HandMove.DRAG) spot else spot - way / 2f
            val tip = start + way * smooth(t, if (move == HandMove.HOLD_AND_DRAG) 0.4f else 0.28f, 0.76f)
            trail(start, tip, hand, seen)
            if (move == HandMove.HOLD_AND_DRAG) ring(tip, hand, shareOf(t, 0.18f, 0.38f), seen)
            hand(path, tip, hand, press(t, 0.14f, 0.84f), seen)
        }
        HandMove.PINCH -> {
            // Two fingertips going apart along the slope, the hand on the lower one.
            val far = Offset(0.62f, 0.62f) * hand * (0.3f + 0.7f * smooth(t, 0.2f, 0.72f))
            trail(spot, spot + far, hand, seen); trail(spot, spot - far, hand, seen)
            fingertip(spot - far, hand, seen)
            hand(path, spot + far, hand, press(t, 0.12f, 0.8f), seen)
        }
    }
}

/** 0 up, 1 down on the page, between [down] and [up]. */
private fun press(t: Float, down: Float, up: Float) = smooth(t, down - 0.06f, down) * (1f - smooth(t, up, up + 0.06f))

private fun DrawScope.ripple(spot: Offset, hand: Float, t: Float, from: Float, seen: Float) {
    val grown = shareOf(t, from, from + 0.26f)
    if (grown <= 0f || grown >= 1f) return
    val fade = (1f - grown) * seen
    drawCircle(GLOW.copy(alpha = 0.3f * fade), hand * 0.6f * grown, spot)
    drawCircle(GLOW.copy(alpha = fade), hand * 0.6f * grown, spot, style = Stroke(hand * 0.06f))
}

/** The time a finger has been held, as a ring filling round it. */
private fun DrawScope.ring(spot: Offset, hand: Float, filled: Float, seen: Float) {
    if (filled <= 0f) return
    val r = hand * 0.42f
    drawCircle(Color.Black.copy(alpha = 0.28f * seen), r, spot, style = Stroke(hand * 0.12f))
    drawArc(
        GLOW.copy(alpha = seen), -90f, 360f * filled, false, spot - Offset(r, r), Size(2 * r, 2 * r),
        style = Stroke(hand * 0.075f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.trail(from: Offset, to: Offset, hand: Float, seen: Float) {
    if ((to - from).getDistance() < 1f) return
    drawLine(Color.Black.copy(alpha = 0.18f * seen), from, to, hand * 0.3f, StrokeCap.Round)
    drawLine(GLOW.copy(alpha = 0.6f * seen), from, to, hand * 0.2f, StrokeCap.Round)
}

private fun DrawScope.fingertip(at: Offset, hand: Float, seen: Float) {
    drawCircle(Color.Black.copy(alpha = 0.35f * seen), hand * 0.17f, at)
    drawCircle(Color.White.copy(alpha = seen), hand * 0.13f, at)
}

/** The hand with its fingertip on [tip]: lifted a little and larger while [down] is 0. */
private fun DrawScope.hand(path: Path, tip: Offset, hand: Float, down: Float, seen: Float) {
    val size = hand / 18f * (1.1f - 0.1f * down)
    val lift = Offset(0.1f, 0.14f) * hand * (1f - down)
    withTransform({ translate(tip.x + lift.x, tip.y + lift.y); scale(size, size, Offset.Zero); rotate(-12f, Offset.Zero); translate(-TIP.x, -TIP.y) }) {
        // A soft dark edge keeps it readable on white paper.
        drawPath(path, Color.Black.copy(alpha = 0.16f * seen), style = Stroke(2.6f, join = StrokeJoin.Round))
        drawPath(path, Color(0xFF1B1F2A).copy(alpha = seen), style = Stroke(1.3f, join = StrokeJoin.Round))
        drawPath(path, Color.White.copy(alpha = seen))
    }
}

/**
 * Ends a hint by itself (F1010): after its gesture has shown a few times, or a little later with animations off. Longer where the
 * phone's accessibility settings ask for more time to read.
 */
@Composable
fun HintTimeout(onEnd: () -> Unit) {
    val end by rememberUpdatedState(onEnd)
    val shown = LOOP_MS.toLong() * LOOPS
    val time = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(shown, containsText = true, containsControls = true) ?: shown
    LaunchedEffect(time) { delay(time); end() }
}

/**
 * The first visit to a picture that can be pinched, dragged or swiped: the picture is dimmed a little and a hand shows [move]
 * with a few words [text] under it. It takes no touches: the first touch goes to the picture below and ends the hint, so
 * nothing has to be closed before starting. [at] is where the finger goes, the middle when null.
 */
@Composable
fun GestureHint(move: HandMove, text: String, onEnd: () -> Unit, modifier: Modifier = Modifier, at: ((IntSize) -> Offset)? = null) {
    HintTimeout(onEnd)
    // Out of sight at once, but only taken away when the finger is up: a touch in progress would be lost with it.
    var touched by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.fillMaxSize().testTag(GESTURE_HINT_TAG).then(FirstTouchElement({ touched = true }, onEnd))
            .graphicsLayer { alpha = if (touched) 0f else 1f }.drawBehind { drawRect(Color.Black.copy(alpha = 0.38f)) }
    ) {
        GestureHand(move, Modifier.fillMaxSize(), handSize = 72.dp, at = at?.let { place -> { s: Size -> place(IntSize(s.width.toInt(), s.height.toInt())) } })
        HintLabel(text, onEnd, Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = (maxHeight * 0.16f).coerceAtMost(96.dp)))
    }
}

/** The few words beside a hand; a tap ends the hint. Read out when it appears. */
@Composable
fun HintLabel(text: String, onEnd: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(24.dp), color = Color(0xF21B1F2A), contentColor = Color.White,
        modifier = modifier.widthIn(max = 360.dp).testTag(GESTURE_HINT_LABEL_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Box(Modifier.clickable(onClick = onEnd).heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge.cappedFontScale(), textAlign = TextAlign.Center)
        }
    }
}

/** Tells of the first finger down and of the last one up, without taking them from what lies underneath. */
private data class FirstTouchElement(val onDown: () -> Unit, val onUp: () -> Unit) : ModifierNodeElement<FirstTouchNode>() {
    override fun create() = FirstTouchNode(onDown, onUp)
    override fun update(node: FirstTouchNode) { node.onDown = onDown; node.onUp = onUp }
}

private class FirstTouchNode(var onDown: () -> Unit, var onUp: () -> Unit) : Modifier.Node(), PointerInputModifierNode {
    private var down = false
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Final) return
        if (pointerEvent.changes.any { it.pressed }) { if (!down) { down = true; onDown() } } else if (down) { down = false; onUp() }
    }
    override fun onCancelPointerInput() { if (down) { down = false; onUp() } }
    override fun sharePointerInputWithSiblings() = true
}
