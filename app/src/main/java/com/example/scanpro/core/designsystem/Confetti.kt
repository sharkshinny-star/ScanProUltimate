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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal const val CONFETTI_TAG = "confetti"
private const val LIFE = 3.8f
private const val DRAG = 2.1f
private const val FALL = 560f

/** Where something thrown from a side of the screen is after [t] seconds (dp from its popper): slowed by the air, then falling. */
private fun thrown(vx: Float, vy: Float, t: Float): Offset {
    val k = (1f - exp(-DRAG * t)) / DRAG
    return Offset(vx * k, vy * k + FALL / DRAG * (t - k))
}

private class Bit(random: Random, val left: Boolean) {
    private val angle = (28f + random.nextFloat() * 56f) * PI.toFloat() / 180f
    private val speed = 420f + random.nextFloat() * 1150f
    val vx = cos(angle) * speed * (if (left) 1f else -1f)
    val vy = -sin(angle) * speed
    val start = random.nextFloat() * 0.18f + if (left) 0f else 0.12f
    val phase = random.nextFloat() * 6.28f
    val spin = (random.nextFloat() - 0.5f) * 900f
    val flip = 5f + random.nextFloat() * 7f
    val size = 3.4f + random.nextFloat() * 3.2f
    val colour = PAPER[random.nextInt(PAPER.size)]
    val shape = random.nextInt(5)
}

/** A paper streamer: it unrolls behind its own head, curling. */
private class Streamer(random: Random, val left: Boolean, val colours: Pair<Color, Color>) {
    private val angle = (34f + random.nextFloat() * 42f) * PI.toFloat() / 180f
    private val speed = 900f + random.nextFloat() * 600f
    val vx = cos(angle) * speed * (if (left) 1f else -1f)
    val vy = -sin(angle) * speed
    val start = random.nextFloat() * 0.1f + if (left) 0f else 0.12f
    val phase = random.nextFloat() * 6.28f
    val curl = 9f + random.nextFloat() * 9f
    val turns = 7f + random.nextFloat() * 5f
    val width = 4.5f + random.nextFloat() * 2f
}

private val PAPER = listOf(Color(0xFF5B6CF0), Color(0xFF2FBF9B), Color(0xFFF7B733), Color(0xFFEF5B5B), Color(0xFFB46CF0), Color(0xFF3FA9F5))
private val RIBBONS = listOf(
    Color(0xFF3346D3) to Color(0xFF8FD3FF), Color(0xFFE85D9E) to Color(0xFFFFC1DC), Color(0xFF0FA37F) to Color(0xFF9BF0D5),
    Color(0xFFF2A516) to Color(0xFFFFE08A), Color(0xFF7A4DE8) to Color(0xFFD3BEFF), Color(0xFF1C8DE8) to Color(0xFF9FE6F5)
)

/** Everything one celebration throws. */
internal class ConfettiShow(random: Random) {
    private val bits = List(110) { Bit(random, it % 2 == 0) }
    private val streamers = List(6) { Streamer(random, it % 2 == 0, RIBBONS[it]) }
    private val path = Path()

