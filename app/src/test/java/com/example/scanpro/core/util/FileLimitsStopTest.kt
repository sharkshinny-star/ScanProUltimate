package com.example.scanpro.core.util

import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.model.PdfQuality
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Stop ends the copying of an imported PDF, or of a file a tool reads, whether its provider is slow or has stalled, and nothing is left behind. */
class FileLimitsStopTest : RepositoryTestBase() {
    private val uri: Uri = Uri.parse("content://slow.provider/big.pdf")
    private val target get() = File(context.cacheDir, "stop_copy.pdf")

    /** Hands out 64 KB blocks, up to 20 MB, and calls [onRead] with the number of each read. */
    private class SlowStream(private val onRead: (Int) -> Unit) : InputStream() {
        val reads = AtomicInteger()
        override fun read(): Int = 0
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = reads.incrementAndGet()
            onRead(n)
            return if (n > 320) -1 else len
        }
    }

    /** Never answers a read until it is closed; the read then ends as [closedAnswer] says. */
    private class StalledStream(private val closedAnswer: () -> Int) : InputStream() {
        val waiting = CountDownLatch(1)
        val closed = CountDownLatch(1)
        override fun read(): Int {
            waiting.countDown()
            closed.await(20, TimeUnit.SECONDS)
            return closedAnswer()
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int = read()
        override fun close() = closed.countDown()
    }

    @Test fun aCopyStopsAtTheNextReadAndLeavesNoPartialFile() {
        val stop = CancellationSignal()
        val stream = SlowStream { if (it == 3) stop.cancel() }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        assertThrows(OperationCanceledException::class.java) { FileLimits.copy(context, uri, target, Long.MAX_VALUE, stop = stop) }
        assertEquals(3, stream.reads.get())
        assertFalse(target.exists())
    }

    @Test fun aStalledStreamThatEndsWhenClosedIsNotAFinishedCopy() {
        val stop = CancellationSignal()
        val stream = StalledStream { -1 }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        Thread { stream.waiting.await(); stop.cancel() }.start()
        assertThrows(OperationCanceledException::class.java) { FileLimits.copy(context, uri, target, Long.MAX_VALUE, stop = stop) }
        assertFalse(target.exists())
    }

    @Test fun stoppingAnImportInMidCopyLeavesNothingBehind() {
        val third = CountDownLatch(1)
        val stream = SlowStream { if (it == 3) third.countDown(); Thread.sleep(20) }
        importAndStop(stream, third)
        assertTrue("read on after Stop: ${stream.reads.get()}", stream.reads.get() < 160)
    }

    @Test fun stoppingAnImportWhoseProviderStalledEndsItAsStopped() {
        val stream = StalledStream { throw IOException("Stream closed") }
        importAndStop(stream, stream.waiting)
    }

    /** F889: the copy is deep inside an engine that knows nothing of Stop, and on other threads than the work was begun on. */
    @Test fun stoppingTheWorkAroundItEndsACopyInIt() = runBlocking {
        val stream = StalledStream { -1 }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        var ended: Throwable? = null
        val job = launch(Dispatchers.Default) {
            FileLimits.stoppable {
                withContext(Dispatchers.IO) { ended = runCatching { PdfToolsEngine.copyUriToTemp(context, uri, target.name) }.exceptionOrNull() }
            }
        }
        assertTrue("the copy never started", stream.waiting.await(20, TimeUnit.SECONDS))
        job.cancel()
        assertNotNull("Stop did not end the copy", withTimeoutOrNull(5_000) { job.join() })
        assertTrue("was $ended", ended is CancellationException)
        assertFalse(target.exists())
    }

    /** A cloud drive fetches the whole file before it lets go of the open call, which nothing can end. */
    @Test fun stopDoesNotWaitForAProviderThatIsStillOpeningTheFile() = runBlocking {
        val opening = CountDownLatch(1)
        val fetched = CountDownLatch(1)
        val late = StalledStream { -1 }
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { opening.countDown(); fetched.await(20, TimeUnit.SECONDS); late }
        var ended: Throwable? = null
        val job = launch(Dispatchers.Default) {
            FileLimits.stoppable { ended = runCatching { FileLimits.copy(context, uri, target, Long.MAX_VALUE) }.exceptionOrNull() }
        }
        assertTrue("the file was never asked for", opening.await(20, TimeUnit.SECONDS))
        job.cancel()
        assertNotNull("Stop waited for the provider", withTimeoutOrNull(5_000) { job.join() })
        assertTrue("was $ended", ended is CancellationException)
        assertFalse(target.exists())
        fetched.countDown()
        assertTrue("what it opened in the end stays open", late.closed.await(20, TimeUnit.SECONDS))
    }

    /** Inside [FileLimits.stoppable] the file is opened on another thread: what goes wrong there is told as before. */
    @Test fun aFileThatCannotBeOpenedSaysSoInsideStoppableWorkToo() = runBlocking {
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { throw SecurityException("taken back") }
        val failure = runCatching { FileLimits.stoppable { FileLimits.copy(context, uri, target, Long.MAX_VALUE) } }.exceptionOrNull()
        assertTrue("was $failure", failure is SecurityException)
        assertFalse(target.exists())
    }

    /** Edit PDF's Save to the original: once it writes over the file it goes on to the end, and so does a copy it makes. */
    @Test fun aStepThatMustBeFinishedKeepsItsCopies() = runBlocking {
        val third = CountDownLatch(1)
        val stream = SlowStream { if (it == 3) third.countDown(); if (it < 40) Thread.sleep(5) }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        val job = launch(Dispatchers.Default) {
            FileLimits.stoppable {
                withContext(NonCancellable + FileLimits.toTheEnd()) { FileLimits.copy(context, uri, target, Long.MAX_VALUE) }
            }
        }
        assertTrue(third.await(20, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        assertEquals(320L * 64 * 1024, target.length())
        target.delete()
        Unit
    }

    @Test fun outsideOfItNothingIsStopped() = runBlocking {
        assertEquals(null, FileLimits.stopOfThisWork())
        FileLimits.stoppable { assertNotNull(FileLimits.stopOfThisWork()) }
        assertEquals("and the thread is left as it was", null, FileLimits.stopOfThisWork())
        val failure = runCatching { FileLimits.stoppable { throw IOException("unreadable") } }.exceptionOrNull()
        assertTrue("a failure stays that failure: $failure", failure is IOException)
    }

    private fun importAndStop(stream: InputStream, copying: CountDownLatch) = runBlocking {
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        val before = documentFolders()
        var ended: Throwable? = null
        val job = launch(Dispatchers.IO) {
            ended = runCatching { repository.importPdf(uri, PdfQuality.BALANCED, autoTitle = false) }.exceptionOrNull()
        }
        assertTrue("the copy never started", copying.await(20, TimeUnit.SECONDS))
        assertEquals("the document folder is made before the copy", before.size + 1, documentFolders().size)
        job.cancel()
        assertNotNull("Stop did not end the copy", withTimeoutOrNull(5_000) { job.join() })
        assertTrue("was $ended", ended is CancellationException)
        assertEquals(before, documentFolders())
        assertEquals(emptyList<String>(), context.cacheDir.list().orEmpty().filter { it.startsWith("pdf_import_") })
    }

    private fun documentFolders() = File(context.filesDir, "documents").list().orEmpty().toSet()
}
