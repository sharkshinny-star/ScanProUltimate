package com.example.scanpro.feature.tools

import android.app.Application
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's Recent cards show a short date that fits a narrow card (design review 2026-12-16: "October 9,…" was cut). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS", application = Application::class)
class RecentTimeTest {
    private fun at(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance().apply { clear(); set(year, month, day, 12, 0) }.timeInMillis

    private val now = at(2026, Calendar.DECEMBER, 16)

    @Test
    fun earlierThisYearIsDayAndShortMonth() {
        val label = recentTime(at(2026, Calendar.OCTOBER, 9), now)
        assertEquals("Oct 9", label)
    }

    @Test
    fun anEarlierYearIsShortMonthAndYear() {
        val label = recentTime(at(2025, Calendar.OCTOBER, 9), now)
        assertEquals("Oct 2025", label)
    }

    @Test
    fun recentTimesStayRelative() {
        val label = recentTime(now - 2 * 60 * 60 * 1000L, now)
        assertTrue(label, label.contains("hour") || label.contains("hr"))
        assertFalse(label, label.contains("December"))
    }
}
