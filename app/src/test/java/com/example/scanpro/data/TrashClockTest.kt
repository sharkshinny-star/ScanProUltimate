package com.example.scanpro.data

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.work.CacheCleaner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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

    @Test fun aCorrectedClockKeepsNeverSavedScansInTheAppsOwnSweep() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 4)
        val now = System.currentTimeMillis()
        val scan = File(context.filesDir, "$SESSION_ROOT/scan").apply {
            mkdirs()
            File(this, "raw_1.jpg").writeText("photo")
            setLastModified(now - 60 * day)
        }
        // The app last ran in this power-on with the clock 60 days behind.
        TrashClock.jumpedAhead(context, wall = now - 60 * day)
        CacheCleaner.purge(context, now)
        assertTrue(scan.exists())
        // The phone restarts: the jump can't be seen any more.
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 5)
        CacheCleaner.purge(context, now + 60 * 60 * 1000)
        assertTrue(scan.exists())
    }
}
