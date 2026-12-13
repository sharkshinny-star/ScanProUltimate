package com.example.scanpro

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
}
