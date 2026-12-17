package com.example.scanpro.data

import com.example.scanpro.model.PageFilter
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * W6-B: the document metadata lock is a plain lock taken without runBlocking, and the locked-folder set is read from a
 * cache. Page edits, a rename and a folder change on one document at once all finish (no deadlock) and all land.
 */
@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
class MetadataLockConcurrencyTest : RepositoryTestBase() {

    @After fun checkOn() { MetadataLock.checkMainThread = true }

    @Test fun twoEditsAndASaveFinishWithinFiveSeconds() = runBlocking {
        repeat(10) { round ->
            val doc = newDocument(pageCount = 2)
            // Not children of this test: a deadlocked thread cannot be cancelled, so the timeout must not wait for them.
            val work = listOf(
                GlobalScope.async(Dispatchers.IO) { repository.applyFilter(doc.id, doc.pages[0].id, PageFilter.BW) },
                GlobalScope.async(Dispatchers.IO) { repository.rotatePage(doc.id, doc.pages[1].id) },
                GlobalScope.async(Dispatchers.IO) { repository.rename(doc.id, "Renamed $round") },
                GlobalScope.async(Dispatchers.IO) { repository.setFolder(doc.id, "Work") }
            )
            try {
                withTimeout(5_000) { work.awaitAll() }
            } catch (timedOut: kotlinx.coroutines.TimeoutCancellationException) {
                fail("round $round: the edits and the save did not finish within 5 s (deadlock?)")
            }
            val after = runBlocking(Dispatchers.IO) { db.loadDocument(doc.id) }!!
            assertEquals("Renamed $round", after.title)
            assertEquals("Work", after.folderName)
            val pages = after.pages.sortedBy { it.position }
            assertEquals(PageFilter.BW, pages[0].filter)
            assertTrue(pages[1].rotationDegrees != doc.pages[1].rotationDegrees)
        }
    }

    @Test fun theLockIsNeverTakenOnTheMainThreadInDebug() {
        MetadataLock.checkMainThread = true
        // Robolectric runs the test on the main thread.
        try {
            MetadataLock().withLock { }
            fail("taken on the main thread")
        } catch (expected: IllegalStateException) {
        }
        // Any other thread is fine, and the lock is free again afterwards.
        val lock = MetadataLock()
        val error = AtomicReference<Throwable?>(null)
        Thread { runCatching { lock.withLock { assertTrue(lock.isHeldByCurrentThread) } }.onFailure(error::set) }.apply { start(); join(5_000) }
        assertNull(error.get())
    }

    @Test fun theLockedFolderSetIsCachedAndKnownAtOnceWhenLocking() = runBlocking {
        val settings = SettingsStore(context)
        val read = AtomicReference<Set<String>?>(null)
        // Off the main thread the first read is waited for (a latch, bounded).
        Thread { read.set(settings.lockedFoldersNowOrWait(5_000)) }.apply { start(); join(6_000) }
        assertNotNull(read.get())
        settings.setFolderLocked("secret", true)
        assertTrue(settings.lockedFoldersNow.value!!.contains("secret"))
        settings.setFolderLocked("secret", false)
        assertTrue(!settings.lockedFoldersNow.value!!.contains("secret"))
    }
}
