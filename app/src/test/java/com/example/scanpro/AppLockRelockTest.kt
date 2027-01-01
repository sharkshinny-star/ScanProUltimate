package com.example.scanpro

import android.app.KeyguardManager
import androidx.biometric.BiometricManager
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * L1 (review round 2) through the ViewModel the activity reports to: with "Lock after: Immediately", the app's own
 * picker, share sheet, settings link and a configuration change keep it open; Home, another app and screen off lock;
 * a restart always locks.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppLockRelockTest : RepositoryTestBase() {
    private lateinit var vmScope: CoroutineScope
    private lateinit var settings: SettingsStore

    @Before
    fun setUpScope() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        settings = SettingsStore(context)
        runBlocking {
            settings.setAppLock(true)
            settings.setAppLockAfter(LockAfter.IMMEDIATELY)
        }
    }

    @After
    fun tearDownScope() {
        vmScope.cancel()
        Dispatchers.resetMain()
    }

    private fun newViewModel(): AppViewModel = runBlocking {
        val library = DocumentLibrary(repository, vmScope)
        val operations = OperationRunner(context, library, vmScope, AppNotifications(context, settings))
        AppViewModel(FolderLock(settings, vmScope), context, repository, settings, operations, library).also { vm ->
            withTimeout(5_000) {
                vm.appLockEnabled.first { it == true }
                vm.appLockAfter.first { it == LockAfter.IMMEDIATELY }
            }
        }
    }

    private fun AppViewModel.unlocked() = sessionUnlocked.value

    @Test
    fun ownTripsAndConfigurationChangesKeepItOpenAndRealLeavesLock() {
        val vm = newViewModel()
        assertFalse("a start of the app is locked", vm.unlocked())
        vm.markUnlocked()

        // Picker, share sheet or settings link: the activity reports the stop as its own trip.
        vm.onAppStopped(100_000, ownLaunch = true); vm.onAppStarted(115_000)
        assertTrue("own picker", vm.unlocked())
        // Rotation or font size: the activity is recreated.
        vm.onStoppedForConfigurationChange(); vm.onAppStarted(115_100)
        assertTrue("configuration change", vm.unlocked())

        // Home, or another app from Recents.
        vm.onAppStopped(200_000); vm.onAppStarted(200_300)
        assertFalse("Home", vm.unlocked())
        vm.markUnlocked()

        // The screen went off while the picker was open.
        vm.onAppStopped(300_000, ownLaunch = true); vm.onScreenOff(); vm.onAppStarted(320_000)
        assertFalse("screen off", vm.unlocked())
    }

    @Test
    fun aRestartAlwaysLocks() {
        val first = newViewModel()
        first.markUnlocked()
        assertTrue(first.unlocked())
        // The process ended (or the activity finished for good): a new ViewModel starts locked, whatever happened before.
        assertFalse(newViewModel().unlocked())
    }

    /** F885: why the unlock failed was an ordinary message, and those wait behind the lock: a tap on Unlock did nothing. */
    @Test
    fun aProblemWithTheUnlockIsForTheLockScreenAndGoesWithTheUnlock() {
        val vm = newViewModel()
        vm.showUnlockProblem("Too many attempts")
        assertEquals("Too many attempts", vm.unlockProblem.value)
        assertEquals("not among the messages that wait for the unlock", null, vm.message.value)
        vm.markUnlocked()
        assertEquals("not said again the next time it locks", null, vm.unlockProblem.value)
    }

    /** oem-security-2: with no screen lock, Android 12+ may report the weak sensor's error instead of "none enrolled". */
    @Test
    fun aMissingScreenLockIsRecognisedWhateverTheSensorReports() {
        val sensorErrors = listOf(
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED
        )
        sensorErrors.forEach { code ->
            assertEquals("code $code, no screen lock", UnlockReadiness.NO_SCREEN_LOCK, unlockReadiness(code, deviceSecure = false))
            assertEquals("code $code, screen lock set", UnlockReadiness.UNAVAILABLE, unlockReadiness(code, deviceSecure = true))
        }
        listOf(true, false).forEach { secure ->
            assertEquals(
                UnlockReadiness.NO_SCREEN_LOCK,
                unlockReadiness(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, secure)
            )
            assertEquals(UnlockReadiness.PROMPT, unlockReadiness(BiometricManager.BIOMETRIC_SUCCESS, secure))
        }
    }

    @Test
    fun screenLockIsReadFromTheDevice() {
        val keyguard = shadowOf(context.getSystemService(KeyguardManager::class.java))
        keyguard.setIsDeviceSecure(true)
        assertTrue(hasScreenLock(context))
        keyguard.setIsDeviceSecure(false)
        assertFalse(hasScreenLock(context))
    }
}
