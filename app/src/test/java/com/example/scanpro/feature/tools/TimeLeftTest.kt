package com.example.scanpro.feature.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "About 2 minutes left" is said only once it is measured, and never jumps about. */
class TimeLeftTest {
    @Test fun nothingIsSaidUntilItIsMeasured() {
        val left = TimeLeft()
        assertNull(left.secondsLeft(0, 0, 14))
        assertNull(left.secondsLeft(2_000, 1, 14))
        assertNull("two pages", left.secondsLeft(9_000, 2, 14))
        assertEquals(55, left.secondsLeft(15_000, 3, 14))
    }

    @Test fun itGoesDownAndASlowPageDoesNotPushItUpAtOnce() {
        val left = TimeLeft()
        left.secondsLeft(0, 0, 20)
        val first = left.secondsLeft(10_000, 5, 20)!!
        assertEquals(30, first)
        assertEquals(30, left.secondsLeft(14_000, 6, 20))
        assertEquals(26, left.secondsLeft(14_000, 7, 20))
        // Well out: said honestly.
        assertEquals(60, left.secondsLeft(40_000, 8, 20))
    }

    @Test fun aNewStepCountStartsTheMeasuringAgainAndTheEndIsQuiet() {
        val left = TimeLeft()
        left.secondsLeft(0, 0, 10)
        assertEquals(12, left.secondsLeft(12_000, 5, 10))
        assertNull(left.secondsLeft(13_000, 0, 10))
        assertNull(left.secondsLeft(14_000, 1, 10))
        assertNull("a few seconds are not worth a line", left.secondsLeft(22_000, 9, 10))
        left.reset()
        assertNull(left.secondsLeft(23_000, 9, 10))
    }
}
