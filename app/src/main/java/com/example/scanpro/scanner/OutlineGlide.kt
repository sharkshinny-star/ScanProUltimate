package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import kotlin.math.exp

/**
 * The page outline between two analysed frames (F1043). [OutlineTracker] has a new outline some ten to thirty times a second,
 * the screen draws sixty or more: drawn as they came, the outline moved in steps beside a smooth preview, and popped in
 * and out. Here it glides to the newest outline and fades. Another page elsewhere is not glided to, across the
 * screen: it is taken in one step, as [OutlineTracker] decided. Plain values in and out, so it is tested on the JVM.
 */
internal class OutlineGlide {
    /** The outline to draw, kept while it fades away; null when there is nothing to draw. */
    var outline: CropQuad? = null
        private set

    /** How much of it to show, 0..1. */
    var alpha = 0f
        private set

    /** Moves on by [elapsedMs] towards [target] (null: no page). Returns true while there is more to move. */
    fun step(target: CropQuad?, elapsedMs: Float): Boolean {
        val from = outline
        if (target == null) {
            alpha = (alpha - elapsedMs / FADE_OUT_MS).coerceAtLeast(0f)
            if (alpha == 0f) outline = null
            return alpha > 0f
        }
        alpha = (alpha + elapsedMs / FADE_IN_MS).coerceAtMost(1f)
        val aligned = if (from != null) target.alignTo(from) else target
        val apart = if (from != null) OutlineTracker.farthestCorner(from, aligned) else 0f
        outline = if (from == null || apart <= CLOSE || !OutlineTracker.onePage(from, aligned)) aligned
        else from.movedTowards(aligned, 1f - exp(-elapsedMs / GLIDE_MS))
        return alpha < 1f || outline != aligned
    }

    /** No motion wanted (the phone's animations are off): the newest outline, at once. */
    fun jumpTo(target: CropQuad?) {
        outline = target
        alpha = if (target == null) 0f else 1f
    }

    companion object {
        /** After this long about two thirds of the way is done: short, so the outline does not trail behind the page. */
        const val GLIDE_MS = 35f
        const val FADE_IN_MS = 120f
        const val FADE_OUT_MS = 160f
        /** Under a pixel on any phone: there. */
        const val CLOSE = 0.0004f
    }
}
