package com.example.scanpro.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PreferenceWriteTest {
    @Test fun failedWriteIsSwallowed() = runTest {
        val uncaught = mutableListOf<Throwable>()
        val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, t -> uncaught += t }
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler) + handler)
        val job = scope.launchPreferenceWrite { throw IOException("No space left on device") }
        job.join()
        assertTrue(uncaught.isEmpty())
        assertFalse(job.isCancelled)
    }

    @Test fun cancellationStillCancels() = runTest {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val job = scope.launchPreferenceWrite { throw CancellationException("stop") }
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test fun otherFailuresStillPropagate() = runTest {
        val uncaught = mutableListOf<Throwable>()
        val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, t -> uncaught += t }
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler) + handler)
        scope.launchPreferenceWrite { error("bug") }.join()
        assertTrue(uncaught.size == 1)
    }
}
