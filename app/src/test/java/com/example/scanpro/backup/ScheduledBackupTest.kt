package com.example.scanpro.backup

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingPeriodicWorkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScheduledBackupTest {
    private class FakeBox(var broken: Boolean = false) : SecretBox {
        override fun seal(plain: String) = "sealed:" + plain.reversed()
        override fun open(sealed: String) = if (broken) null else sealed.removePrefix("sealed:").reversed()
    }

    /** The rename: folders made as "ScanPro backup ..." are still pruned, and sort by date beside the new "ScanAnyTime backup ...". */
    @Test fun foldersFromBeforeTheRenameAreStillPrunedByDate() {
        val names = listOf(
            "ScanPro backup 2026-12-01", "ScanPro backup 2026-12-08", "ScanAnyTime backup 2026-12-15",
            "ScanAnyTime backup 2026-12-22", "ScanPro backup 2026-11-30", "Document Scanner-PDF Converter backup 2026-11-20", "ScanAnyTime holiday"
        )
        val pruned = ScheduledBackupFolders.toPrune(names)
        assertEquals("the newest three by date stay, whatever the prefix", listOf("ScanPro backup 2026-12-01", "ScanPro backup 2026-11-30", "Document Scanner-PDF Converter backup 2026-11-20"), pruned)
    }

    @Test fun onlyTheAppsOwnOldFoldersArePruned() {
        val names = listOf(
            "ScanPro backup 2026-12-01", "ScanPro backup 2026-12-08", "ScanPro backup 2026-12-15", "ScanPro backup 2026-12-22",
            "ScanPro backup 2026-12-22 (1)", "My holiday photos", "ScanPro backup notes", "ScanPro backup 2026-11-30"
        )
        val pruned = ScheduledBackupFolders.toPrune(names)
        assertEquals(listOf("ScanPro backup 2026-12-08", "ScanPro backup 2026-12-01", "ScanPro backup 2026-11-30"), pruned)
        assertTrue("My holiday photos" !in pruned && "ScanPro backup notes" !in pruned)
        assertTrue(ScheduledBackupFolders.toPrune(names.take(2)).isEmpty())
    }

    @Test fun prunesOnlyAfterACompleteRun() {
        val o = com.example.scanpro.data.BackupOutcome(written = 3, skipped = 0)
        assertTrue(ScheduledBackupFolders.shouldPrune(o))
        assertFalse(ScheduledBackupFolders.shouldPrune(o.copy(written = 2, skipped = 1)))
        assertFalse(ScheduledBackupFolders.shouldPrune(o.copy(written = 0, skipped = 2)))
        assertFalse(ScheduledBackupFolders.shouldPrune(o.copy(written = 0, skipped = 0)))
        // Files made with the tools alone are a complete backup too.
        assertTrue(ScheduledBackupFolders.shouldPrune(o.copy(written = 0, toolResults = 2)))
        assertFalse(ScheduledBackupFolders.shouldPrune(o.copy(written = 0, skipped = 1, toolResults = 2)))
    }

    @Test fun aRunOfToolResultsAloneKeepsTheLastBackupWithDocuments() {
        val day = 24L * 60 * 60 * 1000
        val documentsRun = 1_700_000_000_000L
        val store = ScheduledBackupStore(ApplicationProvider.getApplicationContext<Application>(), FakeBox())
        val documents = com.example.scanpro.data.BackupOutcome(written = 3, skipped = 0)
        val toolsOnly = com.example.scanpro.data.BackupOutcome(written = 0, skipped = 0, toolResults = 2)
        // Nothing with documents was ever backed up: nothing to protect.
        assertEquals(null, ScheduledBackupFolders.toProtect(toolsOnly, store.state()))
        store.record(ScheduledBackupStatus.OK, documentsRun)
        for (n in 1..4) {
            assertEquals(ScheduledBackupFolders.nameFor(documentsRun), ScheduledBackupFolders.toProtect(toolsOnly, store.state()))
            store.record(ScheduledBackupStatus.OK, documentsRun + n * day, withDocuments = false)
        }
        assertEquals(documentsRun + 4 * day, store.state().lastRunAt)
        // A partial run keeps it as well; a complete run with documents takes its place.
        assertEquals(ScheduledBackupFolders.nameFor(documentsRun), ScheduledBackupFolders.toProtect(documents.copy(skipped = 1), store.state()))
        assertEquals(null, ScheduledBackupFolders.toProtect(documents, store.state()))
    }

    @Test fun partialRunsStillPruneButKeepTheLastCompleteFolder() {
        // One document never reads: daily partial runs after the complete run of 2026-12-01 (BUG-data-1 review fix).
        val names = listOf("ScanPro backup 2026-12-01", "ScanPro backup 2026-12-01 (1)") +
            (2..9).map { "ScanPro backup 2026-12-0$it" }
        val pruned = ScheduledBackupFolders.toPrune(names, protect = "ScanPro backup 2026-12-01")
        assertEquals((2..6).map { "ScanPro backup 2026-12-0$it" }.reversed(), pruned)
        val kept = names - pruned.toSet()
        assertEquals(5, kept.size) // the newest KEEP plus the last complete run (and its same-day copy)
        assertTrue("ScanPro backup 2026-12-01" in kept && "ScanPro backup 2026-12-01 (1)" in kept)
    }

    @Test fun folderNameIsDated() {
        assertTrue(Regex("""ScanAnyTime backup \d{4}-\d{2}-\d{2}""").matches(ScheduledBackupFolders.nameFor(0L)))
    }

    @Test fun passwordIsStoredSealedAndLostGracefully() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val box = FakeBox()
        val store = ScheduledBackupStore(ctx, box)
        assertFalse(store.state().enabled)
        store.enable(Uri.parse("content://tree/x"), "correct horse")
        val raw = ctx.getSharedPreferences("scheduled_backup", 0).all.values.joinToString()
        assertFalse("plain password must not be stored", raw.contains("correct horse"))
        assertEquals("correct horse", store.password())
        assertTrue(store.state().enabled)
        assertEquals(ScheduledBackupState.DEFAULT_DAYS, store.state().everyDays)
        box.broken = true
        assertNull(store.password())
        store.record(ScheduledBackupStatus.OK, 1234L)
        assertEquals(1234L, store.state().lastRunAt)
        store.disable()
        assertFalse(store.state().enabled)
        assertNull(store.password())
    }

    @Test fun aStoppedRunIsRememberedForADayAndForgottenAfter() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = ScheduledBackupStore(ctx, FakeBox())
        val folder = Uri.parse("content://tree/x/document/run")
        val first = store.run(now = 1_000L)
        assertNull(first.folder)
        first.started(folder)
        first.finished("a")
        first.finished("b")
        // The file being written at a stop is remembered until its document is finished.
        val half = Uri.parse("content://tree/x/document/run/c.scanpro")
        first.writing(half)
        assertEquals(half, store.run(now = 2_000L).writing)
        first.finished("c")
        assertNull(store.run(now = 2_000L).writing)
        // The same run an hour later: its folder, its documents and its start time.
        val later = store.run(now = 1_000L + 60 * 60 * 1000L)
        assertEquals(folder, later.folder)
        assertEquals(setOf("a", "b", "c"), later.done)
        assertEquals(1_000L, later.startedAt)
        // Paused reads as paused while the run can go on, and as not finished once it no longer can.
        store.record(ScheduledBackupStatus.PAUSED)
        assertEquals(ScheduledBackupStatus.PAUSED, store.state(now = 1_000L + 60 * 60 * 1000L).status)
        assertEquals(ScheduledBackupStatus.FAILED, store.state(now = 1_000L + 25 * 60 * 60 * 1000L).status)
        // More than a day later it is a new run.
        val next = store.run(now = 1_000L + 25 * 60 * 60 * 1000L)
        assertNull(next.folder)
        assertTrue(next.done.isEmpty())
        // Choosing the folder again also forgets a run in progress.
        next.started(folder)
        store.enable(Uri.parse("content://tree/y"), "correct horse")
        assertNull(store.run(now = 2_000L).folder)
    }

    @Test fun theFolderOfTheRunJustFinishedIsNeverPruned() {
        // Review 2026-12-19 #4: with the clock set back, today's folder sorts as the oldest.
        val names = listOf("ScanAnyTime backup 2026-12-10", "ScanAnyTime backup 2026-12-11", "ScanAnyTime backup 2026-12-12", "ScanAnyTime backup 2020-01-01")
        assertEquals(listOf("ScanAnyTime backup 2020-01-01"), ScheduledBackupFolders.toPrune(names))
        assertTrue(ScheduledBackupFolders.toPrune(names, current = "ScanAnyTime backup 2020-01-01").isEmpty())
    }

    @Test fun appStartPutsBackTheJobOfABackupThatIsOn() {
        // After a phone-to-phone transfer the settings are there and WorkManager's queue is not.
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val calls = mutableListOf<Pair<Int, ExistingPeriodicWorkPolicy>>()
        fun ensure() = ScheduledBackupScheduler.ensure(ctx) { days, policy -> calls += days to policy }
        ensure()
        assertTrue("never turned on", calls.isEmpty())
        val store = ScheduledBackupStore(ctx, FakeBox())
        store.enable(Uri.parse("content://tree/x"), "correct horse", everyDays = 30)
        ensure()
        assertEquals(listOf(30 to ExistingPeriodicWorkPolicy.KEEP), calls)
        store.disable()
        ensure()
        assertEquals("turned off again", 1, calls.size)
    }

    @Test fun theAppChecksTheBackupJobWhenItStarts() {
        val source = listOf("src/main/java", "app/src/main/java").map { java.io.File(it, "com/example/scanpro/ScanProApplication.kt") }
            .first { it.isFile }.readText()
        assertTrue(source.contains("ScheduledBackupScheduler.ensure(this)"))
    }
}
