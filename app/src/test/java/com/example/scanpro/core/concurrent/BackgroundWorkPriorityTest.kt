package com.example.scanpro.core.concurrent

import android.app.Application
import android.os.Process
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F308: the worker pools run below the UI thread but stay out of Android's background scheduling group. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackgroundWorkPriorityTest {

    @Test
    fun `workers run at nice 9, below the UI thread and above the background group`() = runBlocking {
        // A pool of its own: the shared pools' threads may predate this test, and Robolectric forgets priorities between tests.
        val dispatcher = BackgroundWork.pool("priority-test", threads = 1)
        try {
            val priority = withContext(dispatcher) { Process.getThreadPriority(Process.myTid()) }
            assertEquals(BackgroundWork.WORKER_PRIORITY, priority)
            assertTrue("below the UI thread", priority > Process.THREAD_PRIORITY_DEFAULT)
            assertTrue("not in the background group", priority < Process.THREAD_PRIORITY_BACKGROUND)
        } finally {
            dispatcher.close()
        }
    }
}
