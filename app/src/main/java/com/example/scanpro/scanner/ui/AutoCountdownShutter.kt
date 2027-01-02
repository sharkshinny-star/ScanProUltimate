package com.example.scanpro.scanner.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/**
 * The ring that fills round the shutter over the auto-capture countdown, read only while drawing ([progress] is a
 * lambda, so a frame of the animation does not recompose the camera screen).
 */
internal fun Modifier.countdownRing(progress: () -> Float, color: Color): Modifier = drawBehind {
    val value = progress()
    if (value > 0f) drawWavyArc(color, value, 4.dp.toPx(), Path())
}

/** How many times the countdown ring waves in and out on its way round. */
internal const val RING_WAVES = 12

/**
 * The part [fraction] (0..1) of a ring whose radius waves between [radius] - [amplitude] and [radius] + [amplitude],
 * from the top and clockwise: x and y by turns, measured from the ring's centre. Plain numbers, so it can be tested
 * without a screen. Owner's choice, 2027-01-02: the 3-2-1 fills the shutter ring in waves (F1061).
 */
internal fun wavyRingPoints(radius: Float, amplitude: Float, fraction: Float, waves: Int = RING_WAVES): FloatArray {
    val part = fraction.coerceIn(0f, 1f)
    val steps = maxOf(2, (180 * part).toInt())
    val out = FloatArray((steps + 1) * 2)
    for (i in 0..steps) {
        val turn = part * i / steps * 2f * Math.PI.toFloat()
        val r = radius + amplitude * kotlin.math.sin(waves * turn)
        out[2 * i] = r * kotlin.math.sin(turn)
        out[2 * i + 1] = -r * kotlin.math.cos(turn)
    }
    return out
}

/**
 * Draws [fraction] of the wavy ring inside this box, in [path] (handed in so a frame of the count makes no new one).
 * The waves stay inside the smooth ring's outer edge, so nothing is drawn outside the shutter's box.
 */
internal fun DrawScope.drawWavyArc(color: Color, fraction: Float, strokeWidth: Float, path: Path) {
    val amplitude = 1.2.dp.toPx()
    val points = wavyRingPoints(size.minDimension / 2 - strokeWidth / 2 - amplitude, amplitude, fraction)
    path.rewind()
    path.moveTo(center.x + points[0], center.y + points[1])
    for (i in 2 until points.size step 2) path.lineTo(center.x + points[i], center.y + points[i + 1])
    drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * The number (3, 2, 1) shown large on the white shutter disc. A sibling of the tappable disc, not inside it: taps pass
 * through to the shutter, and its own polite live region lets a screen reader say each number without moving focus.
 * The size does not follow the font scale (it is a graphic numeral, and the disc is fixed), so it never clips at 2x.
 * [motion] false (system animations off): the numbers show without the pop.
 */
@Composable
internal fun ShutterCountdownNumber(number: Int, motion: Boolean, modifier: Modifier = Modifier) {
    if (number <= 0) return
    val pop = remember { Animatable(1f) }
    LaunchedEffect(number, motion) {
        if (motion) {
            pop.snapTo(1.3f)
            pop.animateTo(1f, androidx.compose.animation.core.spring(stiffness = 500f))
        } else {
            pop.snapTo(1f)
        }
    }
    val size = with(LocalDensity.current) { 32.dp.toSp() }
    val announce = stringResource(R.string.scan_countdown_announce, number)
    Box(modifier.requiredSize(58.dp), contentAlignment = Alignment.Center) {
        Text(
            "$number",
            color = Color(0xFF04281E),
            fontSize = size,
            lineHeight = size,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                .semantics { contentDescription = announce; liveRegion = LiveRegionMode.Polite }
        )
    }
}
