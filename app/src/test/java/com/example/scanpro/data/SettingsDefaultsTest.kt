package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The defaults a new install starts with:
 * no drink-water reminders until turned on, deleted documents kept 30 days with a notice before they go,
 * Light theme, High PDF export quality, and Enhance photos automatically enabled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsDefaultsTest {
    private val store = SettingsStore(ApplicationProvider.getApplicationContext<Application>())

    @Test fun drinkWaterRemindersAreOffUntilTurnedOn() = runBlocking {
        assertEquals(false, store.hydrationReminders.first())
    }

    @Test fun deletedDocumentsStayThirtyDaysWithANoticeBeforeTheyGo() = runBlocking {
        assertEquals(30, store.trashRetentionDays.first())
        assertEquals(true, store.notifyTrash.first())
        assertTrue(DEFAULT_TRASH_RETENTION_DAYS in TRASH_RETENTION_CHOICES)
        // A document deleted 8 days ago is still there with the default.
        val day = 24L * 60L * 60L * 1000L
        val now = 1_000_000_000_000L
        assertTrue(com.example.scanpro.core.ui.trashCountdown(now - 8 * day, now) is com.example.scanpro.core.ui.TrashCountdown.Days)
    }

    /** F812: until the person chooses, a plain Scan opens Google's scanner (the app's camera where that cannot run). */
    @Test fun aPlainScanOpensGooglesScannerUntilThePersonChooses() = runBlocking {
        assertEquals(com.example.scanpro.model.ScannerEngine.GOOGLE_ML_KIT, store.scannerEngine.first())
        // Without Google Play services the app's own camera opens all the same, and a mode always uses it.
        assertEquals(com.example.scanpro.scanner.ScanDestination.NATIVE_CAMERA, com.example.scanpro.scanner.scanDestination(store.scannerEngine.first(), playServicesAvailable = false))
        assertEquals(com.example.scanpro.scanner.ScanDestination.ML_KIT, com.example.scanpro.scanner.scanDestination(store.scannerEngine.first(), playServicesAvailable = true))
        assertEquals(com.example.scanpro.scanner.ScanDestination.NATIVE_CAMERA, com.example.scanpro.scanner.scanRequestDestination("ID_CARD", store.scannerEngine.first(), playServicesAvailable = true))
        store.setScannerEngine(com.example.scanpro.model.ScannerEngine.SCANPRO_NATIVE)
        assertEquals(com.example.scanpro.model.ScannerEngine.SCANPRO_NATIVE, store.scannerEngine.first())
    }

    @Test fun defaultThemeIsLight() = runBlocking {
        assertEquals(ThemeMode.LIGHT, store.themeMode.first())
    }

    @Test fun defaultPdfQualityIsHigh() = runBlocking {
        assertEquals(PdfQuality.HIGH, store.pdfQuality.first())
    }
}
