package com.example.scanpro.scanner

/**
 * R149: a short, bounded wait before a MANUAL shutter when the live preview is clearly blurrier than a very recent
 * frame of the same page (the hand is still settling). Auto-capture does not use it: [SharpnessGate] already holds it
 * back until a frame is as sharp as the recent steady ones. Nothing is swapped or dropped: the wait only moves the
 * moment the photo is taken, by at most [MAX_WAIT_MS], and the photo is then taken whatever the frames showed. Pure
 * (no Android or OpenCV types); the caller feeds it the analysed frames and polls [shouldWait].
 */
internal class ShutterSteadyWait {
    private class Frame(val atMs: Long, val sharpness: Double, val hasPage: Boolean)

    private val ring = ArrayDeque<Frame>()

    /** One analysed preview frame: its sharpness ([PageQuality.sharpness] scale) and whether a page outline was found. */
    fun record(nowMs: Long, sharpness: Double, hasPage: Boolean) {
        ring.addLast(Frame(nowMs, sharpness, hasPage))
        while (ring.size > FRAMES) ring.removeFirst()
    }

    fun clear() = ring.clear()

    /**
     * Whether to keep waiting at [nowMs], [waitedMs] after the press. False (fire) when the switch is off, the wait
     * is used up, there is no fresh frame with a page, or the newest frame is not clearly worse than the best very
     * recent one. A page that is blurry throughout is therefore not waited on: nothing sharper exists to wait for.
     */
    fun shouldWait(nowMs: Long, waitedMs: Long): Boolean {
        if (!ENABLED || waitedMs >= MAX_WAIT_MS) return false
        val newest = ring.lastOrNull() ?: return false
        if (!newest.hasPage || nowMs - newest.atMs > FRESH_MS) return false
        val best = ring.filter { it.hasPage && nowMs - it.atMs <= RECENT_MS }.maxOfOrNull { it.sharpness } ?: return false
        // Sharp enough in absolute terms, or about as sharp as the best recent frame: fire now.
        if (newest.sharpness >= PageQuality.BLUR_LIMIT && newest.sharpness >= best * SHARE_OF_BEST) return false
        return newest.sharpness < best * SHARE_OF_BEST
    }

    companion object {
        /** Switch for the whole behaviour; false makes [shouldWait] always answer "fire now". */
        const val ENABLED = true

        /** Longest a manual shutter is held back; never exceeded. */
        const val MAX_WAIT_MS = 250L

        /** Frames kept. */
        const val FRAMES = 3

        /** A frame older than this at the press says nothing about the hand now (the analyser stalled or stopped). */
        const val FRESH_MS = 400L

        /** Only frames this recent count as "a very recent sharper frame". */
        const val RECENT_MS = 600L

        /** The newest frame must reach this share of the best recent one, as in [SharpnessGate.SHARE_OF_BEST]. */
        const val SHARE_OF_BEST = SharpnessGate.SHARE_OF_BEST
    }
}
