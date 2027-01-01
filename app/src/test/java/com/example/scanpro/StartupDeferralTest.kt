package com.example.scanpro

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.backup.ScheduledBackupStore
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.data.FilesAccessPrompts
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.data.prefs.PhoneFilesPrefs
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.data.prefs.ToolUiPrefs
import com.example.scanpro.data.prefs.TranslationDownloadPrefs
import com.example.scanpro.feature.library.HomeBackupNudge
import com.example.scanpro.feature.viewer.ViewerPrefs
import com.example.scanpro.ui.LaunchIntroSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Start-up work moved off the main thread or to a later moment (performance audit 13 and 14) still happens. The order
 * OpenCV is loaded in is checked from the source, in `InitOrderTest`: these tests never load it.
 */
@RunWith(RobolectricTestRunner::class)
class StartupDeferralTest {

    private val app: Context get() = ApplicationProvider.getApplicationContext()

    /** A renamed settings file would silently go back to being first read on the main thread, in composition. */
    @Test
    fun `the settings files opened at start are the ones the prompt stores really use`() {
        FilesAccessPrompts.markPdfOpened(app)
        FeedbackPrompts.recordCompletedScan(app)
        ViewerPrefs.setKeepScreenOn(app, true)
        LaunchIntroSchedule.consumeIfDue(app)
        FirstRunHints.arm(app)
        HomeBackupNudge.finish(app)
        ScheduledBackupStore(app).setEveryDays(7)
        ScannerPrefs(app).edit { putBoolean("any", true) }
        ToolUiPrefs(app).putBoolean("any", true)
        TranslationDownloadPrefs(app).approve("fr")
        PhoneFilesPrefs(app).grid = true
        val written = ScanProApplication.PRE_OPENED_PREFS
            .filter { app.getSharedPreferences(it, Context.MODE_PRIVATE).all.isNotEmpty() }
        assertEquals(ScanProApplication.PRE_OPENED_PREFS, written)
    }

    /**
     * The viewer-only start writes "a PDF has been opened" off the main thread now. It must still be written: the
     * default-viewer sheet on Files depends on it once the full app is open.
     */
    @Test
    fun `a pdf opened from another app is still remembered for the default viewer prompt`() {
        assertFalse(FilesAccessPrompts.pdfOpened(app))
        val open = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://com.other.files/docs/1"), "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .setClass(app, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(open).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            // The settings load on their own thread, then the viewer is composed and its effect runs on IO.
            var waited = 0
            while (!FilesAccessPrompts.pdfOpened(app) && waited++ < 100) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
                Thread.sleep(20)
            }
            assertTrue(FilesAccessPrompts.pdfOpened(app))
        }
    }
}
