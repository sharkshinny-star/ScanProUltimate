package com.example.scanpro.data

import com.example.scanpro.model.PageFilter
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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

    private val checkWas = MetadataLock.checkMainThread

    /** The main-thread check is a global; whatever a test set, the next one starts from the original value. */
    @After fun restoreCheck() { MetadataLock.checkMainThread = checkWas }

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

    // R3-m1: the cache is written by its source only, keeps its last value when the source throws, and tries again.
    @Test fun theCacheSurvivesASourceErrorKeepingTheLastValueAndReadsAgain() = runBlocking {
        val source = kotlinx.coroutines.flow.MutableSharedFlow<Result<Set<String>>>()
        val flow = kotlinx.coroutines.flow.flow<Set<String>> { source.collect { emit(it.getOrThrow()) } }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
        val cache = LockedFoldersCache(flow, scope, retryDelayMs = 20)
        assertNull("unknown until the first read", cache.value.value)
        awaitSubscribers(source)
        source.emit(Result.success(setOf("a")))
        withTimeout(5_000) { cache.awaitContains("a", true) }
        // The source throws: the last value stays, the collector tries again.
        source.emit(Result.failure(java.io.IOException("read failed")))
        Thread.sleep(100)
        assertEquals(setOf("a"), cache.value.value)
        awaitSubscribers(source)
        source.emit(Result.success(setOf("a", "b")))
        withTimeout(5_000) { cache.awaitContains("b", true) }
        assertEquals(setOf("a", "b"), cache.value.value)
        scope.cancel()
    }

    @Test fun aSourceThatFailsBeforeTheFirstReadReleasesTheWaitersWithUnknown() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
        val cache = LockedFoldersCache(kotlinx.coroutines.flow.flow { throw java.io.IOException("no") }, scope, retryDelayMs = 60_000)
        val started = System.currentTimeMillis()
        assertNull(cache.valueOrWait(5_000, onMainThread = false))
        assertTrue("not held for the whole wait", System.currentTimeMillis() - started < 4_000)
        scope.cancel()
    }

    @Test fun lockingThenUnlockingLeavesTheSettingsCacheWithTheLastChangeNoMatterHowFastTheyFollow() = runBlocking {
        val settings = SettingsStore(context)
        repeat(20) {
            settings.setFolderLocked("f", true)
            settings.setFolderLocked("f", false)
            settings.setFolderLocked("f", true)
        }
        assertTrue(settings.lockedFoldersNow.value!!.contains("f"))
        settings.setFolderLocked("f", false)
        Thread.sleep(200)
        assertTrue("no older emission brings it back", !settings.lockedFoldersNow.value!!.contains("f"))
    }

    private suspend fun awaitSubscribers(flow: kotlinx.coroutines.flow.MutableSharedFlow<*>) {
        withTimeout(5_000) { flow.subscriptionCount.first { it > 0 } }
    }
}
