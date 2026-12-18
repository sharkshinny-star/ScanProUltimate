package com.example.scanpro.imaging

import kotlin.math.abs

/**
 * What a finger gesture does to a placed stamp or picture (Add image or stamp, Sign PDF): one finger moves it, two
 * pinch to resize and twist to turn it at the same time, and a turn clings lightly to straight and quarter turns.
 * Pure arithmetic, so it is tested without a screen.
 */
internal object StampGesture {
    /** How close (in degrees) a turn must come to 0, 90, 180 or 270 to cling to it. */
    const val SNAP_DEGREES = 4f

    /** [degrees] as an angle in (-180, 180]. */
    fun normalise(degrees: Float): Float {
        var r = degrees % 360f
        if (r > 180f) r -= 360f
        if (r <= -180f) r += 360f
        return r
    }

    /** The straight or quarter turn [degrees] is within [SNAP_DEGREES] of (-180, -90, 0, 90 or 180), or null. */
    fun snapTarget(degrees: Float): Float? {
        val n = normalise(degrees)
        return floatArrayOf(-180f, -90f, 0f, 90f, 180f).firstOrNull { abs(n - it) <= SNAP_DEGREES }
    }

    /** [degrees] with the cling applied, as an angle in [-180, 180]. */
    fun snap(degrees: Float): Float = snapTarget(degrees) ?: normalise(degrees)

    /** Where a stamp is: centre as shares of the page, width as a share of the page's width, turn in degrees clockwise. */
    data class Pose(val centreX: Float, val centreY: Float, val width: Float, val rotation: Float)

    /** The result of one gesture step: the new [pose], the untouched running angle [raw], and whether it just clung to a turn. */
    data class Step(val pose: Pose, val raw: Float, val ticked: Boolean)

    /**
     * One step of a transform gesture: a pan of [dx], [dy] (shares of the page), a [zoom] factor and a twist of
     * [rotationDelta] degrees. [raw] is the angle before the cling: it keeps adding up, so the stamp can be turned
     * out of a snap again. The width stays within [minWidth] and [maxWidth]; the centre stays on the page.
     */
    fun step(pose: Pose, raw: Float, dx: Float, dy: Float, zoom: Float, rotationDelta: Float, minWidth: Float, maxWidth: Float): Step {
        val nextRaw = normalise(raw + rotationDelta)
        val target = snapTarget(nextRaw)
        val shown = target ?: nextRaw
        val ticked = target != null && snapTarget(raw) != target
        val width = if (zoom.isFinite() && zoom > 0f) (pose.width * zoom).coerceIn(minWidth, maxWidth) else pose.width
        return Step(
            Pose((pose.centreX + dx).coerceIn(0f, 1f), (pose.centreY + dy).coerceIn(0f, 1f), width, shown),
            nextRaw,
            ticked
        )
    }
}
