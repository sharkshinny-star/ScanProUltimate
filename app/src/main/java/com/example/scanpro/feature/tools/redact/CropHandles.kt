package com.example.scanpro.feature.tools.redact

import com.example.scanpro.imaging.CropFraction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What a finger on the crop frame takes hold of: a corner, a side, or the whole frame to move it. */
internal enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

/**
 * The handle a touch at ([x], [y]) grabs, all in fractions of the page; [reachX] and [reachY] are how far a fingertip
 * reaches, as fractions too. Corners win over sides, sides over moving; null outside the frame, so the touch can scroll
 * the screen instead. Pure Kotlin, unit tested.
 */
internal fun hitCropHandle(crop: CropFraction, x: Float, y: Float, reachX: Float, reachY: Float): CropHandle? {
    val nearLeft = abs(x - crop.left) <= reachX
    val nearRight = abs(x - crop.right) <= reachX
    val nearTop = abs(y - crop.top) <= reachY
    val nearBottom = abs(y - crop.bottom) <= reachY
    val alongX = x >= crop.left - reachX && x <= crop.right + reachX
    val alongY = y >= crop.top - reachY && y <= crop.bottom + reachY
    // On a frame narrower than two fingertips both sides are "near": the closer one is meant.
    val left = nearLeft && (!nearRight || abs(x - crop.left) <= abs(x - crop.right))
    val right = nearRight && !left
    val top = nearTop && (!nearBottom || abs(y - crop.top) <= abs(y - crop.bottom))
    val bottom = nearBottom && !top
    return when {
        top && left -> CropHandle.TOP_LEFT
        top && right -> CropHandle.TOP_RIGHT
        bottom && left -> CropHandle.BOTTOM_LEFT
        bottom && right -> CropHandle.BOTTOM_RIGHT
        top && alongX -> CropHandle.TOP
        bottom && alongX -> CropHandle.BOTTOM
        left && alongY -> CropHandle.LEFT
        right && alongY -> CropHandle.RIGHT
        x in crop.left..crop.right && y in crop.top..crop.bottom -> CropHandle.MOVE
        else -> null
    }
}

/**
 * [crop] after [handle] is dragged by ([dx], [dy]) (fractions of the page). It stays on the page, and never narrower
 * than [minWidth] or shorter than [minHeight]; moving keeps its size and stops at the page's edges.
 */
internal fun dragCrop(crop: CropFraction, handle: CropHandle, dx: Float, dy: Float, minWidth: Float, minHeight: Float): CropFraction {
    if (handle == CropHandle.MOVE) {
        val mx = dx.coerceIn(-crop.left, 1f - crop.right)
        val my = dy.coerceIn(-crop.top, 1f - crop.bottom)
        return CropFraction(crop.left + mx, crop.top + my, crop.right + mx, crop.bottom + my)
    }
    var l = crop.left
    var t = crop.top
    var r = crop.right
    var b = crop.bottom
    if (handle == CropHandle.TOP_LEFT || handle == CropHandle.LEFT || handle == CropHandle.BOTTOM_LEFT) {
        l = (l + dx).coerceIn(0f, max(0f, r - minWidth))
    }
    if (handle == CropHandle.TOP_RIGHT || handle == CropHandle.RIGHT || handle == CropHandle.BOTTOM_RIGHT) {
        r = (r + dx).coerceIn(min(1f, l + minWidth), 1f)
    }
    if (handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP || handle == CropHandle.TOP_RIGHT) {
        t = (t + dy).coerceIn(0f, max(0f, b - minHeight))
    }
    if (handle == CropHandle.BOTTOM_LEFT || handle == CropHandle.BOTTOM || handle == CropHandle.BOTTOM_RIGHT) {
        b = (b + dy).coerceIn(min(1f, t + minHeight), 1f)
    }
    return CropFraction(l, t, r, b)
}

/**
 * F518: a page size the crop frame can be held to (the owner's reference: Custom, A4, Letter, Legal, each upright or
 * turned). [FREE] is any shape; the others are their paper's width and height in millimetres, portrait.
 */
