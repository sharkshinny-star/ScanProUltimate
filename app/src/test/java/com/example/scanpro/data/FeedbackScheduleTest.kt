package com.example.scanpro.data

import com.example.scanpro.data.FeedbackSchedule.Companion.MIN_GAP_MS
import com.example.scanpro.data.FeedbackSchedule.Companion.REPEAT_AFTER_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rating ask comes after two scans or finished tools (the owner's rule), then at most every 30 days. */
class FeedbackScheduleTest {
    private val t0 = 1_760_000_000_000L
    private val day = MIN_GAP_MS

    private fun uses(scans: Int, tools: Int = 0): FeedbackSchedule {
        var s = FeedbackSchedule()
        repeat(scans) { s = s.withCompletedScan() }
        repeat(tools) { s = s.withToolRun() }
        return s
    }

    @Test
    fun afterTwoScansOrToolsInAnyMix() {
        assertFalse(uses(0).due(t0))
        assertFalse(uses(1).due(t0))
        assertFalse(uses(0, 1).due(t0))
        assertTrue(uses(2).due(t0))
        assertTrue(uses(0, 2).due(t0))
        assertTrue(uses(1, 1).due(t0))
    }

    @Test
    fun onceThenOnlyEveryThirtyDays() {
        val shown = uses(2).withShown(t0)
        assertFalse(shown.withCompletedScan().due(t0 + 2 * day))
        assertFalse(shown.withToolRun().due(t0 + REPEAT_AFTER_MS - 1))
        assertTrue(shown.withCompletedScan().due(t0 + REPEAT_AFTER_MS))
    }

    @Test
    fun neverTwiceInOneDay() {
        assertFalse(uses(5).withShown(t0).due(t0 + day - 1))
    }

    @Test
    fun aClockSetBackwardsDoesNotAskAgain() {
        assertFalse(uses(4).withShown(t0).due(t0 - 10 * day))
    }
}
