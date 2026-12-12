package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.awaitCropJobs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R102: Done on a single-side ID card waits for the side's crop, as Both sides already did. */
class AwaitCropJobsTest {
    @Test
    fun waitsForAPendingCropAndForgetsIt() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var cropped = false
        val job = launch { release.await(); cropped = true }
        val jobs = mutableMapOf<String, Job>("front" to job)
        val waiter = async { awaitCropJobs(jobs, listOf("front", "other")) }
        repeat(3) { yield() }
        assertFalse("the wait must not finish before the crop does", waiter.isCompleted)
        release.complete(Unit)
        waiter.await()
        assertTrue("the crop was stored before the wait returned", cropped)
        assertTrue(jobs.isEmpty())
    }

    @Test
    fun noPendingCropMeansNoWait() = runBlocking {
        awaitCropJobs(mutableMapOf(), listOf("front"))
    }
}
