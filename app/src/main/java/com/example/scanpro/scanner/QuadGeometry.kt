package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

/** Corner-angle checks for page candidates. Plain math, so it can be unit tested without OpenCV. */
internal object QuadGeometry {
    data class P(val x: Double, val y: Double)

    /** A page seen at an angle still has corners well away from a diamond or a sliver. */
    const val MIN_CORNER_DEGREES = 40.0
    const val MAX_CORNER_DEGREES = 140.0

    /** Interior angle in degrees at each vertex of a quad given in order around its outline. */
    fun interiorAngles(points: List<P>): List<Double> = points.indices.map { i ->
        val prev = points[(i + points.size - 1) % points.size]
        val cur = points[i]
        val next = points[(i + 1) % points.size]
        val ax = prev.x - cur.x
        val ay = prev.y - cur.y
        val bx = next.x - cur.x
        val by = next.y - cur.y
        val lengths = hypot(ax, ay) * hypot(bx, by)
        if (lengths == 0.0) 0.0 else Math.toDegrees(acos(((ax * bx + ay * by) / lengths).coerceIn(-1.0, 1.0)))
    }

    /** True if the 4 points form a strictly convex non-self-intersecting quadrilateral. */
    fun isConvex(points: List<P>): Boolean {
        if (points.size != 4) return false
        var sign = 0
        for (i in 0 until 4) {
            val p1 = points[i]
            val p2 = points[(i + 1) % 4]
            val p3 = points[(i + 2) % 4]
            val dx1 = p2.x - p1.x
            val dy1 = p2.y - p1.y
            val dx2 = p3.x - p2.x
            val dy2 = p3.y - p2.y
            val cross = dx1 * dy2 - dy1 * dx2
            if (abs(cross) < 1e-6) return false
            val currentSign = if (cross > 0) 1 else -1
            if (sign == 0) sign = currentSign
            else if (sign != currentSign) return false
        }
        return true
    }

    /** Least share of the picture an outline must cover to be cut out at all (`ImageProcessor` keeps the whole photo below 1 %). */
    const val MIN_OUTLINE_AREA = 0.011

    /** Area of a quad given in normalised picture coordinates, as a share of the picture (shoelace). */
    fun normalisedArea(points: List<P>): Double {
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2.0
    }

    /**
     * [after] when the outline stays convex and big enough to cut out, else the furthest point on the way from [before]
     * towards [after] that does (an edge or corner dragged past the opposite side stops where the outline would fold).
     * A [before] that is already invalid is not held back. The outline also keeps its winding, so it is never flipped to a mirrored page.
     */
    fun limitMoveKeepingConvex(before: List<P>, after: List<P>): List<P> {
        fun signedArea(q: List<P>) = q.indices.sumOf { i -> q[i].x * q[(i + 1) % q.size].y - q[(i + 1) % q.size].x * q[i].y }
        fun valid(q: List<P>) = isConvex(q) && normalisedArea(q) >= MIN_OUTLINE_AREA
        // The same winding as before too: an edge dragged right through the opposite one gives a convex but mirrored page.
        val turn = signedArea(before)
        fun allowed(q: List<P>) = valid(q) && signedArea(q) * turn > 0.0
        if (!valid(before) || allowed(after)) return after
        fun between(t: Double) = before.indices.map { i -> P(before[i].x + (after[i].x - before[i].x) * t, before[i].y + (after[i].y - before[i].y) * t) }
        var low = 0.0
        var high = 1.0
        repeat(10) {
            val mid = (low + high) / 2.0
            if (allowed(between(mid))) low = mid else high = mid
        }
        return between(low)
    }

    /**
     * Where corner [index] ends up when the finger asks for [target] (D01): [target] when the outline stays a convex,
     * non-crossing quad of a size that can be cut out, else a slide along one axis, else the corner stays where it was.
     * An outline that is already invalid (saved by an older build) is not held back, so the user can repair it.
     */
    fun cornerKeepingConvex(corners: List<P>, index: Int, target: P): P {
        fun valid(quad: List<P>) = isConvex(quad) && normalisedArea(quad) >= MIN_OUTLINE_AREA
        fun with(p: P) = corners.mapIndexed { i, c -> if (i == index) p else c }
        if (!valid(corners)) return target
        if (valid(with(target))) return target
        val here = corners[index]
        val slideX = P(target.x, here.y)
        if (valid(with(slideX))) return slideX
        val slideY = P(here.x, target.y)
        if (valid(with(slideY))) return slideY
        return here
    }

    fun isPlausiblePage(points: List<P>): Boolean =
        points.size == 4 && isConvex(points) && interiorAngles(points).all { it in MIN_CORNER_DEGREES..MAX_CORNER_DEGREES }

    /** 1.0 when every corner is square, falling to 0.0 when the worst corner is 50° or more off. */
    fun angleScore(points: List<P>): Double {
        if (!isConvex(points)) return 0.0
        val worst = interiorAngles(points).maxOf { abs(it - 90.0) }
        return (1.0 - worst / 50.0).coerceIn(0.0, 1.0)
    }

    /** Area of the outline as a share of the (normalised) frame, by the shoelace formula. */
    fun area(quad: CropQuad): Float {
        val p = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        var sum = 0.0
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return (abs(sum) / 2.0).toFloat().coerceIn(0f, 1f)
    }
}
