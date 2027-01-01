package com.example.scanpro.data

import android.net.Uri
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.DeviceMemory
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** F1040: a scan's pages are drawn two at a time when the phone has room, and nothing else about the saved scan changes. */
class TwoPagesAtOnceTest : RepositoryTestBase() {
    private fun photos(vararg names: String): List<Uri> = names.map { Uri.fromFile(File(context.cacheDir, it).apply { writeText("raw $it") }) }
    private val root get() = File(context.filesDir, "documents")
    private val drawing = AtomicInteger()
    private val most = AtomicInteger()
    /** What drawing a page fails with, if anything. */
    private var answer: (Render) -> Throwable? = { null }

    private suspend fun save(photos: List<Uri>, deferText: Boolean = true, onPage: (Int) -> Unit = {}, skipped: (Int) -> Unit = {}): ScanDocument {
        repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF") }
        renderFailure = { render ->
            most.accumulateAndGet(drawing.incrementAndGet(), ::maxOf)
            try { Thread.sleep(if (render.source.readText().contains("slow")) 120 else 30); answer(render) } finally { drawing.decrementAndGet() }
        }
        return repository.importImages(photos, PdfQuality.BALANCED, autoTitle = false, deferText = deferText, onPage = { page, _ -> onPage(page) }, onPagesSkipped = skipped)
    }

    private fun ScanDocument.photosInOrder() = pages.sortedBy { it.position }.map { File(it.sourcePath).readText().removePrefix("raw ") }

    @Test fun pagesKeepTheirOrderWhenTheFirstIsSlowest() = runBlocking {
        repository.twoPagesAtOnce = { true }
        val seen = ArrayList<Int>()
        val doc = save(photos("slow.jpg", "b.jpg", "c.jpg", "d.jpg", "e.jpg"), onPage = { seen += it })
        assertEquals(listOf("slow.jpg", "b.jpg", "c.jpg", "d.jpg", "e.jpg"), doc.photosInOrder())
        assertEquals(listOf(0, 1, 2, 3, 4), doc.pages.map { it.position })
        assertEquals("the progress only ever goes forward", listOf(1, 2, 3, 4, 5, 6), seen)
        assertEquals(2, most.get())
    }

    @Test fun oneAtATimeWithoutRoomOrWhenTheTextIsReadWithThePage() = runBlocking {
        repository.twoPagesAtOnce = { false }
        save(photos("a.jpg", "b.jpg", "c.jpg"))
        assertEquals(1, most.get())
        repository.twoPagesAtOnce = { true }
        save(photos("a.jpg", "b.jpg", "c.jpg"), deferText = false)
        assertEquals(1, most.get())
    }

    @Test fun anUnreadablePhotoLeavesNoGapAndAFullPhoneStillFailsTheWholeScan() = runBlocking {
        repository.twoPagesAtOnce = { true }
        answer = { if (it.source.readText() == "raw bad.jpg") UserFacingException(R.string.err_could_not_decode_image, "bad.jpg") else null }
        var skipped = 0
        val doc = save(photos("slow.jpg", "bad.jpg", "c.jpg"), skipped = { skipped = it })
        assertEquals(1, skipped)
        assertEquals(listOf("slow.jpg", "c.jpg"), doc.photosInOrder())
        assertEquals(listOf(0, 1), doc.pages.map { it.position })

        answer = { if (it.source.readText() == "raw b.jpg") UserFacingException(R.string.err_no_space) else null }
        val before = root.listFiles().orEmpty().size
        try {
            save(photos("slow.jpg", "b.jpg", "c.jpg", "d.jpg"))
            fail("a full phone fails the scan")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_no_space, expected.messageRes)
        }
        assertEquals("nothing half-made is left", before, root.listFiles().orEmpty().size)
        assertEquals("no page is still being drawn", 0, drawing.get())
    }

    @Test fun roomIsAskedOfTheMemoryFreeNow() {
        val gb = 1_000_000_000L
        fun room(free: Long, short: Boolean = false, low: Boolean = false, sdk: Int = 34, cores: Int = 8, needed: Long = DeviceMemory.TWO_PAGES_BYTES) =
            DeviceMemory.roomForTwoPages(needed, free, gb / 5, short, low, sdk, cores)
        assertTrue(room(2 * gb))
        assertFalse(room(gb))
        assertFalse("HD photos need more", room(2 * gb, needed = DeviceMemory.TWO_HD_PAGES_BYTES))
        assertTrue(room(4 * gb, needed = DeviceMemory.TWO_HD_PAGES_BYTES))
        assertFalse(room(8 * gb, short = true))
        assertFalse(room(8 * gb, low = true))
        assertFalse("Android 7 keeps pictures in the app's small heap", room(8 * gb, sdk = 25))
        assertFalse(room(8 * gb, cores = 2))
    }

    @Test fun aPageThatRanOutOfMemoryBesideAnotherIsDrawnAgainAtFullSize() {
        val begun = CountDownLatch(1); val ranOut = CountDownLatch(1)
        val other = thread { ImageProcessor.withRoom({ begun.countDown(); ranOut.await(5, TimeUnit.SECONDS); Thread.sleep(50) }, {}) }
        assertTrue(begun.await(5, TimeUnit.SECONDS))
        val done = ArrayList<String>()
        ImageProcessor.withRoom({
            if (other.isAlive && ranOut.count == 1L) { done += "ran out"; ranOut.countDown(); throw OutOfMemoryError("test") }
            done += if (other.isAlive && drawingStill(other)) "full beside" else "full alone"
        }, { done += "half" })
        other.join()
        assertEquals(listOf("ran out", "full alone"), done)
    }

    /** The other page's drawing is over once its lock is free; give its thread a moment to end. */
    private fun drawingStill(other: Thread): Boolean { other.join(1_000); return other.isAlive }

    @Test fun aPageTooLargeOnItsOwnIsHalvedAtOnceAndOtherFailuresAreNotRetried() {
        val done = ArrayList<String>()
        ImageProcessor.withRoom({ done += "full"; throw OutOfMemoryError("test") }, { done += "half" })
        assertEquals(listOf("full", "half"), done)
        try {
            ImageProcessor.withRoom({ throw IllegalStateException("x") }, { done += "never" })
            fail("must fail")
        } catch (_: IllegalStateException) { }
        assertEquals(2, done.size)
    }
}
