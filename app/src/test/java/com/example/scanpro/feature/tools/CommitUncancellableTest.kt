package com.example.scanpro.feature.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R236: a Cancel during Edit PDF's Save to the original must not report a cancel over a file already replaced. */
class CommitUncancellableTest {

    @Test
    fun cancelDuringTheStepLetsItFinishAndReportsItsResult() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var reported: String? = null
        var finished = false
        val job = launch(Dispatchers.Default) {
            withContext(Dispatchers.IO) {
                commitUncancellable("edited", onCommitted = { reported = it }) { value ->
                    started.complete(Unit)
                    release.await()
                    finished = true
                    "$value, original replaced"
                }
            }
        }
        started.await()
        job.cancel()
        release.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(finished)
        assertEquals("edited, original replaced", reported)
    }

    @Test
    fun cancelBeforeTheStepStartsStillCancels() = runBlocking {
        var ran = false
        var reported: String? = null
        var failure: Throwable? = null
        val job = launch {
            currentCoroutineContext().job.cancel()
            failure = runCatching { commitUncancellable("edited", onCommitted = { reported = it }) { ran = true; it } }.exceptionOrNull()
        }
        job.join()
        assertTrue(failure is CancellationException)
        assertFalse(ran)
        assertEquals(null, reported)
    }

    @Test
    fun withoutCancelReturnsTheResult() = runBlocking {
        var reported: String? = null
        val result = commitUncancellable(2, onCommitted = { reported = "$it" }) { yield(); it * 3 }
        assertEquals(6, result)
        assertEquals("6", reported)
    }
}
