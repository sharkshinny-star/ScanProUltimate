package com.example.scanpro.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.scanner.COMPAT_SCANNER_PAGE_LIMIT
import com.example.scanpro.scanner.ui.CameraScannerState
import com.example.scanpro.data.prefs.ScannerPrefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The page limits live in one place (after-scan audit, 2026-12-16), and their values are what they were before. */
@RunWith(RobolectricTestRunner::class)
class ScanLimitsTest {
    @Test
    fun `the limits keep their values`() {
        assertEquals(300, MAX_PAGES)
        assertEquals(100, MAX_SCAN_SESSION_PAGES)
        assertEquals(100, MAX_IMPORT_IMAGES)
        assertEquals(200, MAX_SHARED_IMPORTS)
    }

    @Test
    fun `the camera, the Google AI Scanner and the gallery pick agree on what fits`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val camera = CameraScannerState(ScannerPrefs(context)).pageLimit(retakeOfPage = null)
        assertEquals(MAX_SCAN_SESSION_PAGES, camera)
        assertEquals(camera, COMPAT_SCANNER_PAGE_LIMIT)
        assertEquals(camera, MAX_IMPORT_IMAGES)
    }
}
