package com.example.scanpro.work

import androidx.work.BackoffPolicy
import androidx.work.workDataOf
import com.example.scanpro.R
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Saving a scan (after-scan audit, 2026-12-16): a failing save no longer waits silently for a minute and a half before
 * it says anything, a full phone is reported at once, and a scan of several pages says which page it is on.
 */
class ImportScanRetryTest {
    @Test fun aPassingFailureIsTriedTwiceMoreThenReported() {
        val busy = IOException("EBUSY (Device or resource busy)")
        assertTrue(ImportScanWorker.retriesAutomatically(busy, attempt = 0))
        assertTrue(ImportScanWorker.retriesAutomatically(busy, attempt = 1))
        assertFalse(ImportScanWorker.retriesAutomatically(busy, attempt = 2))
        // Out of memory can pass (another app closes): it keeps its retries.
        assertTrue(ImportScanWorker.retriesAutomatically(OutOfMemoryError("Failed to allocate"), attempt = 0))
    }

    @Test fun aFullPhoneIsReportedAtOnce() {
        val full = IOException("write failed: ENOSPC (No space left on device)")
        assertFalse(ImportScanWorker.retriesAutomatically(full, attempt = 0))
        assertFalse(ImportScanWorker.retriesAutomatically(RuntimeException("copy failed", full), attempt = 0))
    }

    @Test fun aFullDatabaseIsReportedAtOnceToo() {
        val full = RuntimeException("database or disk is full (code 13 SQLITE_FULL)")
        assertFalse(ImportScanWorker.retriesAutomatically(full, attempt = 0))
        assertFalse(ImportScanWorker.retriesAutomatically(android.database.sqlite.SQLiteFullException(), attempt = 0))
    }

    @Test fun theRetryWaitIsShortAndEven() {
        val request = ImportScanWorker.workRequest(workDataOf(ImportScanWorker.KEY_MODE to "DOCUMENT"), "s1")
        assertEquals(BackoffPolicy.LINEAR, request.workSpec.backoffPolicy)
        assertEquals(10_000L, request.workSpec.backoffDelayDuration)
        assertTrue(request.tags.containsAll(listOf(ImportScanWorker.TAG, ImportScanWorker.SESSION_TAG_PREFIX + "s1")))
        assertEquals("the finished run says which scan it saved", "s1", ImportScanWorker.sessionOf(request.tags))
    }

    @Test fun aScanOfSeveralPagesSaysWhichPageItIsOn() {
        val text = { id: Int, page: Int, of: Int -> "$id:$page/$of" }
        assertEquals("${R.string.msg_saving_scan_page}:3/12", ImportScanWorker.savingPageLabel(3, 12, text))
        assertEquals("${R.string.msg_saving_scan_page}:12/12", ImportScanWorker.savingPageLabel(12, 12, text))
        // One page keeps the opening line; a count that makes no sense says nothing.
        assertNull(ImportScanWorker.savingPageLabel(1, 1, text))
        assertNull(ImportScanWorker.savingPageLabel(0, 5, text))
        assertNull(ImportScanWorker.savingPageLabel(6, 5, text))
    }
}
