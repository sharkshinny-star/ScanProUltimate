package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.LockAfter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** U21: with no stored choice "Lock after" is 30 s (the old fixed time, so existing users see no change); each choice is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppLockAfterStoreTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun defaultIsThirtySecondsAndEachChoiceIsKept() = runBlocking {
        val store = SettingsStore(context)
        assertEquals(LockAfter.SECONDS_30, store.appLockAfter.first())
        LockAfter.entries.forEach { choice ->
            store.setAppLockAfter(choice)
            assertEquals(choice, store.appLockAfter.first())
        }
        // Switching the lock off and on keeps the choice.
        store.setAppLockAfter(LockAfter.MINUTES_5)
        store.setAppLock(false)
        store.setAppLock(true)
        assertEquals(LockAfter.MINUTES_5, store.appLockAfter.first())
    }
}
