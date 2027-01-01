package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad

/**
 * Whether the page outline is lying still, and for how long: what the shutter ring, the green "locked on" state and
 * Auto's 3-2-1 wait for. Corner distances are normalised to the frame. Times are measured, not counted in frames, so a
 * fast and a slow phone behave alike.
 *
 * - **Hold**: the page is steady once every outline of the last [HOLD_MS] (and at least [MIN_FRAMES] of them) lies within
 *   [ENTER_DRIFT] of the one now. A slow drift is movement (T73, F372), however small each step is.
 * - **Kept while held** (F1041): a steady page stays steady within the wider [STAY_DRIFT]. Judged against the last moments and not
 *   against where the hold began, as before: a hand always sways a few millimetres, so a page held for the two
 *   seconds of the 3-2-1 nearly always left the place where the hold began, and the count started again and again.
 * - **One lost frame is bridged** (F1041): a frame with no outline, a blurred one, or a stray outline elsewhere is not steady
 *   itself, but ends the hold only after [BRIDGE_MS]. It used to end it at once; the new hold took longer than the
 *   countdown's own patience, so a single such frame always restarted the 3-2-1.
 *
 * One instance per camera screen, used from one thread.
 */
internal class Steadiness {
    private class Seen(val quad: CropQuad, val at: Long)

    /** The outlines since the page began to lie still, no older than the hold needs; the newest last. */
    private val recent = ArrayDeque<Seen>()
    private var steady = false

    /** The frame before this one had no outline to go by. */
    private var missed = false

    /**
     * Records one analysed frame: its outline [quad], or null when it has none that is ready to be taken. Says whether the page is
     * steady now. [slack] widens the limits ([CARD_SLACK]).
     */
    fun onFrame(quad: CropQuad?, now: Long, slack: Float = 1f): Boolean {
        val last = recent.lastOrNull()
        if (missed && last != null && now - last.at > BRIDGE_MS) reset()
        missed = quad == null
        if (quad == null) return false
        if (recent.isEmpty()) {
            recent += Seen(quad, now)
            return false
        }
        val before = recent.last()
        val aligned = quad.alignTo(before.quad)
        if (OutlineTracker.farthestCorner(before.quad, aligned) > OutlineTracker.JUMP) {
            missed = true
            return false
        }
        // A step is judged for the time it took: a slow phone sees the same movement in fewer, longer steps.
        val frames = ((now - before.at) / FAST_FRAME_MS).coerceIn(1f, 3f)
        if (OutlineTracker.cornerDistance(before.quad, aligned) >= (if (steady) STAY_STEP else ENTER_STEP) * slack * frames) {
            reset()
            recent += Seen(aligned, now)
            return false
        }
        recent += Seen(aligned, now)
        while (recent.size > MIN_FRAMES && now - recent[1].at >= HOLD_MS) recent.removeFirst()
        // The hold begins after the last outline that lay too far from the one now.
        val limit = (if (steady) STAY_DRIFT else ENTER_DRIFT) * slack
        val far = recent.indexOfLast { OutlineTracker.farthestCorner(it.quad, aligned) > limit }
        repeat(far + 1) { recent.removeFirst() }
        steady = recent.size >= MIN_FRAMES && now - recent.first().at >= HOLD_MS
        return steady
    }

    fun reset() {
        recent.clear()
        steady = false
        missed = false
    }

    /** 0..1 for the shutter ring: how far along the hold is. */
    fun progress(now: Long): Float {
        val first = recent.firstOrNull() ?: return 0f
        return minOf((now - first.at).toFloat() / HOLD_MS, recent.size.toFloat() / MIN_FRAMES).coerceIn(0f, 1f)
    }

    companion object {
        const val HOLD_MS = 350L
        /** Keeps a slow phone from firing on a single lucky frame. */
        const val MIN_FRAMES = 4
        /** Under the countdown's [AutoCountdown.GRACE_MS], so what is bridged here does not restart the count either. */
        const val BRIDGE_MS = 200L
        private const val FAST_FRAME_MS = 33f

        /**
         * For an ID card (F1012): it is held close or zoomed in, where a hand's tremor moves the outline about twice as far, and a pale
         * card's edge is found a little differently each frame. Its crop comes from the photo itself, and the photo must still be sharp.
         */
        const val CARD_SLACK = 2.2f
        /** Mean corner step in a thirtieth of a second that keeps a steady page steady (handheld tremor). */
        const val STAY_STEP = 0.018f
        /** Mean corner step a moving outline must be under to begin a hold. */
        const val ENTER_STEP = 0.010f
        /** How far any corner may have wandered during the hold before the page counts as steady. */
        const val ENTER_DRIFT = 0.015f
        /** The same for a page that is already steady. */
        const val STAY_DRIFT = 0.030f
    }
}
