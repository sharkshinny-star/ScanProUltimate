package com.example.scanpro.data

import com.example.scanpro.data.FeedbackSchedule.Companion.MIN_GAP_MS
import com.example.scanpro.data.FeedbackSchedule.Companion.REPEAT_AFTER_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U3 (F391): the rating ask waits for the third scan and the day after install, then comes at most every 30 days. */
class FeedbackScheduleTest {
    private val t0 = 1_760_000_000_000L
    private val day = MIN_GAP_MS
    private val installed = t0 - 2 * day

    private fun scans(n: Int) = (1..n).fold(FeedbackSchedule()) { s, _ -> s.withCompletedScan() }

    @Test
    fun notBeforeTheThirdScan() {
        assertFalse(FeedbackSchedule().due(t0, installed))
        assertFalse(scans(1).due(t0, installed))
        assertFalse(scans(2).due(t0, installed))
        assertTrue(scans(3).due(t0, installed))
    }

    @Test
    fun notOnTheDayOfInstall() {
        assertFalse(scans(3).due(t0, installedAt = t0 - day + 1))
        assertTrue(scans(3).due(t0, installedAt = t0 - day))
        // A clock set before the install counts as the first day.
        assertFalse(scans(3).due(t0, installedAt = t0 + day))
        // Unknown install time: only the scan count decides.
        assertTrue(scans(3).due(t0, installedAt = 0L))
    }

    @Test
    fun onceThenOnlyEveryThirtyDays() {
        val shown = scans(3).withShown(t0)
        assertFalse(shown.withCompletedScan().due(t0 + 2 * day, installed))
        assertFalse(shown.withCompletedScan().due(t0 + REPEAT_AFTER_MS - 1, installed))
        assertTrue(shown.withCompletedScan().due(t0 + REPEAT_AFTER_MS, installed))
    }

    @Test
    fun neverTwiceInOneDay() {
        val shown = scans(5).withShown(t0)
        assertFalse(shown.due(t0 + day - 1, installed))
    }

    @Test
    fun aClockSetBackwardsDoesNotAskAgain() {
        assertFalse(scans(4).withShown(t0).due(t0 - 10 * day, installed))
    }
}
