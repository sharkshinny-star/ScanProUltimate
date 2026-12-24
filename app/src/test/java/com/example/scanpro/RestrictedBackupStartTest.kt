package com.example.scanpro

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * While Android backs up the app or moves it to another phone, its process runs with a plain [Application] instead of
 * [ScanProApplication], so Hilt cannot inject. Opening the app then must explain and close, not crash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [24, 31, 35])
class RestrictedBackupStartTest {

    @Test
    fun `opening the app during a backup explains and closes instead of crashing`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        assertTrue(activity.isFinishing)
        assertEquals(activity.getString(R.string.main_backup_in_progress), ShadowToast.getTextOfLatestToast())
        // A finish() in onCreate goes straight to onDestroy.
        controller.destroy()
    }
}