internal enum class CropShape(val widthMm: Float, val heightMm: Float) {
    FREE(0f, 0f), A4(210f, 297f), LETTER(215.9f, 279.4f), LEGAL(215.9f, 355.6f);

    /**
     * Width over height of this shape in page fractions, on a page of [pageW] × [pageH] points, turned when [landscape];
     * null for [FREE].
     */
    fun fractionRatio(landscape: Boolean, pageW: Float, pageH: Float): Float? {
        if (this == FREE || pageW <= 0f || pageH <= 0f) return null
        val (w, h) = if (landscape) heightMm to widthMm else widthMm to heightMm
        return w / h * pageH / pageW
    }
}

/**
 * The largest frame of width-over-height [ratio] (in page fractions) that fits on the page, centred as near [around]'s
 * centre as the page allows: what picking a page size does to the frame.
 */
internal fun fitCropRatio(around: CropFraction, ratio: Float): CropFraction {
    var w = 1f
    var h = w / ratio
    if (h > 1f) { h = 1f; w = ratio }
    val cx = ((around.left + around.right) / 2f).coerceIn(w / 2f, 1f - w / 2f)
    val cy = ((around.top + around.bottom) / 2f).coerceIn(h / 2f, 1f - h / 2f)
    return CropFraction(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
}

/**
 * [dragCrop] with the frame held to width-over-height [ratio] (page fractions). A corner keeps the opposite corner where
 * it is; a side keeps the opposite side, and the frame grows or shrinks evenly about its middle the other way. The
 * frame stays on the page and no smaller than [minWidth] × [minHeight].
 */
internal fun dragCropLocked(crop: CropFraction, handle: CropHandle, dx: Float, dy: Float, ratio: Float, minWidth: Float, minHeight: Float): CropFraction {
    if (handle == CropHandle.MOVE) return dragCrop(crop, handle, dx, dy, minWidth, minHeight)
    val free = dragCrop(crop, handle, dx, dy, 0f, 0f)
    var w: Float
    var h: Float
    when (handle) {
        CropHandle.LEFT, CropHandle.RIGHT -> { w = free.width; h = w / ratio }
        CropHandle.TOP, CropHandle.BOTTOM -> { h = free.height; w = h * ratio }
        else -> { w = max(free.width, free.height * ratio); h = w / ratio }
    }
    // -1: the frame lies before the anchor, 1: after it, 0: centred on it.
    val sx = when (handle) {
        CropHandle.TOP_LEFT, CropHandle.LEFT, CropHandle.BOTTOM_LEFT -> -1
        CropHandle.TOP_RIGHT, CropHandle.RIGHT, CropHandle.BOTTOM_RIGHT -> 1
        else -> 0
    }
    val sy = when (handle) {
        CropHandle.TOP_LEFT, CropHandle.TOP, CropHandle.TOP_RIGHT -> -1
        CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM, CropHandle.BOTTOM_RIGHT -> 1
        else -> 0
    }
    val ax = when (sx) { -1 -> crop.right; 1 -> crop.left; else -> (crop.left + crop.right) / 2f }
    val ay = when (sy) { -1 -> crop.bottom; 1 -> crop.top; else -> (crop.top + crop.bottom) / 2f }
    val maxW = when (sx) { -1 -> ax; 1 -> 1f - ax; else -> 2f * min(ax, 1f - ax) }
    val maxH = when (sy) { -1 -> ay; 1 -> 1f - ay; else -> 2f * min(ay, 1f - ay) }
    val fit = min(1f, min(maxW / w.coerceAtLeast(1e-6f), maxH / h.coerceAtLeast(1e-6f)))
    w *= fit; h *= fit
    val least = max(minWidth, minHeight * ratio)
    if (w < least) { w = min(least, maxW); h = w / ratio }
    val left = when (sx) { -1 -> ax - w; 1 -> ax; else -> ax - w / 2f }
    val top = when (sy) { -1 -> ay - h; 1 -> ay; else -> ay - h / 2f }
    return CropFraction(left.coerceIn(0f, 1f), top.coerceIn(0f, 1f), (left + w).coerceIn(0f, 1f), (top + h).coerceIn(0f, 1f))
}
