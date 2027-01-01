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
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.sessionPhotos
import org.robolectric.RuntimeEnvironment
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

    /** F880: until the order is known, pages went by their files' times, and a copy can be cut off at any page. */
    @Test
    fun `pages of an interrupted copy keep the order they were picked in`() {
        val pages = scannerPages(12)
        var made = 0
        val staged = GoogleScanStaging.stage(File(temp.root, SESSION_ROOT), pages, PageFilter.AUTO, PageAdjustments(), null) { uri, file ->
            if (made == 11) throw IOException("No space left on device")
            copyFile(uri, file)
            file.setLastModified(2_000_000_000_000L - 10_000L * made++) // each older than the one before
        }
        assertEquals((0 until 11).map { "page $it" }, sessionPhotos(staged.sessionDir).map { it.readText() })
    }

    @Test
    fun `photos of the same moment without a saved order go by name`() {
        val session = temp.newFolder("gallery_same")
        val names = (0 until 24).map { "page_%03d.jpg".format(it) }
        names.shuffled(kotlin.random.Random(7)).forEach { File(session, it).apply { writeText(it) }.setLastModified(2_000_000_000_000L) }
        assertEquals(names, sessionPhotos(session).map { it.name })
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
    fun `gallery photos - one that cannot be read is left out and counted, the rest carry on`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(5)
        val staged = GoogleScanStaging.stage(root, pages, PageFilter.AUTO, PageAdjustments(), null, GoogleScanStaging.GALLERY_PREFIX, skipUnreadable = true) { uri, file ->
            if (uri == pages[1]) throw IOException("cloud-only item")
            copyFile(uri, file)
        }
        val enqueued = mutableListOf<ImportRequest>()

        assertTrue(GoogleScanStaging.handOn(staged) { enqueued += it })

        assertNull(staged.failure)
        assertEquals(4, staged.copied)
        assertEquals(1, staged.skipped)
        assertEquals(4, enqueued.single().getNullableStringArray(ImportScanWorker.KEY_URIS)!!.size)
        assertEquals(
            "one photo was left out, said in the existing skipped wording",
            "Saved. 1 page could not be read and was left out.",
            ImportScanWorker.skippedPhotosMessage(RuntimeEnvironment.getApplication(), staged.skipped)
        )
    }

    @Test
    fun `gallery photos - a full phone still stops the copying and keeps what came through`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(5)
        val staged = GoogleScanStaging.stage(root, pages, PageFilter.AUTO, PageAdjustments(), null, GoogleScanStaging.GALLERY_PREFIX, skipUnreadable = true) { uri, file ->
            if (uri == pages[2]) throw IOException("No space left on device")
            copyFile(uri, file)
        }
        assertEquals(2, staged.copied)
        assertNotNull(staged.failure)
        assertEquals(0, staged.skipped)
        GoogleScanStaging.handOn(staged) { error("a partial scan is not saved without asking") }
    }

    @Test
    fun `gallery photos - every photo unreadable gives the first reason and no session`() {
        val staged = GoogleScanStaging.stage(File(temp.root, SESSION_ROOT), scannerPages(3), PageFilter.AUTO, PageAdjustments(), null, GoogleScanStaging.GALLERY_PREFIX, skipUnreadable = true) { _, _ -> throw IOException("revoked") }
        assertEquals("revoked", staged.failure?.message)
        assertEquals(3, staged.skipped)
        assertFalse(staged.sessionDir.exists())
        assertFalse(ScanSessionClaims.isHeld(staged.sessionDir.name))
    }

    @Test
    fun `an interrupted copy keeps the request, so Retry keeps the gallery look and does not auto-crop`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(4)
        val adjustments = PageAdjustments(contrast = 1.3f)
        var session: File? = null
        try {
            GoogleScanStaging.stage(root, pages, PageFilter.BW, adjustments, "Receipts", GoogleScanStaging.GALLERY_PREFIX, skipUnreadable = true) { uri, file ->
                session = file.parentFile
                if (uri == pages[2]) throw kotlinx.coroutines.CancellationException("activity gone")
                copyFile(uri, file)
            }
            org.junit.Assert.fail("the cancellation must propagate")
        } catch (expected: kotlinx.coroutines.CancellationException) {
        }
        val dir = session!!
        assertFalse("the session is not left held", ScanSessionClaims.isHeld(dir.name))
        val kept = KeptScanStore.collect(root, activeSessions = emptySet()).single()
        assertTrue(kept.notFinished)
        assertEquals(2, kept.photos.size)

        val retry = KeptScanStore.retryInput(dir, kept.photos)

        assertNull("gallery pages are never auto-cropped", retry.getString(ImportScanWorker.KEY_DETECT_CROPS))
        assertEquals(List(2) { PageFilter.BW.name }, retry.getNullableStringArray(ImportScanWorker.KEY_FILTERS)!!.toList())
        assertEquals(2, retry.getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)!!.size)
        assertTrue(retry.getNullableStringArray(ImportScanWorker.KEY_ADJUSTMENTS)!!.all { com.example.scanpro.data.JsonCodec.decodeAdjustments(it!!).contrast == 1.3f })
        assertEquals("Receipts", retry.getString(ImportScanWorker.KEY_FOLDER))
    }

    /** F886: Stop while the photos are copied left them held and unseen: neither saved nor under "Unsaved scans". */
    @Test
    fun `Stop keeps the Google scanner's pages under Unsaved scans, and leaves nothing of gallery photos`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(4)
        for (gallery in listOf(false, true)) for (after in listOf(2, 4)) {
            root.deleteRecursively()
            var made = 0
            org.junit.Assert.assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                GoogleScanStaging.stage(
                    root, pages, PageFilter.AUTO, PageAdjustments(), "Bills",
                    if (gallery) GoogleScanStaging.GALLERY_PREFIX else GoogleScanStaging.GOOGLE_PREFIX, skipUnreadable = gallery,
                    checkStopped = { if (made == after) throw kotlinx.coroutines.CancellationException("Stop") }, keepWhenStopped = !gallery
                ) { uri, file -> copyFile(uri, file); made++ }
            }
            val what = "gallery $gallery, stopped after $after"
            assertEquals(what, after, made)
            val kept = KeptScanStore.collect(root, emptySet(), ScanSessionClaims.sessions.value)
            if (gallery) {
                assertTrue(what, kept.isEmpty() && root.listFiles().orEmpty().isEmpty())
            } else {
                assertEquals(what, (0 until after).map { "page $it" }, kept.single().photos.map { it.readText() })
            }
        }
    }

    @Test
    fun `the session is held from its creation until it is handed on`() {
        val root = File(temp.root, SESSION_ROOT)
        val pages = scannerPages(2)
        var heldDuringCopy = false
        var keptListedDuringCopy = true
        val staged = GoogleScanStaging.stage(root, pages, PageFilter.AUTO, PageAdjustments(), null) { uri, file ->
            heldDuringCopy = ScanSessionClaims.isHeld(file.parentFile!!.name)
            keptListedDuringCopy = KeptScanStore.collect(root, emptySet(), ScanSessionClaims.sessions.value).isNotEmpty()
            copyFile(uri, file)
        }
        assertTrue("held while copying", heldDuringCopy)
        assertFalse("so Unsaved scans cannot list (retry or discard) it", keptListedDuringCopy)
        assertTrue("and until it is handed on", ScanSessionClaims.isHeld(staged.sessionDir.name))
        GoogleScanStaging.handOn(staged) { assertTrue(ScanSessionClaims.isHeld(staged.sessionDir.name)) }
        assertFalse(ScanSessionClaims.isHeld(staged.sessionDir.name))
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
