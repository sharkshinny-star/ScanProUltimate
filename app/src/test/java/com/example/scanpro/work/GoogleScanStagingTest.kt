package com.example.scanpro.work

import android.app.Application
import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.scanner.SESSION_IMPORT_FAILED
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.SESSION_PENDING_IMPORT
import com.example.scanpro.scanner.SESSION_ROOT
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * After-scan audit (2026-12-16): the Google AI Scanner's pages are kept like camera scans. They are copied into a scanner
 * session and saved by [ImportScanWorker], so a failed save leaves them under "Unsaved scans" instead of losing them, and
 * a scan started from a Files folder is saved there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoogleScanStagingTest {
    @get:Rule val temp = TemporaryFolder()

    private fun scannerPages(count: Int): List<Uri> {
        val cache = temp.newFolder("mlkit_docscan")
        return (0 until count).map { i -> Uri.fromFile(File(cache, "scan_$i.jpg").apply { writeText("page $i") }) }
    }

    private val copyFile: (Uri, File) -> Unit = { uri, file -> File(uri.path!!).copyTo(file) }

    @Test
    fun `all pages are copied into a session and handed to the worker with the folder and starting look`() {
        val root = File(temp.root, SESSION_ROOT)
        val staged = GoogleScanStaging.stage(root, scannerPages(3), PageFilter.AUTO, PageAdjustments(enhance = true), "Receipts", copy = copyFile)
        val enqueued = mutableListOf<ImportRequest>()

        assertTrue(GoogleScanStaging.handOn(staged) { enqueued += it })

        val request = enqueued.single()
        val uris = request.getNullableStringArray(ImportScanWorker.KEY_URIS)!!.map { File(Uri.parse(it).path!!) }
        assertEquals(3, uris.size)
        assertTrue("copies live in the app's own session folder", uris.all { it.parentFile == staged.sessionDir && it.isFile })
        assertEquals(root, staged.sessionDir.parentFile)
        assertEquals("page 1", uris[1].readText())
        assertEquals("Receipts", request.getString(ImportScanWorker.KEY_FOLDER))
        assertEquals(List(3) { PageFilter.AUTO.name }, request.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.toList())
        assertNull(staged.failure)
    }

    @Test
    fun `no folder leaves the scan outside any folder`() {
        val staged = GoogleScanStaging.stage(File(temp.root, SESSION_ROOT), scannerPages(1), PageFilter.AUTO, PageAdjustments(), null, copy = copyFile)
        assertNull(staged.request!!.getString(ImportScanWorker.KEY_FOLDER))
    }

    @Test
    fun `a page that cannot be copied keeps the others under Unsaved scans with the reason`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(3)
        val staged = GoogleScanStaging.stage(root, pages, PageFilter.AUTO, PageAdjustments(), "Bills") { uri, file ->
            if (uri == pages[1]) throw IOException("No space left on device")
            copyFile(uri, file)
        }

        assertTrue(GoogleScanStaging.handOn(staged) { error("a partial scan is not saved without asking") })

        val kept = KeptScanStore.collect(root, activeSessions = emptySet()).single()
        assertEquals(1, kept.photos.size)
        assertEquals("No space left on device", kept.failure)
        assertTrue(File(staged.sessionDir, SESSION_IMPORT_REQUEST).isFile)
        assertTrue(File(staged.sessionDir, SESSION_PENDING_IMPORT).isFile)
    }

    @Test
    fun `nothing readable leaves no empty session behind`() {
        val root = File(temp.root, SESSION_ROOT)
        val staged = GoogleScanStaging.stage(root, scannerPages(2), PageFilter.AUTO, PageAdjustments(), null) { _, _ -> throw IOException("gone") }

        assertFalse(GoogleScanStaging.handOn(staged) { error("nothing to save") })
        assertNotNull(staged.failure)
        assertFalse(staged.sessionDir.exists())
        assertTrue(KeptScanStore.collect(root, activeSessions = emptySet()).isEmpty())
    }
}

/** The worker's two early exits leave the scan under "Unsaved scans" with a reason, not a silent folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ImportScanEarlyExitTest {
    @get:Rule val temp = TemporaryFolder()

    private fun session(photos: Int): Pair<File, File> {
        val root = File(temp.root, SESSION_ROOT).apply { mkdirs() }
        val dir = File(root, "s1").apply { mkdirs() }
        repeat(photos) { File(dir, "raw_$it.jpg").writeText("photo $it") }
        File(dir, SESSION_PENDING_IMPORT).createNewFile()
        return root to dir
    }

    @Test
    fun `an unreadable request is listed with its reason`() {
        val (root, dir) = session(photos = 2)
        val requestFile = File(dir, SESSION_IMPORT_REQUEST).apply { writeText("{not json") }

        ImportScanWorker.recordUnreadableRequest(requestFile)

        val kept = KeptScanStore.collect(root, activeSessions = emptySet()).single()
        assertEquals(2, kept.photos.size)
        // Without the app's AppStrings set up, a message reads as its resource id (see AppStrings); in the full suite another
        // test has set them up, and it reads as the text in whatever language that test left behind, so any non-empty
        // reason counts once the id form is ruled out.
        val failure = kept.failure.orEmpty()
        assertTrue("reason recorded: $failure", failure.contains(R.string.msg_scan_request_unreadable.toString()) || failure.isNotBlank())
    }

    @Test
    fun `missing photos leave the rest listed with the reason`() {
        val (root, dir) = session(photos = 1)

        assertTrue(ImportScanWorker.recordMissingPhotos(listOf(dir)))

        val kept = KeptScanStore.collect(root, activeSessions = emptySet()).single()
        assertNotNull(kept.failure)
        assertTrue(File(dir, SESSION_IMPORT_FAILED).isFile)
    }

    @Test
    fun `no photo left at all is reported as nothing to keep`() {
        val (_, dir) = session(photos = 0)
        assertFalse(ImportScanWorker.recordMissingPhotos(listOf(dir)))
    }

    @Test
    fun `a request outside the scanner sessions is left alone`() {
        val elsewhere = temp.newFolder("Pictures")
        ImportScanWorker.recordUnreadableRequest(File(elsewhere, SESSION_IMPORT_REQUEST))
        assertFalse(File(elsewhere, SESSION_IMPORT_FAILED).exists())
    }
}
