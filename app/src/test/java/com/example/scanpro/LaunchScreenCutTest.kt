package com.example.scanpro

import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Performance audit 2026-12-22, finding 5: the launch screen steps aside without its 220 ms fade only over a PDF opened
 * from another app, and only where a cut cannot flash: app lock known to be off, and the app in the same light or dark
 * mode as the launch picture.
 */
class LaunchScreenCutTest {
    @Test
    fun `cuts over a pdf when the app follows the system and app lock is off`() {
        assertTrue(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.SYSTEM, launchScreenDark = false))
        assertTrue(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.SYSTEM, launchScreenDark = true))
    }

    @Test
    fun `cuts when the chosen theme matches the launch picture`() {
        assertTrue(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.DARK, launchScreenDark = true))
        assertTrue(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.LIGHT, launchScreenDark = false))
    }

    @Test
    fun `keeps the fade when the app's theme differs from the launch picture`() {
        assertFalse(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.LIGHT, launchScreenDark = true))
        assertFalse(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = ThemeMode.DARK, launchScreenDark = false))
    }

    @Test
    fun `keeps the fade with app lock on or not yet known`() {
        for (mode in ThemeMode.entries) {
            assertFalse("lock on, $mode", launchScreenCutsToPdf(openingPdf = true, appLock = true, themeMode = mode, launchScreenDark = false))
            assertFalse("lock unknown, $mode", launchScreenCutsToPdf(openingPdf = true, appLock = null, themeMode = mode, launchScreenDark = false))
        }
    }

    @Test
    fun `keeps the fade while the theme has not loaded`() {
        assertFalse(launchScreenCutsToPdf(openingPdf = true, appLock = false, themeMode = null, launchScreenDark = false))
    }

    @Test
    fun `every other start keeps the fade`() {
        for (mode in ThemeMode.entries) for (dark in listOf(false, true)) {
            assertFalse("$mode dark=$dark", launchScreenCutsToPdf(openingPdf = false, appLock = false, themeMode = mode, launchScreenDark = dark))
        }
    }
}
