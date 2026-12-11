package com.example.scanpro.scanner.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CameraPermissionResultTest {
    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences("scanner_prefs_test", Context.MODE_PRIVATE)

    @Test fun refusalIsRememberedAndALaterGrantClearsIt() {
        prefs.edit().clear().commit()
        recordCameraPermissionResult(prefs, granted = false)
        assertTrue(prefs.getBoolean(CAMERA_PERM_ASKED_KEY, false))
        recordCameraPermissionResult(prefs, granted = true)
        assertFalse(prefs.contains(CAMERA_PERM_ASKED_KEY))
    }
}
