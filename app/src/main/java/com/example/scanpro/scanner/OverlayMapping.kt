package com.example.scanpro.scanner

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Where a point of the analysed frame lands on the camera preview (R176). The preview is fitted and centred
 * (`PreviewView.ScaleType.FIT_CENTER`); the front camera's preview is mirrored by CameraX while the analysed frames are
 * not, so the outline drawn over it must be mirrored too, or it sits on the wrong side of the page.
 */
internal object OverlayMapping {
    /** The frame fitted and centred in the view: its left and top edges and its scale, in view pixels. */
    data class Fit(val left: Float, val top: Float, val scale: Float, val frameWidth: Float, val frameHeight: Float)

    fun fit(viewWidth: Float, viewHeight: Float, frameWidth: Float, frameHeight: Float): Fit {
        val w = frameWidth.coerceAtLeast(1f)
        val h = frameHeight.coerceAtLeast(1f)
        val scale = min(viewWidth / w, viewHeight / h)
        return Fit((viewWidth - w * scale) / 2f, (viewHeight - h * scale) / 2f, scale, w, h)
    }

    /** The view position of the frame point ([x], [y]) in 0..1; mirrored left to right for a front camera. */
    fun toView(x: Float, y: Float, fit: Fit, mirrored: Boolean): Pair<Float, Float> {
        val fx = if (mirrored) 1f - x else x
        return (fit.left + fx * fit.frameWidth * fit.scale) to (fit.top + y * fit.frameHeight * fit.scale)
    }

    /**
     * Whether the preview and the analysed frames have the same shape (either way round), within [tolerance]. When
     * they differ the outline is offset from the page; the camera logs it (both ask for 4:3, with fallback).
     */
    fun sameShape(aWidth: Int, aHeight: Int, bWidth: Int, bHeight: Int, tolerance: Float = 0.02f): Boolean {
        if (aWidth <= 0 || aHeight <= 0 || bWidth <= 0 || bHeight <= 0) return true
        val a = max(aWidth, aHeight).toFloat() / min(aWidth, aHeight)
        val b = max(bWidth, bHeight).toFloat() / min(bWidth, bHeight)
        return abs(a - b) <= tolerance * max(a, b)
    }
}
