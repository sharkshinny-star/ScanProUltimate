package com.example.scanpro

import androidx.annotation.StringRes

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

/**
 * How long the app may be away before the lock closes again (U21, owner's decision O10, 2026-12-17). Measured by
 * [RelockClock] on SystemClock.elapsedRealtime, which changing the phone's date or time does not move. A restart of the
 * phone or of the app always locks, whatever the choice: the unlocked state lives only in memory.
 */
enum class LockAfter(val ms: Long, @StringRes val labelRes: Int) {
    IMMEDIATELY(0L, R.string.settings_ux3_lock_immediately),
    SECONDS_30(30_000L, R.string.settings_ux3_lock_30s),
    MINUTES_5(5 * 60_000L, R.string.settings_ux3_lock_5min),
    MINUTES_15(15 * 60_000L, R.string.settings_ux3_lock_15min);

    companion object {
        /** The 30 s every install used before the choice existed; also what a missing or unknown stored value means. */
        val DEFAULT = SECONDS_30

        /** The choice for a stored value: only the four known ones; anything else (absent, damaged, edited) is [DEFAULT]. */
        fun fromStored(ms: Long?): LockAfter = entries.firstOrNull { it.ms == ms } ?: DEFAULT
    }
}

/**
 * How long an absence may last before the lock closes (L2). The "Lock after" choice belongs to the app lock: with the app
 * lock off its row is hidden, so locked folders keep the 30 s they always had instead of following a hidden choice
 * (someone who chose 15 min and then turned the app lock off would otherwise have folders open for 15 min with no setting
 * to see). An unknown state (not read yet) counts as off.
 */
internal fun relockTimeoutMs(appLockOn: Boolean?, chosenMs: Long): Long = if (appLockOn == true) chosenMs else LockAfter.DEFAULT.ms
