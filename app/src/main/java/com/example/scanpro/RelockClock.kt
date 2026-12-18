package com.example.scanpro

import androidx.annotation.StringRes

/**
 * When the app lock should close again (G6). A trip away longer than the timeout relocks. Brief returns (under
 * [BOUNCE_MS] in the foreground) do not restart the count, so leaving for 20 s, glancing back for 2 s and leaving
 * for another 20 s relocks, instead of never relocking.
 *
 * L1 (review round 2): two kinds of stop are not a leave. A recreation for a configuration change (font size, density,
 * a rotation the manifest does not handle) is the app itself; it is skipped whole ([stoppedForConfiguration]). A trip to
 * an activity the app itself started (file picker, share sheet, settings, the system scanner, a permission dialog) is
 * not counted when it ends within [OWN_TRIP_MAX_MS] and the screen did not go off meanwhile ([screenOff]); a longer
 * trip, or one with the screen off, counts as a leave from the moment the app was left, as before. So "Immediately"
 * no longer asks again after every pick, while Home, a switch to another app from Recents, and screen off still lock.
 */
class RelockClock {
    private var stoppedAt = 0L
    private var startedAt = 0L
    /** When the app was left for an activity it started itself; 0 when it was not. */
    private var ownTripAt = 0L
    private var screenWentOff = false
    private var restartingForConfiguration = false

    /** The app was left at [nowMs]; [ownLaunch] when for an activity it had just started itself. */
    fun stopped(nowMs: Long, ownLaunch: Boolean = false) {
        restartingForConfiguration = false
        if (ownLaunch) {
            ownTripAt = nowMs
            screenWentOff = false
            return
        }
        ownTripAt = 0L
        leave(nowMs)
    }

    /** The activity is being recreated for a configuration change: neither the stop nor the start that follows counts. */
    fun stoppedForConfiguration() { restartingForConfiguration = true }

    /** The screen went off: a trip to an activity the app started counts as a real leave after all. */
    fun screenOff() { screenWentOff = true }

    private fun leave(nowMs: Long) {
        val bounce = stoppedAt != 0L && startedAt != 0L && nowMs - startedAt < BOUNCE_MS
        if (!bounce) stoppedAt = nowMs
    }

    /** True when the library should relock now. */
    fun started(nowMs: Long, timeoutMs: Long): Boolean {
        if (restartingForConfiguration) {
            restartingForConfiguration = false
            return false
        }
        if (ownTripAt != 0L) {
            val leftAt = ownTripAt
            ownTripAt = 0L
            val off = screenWentOff
            screenWentOff = false
            // Back from the picker, share sheet or settings in good time: the stint in the app goes on as if never left.
            if (!off && nowMs - leftAt in 0..OWN_TRIP_MAX_MS) return false
            leave(leftAt)
        }
        startedAt = nowMs
        val relock = stoppedAt != 0L && nowMs - stoppedAt > timeoutMs
        if (relock) stoppedAt = 0L
        return relock
    }

    /** The user unlocked: earlier absences no longer count. */
    fun unlocked() { stoppedAt = 0L }

    companion object {
        const val BOUNCE_MS = 5_000L

        /**
         * The longest trip to an activity the app started that is not counted as a leave: time to pick a file, share or
         * change a setting. Longer, and the user may have gone elsewhere from there (Home inside the picker cannot be
         * seen by the app), so it counts as a leave.
         */
        // One minute (not five): a longer trip just asks for one more unlock, and a Home press hidden inside the picker
        // leaves the app open for at most this long.
        const val OWN_TRIP_MAX_MS = 60_000L

        /**
         * How soon after the app starts an activity the app must stop for the stop to count as that trip. A launch that
         * never left the app (a dialog-style activity, a launch that failed) must not excuse a later press of Home.
         */
        const val OWN_LAUNCH_STOP_WINDOW_MS = 3_000L
    }
}

/**
 * L1: tells the activity whether a stop is the trip to an activity it has just started itself (see [RelockClock]). The
 * mark is set at each launch and used up by the next stop; a return to the foreground without a stop (a dialog-style
 * activity) or a launch that failed clears it, and a stop more than [RelockClock.OWN_LAUNCH_STOP_WINDOW_MS] after the
 * launch is not that trip, so a later press of Home is never excused by an old launch.
 */
internal class OwnLaunchTracker {
    private var launchedAt = 0L

    fun launched(nowMs: Long) { launchedAt = nowMs }

    /** The launch threw (no activity for it): nothing was left. */
    fun launchFailed() { launchedAt = 0L }

    /** Back in the foreground without having stopped. */
    fun resumed() { launchedAt = 0L }

    /** At a stop: whether it is the trip to the activity just started. Uses the mark up. */
    fun stopIsOwnTrip(nowMs: Long): Boolean {
        val own = launchedAt != 0L && nowMs - launchedAt in 0..RelockClock.OWN_LAUNCH_STOP_WINDOW_MS
        launchedAt = 0L
        return own
    }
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
