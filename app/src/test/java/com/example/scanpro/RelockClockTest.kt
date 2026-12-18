package com.example.scanpro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelockClockTest {
    private val timeout = 30_000L

    @Test
    fun aSingleShortTripDoesNotRelock() {
        val c = RelockClock()
        c.stopped(100_000); assertFalse(c.started(120_000, timeout))
    }

    @Test
    fun aSingleLongAbsenceRelocks() {
        val c = RelockClock()
        c.stopped(100_000); assertTrue(c.started(140_000, timeout))
    }

    @Test
    fun quickBouncesDoNotResetTheAwayTime() {
        // G6: out 20 s, back for 2 s, out again 20 s: 42 s away in total, with no real use in between.
        val c = RelockClock()
        c.stopped(100_000); assertFalse(c.started(120_000, timeout))
        c.stopped(122_000); assertTrue(c.started(142_000, timeout))
    }

    @Test
    fun realUseBetweenTripsStartsAFreshCount() {
        val c = RelockClock()
        c.stopped(100_000); assertFalse(c.started(120_000, timeout))
        c.stopped(180_000) // used the app for a minute
        assertFalse(c.started(200_000, timeout))
    }

    @Test
    fun afterRelockingTheNextStopStartsFresh() {
        val c = RelockClock()
        c.stopped(1_000); assertTrue(c.started(61_000, timeout))
        c.unlocked() // the user unlocks a second later
        c.stopped(64_000); assertFalse(c.started(71_000, timeout))
    }

    // U21 "Lock after": each choice relocks after its own time away and not before.

    @Test
    fun eachChoiceRelocksOnlyAfterItsOwnTime() {
        LockAfter.entries.filter { it != LockAfter.IMMEDIATELY }.forEach { choice ->
            val under = RelockClock()
            under.stopped(1_000_000); assertFalse(choice.name, under.started(1_000_000 + choice.ms, choice.ms))
            val over = RelockClock()
            over.stopped(1_000_000); assertTrue(choice.name, over.started(1_000_000 + choice.ms + 1, choice.ms))
        }
    }

    @Test
    fun immediatelyRelocksOnAnyReturn() {
        val c = RelockClock()
        c.stopped(500_000); assertTrue(c.started(500_001, LockAfter.IMMEDIATELY.ms))
        c.unlocked()
        // A quick glance back in between does not help either.
        c.stopped(510_000); assertTrue(c.started(510_050, LockAfter.IMMEDIATELY.ms))
    }

    @Test
    fun fifteenMinutesKeepsTheBounceRule() {
        val c = RelockClock()
        val t = LockAfter.MINUTES_15.ms
        c.stopped(0 + 1_000); assertFalse(c.started(1_000 + 10 * 60_000, t))
        // Back for 2 s, away again for 6 minutes: 16 minutes away in all, so it relocks.
        c.stopped(1_000 + 10 * 60_000 + 2_000); assertTrue(c.started(1_000 + 16 * 60_000 + 2_000, t))
    }

    @Test
    fun theDefaultIsTheThirtySecondsEveryInstallHadBefore() {
        assertEquals(LockAfter.SECONDS_30, LockAfter.DEFAULT)
        assertEquals(30_000L, LockAfter.DEFAULT.ms)
        assertEquals(LockAfter.DEFAULT, LockAfter.fromStored(null))
    }

    @Test
    fun onlyTheFourKnownValuesAreRead() {
        LockAfter.entries.forEach { assertEquals(it, LockAfter.fromStored(it.ms)) }
        // A damaged or edited value never stretches the wait: it is the default.
        listOf(-1L, 1L, 60_000L, 24 * 60 * 60_000L, Long.MAX_VALUE).forEach { assertEquals(LockAfter.DEFAULT, LockAfter.fromStored(it)) }
    }

    @Test
    fun withTheAppLockOffTheLockAfterChoiceIsIgnoredSoFoldersKeepTheirOldThirtySeconds() {
        // L2: someone chose 15 min, then turned the app lock off: the hidden choice must not hold locked folders open.
        val fifteen = LockAfter.MINUTES_15.ms
        assertEquals(LockAfter.DEFAULT.ms, relockTimeoutMs(appLockOn = false, chosenMs = fifteen))
        assertEquals("not read yet counts as off", LockAfter.DEFAULT.ms, relockTimeoutMs(appLockOn = null, chosenMs = fifteen))
        assertEquals("the app lock follows the choice", fifteen, relockTimeoutMs(appLockOn = true, chosenMs = fifteen))
        assertEquals(0L, relockTimeoutMs(appLockOn = true, chosenMs = LockAfter.IMMEDIATELY.ms))
        // Five minutes away: folders relock with the lock off, and the app lock set to 15 min does not.
        val c = RelockClock()
        c.stopped(100_000)
        assertTrue(c.started(400_000, relockTimeoutMs(false, fifteen)))
        val d = RelockClock()
        d.stopped(100_000)
        assertFalse(d.started(400_000, relockTimeoutMs(true, fifteen)))
    }

    // L1 (review round 2): "Immediately" no longer relocks after the app's own picker, share sheet, settings link,
    // permission dialog or a configuration change; a real leave still locks.

    private val now = LockAfter.IMMEDIATELY.ms

    /** One stop and start as MainActivity reports them: a launch [launchBeforeMs] before the stop when the app made one. */
    private fun trip(
        c: RelockClock, t: OwnLaunchTracker, stopAt: Long, startAt: Long,
        launchBeforeMs: Long? = null, changingConfigurations: Boolean = false, screenOff: Boolean = false,
    ): Boolean {
        launchBeforeMs?.let { t.launched(stopAt - it) }
        val own = t.stopIsOwnTrip(stopAt)
        if (changingConfigurations) c.stoppedForConfiguration() else c.stopped(stopAt, own)
        if (screenOff) c.screenOff()
        return c.started(startAt, now)
    }

    @Test
    fun immediatelyDoesNotRelockAfterTheAppsOwnPickerShareOrSettings() {
        val c = RelockClock(); val t = OwnLaunchTracker()
        // File picker (a result launcher), share sheet (startActivity), settings deep link: each a trip of some seconds.
        assertFalse("picker", trip(c, t, 100_000, 130_000, launchBeforeMs = 200))
        assertFalse("share sheet", trip(c, t, 200_000, 260_000, launchBeforeMs = 50))
        assertFalse("settings link", trip(c, t, 300_000, 302_000, launchBeforeMs = 10))
        // Camera permission dialog, where it stops the app: the request notes the launch too.
        assertFalse("permission dialog", trip(c, t, 400_000, 401_000, launchBeforeMs = 100))
    }

    @Test
    fun immediatelyDoesNotRelockAfterAConfigurationChange() {
        val c = RelockClock(); val t = OwnLaunchTracker()
        assertFalse(trip(c, t, 100_000, 100_050, changingConfigurations = true))
        // The next real leave still locks.
        assertTrue(trip(c, t, 200_000, 200_500))
    }

    @Test
    fun immediatelyStillRelocksOnHomeRecentsAndScreenOff() {
        val c = RelockClock(); val t = OwnLaunchTracker()
        assertTrue("Home", trip(c, t, 100_000, 100_400))
        c.unlocked()
        assertTrue("another app from Recents", trip(c, t, 200_000, 205_000))
        c.unlocked()
        assertTrue("screen off in the app", trip(c, t, 300_000, 310_000, screenOff = true))
        c.unlocked()
        // The screen went off while the picker was open: that trip is a leave after all.
        assertTrue("screen off in the picker", trip(c, t, 400_000, 410_000, launchBeforeMs = 100, screenOff = true))
    }

    @Test
    fun aLongTripToTheAppsOwnActivityCountsAsALeave() {
        // Home pressed inside the picker cannot be seen; a trip past OWN_TRIP_MAX_MS is taken as a leave from the start.
        val c = RelockClock(); val t = OwnLaunchTracker()
        assertFalse(trip(c, t, 100_000, 100_000 + RelockClock.OWN_TRIP_MAX_MS, launchBeforeMs = 100))
        assertTrue(trip(c, t, 1_000_000, 1_000_001 + RelockClock.OWN_TRIP_MAX_MS, launchBeforeMs = 100))
        // With a longer "Lock after" the usual rule then applies: 6 minutes away is under 15 minutes.
        val d = RelockClock()
        d.stopped(100_000, ownLaunch = true)
        assertFalse(d.started(100_000 + 6 * 60_000, LockAfter.MINUTES_15.ms))
    }

    @Test
    fun anOldOrFailedLaunchNeverExcusesALaterLeave() {
        val c = RelockClock(); val t = OwnLaunchTracker()
        // A launch that left nothing (a dialog-style activity: back without a stop), then Home a minute later.
        t.launched(100_000); t.resumed()
        assertTrue(trip(c, t, 160_000, 161_000))
        c.unlocked()
        // A launch that threw, then Home.
        t.launched(200_000); t.launchFailed()
        assertTrue(trip(c, t, 200_100, 201_000))
        c.unlocked()
        // A stop long after the launch is not its trip.
        t.launched(300_000)
        assertTrue(trip(c, t, 300_000 + RelockClock.OWN_LAUNCH_STOP_WINDOW_MS + 1, 310_000))
        c.unlocked()
        // The mark is used up by one stop: the next stop is a leave.
        assertFalse(trip(c, t, 400_000, 401_000, launchBeforeMs = 100))
        assertTrue(trip(c, t, 500_000, 501_000))
    }

    @Test
    fun aConfigurationChangeOnReturnFromThePickerStillCountsAsTheOwnTrip() {
        val c = RelockClock(); val t = OwnLaunchTracker()
        // Picker opened, then the activity is recreated (rotated) while away: no second stop, then the start.
        assertFalse(trip(c, t, 100_000, 120_000, launchBeforeMs = 100))
    }
}
