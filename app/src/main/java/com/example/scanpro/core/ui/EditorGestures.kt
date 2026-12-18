package com.example.scanpro.core.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs

/**
 * One- and two-finger editing gestures in one detector (S3, S4): like `detectTransformGestures`, but it says where the
 * gesture began ([onStart], once the finger has moved past the touch slop or a second finger is down) and how many
 * fingers are down on each step, so an editor can tell a one-finger move from a pinch or a twist.
 *
 * With [pass] set to [PointerEventPass.Initial] it sees the fingers before the content does: a text field inside still
 * gets its taps (for the cursor), and a drag that starts on it moves the box instead of selecting text.
 */
suspend fun PointerInputScope.detectEditorGestures(
    pass: PointerEventPass = PointerEventPass.Main,
    onStart: (start: Offset) -> Unit = {},
    onEnd: () -> Unit = {},
    onTransform: (centroid: Offset, pan: Offset, zoom: Float, rotation: Float, fingers: Int) -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
        var started = false
        var travelled = Offset.Zero
        while (true) {
            val event = awaitPointerEvent(pass)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            // Something inside took these fingers (a resize handle's own drag): the gesture is theirs.
            if (event.changes.any { it.isConsumed }) break
            val zoom = event.calculateZoom()
            val rotation = event.calculateRotation()
            val pan = event.calculatePan()
            if (!started) {
                travelled += pan
                val slop = viewConfiguration.touchSlop
                if (pressed.size >= 2 || travelled.getDistance() > slop || abs(zoom - 1f) > 0.02f) {
                    started = true
                    onStart(down.position)
                }
            }
            if (started) {
                val centroid = event.calculateCentroid(useCurrent = false)
                if (pan != Offset.Zero || zoom != 1f || rotation != 0f) onTransform(centroid, pan, zoom, rotation, pressed.size)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        }
        if (started) onEnd()
    }
}
