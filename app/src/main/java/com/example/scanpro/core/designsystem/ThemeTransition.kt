package com.example.scanpro.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import android.os.SystemClock
import kotlin.math.hypot
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/**
 * Moves between themes (light and dark, or two colour themes) instead of snapping. When [target] changes, the last
 * frame is frozen into a bitmap and the theme switches underneath it. A theme chosen by a tap (the switch in Settings, a
 * colour swatch) then opens out in a circle from where the finger was, the new theme inside it; a change that came from
 * elsewhere (the phone going dark at sunset) crossfades. Only the overlay animates, so the app recomposes once rather
 * than on every frame. [T] must have a meaningful equals, such as a data class.
 */
@Composable
fun <T> ThemeTransition(target: T, content: @Composable (theme: T) -> Unit) {
    var current by remember { mutableStateOf(target) }
    var frozenFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }
    val layer = rememberGraphicsLayer()
    var recording by remember { mutableStateOf(false) }
    // Where the screen was last touched and when (in the phone's uptime), and the point the new theme opens out from.
    val touch = remember { LastTouch() }
    var revealFrom by remember { mutableStateOf<Offset?>(null) }

    // With animations off the theme just switches: no frame is frozen and no fade runs.
    val motion = rememberMotionEnabled()
    LaunchedEffect(target) {
        if (target == current) return@LaunchedEffect
        if (!motion) {
            current = target
            return@LaunchedEffect
        }
        try {
            // Record one frame of the old theme first: the callbacks run before a frame is drawn, so it takes two.
            recording = true
            withFrameNanos { }
            withFrameNanos { }
            frozenFrame = runCatching { layer.toImageBitmap() }.getOrNull()
            fade.snapTo(1f)
            // The setting is saved before the theme changes, so the tap that chose it is a moment old by now.
            revealFrom = touch.position.takeIf { SystemClock.uptimeMillis() - touch.at <= TAP_WINDOW_MS }
            current = target
            if (frozenFrame != null) {
                withFrameNanos { } // let the new theme draw once under the overlay
                val time = if (revealFrom != null) REVEAL_MS else MotionTokens.LARGE_MS
                fade.animateTo(0f, tween(durationMillis = time, easing = FastOutSlowInEasing))
            }
        } finally {
            // Also on cancellation (a second quick toggle), so a frozen frame is never left on screen.
            frozenFrame = null
            recording = false
            revealFrom = null
        }
    }

    Box(
        // Only looks at where a finger goes down, before anything else sees it; nothing is consumed.
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press) event.changes.firstOrNull()?.let { touch.position = it.position; touch.at = it.uptimeMillis }
                }
            }
        }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    // The layer is only recorded while the fade runs (a frame is frozen from it just before): drawing
                    // the whole app into an extra layer on every frame at other times cost memory and time for nothing.
                    if (recording) {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    } else {
                        drawContent()
                    }
                }
        ) {
            content(current)
        }
        frozenFrame?.let { frame ->
            Canvas(Modifier.fillMaxSize()) {
                val from = revealFrom
                if (from == null) {
                    drawImage(frame, alpha = fade.value)
                } else {
                    // The old theme everywhere but inside the growing circle, which reaches the farthest corner at the end.
                    val reach = maxOf(from.x, size.width - from.x).let { w -> maxOf(from.y, size.height - from.y).let { h -> hypot(w, h) } }
                    val hole = Path().apply { addOval(Rect(from, (1f - fade.value) * reach)) }
                    clipPath(hole, clipOp = ClipOp.Difference) { drawImage(frame) }
                }
            }
        }
    }
}

/** The last place a finger went down, kept outside composition: it changes with every touch and nothing redraws for it. */
private class LastTouch { var position: Offset? = null; var at: Long = 0L }

/** How long after a tap a theme change still counts as chosen by it, and how long the circle takes to open. */
private const val TAP_WINDOW_MS = 1_500L
private const val REVEAL_MS = 450
