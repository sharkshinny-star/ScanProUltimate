package com.example.scanpro.core.util

import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.model.PdfQuality
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Stop ends the copying of an imported PDF, whether its provider is slow or has stalled, and nothing is left behind. */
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
        private val closed = CountDownLatch(1)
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
