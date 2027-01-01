package com.example.scanpro.core.designsystem

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal const val CONFETTI_TAG = "confetti"
private const val FALL_MS = 3_200
private const val PIECES = 64

private val COLOURS = listOf(Color(0xFF25D366), Color(0xFFFFE02E), Color(0xFFFF5136), Color(0xFFBB5CE0), Color(0xFF3D8BFF))

/** One bit of paper: where it falls, when it starts (a share of the fall), how fast, and how it turns. */
private class Piece(random: Random) {
    val x = random.nextFloat()
    val start = random.nextFloat() * 0.3f
    val speed = 1.45f + random.nextFloat() * 0.7f
    val sway = 8f + random.nextFloat() * 18f
    val phase = random.nextFloat() * 2f * PI.toFloat()
    val spin = (if (random.nextBoolean()) 1f else -1f) * (200f + random.nextFloat() * 420f)
    val size = 5.5f + random.nextFloat() * 4f
    val colour = COLOURS[random.nextInt(COLOURS.size)]
    /** Ribbons mostly, with some stars and a few hearts. */
    val shape = random.nextInt(10).let { if (it < 6) RIBBON else if (it < 9) STAR else HEART }
}

/** Shapes about one unit from the middle to the edge. */
private val RIBBON = Path().apply {
    moveTo(-1f, -0.35f); quadraticTo(0f, -0.95f, 1f, -0.45f); lineTo(0.85f, 0.45f); quadraticTo(0f, 0f, -0.85f, 0.55f); close()
}
private val STAR = Path().apply {
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) 1.15f else 0.55f
        val a = -PI / 2 + i * PI / 5
        val x = (r * cos(a)).toFloat(); val y = (r * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
private val HEART = Path().apply {
    moveTo(0f, 1f); cubicTo(-1.5f, 0f, -1f, -1.1f, 0f, -0.4f); cubicTo(1f, -1.1f, 1.5f, 0f, 0f, 1f); close()
}

/**
 * Coloured paper falling once over the whole screen, sheets included (F1028). Only drawn: its window takes no touches and no focus,
 * it says nothing to TalkBack, and it does not show where the phone has animations switched off.
 */
@Composable
fun Confetti() {
    if (!rememberMotionEnabled()) return
    var over by rememberSaveable { mutableStateOf(false) }
    if (over) return
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(FALL_MS, easing = LinearEasing)); over = true }
    val pieces = remember { Random(System.nanoTime()).let { random -> List(PIECES) { Piece(random) } } }
    Popup(popupPositionProvider = WholeScreen, properties = PopupProperties(flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)) {
        Canvas(Modifier.fillMaxSize().testTag(CONFETTI_TAG)) { pieces.forEach { fall(it, time.value) } }
    }
}

/** At the window's corner, wherever in a sheet it is called from. */
private object WholeScreen : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

private fun DrawScope.fall(piece: Piece, time: Float) {
    val t = time - piece.start
    if (t <= 0f) return
    val r = piece.size.dp.toPx()
    val y = -2f * r + (size.height + 4f * r) * t * piece.speed
    if (y > size.height + 2f * r) return
    val at = Offset(piece.x * size.width + sin(piece.phase + t * 9f) * piece.sway.dp.toPx(), y)
    withTransform({
        translate(at.x, at.y)
        rotate(piece.spin * t, Offset.Zero)
        // Turning over as it falls: thin, then broad again.
        scale(r, r * (0.35f + 0.65f * kotlin.math.abs(cos(piece.phase + t * 11f))), Offset.Zero)
    }) { drawPath(piece.shape, piece.colour, alpha = ((1f - time) / 0.15f).coerceIn(0f, 1f)) }
}
