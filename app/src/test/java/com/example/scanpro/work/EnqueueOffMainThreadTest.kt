package com.example.scanpro.work

import android.app.Application
import android.net.Uri
import android.os.Looper
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.SESSION_ROOT
import com.example.scanpro.scanner.ScanSessionClaims
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Problem 16: handing a scan to the saving work writes its two small files, and schedules it, off the main thread. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EnqueueOffMainThreadTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `the marker and request are written on another thread, before the work is scheduled`() {
        val session = File(File(temp.root, SESSION_ROOT), "s1").apply { mkdirs() }
        val photo = File(session, "raw_0.jpg").apply { writeText("photo") }
        val input = ImportScanWorker.inputFor(listOf(Uri.fromFile(photo)), ScanMode.DOCUMENT, listOf(CropQuad.DEFAULT), listOf(PageFilter.BW))
        val executor = Executors.newSingleThreadExecutor()
        val scheduled = CountDownLatch(1)
        var scheduledOn: Thread? = null
        var filesExistWhenScheduled = false
        var heldWhenScheduled = false
        // Robolectric's test thread is the main thread.
        assertEquals(Looper.getMainLooper().thread, Thread.currentThread())
        ImportScanWorker.enqueue(input, executor) { key, _ ->
            scheduledOn = Thread.currentThread()
            filesExistWhenScheduled = File(session, SESSION_PENDING_IMPORT).exists() && File(session, SESSION_IMPORT_REQUEST).isFile
            heldWhenScheduled = ScanSessionClaims.isHeld(key)
            scheduled.countDown()
        }
        // Held from the moment of the call, so "Unsaved scans" cannot list the scan as not finished meanwhile.
        assertTrue(ScanSessionClaims.isHeld("s1") || scheduled.count == 0L)
        assertTrue(scheduled.await(10, TimeUnit.SECONDS))
        executor.shutdown()
        assertNotEquals("not the main thread", Looper.getMainLooper().thread, scheduledOn)
        assertTrue("files exist before the work is scheduled", filesExistWhenScheduled)
        assertTrue(heldWhenScheduled)
        // Let go once the marker is written.
        val deadline = System.currentTimeMillis() + 5_000
        while (ScanSessionClaims.isHeld("s1") && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(!ScanSessionClaims.isHeld("s1"))
    }
}
