package com.example.scanpro.core.ui

import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.example.scanpro.core.designsystem.LocalMotionEnabled
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint

/**
 * Where the whole photo lies on a crop canvas (F1014, owner: "show it bigger"). The outlined page fills the canvas, with [marginPx]
 * of the photo round it to drag a corner into; the rest of the photo runs off the edges. A photo shown whole keeps [insetPx] clear
 * on each side for its handles.
 */
internal object CropView {
    const val MAX_ZOOM = 4f

    fun place(crop: CropQuad, photo: Size, canvas: Size, insetPx: Float, marginPx: Float): Rect {
        val whole = minOf((canvas.width - 2 * insetPx).coerceAtLeast(1f) / photo.width, (canvas.height - 2 * insetPx).coerceAtLeast(1f) / photo.height)
        val around = outline(crop)
        val scale = minOf(
            (canvas.width - 2 * marginPx).coerceAtLeast(1f) / (around.width * photo.width).coerceAtLeast(1f),
            (canvas.height - 2 * marginPx).coerceAtLeast(1f) / (around.height * photo.height).coerceAtLeast(1f)
        ).coerceIn(whole, whole * MAX_ZOOM)
        val width = photo.width * scale
        val height = photo.height * scale
        val left = along(canvas.width, width, around.center.x, insetPx)
        val top = along(canvas.height, height, around.center.y, insetPx)
        return Rect(left, top, left + width, top + height)
    }

    /** The start of a photo [length] long on a canvas [room] long: [middle] of it centred, without a gap the photo could fill. */
    private fun along(room: Float, length: Float, middle: Float, insetPx: Float): Float =
        if (length <= room - 2 * insetPx) (room - length) / 2f
        else (room / 2f - middle * length).coerceIn(room - insetPx - length, insetPx)

    /** The box round [crop], its bends included. */
    private fun outline(crop: CropQuad): Rect {
        val c = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)
        val bows = listOf(crop.topBow, crop.rightBow, crop.bottomBow, crop.leftBow)
        val all = c + bows.mapIndexedNotNull { i, bow -> bow?.let { NormalizedPoint((c[i].x + c[(i + 1) % 4].x) / 2 + it.x, (c[i].y + c[(i + 1) % 4].y) / 2 + it.y) } }
        return Rect(all.minOf { it.x }.coerceIn(0f, 1f), all.minOf { it.y }.coerceIn(0f, 1f), all.maxOf { it.x }.coerceIn(0f, 1f), all.maxOf { it.y }.coerceIn(0f, 1f))
    }
}

/** A spot of the photo, in 0..1 of it, on the canvas. */
internal fun Rect.at(point: NormalizedPoint) = Offset(left + point.x * width, top + point.y * height)

/** The part of the photo in view on a [canvas], in 0..1 of it: a handle is not dragged out of sight. */
internal fun Rect.inView(canvas: Size) = Rect(
    (-left / width).coerceIn(0f, 1f), (-top / height).coerceIn(0f, 1f), ((canvas.width - left) / width).coerceIn(0f, 1f), ((canvas.height - top) / height).coerceIn(0f, 1f)
)

/** [CropView.place], held still while a handle is [dragging] and moved gently to the new outline when it is let go. */
@Composable
internal fun rememberCropPlace(crop: CropQuad, dragging: Boolean, photo: Size, canvas: Size, insetPx: Float, marginPx: Float): State<Rect> {
    var settled by remember { mutableStateOf(crop) }
    LaunchedEffect(crop, dragging) { if (!dragging) settled = crop }
    val target = CropView.place(settled, photo, canvas, insetPx, marginPx)
    // A new photo or a resized window is another picture: no movement between the two.
    return androidx.compose.runtime.key(photo, canvas) {
        animateRectAsState(target, if (LocalMotionEnabled.current != false) tween(MotionTokens.MEDIUM_MS) else snap(), label = "cropPlace")
    }
}
