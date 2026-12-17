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
}
