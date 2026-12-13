package com.example.scanpro.scanner

/**
 * Hands-free page turns (R151 / F399; every mode since B7). After a page is captured the auto-capture is disarmed; a
 * book, or a stack of sheets, does not move, so the old "page left the frame" test never re-armed it. This watches two numbers
 * per frame and says when a new page is in view and still: a big change from the captured spread, then steady.
 *
 * Pure logic with no Android or OpenCV types, so it is tested on synthetic frame sequences. All thresholds are on the
 * [PageSignature.distance] scale, and none has been tuned on a phone (PHONE_PASS S25b, R178).
 *
 * The new page must stay still for [HOLD_MS] (1 s) before it counts (D1 of the F399 review): a page held half-turned
 * for half a second used to count as the new spread, and the spread that landed after it was captured again. A pause
 * of a second or more mid-turn can still do that; R178 checks real turns on a phone.
 */
class PageTurnDetector(
    private val differentFrom: Float = DIFFERENT,
    private val steadyBelow: Float = STEADY,
    private val holdMs: Long = HOLD_MS,
    private val cooldownMs: Long = COOLDOWN_MS,
) {
    private var capturedAt = Long.MIN_VALUE
    private var sawChange = false
    private var steadySince = -1L
    private var done = true

    /** A spread was just captured at [nowMs]: start watching for the next turn. */
    fun onCaptured(nowMs: Long) {
        capturedAt = nowMs
        sawChange = false
        steadySince = -1L
        done = false
    }

    /** Forget everything (mode change, retake): nothing is watched until the next [onCaptured]. */
    fun reset() {
        done = true
        sawChange = false
        steadySince = -1L
    }

    /**
     * One analysed frame. [fromCaptured] is the signature distance to the captured spread, or null when no page was
     * found (a hand or the page mid-turn covers it). [sincePrevious] is the distance to the previous frame, or null
     * when either frame had no page. Returns true once, when the new page is steady and should be captured.
     */
    fun update(nowMs: Long, fromCaptured: Float?, sincePrevious: Float?): Boolean {
        if (done || nowMs - capturedAt < cooldownMs) return false
        if (fromCaptured == null || fromCaptured >= differentFrom) sawChange = true
        val steady = fromCaptured != null && sincePrevious != null && sincePrevious < steadyBelow
        if (!steady) {
            steadySince = -1L
            return false
        }
        if (steadySince < 0) steadySince = nowMs
        if (fromCaptured < differentFrom) {
            // Back to the captured spread (a hand passed, a page was lifted and put down): not a turn.
            sawChange = false
            // The hold counts only from when the new page is steady: a slow drift away from the captured spread must
            // not inherit the time spent on it.
            steadySince = -1L
            return false
        }
        if (sawChange && nowMs - steadySince >= holdMs) {
            done = true
            return true
        }
        return false
    }

    companion object {
        // Every mode re-arms from page content since B7 (2026-12-12): a page swapped in place for a different one, without
        // leaving the frame or moving its outline, is taken once it settles. Until then only Book mode did, so in
        // Document mode the next page of a stack lying where the last one lay was never taken. AutoCaptureGate keeps
        // the outline-moved and page-left rules as well.
        const val DIFFERENT = 0.30f
        const val STEADY = 0.04f
        const val HOLD_MS = 1000L
        const val COOLDOWN_MS = 1500L
    }
}
