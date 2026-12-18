package com.example.scanpro.imaging

import com.example.scanpro.model.PageAnnotation

/**
 * How a turned mark-up box relates to what is drawn in it, matching the page renderer (`ImageProcessor.applyAnnotations`):
 * the stored box is the footprint; a turn near a quarter (45..135 degrees either way) lays the content out in the box
 * turned back (width and height swapped), then rotates it about the box's centre. The editors work on the content
 * frame and convert with these, so what they show is what is saved.
 */
internal object MarkupGeometry {
    fun quarterTurned(degrees: Float): Boolean {
        val turn = ((degrees % 180f) + 180f) % 180f
        return turn in 45f..135f
    }

    /** Width and height in pixels of the content of [item] on a page [pageW] x [pageH] pixels, before its turn. */
    fun contentSize(item: PageAnnotation, pageW: Float, pageH: Float): Pair<Float, Float> {
        val w = item.width * pageW
        val h = item.height * pageH
        return if (quarterTurned(item.rotationDegrees)) h to w else w to h
    }

    /**
     * [item] with its content centred at ([centreX], [centreY]) (shares of the page), [contentW] x [contentH] pixels
     * before the turn, turned [rotation] degrees; the stored box is kept on the page.
     */
    fun place(
        item: PageAnnotation, centreX: Float, centreY: Float, contentW: Float, contentH: Float, rotation: Float,
        pageW: Float, pageH: Float, minShare: Float = 0.02f
    ): PageAnnotation {
        val turned = quarterTurned(rotation)
        val w = ((if (turned) contentH else contentW) / pageW).coerceIn(minShare, 1f)
        val h = ((if (turned) contentW else contentH) / pageH).coerceIn(minShare, 1f)
        val x = (centreX - w / 2f).coerceIn(0f, 1f - w)
        val y = (centreY - h / 2f).coerceIn(0f, 1f - h)
        return item.copy(x = x, y = y, width = w, height = h, rotationDegrees = rotation)
    }
}
