package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R95: a clock set months ahead must not empty the recycle bin. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TrashClockTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val day = 24L * 60 * 60 * 1000

    @Test fun normalTimeIsNotAJump() {
        assertFalse(TrashClock.jumpedAhead(context, wall = 1_000_000L, sinceStart = 10_000L, boot = 3))
        // Two days later on both clocks.
        assertFalse(TrashClock.jumpedAhead(context, wall = 1_000_000L + 2 * day, sinceStart = 10_000L + 2 * day, boot = 3))
    }

    @Test fun aClockSetMonthsAheadHoldsEveryPurgeUntilPutRight() {
        TrashClock.jumpedAhead(context, wall = 5_000_000L, sinceStart = 50_000L, boot = 7)
        assertTrue(TrashClock.jumpedAhead(context, wall = 5_000_000L + 90 * day, sinceStart = 50_000L + 60_000L, boot = 7))
        // The second purge a minute later (the library refreshes twice at start) is held back too.
        assertTrue(TrashClock.jumpedAhead(context, wall = 5_000_000L + 90 * day + 60_000L, sinceStart = 50_000L + 120_000L, boot = 7))
        // Clock put right: purges go ahead again.
        assertFalse(TrashClock.jumpedAhead(context, wall = 5_000_000L + 180_000L, sinceStart = 50_000L + 180_000L, boot = 7))
    }

    @Test fun afterARestartNothingIsCompared() {
        TrashClock.jumpedAhead(context, wall = 9_000_000L, sinceStart = 900_000L, boot = 1)
        assertFalse(TrashClock.jumpedAhead(context, wall = 9_000_000L + 90 * day, sinceStart = 1_000L, boot = 2))
    }
}
