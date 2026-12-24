package com.example.scanpro.feature.viewer

import com.example.scanpro.imaging.PdfRedactTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The viewer reads a PDF's text once, however often the search words change while it is being read (speed-3). */
@OptIn(ExperimentalCoroutinesApi::class)
class ViewerSearchIndexTest {
    private fun text() = PdfRedactTools.TextIndex(emptyList())

    @Test
    fun anotherLetterWhileReadingDoesNotStartAgain() = runTest {
        val gate = CompletableDeferred<PdfRedactTools.TextIndex>()
        var reads = 0
        val index = ViewerSearchIndex(backgroundScope) { reads++; gate.await() }
        val firstQuery = launch { index.get() }
        runCurrent()
        firstQuery.cancel()
        runCurrent()
        val secondQuery = async { index.get() }
        runCurrent()
        assertNull(index.loaded)
        val text = text()
        gate.complete(text)
        assertSame(text, secondQuery.await())
        assertSame(text, index.loaded)
        assertSame(text, index.get())
        assertEquals(1, reads)
    }

    @Test
    fun runningOutOfMemoryFailsTheSearchOnlyAndTheNextOneTriesAgain() = runTest {
        // A plain Job, as the screen's scope has: a failed child would cancel it.
        val screen = backgroundScope + Job()
        val text = text()
        var reads = 0
        val index = ViewerSearchIndex(screen) { if (++reads == 1) throw OutOfMemoryError("test") else text }
        assertTrue(runCatching { index.get() }.exceptionOrNull() is OutOfMemoryError)
        assertTrue(screen.isActive)
        assertNull(index.loaded)
        assertSame(text, index.get())
        assertEquals(2, reads)
        screen.coroutineContext[Job]?.cancel()
    }

    @Test
    fun anotherFileHasItsOwnTextAndTheOldReadingStops() = runTest {
        var stopped = false
        val old = ViewerSearchIndex(backgroundScope) {
            try { awaitCancellation() } finally { stopped = true }
        }
        val query = launch { old.get() }
        runCurrent()
        old.cancel()
        val text = text()
        val new = ViewerSearchIndex(backgroundScope) { text }
        assertNull(new.loaded)
        assertSame(text, new.get())
        query.join()
        assertTrue(stopped)
        assertNull(old.loaded)
    }
}
