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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
    if (value > 0f) {
        val strokeWidth = 4.dp.toPx()
        val inset = strokeWidth / 2
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * value.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - strokeWidth, size.height - strokeWidth),
            style = Stroke(strokeWidth, cap = StrokeCap.Round)
        )
    }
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
