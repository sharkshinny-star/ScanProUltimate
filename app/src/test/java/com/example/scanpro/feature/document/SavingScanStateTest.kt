package com.example.scanpro.feature.document

import android.app.Application
import android.net.Uri
import androidx.work.WorkInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What "Saving your scan" says about the worker's run: saving, saved (the document is about to open) or failed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SavingScanStateTest {
    private val queued = WorkInfo.State.ENQUEUED
    private val running = WorkInfo.State.RUNNING
    private val done = WorkInfo.State.SUCCEEDED

    @Test fun savesWhileTheWorkIsQueuedRunningOrWaitingToRetry() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow(listOf(queued))
        val saved = MutableStateFlow<String?>(null)
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, saved).collect { seen += it } }
        work.value = listOf(running)
        // A try that failed and waits to run again is back to ENQUEUED: still saving, never failed.
        work.value = listOf(queued)
        assertEquals(listOf(SavingScanState.SAVING), seen)
        job.cancel()
    }

    @Test fun aDocumentAnnouncedBeforeTheRunEndsIsSaved_andStaysSaved() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow(listOf(running))
        val saved = MutableStateFlow<String?>(null)
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, saved).collect { seen += it } }
        saved.value = "doc1"
        work.value = listOf(done)
        // The shell takes the announcement when it opens the document: the screen must not flip to failed meanwhile.
        saved.value = null
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.SAVED), seen)
        job.cancel()
    }

    @Test fun aRunThatEndsWithNoDocumentIsFailed_andRetryTurnsItBackToSaving() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow(listOf(running))
        val saved = MutableStateFlow<String?>(null)
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, saved).collect { seen += it } }
        work.value = listOf(done)
        work.value = listOf(done, queued) // Retry on the message
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.FAILED, SavingScanState.SAVING), seen)
        job.cancel()
    }

    @Test fun failedAndCancelledRunsCountAsFailed() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(listOf(WorkInfo.State.CANCELLED)), MutableStateFlow(null)).collect { seen += it } }
        assertEquals(listOf(SavingScanState.FAILED), seen)
        job.cancel()
    }

    @Test fun noRunYetIsSavingUntilTheGraceEnds() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(emptyList()), MutableStateFlow(null), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(900)
        assertEquals(listOf(SavingScanState.SAVING), seen)
        advanceTimeBy(200)
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.FAILED), seen)
        job.cancel()
    }

    @Test fun aRunThatAppearsInTimeCancelsTheWait() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow<List<WorkInfo.State>>(emptyList())
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, MutableStateFlow(null), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(500)
        work.value = listOf(running)
        advanceTimeBy(5_000)
        assertEquals(listOf(SavingScanState.SAVING), seen)
        job.cancel()
    }

    @Test fun theSessionKeyIsTheFirstPhotosFolder() {
        assertEquals("s1", scanSessionKey(listOf(Uri.parse("file:///data/files/pro_scanner_session/s1/page_000.jpg"))))
        assertEquals("scan", scanSessionKey(emptyList()))
    }
}
