package com.example.scanpro.core.operations

import android.app.Application
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

/** A long job keeps the processor running with the screen off, and the wake lock never outlives the work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OperationForegroundServiceWakeLockTest {
    private val controller = Robolectric.buildService(OperationForegroundService::class.java)
    private val service get() = controller.get()

    @Before fun reset() {
        OperationForegroundService.resetForTest()
        ShadowPowerManager.reset()
        controller.create()
    }

    @After fun resetAfter() = OperationForegroundService.resetForTest()

    private fun send(action: String? = null, startId: Int = 1) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), OperationForegroundService::class.java)
        service.onStartCommand(if (action == null) intent.putExtra("label", "Merging") else intent.setAction(action), 0, startId)
    }

    private fun lock(): PowerManager.WakeLock? = ShadowPowerManager.getLatestWakeLock()

    @Test
    fun runningWorkHoldsTheLockUntilTheStop() {
        send()
        assertTrue(lock()!!.isHeld)
        assertEquals("ScanPro:operation", shadowOf(lock()).tag)
        send(STOP, 2)
        assertFalse(lock()!!.isHeld)
    }

    @Test
    fun aSecondStartIsStillReleasedByOneStop() {
        send()
        val first = lock()
        send(startId = 2)
        assertTrue(first === lock())
        send(STOP, 3)
        assertFalse(first!!.isHeld)
    }

    @Test
    fun cancelLeavesTheLockToTheWorksOwnStop() {
        send()
        send(CANCEL, 2)
        assertTrue(lock()!!.isHeld)
    }

    @Test
    fun stopOrCancelWithNoWorkTakesNoLock() {
        send(STOP)
        assertNull(lock())
        send(CANCEL, 2)
        assertNull(lock())
    }

    @Test
    fun theDailyLimitReleasesTheLock() {
        send()
        service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        assertFalse(lock()!!.isHeld)
    }

    @Test
    fun destroyingTheServiceReleasesTheLock() {
        send()
        controller.destroy()
        assertFalse(lock()!!.isHeld)
    }

    @Test
    fun aRefusedForegroundStartHoldsNoLock() {
        shadowOf(service).setThrowInStartForeground(IllegalStateException("daily limit used up"))
        send()
        assertNull(lock())
    }

    @Test
    fun aLaterRefusedStartReleasesTheLock() {
        send()
        shadowOf(service).setThrowInStartForeground(IllegalStateException("daily limit used up"))
        send(startId = 2)
        assertFalse(lock()!!.isHeld)
    }

    private companion object {
        const val STOP = "com.example.scanpro.action.STOP_OPERATION_SERVICE"
        const val CANCEL = "com.example.scanpro.action.CANCEL_OPERATION"
    }
}