    fun DrawScope.frame(seconds: Float) {
        val fade = ((LIFE - seconds) / 0.7f).coerceIn(0f, 1f)
        val d = density
        val popY = size.height * 0.56f
        fun from(left: Boolean) = Offset(if (left) -4f * d else size.width + 4f * d, popY)
        // Wider screens are thrown across as well, so the two sides meet in the middle on a tablet too.
        val reach = (size.width / d / 400f).coerceIn(0.85f, 1.9f)
        streamers.forEach { s ->
            val t = seconds - s.start
            if (t <= 0f) return@forEach
            val origin = from(s.left)
            path.rewind()
            var head = origin; var tail = origin
            for (i in 0..STEPS) {
                val u = i / STEPS.toFloat()
                val at = t - u * 0.34f * (0.4f + 0.6f * min(1f, t))
                if (at <= 0f) break
                val loose = min(1f, at * 2.2f) * s.curl
                val flown = thrown(s.vx, s.vy, at)
                val p = origin + Offset(flown.x * reach, flown.y) * d +
                    Offset(cos(s.phase + u * s.turns + t * 2f), sin(s.phase + u * s.turns * 1.3f + t * 2f)) * (loose * d)
                if (i == 0) { path.moveTo(p.x, p.y); head = p } else path.lineTo(p.x, p.y)
                tail = p
            }
            drawPath(path, Brush.linearGradient(listOf(s.colours.first, s.colours.second, s.colours.first), head, tail), alpha = fade,
                style = Stroke(s.width * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        bits.forEach { b ->
            val t = seconds - b.start
            if (t <= 0f) return@forEach
            val p = thrown(b.vx, b.vy, t)
            val at = from(b.left) + Offset(p.x * reach + sin(b.phase + t * 3f) * 10f * min(1f, t), p.y) * d
            if (at.y > size.height + 20f * d) return@forEach
            val r = b.size * d
            withTransform({
                translate(at.x, at.y); rotate(b.phase * 57f + b.spin * min(t, 2f), Offset.Zero)
                scale(1f, 0.25f + 0.75f * abs(cos(b.phase + t * b.flip)), Offset.Zero)
            }) {
                when (b.shape) {
                    0 -> drawCircle(b.colour, r * 0.62f, Offset.Zero, alpha = fade)
                    1, 2 -> drawRoundRect(b.colour, Offset(-r, -r * 0.6f), Size(2f * r, 1.2f * r), CornerRadius(r * 0.3f), alpha = fade)
                    else -> scale(r, r, Offset.Zero) { drawPath(PETAL, b.colour, alpha = fade) }
                }
            }
        }
        popper(true, seconds, popY); popper(false, seconds - 0.12f, popY)
    }

    /** The striped cone at the edge: slides in, kicks back as it goes off, and leaves. */
    private fun DrawScope.popper(left: Boolean, t: Float, y: Float) {
        val out = ((t - 1.5f) / 0.45f).coerceIn(0f, 1f).let { it * it }
        val kick = if (t in 0f..0.3f) sin(t / 0.3f * PI.toFloat()) * 9f else 0f
        if (out >= 1f) return
        val d = density
        withTransform({
            if (!left) scale(-1f, 1f, Offset(size.width / 2f, 0f))
            translate((-kick - 64f * out) * d, y + kick * 0.6f * d); rotate(-38f, Offset.Zero)
        }) {
            scale(d, d, Offset.Zero) {
                clipPath(CONE) {
                    drawRect(CONE_BLUE, Offset(-40f, -24f), Size(80f, 48f))
                    for (i in 0..3) drawLine(Color(0xFF9FD8FF), Offset(-26f + i * 15f, -24f), Offset(-34f + i * 15f, 24f), 4f)
                }
                drawOval(Color.White, Offset(14f, -20f), Size(13f, 40f))
                drawOval(Color(0xFFD5DAF2), Offset(16.5f, -16f), Size(8f, 32f))
            }
        }
    }
}

private const val STEPS = 36
private val CONE = Path().apply { moveTo(-34f, 0f); lineTo(20f, -19f); quadraticTo(27f, 0f, 20f, 19f); close() }
private val CONE_BLUE = Brush.linearGradient(listOf(Color(0xFF3346D3), Color(0xFF6C7BFF)), Offset(0f, -20f), Offset(0f, 20f))
private val PETAL = Path().apply { moveTo(-1f, 0.1f); quadraticTo(-0.2f, -1.1f, 1f, -0.5f); quadraticTo(0.7f, 0.8f, -1f, 0.1f); close() }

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
    LaunchedEffect(Unit) { time.animateTo(1f, tween((LIFE * 1000).toInt(), easing = LinearEasing)); over = true }
    val show = remember { ConfettiShow(Random(System.nanoTime())) }
    Popup(popupPositionProvider = WholeScreen, properties = PopupProperties(flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)) {
        Canvas(Modifier.fillMaxSize().testTag(CONFETTI_TAG)) { with(show) { frame(time.value * LIFE) } }
    }
}

/** At the window's corner, wherever in a sheet it is called from. */
private object WholeScreen : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}
