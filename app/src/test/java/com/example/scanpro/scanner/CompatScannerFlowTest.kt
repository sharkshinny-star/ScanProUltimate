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
        var installStates: List<ModuleState> = listOf(ModuleState.COMPLETED),
        var intent: IntentSender? = null,
        var throwOn: String? = null
    ) : CompatScannerBackend {
        val calls = mutableListOf<String>()
        override fun playServicesAvailable(): Boolean { calls += "play"; if (throwOn == "play") error("boom"); return playServices }
        override fun checkModule(onResult: (Boolean?) -> Unit) { calls += "check"; if (throwOn == "check") error("boom"); onResult(moduleThere) }
        var pendingInstall: ((ModuleState) -> Unit)? = null
        /** When true the install reports nothing until the test calls [report]. */
        var asynchronous = false
        override fun installModule(onState: (ModuleState) -> Unit) {
            calls += "install"; if (throwOn == "install") error("boom")
            if (asynchronous) pendingInstall = onState else installStates.forEach(onState)
        }
        fun report(state: ModuleState) = pendingInstall!!.invoke(state)
        override fun startIntent(onResult: (IntentSender?) -> Unit) { calls += "start"; if (throwOn == "start") error("boom"); onResult(intent) }
    }

    private class Outcome { val said = mutableListOf<Int>(); val launched = mutableListOf<IntentSender>() }

    private fun run(fake: Fake, launchFails: Boolean = false): Outcome {
        val out = Outcome()
        CompatScannerFlow(fake, say = { out.said += it }, launch = { if (launchFails) error("no activity") else out.launched += it }).start()
        return out
    }

    @Test fun playServicesTurnedOffIsNotCalledMissing() {
        val fake = object : CompatScannerBackend by Fake(playServices = false, intent = sender) { override fun playServicesFixable() = true }
        val said = mutableListOf<Int>()
        CompatScannerFlow(fake, say = { said += it }, launch = { error("not opened") }).start()
        assertEquals(listOf(R.string.main_compat_scanner_play_services_off), said)
    }

    /** F1039: out of date or turned off, Google's own fix is offered and the message leads to ScanAnyTime Scanner as well. */
    @Test fun playServicesOutOfDateOfferTheFixAndTheWayOn() {
        var offered = 0
        val fake = object : CompatScannerBackend by Fake(playServices = false, intent = sender) {
            override fun playServicesFixable() = true
            override fun offerFix(): Boolean { offered++; return true }
        }
        val waiting = mutableListOf<Int>()
        CompatScannerFlow(fake, say = { error("no dead end") }, launch = { error("not opened") }, waiting = { waiting += it }).start()
        assertEquals(1, offered)
        assertEquals(listOf(R.string.main_compat_scanner_play_services_off), waiting)
    }

    @Test fun playServicesBeingUpdatedAreWaitedFor() {
        val fake = object : CompatScannerBackend by Fake(playServices = false, intent = sender) {
            override fun playServicesFixable() = true
            override fun playServicesUpdating() = true
            override fun offerFix(): Boolean = error("nothing to fix")
        }
        val waiting = mutableListOf<Int>()
        CompatScannerFlow(fake, say = { error("no dead end") }, launch = { error("not opened") }, waiting = { waiting += it }).start()
        assertEquals(listOf(R.string.main_compat_scanner_download_pending), waiting)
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
        val fake = Fake(moduleThere = false, installStates = listOf(ModuleState.FAILED), intent = sender)
        val out = run(fake)
        assertEquals(listOf(R.string.main_compat_scanner_downloading, R.string.main_compat_scanner_download_failed), out.said)
        assertTrue(out.launched.isEmpty())
        assertTrue("start" !in fake.calls)
    }

    /** T54-03: an accepted install request is not an installed component. */
    @Test fun theScannerOpensOnlyWhenTheDownloadReportsCompletedNotWhenItIsMerelyUnderway() {
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it }).start()
        assertTrue("nothing opens while the install is only requested", out.launched.isEmpty())
        fake.report(ModuleState.DOWNLOADING)
        fake.report(ModuleState.DOWNLOADING)
        assertTrue("nor while it is downloading", out.launched.isEmpty())
        assertTrue("start" !in fake.calls)
        fake.report(ModuleState.COMPLETED)
        assertEquals(listOf(sender), out.launched)
    }

    @Test fun alreadyInstalledOpensAtOnce() {
        val fake = Fake(moduleThere = false, installStates = listOf(ModuleState.ALREADY_INSTALLED), intent = sender)
        assertEquals(listOf(sender), run(fake).launched)
    }

    @Test fun aCanceledOrFailedDownloadOpensNothingAndSaysSo() {
        for (state in listOf(ModuleState.CANCELED, ModuleState.FAILED)) {
            val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
            val out = Outcome()
            CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it }).start()
            fake.report(state)
            assertTrue(out.launched.isEmpty())
            assertEquals(R.string.main_compat_scanner_download_failed, out.said.last())
        }
    }

    /** T54-05: a persistent notice while downloading, and a second tap does not start a second download. */
    @Test fun aDownloadShowsANoticeUntilItEndsAndRepeatTapsAreIgnored() {
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        var began = 0
        var ended = 0
        val flow = CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it },
            notice = object : DownloadNotice { override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) { began++ }; override fun end() { ended++ } })
        flow.start()
        flow.start()
        flow.start()
        assertEquals(1, began)
        assertEquals("one install request only", 1, fake.calls.count { it == "install" })
        assertEquals(2, out.said.count { it == R.string.main_compat_scanner_download_pending })
        fake.report(ModuleState.COMPLETED)
        assertEquals(1, ended)
        assertEquals(1, out.launched.size)
    }

    /** The first use on a slow connection: each message while it waits has a way out, and it never opens over another screen. */
    @Test fun aDownloadOffersTheOtherScannerAndDoesNotOpenOverAnotherScreen() {
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        val waiting = mutableListOf<Int>()
        var screen = "home"
        var open: (() -> Unit)? = null
        val flow = CompatScannerFlow(
            fake, say = { out.said += it }, launch = { out.launched += it }, waiting = { waiting += it }, place = { screen }, ready = { open = it }
        )
        flow.start()
        flow.start()
        assertEquals(listOf(R.string.main_compat_scanner_downloading, R.string.main_compat_scanner_download_pending), waiting)
        assertTrue("nothing is said without a way out", out.said.isEmpty())
        screen = "camera"
        fake.report(ModuleState.COMPLETED)
        assertTrue("not over the camera", out.launched.isEmpty())
        open!!()
        assertEquals("opened when asked for", 1, out.launched.size)
    }

    @Test fun stoppingTheNoticeIgnoresTheDownloadAndAllowsANewTry() {
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        var stop: () -> Unit = {}
        val flow = CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it },
            notice = object : DownloadNotice { override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) { stop = onStopped }; override fun end() = Unit })
        flow.start()
        val first = fake.pendingInstall!!
        stop()
        first(ModuleState.COMPLETED) // a late report of the stopped download
        assertTrue("a stopped download does not open the scanner", out.launched.isEmpty())
        flow.start()
        assertEquals("a new try is allowed", 2, fake.calls.count { it == "install" })
    }

    /** T55-02: a download that goes on for two minutes is given up with a "check your connection" message, and a new try is allowed. */
    @Test fun aDownloadThatTimesOutSaysSoIgnoresLateNewsAndAllowsANewTry() {
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        var timeOut: () -> Unit = {}
        val flow = CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it },
            notice = object : DownloadNotice { override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) { timeOut = onTimeout }; override fun end() = Unit })
        flow.start()
        val first = fake.pendingInstall!!
        timeOut()
        assertEquals(R.string.main_compat_scanner_download_failed, out.said.last())
        first(ModuleState.COMPLETED)
        assertTrue("a download given up on does not open the scanner later", out.launched.isEmpty())
        flow.start()
        assertEquals("a new try is allowed", 2, fake.calls.count { it == "install" })
    }

    /**
     * T55-12: the activity is recreated (rotation, theme or language change) while the component downloads. The new
     * activity's flow shares the process-wide session: it starts no second download or notice, and the news of the running
     * one opens the scanner through the NEW activity.
     */
    @Test fun aRecreatedActivityReattachesToTheRunningDownload() {
        val session = CompatScannerSession()
        val fake1 = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out1 = Outcome()
        var noticesBegun = 0
        var noticesEnded = 0
        val notice = object : DownloadNotice {
            override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) { noticesBegun++ }
            override fun end() { noticesEnded++ }
        }
        val first = CompatScannerFlow(fake1, say = { out1.said += it }, launch = { out1.launched += it }, notice = notice, session = session)
        first.start()
        assertEquals(1, noticesBegun)
        // Rotation: the old activity goes, a new one is made with its own flow and backend.
        first.detach()
        val fake2 = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out2 = Outcome()
        val second = CompatScannerFlow(fake2, say = { out2.said += it }, launch = { out2.launched += it }, notice = notice, session = session)
        // The user taps Scan in the new activity: it is seen as the running download, no second request or notice.
        second.start()
        assertEquals(listOf(R.string.main_compat_scanner_download_pending), out2.said)
        assertTrue("no second install request", "install" !in fake2.calls)
        assertEquals(1, noticesBegun)
        // The original download finishes: the scanner opens through the new activity, never the old one.
        fake1.report(ModuleState.COMPLETED)
        assertEquals(listOf(sender), out2.launched)
        assertTrue(out1.launched.isEmpty())
        assertEquals(1, noticesEnded)
    }

    @Test fun aDownloadThatFinishesWithNoActivityAttachedJustEndsAndTheNextTapOpens() {
        val session = CompatScannerSession()
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        val out = Outcome()
        var ended = 0
        val flow = CompatScannerFlow(fake, say = { out.said += it }, launch = { out.launched += it },
            notice = object : DownloadNotice { override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) = Unit; override fun end() { ended++ } }, session = session)
        flow.start()
        flow.detach()
        fake.report(ModuleState.COMPLETED)
        assertTrue("nothing opens on a destroyed activity", out.launched.isEmpty())
        assertEquals(1, ended)
        assertTrue(!session.downloading)
        // Back in the app, a new activity: the component is there now, so one tap opens the scanner.
        val fake2 = Fake(moduleThere = true, intent = sender)
        val out2 = Outcome()
        CompatScannerFlow(fake2, say = { out2.said += it }, launch = { out2.launched += it }, session = session).start()
        assertEquals(listOf(sender), out2.launched)
    }

    @Test fun aTimeoutAfterRecreationIsToldByTheNewActivity() {
        val session = CompatScannerSession()
        val fake = Fake(moduleThere = false, intent = sender).apply { asynchronous = true }
        var timeOut: () -> Unit = {}
        val notice = object : DownloadNotice { override fun begin(onStopped: () -> Unit, onTimeout: () -> Unit) { timeOut = onTimeout }; override fun end() = Unit }
        val first = CompatScannerFlow(fake, say = {}, launch = {}, notice = notice, session = session)
        first.start()
        first.detach()
        val out2 = Outcome()
        CompatScannerFlow(Fake(intent = sender), say = { out2.said += it }, launch = {}, session = session)
        timeOut()
        assertEquals(R.string.main_compat_scanner_download_failed, out2.said.last())
        assertTrue(!session.downloading)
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

    @Test fun unavailableGoesToItsOwnHandlerSoTheAppCanOfferTheCamera() {
        for (launchFails in listOf(false, true)) {
            val said = mutableListOf<Int>(); val unavailable = mutableListOf<Int>()
            CompatScannerFlow(
                Fake(intent = if (launchFails) sender else null),
                say = { said += it },
                launch = { error("no activity") },
                unavailable = { unavailable += it }
            ).start()
            assertEquals("launch fails: $launchFails", listOf(R.string.main_compat_scanner_unavailable), unavailable)
            assertTrue("not said twice", said.isEmpty())
        }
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
    @org.junit.Test fun asksForJpegPagesInFullModeWithGalleryImportAndAHundredPages() {
        val expected = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        assertEquals(expected, compatScannerOptions())
    }

    @org.junit.Test fun doesNotAskForAPdf() {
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

    /** Google's FULL mode has cleaned the pages, so the app starts them as Original instead of cleaning them twice. */
    @org.junit.Test fun googlePagesStartAsOriginal() =
        assertEquals(com.example.scanpro.model.PageFilter.ORIGINAL, GOOGLE_PAGE_FILTER)
}


/** T55-08: the scanner's pages go through the app-lock import queue like every other outside import. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScannerResultImportTest {
    private val page = android.net.Uri.parse("file:///scan/1.jpg")

    @org.junit.Test fun theImportWaitsInTheQueueUntilTheLibraryIsUnlocked() {
        val queued = mutableListOf<() -> Unit>()
        val imported = mutableListOf<List<android.net.Uri>>()
        importScannerResult(listOf(page), noPages = { error("pages came") }, submit = { queued += it }, import = { pages -> imported += pages })
        assertTrue("nothing is imported while the library is locked", imported.isEmpty())
        assertEquals(1, queued.size)
        queued.single()() // unlocked
        assertEquals(listOf(listOf(page)), imported)
    }

    @org.junit.Test fun nothingReturnedSaysSoAndQueuesNothing() {
        var said = 0
        importScannerResult(emptyList(), noPages = { said++ }, submit = { error("queued") }, import = { _ -> error("imported") })
        assertEquals(1, said)
    }
}

/** T54-02: Scan never dead-ends on a phone without Google Play services. */
class ScanRoutingTest {
    private class Taps { var camera = 0; var mlKit = 0; var said = 0 }

    private fun tap(engine: com.example.scanpro.model.ScannerEngine, play: Boolean, notice: OnceNotice, taps: Taps) =
        startScan(engine, play, notice, explainNativeUsed = { taps.said++ }, openCamera = { taps.camera++ }, openMlKit = { taps.mlKit++ })

    @org.junit.Test fun noPlayServicesWithMlKitOpensTheCameraAndSaysSoOnlyOnce() {
        val taps = Taps(); val notice = OnceNotice()
        repeat(3) { tap(com.example.scanpro.model.ScannerEngine.GOOGLE_ML_KIT, false, notice, taps) }
        assertEquals("Scan reaches the camera every time", 3, taps.camera)
        assertEquals(0, taps.mlKit)
        assertEquals("said once", 1, taps.said)
    }

    @org.junit.Test fun withPlayServicesMlKitStaysMlKit() {
        val taps = Taps()
        tap(com.example.scanpro.model.ScannerEngine.GOOGLE_ML_KIT, true, OnceNotice(), taps)
        assertEquals(1, taps.mlKit); assertEquals(0, taps.camera); assertEquals(0, taps.said)
    }

    @org.junit.Test fun aPlainScanRequestFollowsTheEngineLikeTheScanButton() {
        val google = com.example.scanpro.model.ScannerEngine.GOOGLE_ML_KIT
        val native = com.example.scanpro.model.ScannerEngine.SCANPRO_NATIVE
        // Launcher shortcut, widget Scan and Quick Settings tile send no mode.
        assertEquals(ScanDestination.ML_KIT, scanRequestDestination("", google, playServicesAvailable = true))
        assertEquals(ScanDestination.NATIVE_CAMERA, scanRequestDestination("", google, playServicesAvailable = false))
        assertEquals(ScanDestination.NATIVE_CAMERA, scanRequestDestination("", native, playServicesAvailable = true))
        for (play in listOf(true, false)) for (engine in listOf(google, native)) {
            assertEquals(scanDestination(engine, play), scanRequestDestination("", engine, play))
        }
    }

    @org.junit.Test fun aRequestForAScannerModeStaysOnTheCamera() {
        val google = com.example.scanpro.model.ScannerEngine.GOOGLE_ML_KIT
        // The widget's ID card, and any Book, Text or QR request: ScanAnyTime Scanner modes the Google scanner lacks.
        for (mode in listOf("ID_CARD", "BOOK", "TEXT", com.example.scanpro.navigation.ScanProDestinations.CAMERA_QR)) {
            assertEquals(mode, ScanDestination.NATIVE_CAMERA, scanRequestDestination(mode, google, playServicesAvailable = true))
        }
    }

    @org.junit.Test fun theCameraOffersGoogleAiOnlyForAPlainNewScanWithNothingShot() {
        assertTrue(cameraOffersGoogleScanner(playServicesReady = true, scanHasTarget = false, pagesShot = 0))
        // Add page, Retake, a tool or shared photos: the result would go to a new document instead.
        org.junit.Assert.assertFalse(cameraOffersGoogleScanner(playServicesReady = true, scanHasTarget = true, pagesShot = 0))
        // Leaving the camera discards the pages already shot.
        org.junit.Assert.assertFalse(cameraOffersGoogleScanner(playServicesReady = true, scanHasTarget = false, pagesShot = 2))
        org.junit.Assert.assertFalse(cameraOffersGoogleScanner(playServicesReady = false, scanHasTarget = false, pagesShot = 0))
    }

    @org.junit.Test fun theNativeEngineAlwaysOpensTheCameraWithoutAnyNotice() {
        for (play in listOf(true, false)) {
            val taps = Taps()
            tap(com.example.scanpro.model.ScannerEngine.SCANPRO_NATIVE, play, OnceNotice(), taps)
            assertEquals(1, taps.camera); assertEquals(0, taps.said); assertEquals(0, taps.mlKit)
        }
    }
}
