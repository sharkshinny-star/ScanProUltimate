package com.example.scanpro.core.operations

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R109: work that ends while ScanPro is in the background still takes its "Working…" notification down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OperationForegroundServiceStopTest {
    /** Android 12+ in the background: every foreground start is refused. */
    private class Background(var refuse: Boolean) : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        var stopped = 0
        var starts = 0
        override fun startForegroundService(service: Intent): ComponentName? {
            starts++
            if (refuse) throw ForegroundServiceStartNotAllowedException("app is in background")
            return service.component
        }
        override fun stopService(name: Intent): Boolean {
            stopped++
            return true
        }
    }

    @Before fun reset() = OperationForegroundService.resetForTest()
    @After fun resetAfter() = OperationForegroundService.resetForTest()

    @Test
    fun aRefusedStopStopsTheRunningServiceDirectly() {
        OperationForegroundService.inForeground = true
        val context = Background(refuse = true)
        OperationForegroundService.stop(context)
        assertEquals(1, context.stopped)
        assertFalse(OperationForegroundService.inForeground)
    }

    @Test
    fun anAcceptedStopGoesThroughTheServiceAsBefore() {
        OperationForegroundService.inForeground = true
        val context = Background(refuse = false)
        OperationForegroundService.stop(context)
        assertEquals(0, context.stopped)
    }

    @Test
    fun aServiceNotInTheForegroundIsLeftAlone() {
        val context = Background(refuse = true)
        OperationForegroundService.stop(context)
        assertEquals(0, context.stopped)
    }

    @Test
    fun aStartStillOnItsWayIsNeverStoppedDirectly() {
        // stopService before a pending start reaches onStartCommand is the "did not then call startForeground" crash.
        OperationForegroundService.appVisible = { true }
        val context = Background(refuse = false)
        OperationForegroundService.show(context, "Merging")
        OperationForegroundService.inForeground = true
        context.refuse = true
        OperationForegroundService.stop(context)
        assertEquals(0, context.stopped)
    }

    @Test
    fun withNoVisibleScreenTheServiceIsNotStartedAtAll() {
        // Android 12+ would refuse it; nothing is started that could then fail to enter the foreground.
        OperationForegroundService.appVisible = { false }
        val context = Background(refuse = true)
        OperationForegroundService.show(context, "Merging")
        assertEquals(0, context.starts)
    }

    @Test
    fun withAVisibleScreenTheServiceStartsAsBefore() {
        OperationForegroundService.appVisible = { true }
        val context = Background(refuse = false)
        OperationForegroundService.show(context, "Merging")
        assertEquals(1, context.starts)
    }

    @Test
    fun aRunningServiceOnlyHasItsTextChanged() {
        // No new start from the background for a new label: the notice is updated in place.
        OperationForegroundService.inForeground = true
        OperationForegroundService.appVisible = { false }
        val context = Background(refuse = true)
        OperationForegroundService.show(context, "Compressing")
        assertEquals(0, context.starts)
    }

    /** F1046: the bar and the percent; the app's name gives way to what is being done, and no update repeats or floods. */
    @Test
    fun theNoticeShowsHowFarTheWorkIs() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val plain = OperationForegroundService.notification(context, "Compressing PDF")
        assertEquals(0, plain.extras.getInt(android.app.Notification.EXTRA_PROGRESS_MAX))
        val half = OperationForegroundService.notification(context, "Compressing PDF", percent = 60)
        assertEquals(100, half.extras.getInt(android.app.Notification.EXTRA_PROGRESS_MAX))
        assertEquals(60, half.extras.getInt(android.app.Notification.EXTRA_PROGRESS))
        assertEquals("Compressing PDF", half.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertEquals("60% done", half.extras.getString(android.app.Notification.EXTRA_TEXT))

        val steps = NoticeSteps()
        assertEquals(1, steps.next(0.01f, 5_000))
        assertEquals("under a second later", null, steps.next(0.5f, 5_400))
        assertEquals(50, steps.next(0.5f, 6_100))
        assertEquals("the same percent", null, steps.next(0.505f, 9_000))
        steps.reset()
        assertEquals(0, steps.next(0f, 9_100))
    }
}
