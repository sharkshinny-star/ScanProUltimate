package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments

/**
 * What a page's brightness and contrast do to one colour channel value (0..255): `gain * value + offset`, clipped. It is
 * the same line [MatFilters.applyUserAdjustments] draws through every saved page and every preview, kept here as plain
 * numbers so it can be tested without OpenCV and so the review can show a slider drag at once (a colour filter on the
 * picture on screen) while the full render, which takes a moment, catches up.
 */
internal data class ToneCurve(val gain: Float, val offset: Float) {
    fun apply(value: Float): Float = (gain * value + offset).coerceIn(0f, 255f)

    /**
     * The line that turns a picture rendered with [rendered] into the one this curve gives, ignoring clipping: what the
     * picture on screen needs until the render for this curve is ready. Null when the two are the same.
     */
    fun relativeTo(rendered: ToneCurve): ToneCurve? {
        if (rendered.gain == 0f) return null
        val g = gain / rendered.gain
        val o = offset - g * rendered.offset
        return if (kotlin.math.abs(g - 1f) < EPSILON && kotlin.math.abs(o) < OFFSET_EPSILON) null else ToneCurve(g, o)
    }

    companion object {
        /** Brightness 1.0 moves every value this far (of 255). */
        const val BRIGHTNESS_SPAN = 92f
        private const val EPSILON = 0.0005f
        private const val OFFSET_EPSILON = 0.05f

        /** The curve [adjustments] give: contrast about mid-grey (128), then brightness. Saturation is not part of it. */
        fun of(adjustments: PageAdjustments): ToneCurve {
            val a = adjustments.normalized()
            return ToneCurve(gain = a.contrast, offset = 128f * (1f - a.contrast) + a.brightness * BRIGHTNESS_SPAN)
        }
    }
}
