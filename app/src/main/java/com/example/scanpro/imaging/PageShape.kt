package com.example.scanpro.imaging

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * The true proportions of a page photographed at an angle. Laying the outline out as a rectangle with the mean lengths of its
 * sides keeps the page's foreshortening: a sheet photographed from 35 degrees came out about a fifth too short, with squat
 * letters (measured on 639 labelled photos of A4 sheets: half were more than 12 % out of shape, the worst 65 %).
 *
 * The outline of a flat rectangle gives its proportions once the lens is known (Zhang and He, "Whiteboard scanning and image
 * enhancement", 2007). The lens is not read from the photo: the way the four sides converge says something about it, and
 * phone main cameras differ little ([USUAL_LENS]), so the answer is the average over the likely lenses, each weighted by how
 * square it makes the page's corners. Pure arithmetic, a few microseconds; a page photographed straight on is not changed.
 */
internal object PageShape {
    /** Focal length as a share of the photo's diagonal: about 27 mm in 35 mm terms, the usual main camera. */
    private const val USUAL_LENS = 0.64
    /** How far lenses spread round it (in log terms: a quarter either way), video crops and a slight zoom included. */
    private const val LENS_SPREAD = 0.25
    /** How far from square (cosine) a true page's corners may come out, for outlines a few pixels off. */
    private const val SQUARE_SPREAD = 0.02
    private const val LENSES = 48
    private const val SHORTEST_LENS = 0.35
    private const val LONGEST_LENS = 2.5
    /** Never stretched or squeezed by more than this: beyond it the outline is not a flat page seen at an angle. */
    private const val MAX_STRETCH = 2.0
    /** How near the photo's edge a corner lies on it. */
    private const val FRAME = 0.004f

    /**
     * How much taller, for its width, the page outlined by [crop] in a photo [width] x [height] px really is than the mean
     * lengths of its sides say (1 is unchanged, under 1 is wider). 1 for an outline that cannot be a page seen at an angle.
     */
    fun stretch(crop: CropQuad, width: Int, height: Int): Float {
        if (width <= 0 || height <= 0 || crop.asSeen || cutOff(crop)) return 1f
        val diagonal = hypot(width.toDouble(), height.toDouble())
        // Clamped to the photo as the cut itself is, measured from its middle, where the lens looks.
        fun point(p: NormalizedPoint) = doubleArrayOf((p.x.coerceIn(0f, 1f) - 0.5) * width / diagonal, (p.y.coerceIn(0f, 1f) - 0.5) * height / diagonal, 1.0)
        val tl = point(crop.topLeft); val tr = point(crop.topRight); val br = point(crop.bottomRight); val bl = point(crop.bottomLeft)
        fun length(a: DoubleArray, b: DoubleArray) = hypot(a[0] - b[0], a[1] - b[1])
        val across = length(tl, tr) + length(bl, br); val down = length(tl, bl) + length(tr, br)
        // The page's edges as directions in space, up to the lens: from the top left corner along the top and down the left.
        val side = triple(tr, br, bl); val foot = triple(bl, br, tr)
        if (across < 1e-6 || down < 1e-6 || kotlin.math.abs(side) < 1e-12 || kotlin.math.abs(foot) < 1e-12) return 1f
        val kr = triple(tl, br, bl) / side; val kb = triple(tl, br, tr) / foot
        val top = DoubleArray(3) { kr * tr[it] - tl[it] }; val left = DoubleArray(3) { kb * bl[it] - tl[it] }
        var weights = 0.0; var sum = 0.0
        for (i in 0 until LENSES) {
            val lens = SHORTEST_LENS * exp(ln(LONGEST_LENS / SHORTEST_LENS) * i / (LENSES - 1))
            fun dot(a: DoubleArray, b: DoubleArray) = (a[0] * b[0] + a[1] * b[1]) / (lens * lens) + a[2] * b[2]
            val w2 = dot(top, top); val h2 = dot(left, left)
            if (w2 < 1e-12 || h2 < 1e-12) return 1f
            val offLens = ln(lens / USUAL_LENS) / LENS_SPREAD
            val offSquare = dot(top, left) / sqrt(w2 * h2) / SQUARE_SPREAD
            // Never quite nothing, so an outline no lens makes square still gets the usual lens's answer.
            val weight = exp(-0.5 * offLens * offLens) * (exp(-0.5 * offSquare * offSquare) + 1e-6)
            weights += weight; sum += weight * 0.5 * ln(h2 / w2)
        }
        val stretch = exp(sum / weights) * across / down
        return if (stretch.isFinite()) stretch.coerceIn(1 / MAX_STRETCH, MAX_STRETCH).toFloat() else 1f
    }

    /**
     * True when a side of [crop] lies along the photo's edge: the page goes on outside the photo, so that side is not one of the
     * page's own and its corners say nothing about its shape.
     */
    private fun cutOff(crop: CropQuad): Boolean {
        val corners = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)
        return (0 until 4).any { i ->
            val a = corners[i]; val b = corners[(i + 1) % 4]
            (a.x <= FRAME && b.x <= FRAME) || (a.y <= FRAME && b.y <= FRAME) || (a.x >= 1 - FRAME && b.x >= 1 - FRAME) || (a.y >= 1 - FRAME && b.y >= 1 - FRAME)
        }
    }

    /**
     * [width] x [height] with [stretch] put in by making the page larger along the foreshortened way, never smaller along the
     * other, so no detail of the photo is lost.
     */
    fun stretched(width: Float, height: Float, stretch: Float): Pair<Float, Float> =
        if (stretch >= 1f) width to height * stretch else width / stretch to height

    /** a . (b x c): zero when the three points lie on one line. */
    private fun triple(a: DoubleArray, b: DoubleArray, c: DoubleArray) =
        a[0] * (b[1] * c[2] - b[2] * c[1]) + a[1] * (b[2] * c[0] - b[0] * c[2]) + a[2] * (b[0] * c[1] - b[1] * c[0])
}
