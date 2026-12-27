package com.example.scanpro.ui

import android.content.Context
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.core.text.AppLocale
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * lifecycle-1: Back on a first-run step returns to the intro instead of closing the app, and a cold start after leaving
 * "Allow access" partway (language chosen, welcome flag unset) returns there, never to the old welcome overlay.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class FirstRunBackTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app: Context get() = ApplicationProvider.getApplicationContext()
    private fun text(@StringRes id: Int) = app.getString(id)

    @Before
    fun animationsOff() {
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        // The settings DataStore is one instance per JVM, so an earlier test in the same fork can leave the app lock on
        // (AppLockAfterStoreTest does) or the welcome seen; either hides the first-run steps this test walks through.
        runBlocking { SettingsStore(app).run { setAppLock(false); setWelcomeUnseen() } }
    }

    @Test fun theStartStepRule() {
        assertEquals(FirstRunStep.LANGUAGE, FirstRunStep.start(needsPicker = true, welcomeSeen = false, cameraHintSeen = false))
        assertEquals("left on Allow access", FirstRunStep.PERMISSIONS, FirstRunStep.start(false, welcomeSeen = false, cameraHintSeen = false))
        assertEquals("still loading", FirstRunStep.APP, FirstRunStep.start(false, welcomeSeen = null, cameraHintSeen = false))
        assertEquals(FirstRunStep.APP, FirstRunStep.start(false, welcomeSeen = true, cameraHintSeen = false))
        assertEquals(FirstRunStep.APP, FirstRunStep.start(false, welcomeSeen = false, cameraHintSeen = true))
    }

    /** Lets the settings load on their own thread and the main thread catch up. */
    private fun settle() {
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        compose.waitForIdle()
    }

    private fun shown(@StringRes id: Int) = compose.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty()

    private fun back(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
            assertFalse("Back must not close the app on a first-run step", activity.isFinishing)
        }
        settle()
    }

    @Test fun backOnAFirstRunStepReturnsToTheIntroAndAColdStartSkipsTheWelcome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            settle()
            assertTrue("the language comes first, on its own", shown(R.string.language_picker_title))
            assertFalse(shown(R.string.intro_welcome_scan_title))
            compose.onNodeWithText(text(R.string.common_continue)).performClick()
            settle()
            assertTrue("then the intro", shown(R.string.intro_welcome_scan_title))
            assertFalse("the intro no longer carries the language", compose.onAllNodes(hasText("English")).fetchSemanticsNodes().isNotEmpty())
            assertTrue("the language counts as chosen", AppLocale.isChosen(app))

            // Back from the intro: the language, to choose another one.
            back(scenario)
            assertTrue("back on the language from the intro", shown(R.string.language_picker_title))
            compose.onNodeWithText(text(R.string.common_continue)).performClick()
            settle()

            // Allow access, then Back.
            compose.onNodeWithText(text(R.string.hint_skip)).performClick()
            settle()
            assertTrue("Allow access", shown(R.string.ui_permission_camera_title))
            back(scenario)
            assertTrue("back on the intro from Allow access", shown(R.string.intro_welcome_scan_title))

            // On to Allow access again, and the app is closed there (swiped away): no saved state survives.
            compose.onNodeWithText(text(R.string.hint_skip)).performClick()
            settle()
            assertTrue(shown(R.string.ui_permission_camera_title))
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            settle()
            assertTrue("a cold start returns to Allow access", shown(R.string.ui_permission_camera_title))
            assertFalse("the old welcome overlay never comes back", shown(R.string.welcome_ready_title))
        }
    }
}
