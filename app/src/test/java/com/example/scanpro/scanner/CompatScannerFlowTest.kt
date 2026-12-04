package com.example.scanpro.scanner

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T51: the compatibility scanner never crashes or dead-ends on a phone without Play services or without its component. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CompatScannerFlowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val sender: IntentSender = PendingIntent.getActivity(app, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE).intentSender

    private class Fake(
        var playServices: Boolean = true,
        var moduleThere: Boolean? = true,
        var installWorks: Boolean = true,
        var intent: IntentSender? = null,
        var throwOn: String? = null
    ) : CompatScannerBackend {
        val calls = mutableListOf<String>()
        override fun playServicesAvailable(): Boolean { calls += "play"; if (throwOn == "play") error("boom"); return playServices }
        override fun checkModule(onResult: (Boolean?) -> Unit) { calls += "check"; if (throwOn == "check") error("boom"); onResult(moduleThere) }
        override fun installModule(onResult: (Boolean) -> Unit) { calls += "install"; if (throwOn == "install") error("boom"); onResult(installWorks) }
        override fun startIntent(onResult: (IntentSender?) -> Unit) { calls += "start"; if (throwOn == "start") error("boom"); onResult(intent) }
    }

    private class Outcome { val said = mutableListOf<Int>(); val launched = mutableListOf<IntentSender>() }

    private fun run(fake: Fake, launchFails: Boolean = false): Outcome {
        val out = Outcome()
        CompatScannerFlow(fake, say = { out.said += it }, launch = { if (launchFails) error("no activity") else out.launched += it }).start()
        return out
    }

    @Test fun withoutPlayServicesItSaysSoAndTouchesNothingElse() {
        val fake = Fake(playServices = false, intent = sender)
        val out = run(fake)
        assertEquals(listOf(R.string.main_compat_scanner_no_play_services), out.said)
        assertEquals(listOf("play"), fake.calls)
        assertTrue(out.launched.isEmpty())
    }

    @Test fun aPlayServicesCheckThatThrowsCountsAsUnavailable() {
        val out = run(Fake(throwOn = "play", intent = sender))
        assertEquals(listOf(R.string.main_compat_scanner_no_play_services), out.said)
    }

    @Test fun whenEverythingIsThereTheScannerOpens() {
        val fake = Fake(intent = sender)
        val out = run(fake)
        assertEquals(listOf(sender), out.launched)
        assertTrue(out.said.isEmpty())
        assertEquals(listOf("play", "check", "start"), fake.calls)
    }

    @Test fun aMissingComponentIsDownloadedWithAMessageThenTheScannerOpens() {
        val fake = Fake(moduleThere = false, intent = sender)
        val out = run(fake)
        assertEquals(listOf(R.string.main_compat_scanner_downloading), out.said)
        assertEquals(listOf(sender), out.launched)
        assertEquals(listOf("play", "check", "install", "start"), fake.calls)
    }

    @Test fun aFailedDownloadSaysWhatToDoAndDoesNotOpenAnything() {
        val fake = Fake(moduleThere = false, installWorks = false, intent = sender)
        val out = run(fake)
        assertEquals(listOf(R.string.main_compat_scanner_downloading, R.string.main_compat_scanner_download_failed), out.said)
        assertTrue(out.launched.isEmpty())
        assertTrue("start" !in fake.calls)
    }

    @Test fun whenTheComponentCannotBeCheckedItIsTriedAnyway() {
        val out = run(Fake(moduleThere = null, intent = sender))
        assertEquals(listOf(sender), out.launched)
    }

    @Test fun noStartIntentGivesTheUnavailableMessage() {
        val out = run(Fake(intent = null))
        assertEquals(listOf(R.string.main_compat_scanner_unavailable), out.said)
        assertTrue(out.launched.isEmpty())
    }

    @Test fun aLaunchThatThrowsGivesTheUnavailableMessageNotACrash() {
        val out = run(Fake(intent = sender), launchFails = true)
        assertEquals(listOf(R.string.main_compat_scanner_unavailable), out.said)
    }

    @Test fun anyStepThatThrowsEndsInAMessage() {
        for (step in listOf("check", "install", "start")) {
            val out = run(Fake(moduleThere = if (step == "install") false else true, intent = sender, throwOn = step))
            assertTrue("$step: said ${out.said}", out.said.isNotEmpty())
            assertNull(out.launched.firstOrNull())
        }
    }
}

/** T51: the scanner is asked for only what the app uses. */
class CompatScannerOptionsTest {
    @org.junit.Test fun asksForJpegPagesInBaseModeWithGalleryImportAndAHundredPages() {
        val expected = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .build()
        assertEquals(expected, compatScannerOptions())
    }

    @org.junit.Test fun noLongerAsksForAPdfOrTheScannersOwnFilters() {
        val before = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(
                com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        org.junit.Assert.assertNotEquals(before, compatScannerOptions())
    }
}
