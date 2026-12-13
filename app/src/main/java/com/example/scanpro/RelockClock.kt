package com.example.scanpro

/**
 * When the app lock should close again (G6). A trip away longer than the timeout relocks. Brief returns (under
 * [BOUNCE_MS] in the foreground) do not restart the count, so leaving for 20 s, glancing back for 2 s and leaving
 * for another 20 s relocks, instead of never relocking.
 */
class RelockClock {
    private var stoppedAt = 0L
    private var startedAt = 0L

    fun stopped(nowMs: Long) {
        val bounce = stoppedAt != 0L && startedAt != 0L && nowMs - startedAt < BOUNCE_MS
        if (!bounce) stoppedAt = nowMs
    }

    /** True when the library should relock now. */
    fun started(nowMs: Long, timeoutMs: Long): Boolean {
        startedAt = nowMs
        val relock = stoppedAt != 0L && nowMs - stoppedAt > timeoutMs
        if (relock) stoppedAt = 0L
        return relock
    }

    /** The user unlocked: earlier absences no longer count. */
    fun unlocked() { stoppedAt = 0L }

    companion object { const val BOUNCE_MS = 5_000L }
}
