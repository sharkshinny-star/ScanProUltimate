package com.example.scanpro.core.diagnostics

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.BuildConfig
import com.example.scanpro.R
import com.example.scanpro.core.ui.SupportTopic
import com.example.scanpro.core.ui.contactSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppDiagnosticsTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun recordEventStoresEntriesInOrder() {
        AppDiagnostics.recordEvent("TestTag", "Diagnostic test event 1")
        AppDiagnostics.recordEvent("TestTag", "Diagnostic test event 2")

        val logs = AppDiagnostics.getInMemoryLogs()
        assertTrue(logs.size >= 2)
        assertTrue(logs.any { it.contains("[TestTag] Diagnostic test event 1") })
        assertTrue(logs.any { it.contains("[TestTag] Diagnostic test event 2") })
    }

    @Test
    fun buildSystemInfoIncludesAppAndHardwareDetails() {
        val info = AppDiagnostics.buildSystemInfo(app)
        assertNotNull(info)
        assertTrue(info.contains("ScanAnyTime ${BuildConfig.VERSION_NAME}"))
        assertTrue(info.contains("[APPLICATION]"))
        assertTrue(info.contains("[DEVICE & PLATFORM]"))
        assertTrue(info.contains("[DISPLAY & ENVIRONMENT]"))
        assertTrue(info.contains("[MEMORY & STORAGE]"))
    }

    @Test
    fun reportHasACameraAndGoogleServicesSectionThatCannotFailTheReport() {
        // Robolectric has no camera and no Play services: every fact is then "unknown", never an exception.
        val info = AppDiagnostics.buildSystemInfo(app)
        assertTrue(info.contains("[CAMERA & GOOGLE SERVICES]"))
        assertTrue(info.contains("Back camera hardware level: "))
        assertTrue(info.contains("Back camera minimum focus distance: "))
        assertTrue(info.contains("Scanner camera setup: "))
        assertTrue(info.contains("Google Play services: "))
    }

    private fun facts(
        level: Int? = null, focus: Float? = null, jpeg: String? = null, status: Int? = null, version: Long? = null,
        setup: com.example.scanpro.scanner.CameraSetup = com.example.scanpro.scanner.CameraSetup.FULL, hd: Boolean? = null
    ) = AppDiagnostics.CameraFacts(level, focus, jpeg, status, version, setup, hd)

    @Test
    fun cameraLinesNameTheLevelFocusSetupAndPlayServices() {
        val text = AppDiagnostics.cameraLines(
            facts(
                level = android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED,
                focus = 10f, jpeg = "4000x3000", status = com.google.android.gms.common.ConnectionResult.SUCCESS, version = 250_000_000L,
                setup = com.example.scanpro.scanner.CameraSetup.TWO_STREAMS, hd = false
            )
        )
        assertTrue(text, text.contains("hardware level: LIMITED"))
        assertTrue(text, text.contains("minimum focus distance: 10.0 cm (10.00 dioptres)"))
        assertTrue(text, text.contains("largest JPEG: 4000x3000"))
        assertTrue(text, text.contains("setup: TWO_STREAMS (preview and one more stream; high-resolution photos allowed)"))
        assertTrue(text, text.contains("HD capture switch: off (saved)"))
        assertTrue(text, text.contains("Google Play services: available (version code 250000000)"))
    }

    @Test
    fun unknownAndFixedFocusAndMissingServicesAreSaidPlainly() {
        assertEquals("fixed focus (0 dioptres)", AppDiagnostics.focusDistanceText(0f))
        assertEquals("not reported", AppDiagnostics.focusDistanceText(null))
        assertEquals("unknown", AppDiagnostics.hardwareLevelName(null))
        assertEquals("missing", AppDiagnostics.playServicesText(com.google.android.gms.common.ConnectionResult.SERVICE_MISSING, null))
        assertEquals("unknown", AppDiagnostics.playServicesText(null, null))
        assertTrue(AppDiagnostics.cameraLines(facts()).contains("HD capture switch: default (never changed)"))
    }

    @Test
    fun cameraFactsHoldNoPersonalData() {
        // The report names hardware and software levels only: no camera ids, no account, no location, no file names.
        val text = AppDiagnostics.cameraLines(facts(level = 1, focus = 8f, jpeg = "4000x3000", status = 0, version = 1L, hd = true))
        assertTrue(text.lines().filter { it.isNotBlank() }.all { it.startsWith("Back camera ") || it.startsWith("Scanner camera ") || it.startsWith("HD capture ") || it.startsWith("Google Play ") })
    }

    @Test
    fun buildFullReportIncludesDelimitersAndSections() {
        AppDiagnostics.recordEvent("ReportTest", "Triggering full report")
        val report = AppDiagnostics.buildFullReport(app)
        assertNotNull(report)
        assertTrue(report.contains("SCANANYTIME SYSTEM & DIAGNOSTIC REPORT"))
        assertTrue(report.contains("RECENT CRASH / UNCAUGHT EXCEPTION"))
        assertTrue(report.contains("IN-APP EVENT TRAIL"))
        assertTrue(report.contains("END OF REPORT"))
    }

    @Test
    fun generateReportFileCreatesFileInExports() {
        val file = AppDiagnostics.generateReportFile(app)
        assertTrue("Report file must exist", file.exists())
        assertTrue("Report file must have content", file.length() > 0)
        assertEquals("scanpro_issue_report.txt", file.name)
        val text = file.readText()
        assertTrue(text.contains("SCANANYTIME SYSTEM & DIAGNOSTIC REPORT"))
    }

    @Test
    fun contactSupportWithIssueGeneratesReportAndDelivers() {
        val delivery = kotlinx.coroutines.runBlocking { contactSupport(app, SupportTopic.ISSUE) }
        assertNotNull(delivery)
        val exportFile = File(app.cacheDir, "exports/scanpro_issue_report.txt")
        assertTrue("Exported diagnostic report file must exist after reporting an issue", exportFile.exists())
        val content = exportFile.readText()
        assertTrue(content.contains("ScanAnyTime ${BuildConfig.VERSION_NAME}"))
    }

    @Test
    fun reportIssueSubtitleMentionsAppLogs() {
        assertEquals("Report an issue", app.getString(R.string.settings_report_issue_title))
        val subtitle = app.getString(R.string.settings_report_issue_subtitle)
        assertTrue("Subtitle should mention app logs", subtitle.contains("App logs"))
    }
}
