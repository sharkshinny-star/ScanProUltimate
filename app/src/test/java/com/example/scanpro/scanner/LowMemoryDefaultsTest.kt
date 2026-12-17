package com.example.scanpro.scanner

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.util.DeviceMemory
import com.example.scanpro.data.prefs.ScannerPrefs
import com.example.scanpro.scanner.ui.CameraScannerState
import com.example.scanpro.scanner.ui.startingHdCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W6-C: low-memory defaults (HD off by default) and Google's scanner failure remembered for the run. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LowMemoryDefaultsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clean() {
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun hdIsOffByDefaultOnlyOnALowMemoryPhoneAndAChoiceWins() {
        assertFalse(DeviceMemory.hdCaptureDefault(low = true))
        assertTrue(DeviceMemory.hdCaptureDefault(low = false))
        assertFalse(startingHdCapture(saved = null, lowMemory = true))
        assertTrue(startingHdCapture(saved = null, lowMemory = false))
        assertTrue("a choice already made wins", startingHdCapture(saved = true, lowMemory = true))
        assertFalse(startingHdCapture(saved = false, lowMemory = false))
    }

    @Test fun theLowMemoryRuleIsTheDocumentedOne() {
        val gb = 1_000_000_000L
        assertTrue("Android's low-RAM flag", DeviceMemory.classify(8 * gb, lowRamDevice = true, sdk = 34, heapClassMb = 512))
        assertTrue("a 3 GB phone", DeviceMemory.classify(2_900_000_000L, lowRamDevice = false, sdk = 34, heapClassMb = 256))
        assertFalse("a 4 GB phone", DeviceMemory.classify(3_700_000_000L, lowRamDevice = false, sdk = 34, heapClassMb = 256))
        assertTrue("Android 7 with a small heap", DeviceMemory.classify(4 * gb, lowRamDevice = false, sdk = 24, heapClassMb = 192))
        assertFalse("unknown RAM is not low", DeviceMemory.classify(0L, lowRamDevice = false, sdk = 34, heapClassMb = 256))
    }

    @Test fun theCameraStartsWithoutHdOnALowMemoryPhoneAndTheSwitchIsStillOffered() {
        DeviceMemory.withLowMemoryForTest(true) {
            val state = CameraScannerState(ScannerPrefs(context), freshInstall = true)
            assertFalse(state.hdCapture)
            assertTrue("the switch is still offered", state.hdOffered)
        }
        // The default is saved when it is applied, so a later update (no longer a fresh install) cannot flip it.
        assertEquals(false, context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).getBoolean("hd", true))
        DeviceMemory.withLowMemoryForTest(true) { assertFalse(CameraScannerState(ScannerPrefs(context), freshInstall = false).hdCapture) }
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        DeviceMemory.withLowMemoryForTest(false) { assertTrue(CameraScannerState(ScannerPrefs(context), freshInstall = true).hdCapture) }
        // The user switched HD on before: kept on a low-memory phone too.
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().putBoolean("hd", true).commit()
        DeviceMemory.withLowMemoryForTest(true) { assertTrue(CameraScannerState(ScannerPrefs(context), freshInstall = true).hdCapture) }
    }

    // R3-m6 (decided): an existing user (not a fresh install) on a low-memory phone keeps HD on, and nothing is saved.
    @Test fun anExistingUserOnALowMemoryPhoneKeepsHdOn() {
        context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        DeviceMemory.withLowMemoryForTest(true) {
            assertTrue(CameraScannerState(ScannerPrefs(context), freshInstall = false).hdCapture)
            assertTrue(CameraScannerState(ScannerPrefs(context)).hdCapture)
        }
        assertFalse("no choice is written for them", context.getSharedPreferences("scanner_prefs", Context.MODE_PRIVATE).contains("hd"))
        assertTrue(startingHdCapture(saved = null, lowMemory = true, freshInstall = false))
        assertFalse(startingHdCapture(saved = null, lowMemory = true, freshInstall = true))
    }

    // ---- Google's scanner that cannot open on this phone

    private val sender: IntentSender =
        PendingIntent.getActivity(context, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE).intentSender

    private class Backend(var intent: IntentSender?) : CompatScannerBackend {
        var starts = 0
        override fun playServicesAvailable() = true
        override fun checkModule(onResult: (Boolean?) -> Unit) = onResult(true)
        override fun installModule(onState: (ModuleState) -> Unit) = Unit
        override fun startIntent(onResult: (IntentSender?) -> Unit) { starts++; onResult(intent) }
    }

    @Test fun aFailureIsRememberedSoTheNextTapGoesStraightToTheCamera() {
        val session = CompatScannerSession()
        val backend = Backend(intent = null)
        var now = 1_000L
        val unavailable = mutableListOf<Int>()
        val camera = mutableListOf<Int>()
        val launched = mutableListOf<IntentSender>()
        fun flow() = CompatScannerFlow(
            backend, say = { }, launch = { launched += it }, session = session,
            unavailable = { unavailable += it }, openCameraInstead = { camera += it }, clock = { now }
        )
        flow().start()
        assertEquals("the first failure says so, with its button", listOf(R.string.main_compat_scanner_unavailable), unavailable)
        assertEquals(1, backend.starts)
        // The next taps do not wait for the same failure: straight to the camera, with the same message.
        now += 60_000
        flow().start()
        flow().start()
        assertEquals(1, backend.starts)
        assertEquals(listOf(R.string.main_compat_scanner_unavailable, R.string.main_compat_scanner_unavailable), camera)
        assertEquals(1, unavailable.size)
        // R3-m7: remembered for this run of the app only, not for a day; "Try Google again" forgets it at once.
        now += 7L * 24 * 60 * 60 * 1000
        flow().start()
        assertEquals("still remembered later in the same run", 1, backend.starts)
        session.forgetUnavailable()
        backend.intent = sender
        flow().start()
        assertEquals(2, backend.starts)
        assertEquals(listOf(sender), launched)
    }

    @Test fun withoutACameraHandlerTheMessageComesAtOnce() {
        val session = CompatScannerSession()
        val backend = Backend(intent = null)
        val unavailable = mutableListOf<Int>()
        fun flow() = CompatScannerFlow(backend, say = { }, launch = { }, session = session, unavailable = { unavailable += it }, clock = { 5L })
        flow().start()
        flow().start()
        assertEquals(1, backend.starts)
        assertEquals(2, unavailable.size)
    }

    @Test fun aLaunchThatFailsIsRememberedTooButOtherProblemsAreNot() {
        val session = CompatScannerSession()
        CompatScannerFlow(Backend(intent = sender), say = { }, launch = { error("no activity") }, session = session, clock = { 5L }).start()
        assertTrue(session.rememberedUnavailable())
        // No Play services or a download that failed say their own thing and are not remembered as "cannot open".
        val other = CompatScannerSession()
        val noPlay = object : CompatScannerBackend {
            override fun playServicesAvailable() = false
            override fun checkModule(onResult: (Boolean?) -> Unit) = Unit
            override fun installModule(onState: (ModuleState) -> Unit) = Unit
            override fun startIntent(onResult: (IntentSender?) -> Unit) = Unit
        }
        CompatScannerFlow(noPlay, say = { }, launch = { }, session = other, clock = { 5L }).start()
        assertFalse(other.rememberedUnavailable())
        session.forgetUnavailable()
        assertFalse(session.rememberedUnavailable())
    }
}
