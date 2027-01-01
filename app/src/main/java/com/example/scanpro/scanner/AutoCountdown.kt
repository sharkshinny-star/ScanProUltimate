package com.example.scanpro.scanner

/**
 * The 3-2-1 before an automatic capture. Pure: the caller hands in the time of each analysed frame, so a test drives it
 * with a fake clock.
 *
 * It starts when a frame is [update]d as ready (page found, phone steady, not the page just captured), counts [steps]
 * numbers of [stepMs] each and is complete after the last. A frame that is not ready cancels it and the count starts
 * again at the top once the page is ready again; a not-ready gap shorter than [graceMs] (one dropped frame of the
 * steadiness flag) is ignored, so it does not restart on every flicker. Half a second a number (F1045; 650 ms before): the
 * page has already been held still when the count starts, and the longer the count, the more often a tired hand breaks it. The existing stability hold runs before the
 * first frame that is ready, so it is part of the wait rather than added to it.
 */
internal class AutoCountdown(
    private val steps: Int = STEPS,
    private val stepMs: Long = STEP_MS,
    private val graceMs: Long = GRACE_MS,
) {
    /** [number] is 3, 2, 1 while counting and 0 when idle; [progress] 0..1 across the whole count; [complete] at the end. */
    data class State(val number: Int, val progress: Float, val complete: Boolean) {
        val active: Boolean get() = number > 0
    }

    private var startedAt = NONE
    private var lastReadyAt = NONE

    val totalMs: Long get() = steps * stepMs

    fun update(now: Long, ready: Boolean): State {
        if (ready) {
            lastReadyAt = now
            if (startedAt == NONE) startedAt = now
        } else if (startedAt != NONE && now - lastReadyAt > graceMs) {
            reset()
        }
        if (startedAt == NONE) return IDLE
        val elapsed = (now - startedAt).coerceAtLeast(0L)
        if (elapsed >= totalMs) return State(1, 1f, complete = true)
        return State(steps - (elapsed / stepMs).toInt(), elapsed.toFloat() / totalMs, complete = false)
    }

    /** Forgets the count (a capture was taken, by the countdown or by a tap on the shutter). */
    fun reset() {
        startedAt = NONE
        lastReadyAt = NONE
    }

    companion object {
        const val STEPS = 3
        const val STEP_MS = 500L
        const val GRACE_MS = 250L
        private const val NONE = Long.MIN_VALUE
        val IDLE = State(0, 0f, complete = false)
    }
}
