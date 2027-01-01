package com.example.scanpro.data

import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Fixes from the whole-app debate (2026-12-17): S2 (#17), B10 (#21), S5 (#23), S11 (#27), S15 (#32). */
@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
class DebateRobustnessTest : RepositoryTestBase() {
    private fun photos(vararg names: String): List<Uri> = names.map { Uri.fromFile(File(context.cacheDir, it).apply { writeText("raw $it") }) }
    private val root get() = File(context.filesDir, "documents")

    @Before fun importStandIn() { repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF") } }

    // ---- #17: one unreadable photo

    @Test fun anUnreadablePhotoIsLeftOutAndTheRestAreSavedWithNoGapInOrder() = runBlocking {
        renderFailure = { render -> if (render.source.readText() == "raw bad.jpg") UserFacingException(R.string.err_could_not_decode_image, "bad.jpg") else null }
        var skipped = 0
        val doc = repository.importImages(
            photos("a.jpg", "bad.jpg", "c.jpg"), PdfQuality.BALANCED, autoTitle = false, onPagesSkipped = { skipped = it },
        )
        assertEquals(1, skipped)
        assertEquals(2, doc.pages.size)
        assertEquals(listOf(0, 1), doc.pages.sortedBy { it.position }.map { it.position })
        assertEquals(2, load(doc.id)!!.pages.size)
        assertTrue(doc.pages.all { File(it.imagePath).isFile })
    }

    @Test fun aScanWithEveryPhotoUnreadableStillFailsAndLeavesNothing() = runBlocking {
        renderFailure = { UserFacingException(R.string.err_could_not_decode_image, "x.jpg") }
        var skipped = 0
        try {
            repository.importImages(photos("a.jpg", "b.jpg"), PdfQuality.BALANCED, autoTitle = false, onPagesSkipped = { skipped = it })
            fail("nothing could be read, so the save must fail")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_could_not_decode_image, expected.messageRes)
        }
        assertEquals("nothing is reported as saved", 0, skipped)
        assertTrue(root.listFiles().orEmpty().none { it.isDirectory })
    }

    @Test fun aFullPhoneIsNotMistakenForAnUnreadablePhoto() = runBlocking {
        renderFailure = { UserFacingException(R.string.err_no_space) }
        try {
            repository.importImages(photos("a.jpg", "b.jpg"), PdfQuality.BALANCED, autoTitle = false)
            fail("a full phone fails the whole scan")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_no_space, expected.messageRes)
        }
    }

    @Test fun runningOutOfMemoryOnOnePageFailsTheScanInsteadOfDroppingThePage() = runBlocking {
        // Review batch 3, M1: out of memory may pass on the automatic retry, so the page must not be left out.
        renderFailure = { render -> if (render.source.readText() == "raw b.jpg") OutOfMemoryError("test") else null }
        var skipped = 0
        try {
            repository.importImages(photos("a.jpg", "b.jpg", "c.jpg"), PdfQuality.BALANCED, autoTitle = false, onPagesSkipped = { skipped = it })
            fail("a passing failure fails the scan, so it is retried with every page")
        } catch (expected: OutOfMemoryError) {
            // expected
        }
        assertEquals(0, skipped)
        assertTrue(root.listFiles().orEmpty().none { it.isDirectory })
    }

    @Test fun aReadErrorIsNotMistakenForAnUnreadablePhoto() = runBlocking {
        renderFailure = { render -> if (render.source.readText() == "raw b.jpg") java.io.IOException("flaky storage") else null }
        try {
            repository.importImages(photos("a.jpg", "b.jpg"), PdfQuality.BALANCED, autoTitle = false)
            fail("a read error fails the scan")
        } catch (expected: java.io.IOException) {
            // expected
        }
    }

    // ---- #21: a rename made while the text is committed

    @Test fun aRenameMadeWhileTheTextIsBeingSavedIsNotWrittenOver() = runBlocking {
        ocr.text = "some text"
        val doc = repository.importImages(photos("a.jpg"), PdfQuality.BALANCED, autoTitle = true, title = "Original name", deferText = true)
        val renaming = arrayOfNulls<kotlinx.coroutines.Deferred<Boolean>>(1)
        val fired = AtomicBoolean(false)
        // At the point between the commit's read and its write, a rename is started and given time to run.
        repository.onBeforeSave = {
            if (fired.compareAndSet(false, true)) {
                renaming[0] = GlobalScope.async(Dispatchers.IO) { repository.rename(doc.id, "Renamed meanwhile") }
                Thread.sleep(400)
            }
        }
        try {
            repository.finishScanText(doc.id)
        } finally {
            repository.onBeforeSave = null
        }
        renaming[0]!!.await()
        val after = load(doc.id)!!
        assertEquals("Renamed meanwhile", after.title)
        assertTrue("the text was saved too", after.pages.all { it.ocrText == "some text" })
    }

    /** F970: the same with a star set from the library. */
    @Test fun aStarSetWhileTheTextIsBeingSavedStays() = runBlocking {
        ocr.text = "some text"
        val doc = repository.importImages(photos("a.jpg"), PdfQuality.BALANCED, autoTitle = true, title = "Original name", deferText = true)
        var starring: kotlinx.coroutines.Deferred<Any?>? = null
        val fired = AtomicBoolean(false)
        repository.onBeforeSave = {
            if (fired.compareAndSet(false, true)) {
                starring = GlobalScope.async(Dispatchers.IO) { repository.setFavorite(doc.id, true) }
                Thread.sleep(400)
            }
        }
        try {
            repository.finishScanText(doc.id)
        } finally {
            repository.onBeforeSave = null
        }
        starring!!.await()
        assertTrue(load(doc.id)!!.isFavorite)
    }

    // ---- #23: a permanently deleted scan must not come back

    @Test fun aFolderMarkedDeletedWithNoRecordIsFinishedOffNotRecovered() = runBlocking {
        val doc = newDocument(2)
        val folder = File(doc.pdfPath).parentFile!!
        // What a kill between "mark" and "delete the files" leaves: the record gone, the folder and its marker still there.
        DeletingMarker.start(folder)
        runBlocking(Dispatchers.IO) { db.deleteDocument(doc.id) }
        assertEquals(0, repository.recoverOrphanedDocuments())
        assertFalse(folder.exists())
        assertEquals(null, load(doc.id))
    }

    @Test fun anOrphanWithoutTheMarkerIsStillRecovered() = runBlocking {
        val doc = newDocument(1)
        // A picture named the way the app names rendered pages, which is what recovery looks for.
        File(File(doc.pdfPath).parentFile, "rendered/page_000_${doc.pages.single().id}.jpg").writeText("page")
        runBlocking(Dispatchers.IO) { db.deleteDocument(doc.id) }
        assertEquals(1, repository.recoverOrphanedDocuments())
    }

    @Test fun deletingForEverLeavesNoFolderAndNothingToRecover() = runBlocking {
        val doc = newDocument(2)
        val folder = File(doc.pdfPath).parentFile!!
        repository.moveToTrash(doc.id)
        repository.deleteForever(doc.id)
        assertFalse(folder.exists())
        assertEquals(0, repository.recoverOrphanedDocuments())
    }

    // ---- #27: restoring needs room

    @Test fun aRestoreThatCannotFitIsRefusedBeforeAnythingIsCopied() = runBlocking {
        val doc = newDocument(1)
        val backup = Uri.fromFile(repository.exportEncryptedBackup(doc.id, "correct horse").first)
        val foldersBefore = root.list().orEmpty().toSet()
        StorageSpace.availableBytes = { 1024L }
        try {
            restoreDocumentBackup(backup, "correct horse")
            fail("a nearly full phone must refuse the restore")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_no_space, expected.messageRes)
        }
        assertEquals(foldersBefore, root.list().orEmpty().toSet())
        assertTrue("no copy of the package is left in the cache", context.cacheDir.list().orEmpty().none { it.startsWith("import_") })
    }

    // ---- #32: the stale marker comes before the picture is replaced

    @Test fun theStaleMarkerExistsBeforeAnEditedPageImageIsReplaced() = runBlocking {
        val doc = newDocument(1)
        val marker = File(doc.pdfPath + ".stale")
        assertFalse(marker.exists())
        var markerAtRender: Boolean? = null
        renderFailure = { markerAtRender = marker.exists(); null }
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.BW)
        assertEquals("the marker was written before the picture was drawn", true, markerAtRender)
    }
}
