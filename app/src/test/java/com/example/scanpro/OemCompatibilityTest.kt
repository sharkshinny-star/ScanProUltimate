package com.example.scanpro

import android.app.Application
import android.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings that keep ScanPro looking and behaving the same on every phone maker's Android, where their own features
 * would otherwise change it (F308).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35, 37], application = Application::class)
class OemCompatibilityTest {

    @Test
    fun `the light theme opts out of the phone's automatic dark mode`() {
        // MIUI/HyperOS, ColorOS and Android's force-dark darken light apps, and invert light pictures (scanned pages)
        // with them, unless the theme says no.
        val themed = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_ScanPro)
        val attributes = themed.obtainStyledAttributes(intArrayOf(android.R.attr.forceDarkAllowed))
        try {
            assertFalse(attributes.getBoolean(0, true))
        } finally {
            attributes.recycle()
        }
    }
}
