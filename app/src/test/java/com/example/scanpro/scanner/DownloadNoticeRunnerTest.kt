package com.example.scanpro.scanner

import android.app.Application
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T55-02: the "getting the scanner" notice stays outside the operation queue and gives up after two minutes. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadNoticeRunnerTest : RepositoryTestBase() {
    /** Stands in for [OperationRunner.keepAlive]: just runs the block. */
    private val plainKeepAlive: suspend (String, suspend () -> Unit) -> Unit = { _, block -> block() }

    @Test fun otherOperationsRunWhileADownloadIsPending() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, AppNotifications(context, SettingsStore(context)))
        val ran = CompletableDeferred<Unit>()
        // The notice, kept alive by the real runner exactly as the app does.
        val end = DownloadNoticeRunner(scope, { text, block -> operations.keepAlive(text, block) }, timeoutMs = 600_000)
            .begin("Getting the scanner", onStopped = {}, onTimeout = {})
        // A queued operation (an edit, Undo, an import or a save) must not wait for the download.
        operations.run("An edit", null) { ran.complete(Unit) }
        runBlocking { withTimeout(10_000) { ran.await() } }
        assertTrue("the operation ran while the download notice was still up", ran.isCompleted)
        end()
    }

    @Test fun theTimeLimitFiresOnce() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var timedOut = 0
        var stopped = 0
        DownloadNoticeRunner(scope, plainKeepAlive, timeoutMs = 120_000).begin("x", onStopped = { stopped++ }, onTimeout = { timedOut++ })
        scope.runCurrent()
        scope.advanceTimeBy(119_000)
        assertEquals("not yet", 0, timedOut)
        scope.advanceTimeBy(2_000)
        scope.runCurrent()
        assertEquals(1, timedOut)
        assertEquals(0, stopped)
    }

    @Test fun finishingInTimeCallsNeitherCallback() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var calls = 0
        val end = DownloadNoticeRunner(scope, plainKeepAlive, timeoutMs = 120_000).begin("x", onStopped = { calls++ }, onTimeout = { calls++ })
        scope.runCurrent()
        scope.advanceTimeBy(30_000)
        end()
        scope.runCurrent()
        scope.advanceTimeBy(200_000)
        scope.runCurrent()
        assertEquals(0, calls)
    }

    @Test fun stoppingTheNoticeCallsOnStopped() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var stopped = 0
        var timedOut = 0
        DownloadNoticeRunner(scope, plainKeepAlive, timeoutMs = 120_000).begin("x", onStopped = { stopped++ }, onTimeout = { timedOut++ })
        scope.runCurrent()
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel() // what the notification's Stop (cancelAll) does to the kept job
        scope.runCurrent()
        assertEquals(1, stopped)
        assertEquals(0, timedOut)
    }
}
