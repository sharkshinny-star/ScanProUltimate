package com.example.scanpro.scanner

/**
 * Steadies the live hint pill. The detector's verdict can flip between "too dark", "hold steady" and "ready" from one
 * frame to the next; a new verdict is passed on only after it has held for [holdMs], so the text changes when the
 * situation does, not four times a second.
 */
class GuidanceHold(private val holdMs: Long = 400L) {
    private var shown = NONE
    private var pending = NONE
    private var pendingSince = 0L

    /** The verdict [value] seen at [nowMs]; returns the verdict to show when it changed, null to leave the pill as it is. */
    fun update(value: Int, nowMs: Long): Int? {
        if (value != pending) {
            pending = value
            pendingSince = nowMs
        }
        if (pending != shown && nowMs - pendingSince >= holdMs) {
            shown = pending
            return shown
        }
        return null
    }

    private companion object {
        const val NONE = Int.MIN_VALUE
    }
}

/**
 * Steadies the "page locked on" state that colours the hint pill green and draws the outline's corner dots. The
 * analyser's stability flag can drop for a single frame while the page is still held still (a hand tremor, a frame
 * with a weaker edge), and the pill and dots then blink. Lock-on is shown at once; losing it is shown only after it
 * has stayed lost for [releaseMs].
 */
class StableHold(private val releaseMs: Long = 300L) {
    private var shown = false
    private var lostSince = -1L

    /** The raw flag [stable] seen at [nowMs]; returns the state to show. */
    fun update(stable: Boolean, nowMs: Long): Boolean {
        if (stable) {
            shown = true
            lostSince = -1L
        } else if (shown) {
            if (lostSince < 0L) lostSince = nowMs
            if (nowMs - lostSince >= releaseMs) {
                shown = false
                lostSince = -1L
            }
        }
        return shown
    }

    /** Forgets the page (review step, mode change), so the next page starts unlocked. */
    fun reset() {
        shown = false
        lostSince = -1L
    }
}
