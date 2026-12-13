package com.example.scanpro

import android.app.Application
import android.os.StrictMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R137: the debug StrictMode policy detects main-thread disk and network work, logs it, and never kills the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DebugStrictModeTest {
    @After fun reset() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)
        StrictMode.setVmPolicy(StrictMode.VmPolicy.LAX)
    }

    private fun flag(name: String): Int =
        StrictMode::class.java.getDeclaredField(name).apply { isAccessible = true }.getInt(null)

    private fun mask(policy: Any): Int =
        policy.javaClass.getDeclaredField("mask").apply { isAccessible = true }.getInt(policy)

    @Test fun theThreadPolicyDetectsDiskAndNetworkWorkAndOnlyLogs() {
        DebugStrictMode.install()
        val mask = mask(StrictMode.getThreadPolicy())
        assertTrue("disk reads", mask and flag("DETECT_THREAD_DISK_READ") != 0)
        assertTrue("disk writes", mask and flag("DETECT_THREAD_DISK_WRITE") != 0)
        assertTrue("network", mask and flag("DETECT_THREAD_NETWORK") != 0)
        assertTrue("logs", mask and flag("PENALTY_LOG") != 0)
        assertFalse("never kills the app", mask and flag("PENALTY_DEATH") != 0)
    }

    private fun listener(policy: Any): Any? =
        policy.javaClass.getDeclaredField("mListener").apply { isAccessible = true }.get(policy)

    @Test fun theListenerHookIsInstalledOnlyWhenAsked() {
        DebugStrictMode.install(onViolation = { })
        val withHook = listener(StrictMode.getThreadPolicy())
        DebugStrictMode.install()
        val without = listener(StrictMode.getThreadPolicy())
        assertTrue("a test hook adds a listener", withHook != null)
        assertEquals("no listener without a hook", null, without)
    }
}
