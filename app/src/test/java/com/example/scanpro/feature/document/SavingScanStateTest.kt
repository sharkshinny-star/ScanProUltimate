package com.example.scanpro.feature.document

import android.app.Application
import android.net.Uri
import androidx.work.WorkInfo
import com.example.scanpro.core.operations.SavedScanAnnouncement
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
    private val queued = SavingRun(WorkInfo.State.ENQUEUED)
    private val running = SavingRun(WorkInfo.State.RUNNING)
    /** A run that ended without saying which document it saved (a failed import ends as a success, with its pages kept). */
    private val done = SavingRun(WorkInfo.State.SUCCEEDED)
    private fun saved(id: String = "doc1") = SavingRun(WorkInfo.State.SUCCEEDED, id)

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

    /** Scan A, left to save in the background, finishes while the screen waits for scan B. */
    @Test fun anotherScansAnnouncementKeepsSaving_andItsOwnIsSaved() = runTest(UnconfinedTestDispatcher()) {
        val announced = MutableStateFlow<SavedScanAnnouncement?>(null)
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(listOf(running)), announcedIdFor("B", announced)).collect { seen += it } }
        announced.value = SavedScanAnnouncement("docA", "A")
        assertEquals(listOf(SavingScanState.SAVING), seen)
        announced.value = SavedScanAnnouncement("docB", "B")
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.SAVED), seen)
        job.cancel()
    }

    @Test fun aRunThatEndsWithNoDocumentAndIsListedUnderUnsavedScansIsFailed_andRetryTurnsItBackToSaving() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow(listOf(running))
        val saved = MutableStateFlow<String?>(null)
        val seen = mutableListOf<SavingScanState>()
        val unsaved = MutableStateFlow(false)
        val job = launch { savingScanState(work, saved, unsaved).collect { seen += it } }
        unsaved.value = true // the worker keeps the pages under Unsaved scans when the import fails
        work.value = listOf(done)
        work.value = listOf(done, queued) // Retry on the message
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.FAILED, SavingScanState.SAVING), seen)
        job.cancel()
    }

    @Test fun failedAndCancelledRunsCountAsFailed() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(listOf(SavingRun(WorkInfo.State.CANCELLED))), MutableStateFlow(null)).collect { seen += it } }
        assertEquals(listOf(SavingScanState.FAILED), seen)
        job.cancel()
    }

    @Test fun noRunYetIsSavingUntilTheGraceEnds() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(emptyList()), MutableStateFlow(null), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(900)
        assertEquals(listOf(SavingScanState.SAVING), seen)
        advanceTimeBy(200)
        // R3-m3: a slow hand-over is "Still saving…", never a failure.
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.STILL_SAVING), seen)
        job.cancel()
    }

    @Test fun aRunThatAppearsInTimeCancelsTheWait() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow<List<SavingRun>>(emptyList())
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, MutableStateFlow(null), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(500)
        work.value = listOf(running)
        advanceTimeBy(5_000)
        assertEquals(listOf(SavingScanState.SAVING), seen)
        job.cancel()
    }

    @Test fun aRunThatAppearsAfterTheGraceTurnsStillSavingBackToSavingAndThenSaved() = runTest(UnconfinedTestDispatcher()) {
        val work = MutableStateFlow<List<SavingRun>>(emptyList())
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(work, MutableStateFlow(null), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(1_100)
        work.value = listOf(running)
        work.value = listOf(saved())
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.STILL_SAVING, SavingScanState.SAVING, SavingScanState.SAVED), seen)
        job.cancel()
    }

    @Test fun noRunYetButListedUnderUnsavedScansIsFailedAfterTheGrace() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(emptyList()), MutableStateFlow(null), MutableStateFlow(true), noWorkGraceMs = 1_000).collect { seen += it } }
        advanceTimeBy(1_100)
        assertEquals(listOf(SavingScanState.SAVING, SavingScanState.FAILED), seen)
        job.cancel()
    }

    // R3-M2 (a): the screen is restored after the save finished and the process was killed: no announcement is left in
    // memory, but the finished run carries the document id.
    @Test fun aRestoredScreenWithAFinishedRunThatSavedTheDocumentIsSavedNotFailed() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val runs = listOf(saved("doc7"))
        val job = launch { savingScanState(MutableStateFlow(runs), MutableStateFlow(null)).collect { seen += it } }
        assertEquals(listOf(SavingScanState.SAVED), seen)
        assertEquals("doc7", savedDocumentIdOf(runs))
        job.cancel()
    }

    // R3-M2 (b): the worker's "already saved" marker path also returns the id, so it reads the same.
    @Test fun aFinishedRunWithoutAnIdThatIsNotListedUnderUnsavedScansIsNeitherSavedNorFailed() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(listOf(done)), MutableStateFlow(null)).collect { seen += it } }
        assertEquals(listOf(SavingScanState.STILL_SAVING), seen)
        assertEquals(null, savedDocumentIdOf(listOf(done)))
        job.cancel()
    }

    @Test fun anExplicitlyFailedRunIsFailedEvenWhenNothingIsListed() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<SavingScanState>()
        val job = launch { savingScanState(MutableStateFlow(listOf(SavingRun(WorkInfo.State.FAILED))), MutableStateFlow(null)).collect { seen += it } }
        assertEquals(listOf(SavingScanState.FAILED), seen)
        job.cancel()
    }

    @Test fun theSessionKeyIsTheFirstPhotosFolder() {
        assertEquals("s1", scanSessionKey(listOf(Uri.parse("file:///data/files/pro_scanner_session/s1/page_000.jpg"))))
        assertEquals("scan", scanSessionKey(emptyList()))
    }
}
