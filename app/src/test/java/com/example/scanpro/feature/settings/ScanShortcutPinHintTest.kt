package com.example.scanpro.feature.settings

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Xiaomi's launcher accepts a pin request and then does nothing while its own shortcut permission is off. The tap must
 * then get a hint; a launcher that shows its dialog, or pins straight away, must not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class ScanShortcutPinHintTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private class FakeWindow : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
    }
    private val window = FakeWindow()

    private fun tapRow(pin: (Context) -> Boolean) {
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) { ScanProTheme { ShortcutsPage(pinScanShortcut = pin) } }
        }
        compose.onNodeWithText(text(R.string.settings_scan_shortcut_title)).performClick()
        compose.waitForIdle()
    }

    private fun waitForAnswer() {
        compose.mainClock.advanceTimeBy(PIN_ANSWER_MILLIS + 200)
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)
    private fun hintShown() = compose.onAllNodesWithText(text(R.string.settings_pin_no_icon_hint)).fetchSemanticsNodes().isNotEmpty()

    @Test fun onlyAnAcceptedRequestWithNoAnswerGetsTheHint() {
        for (accepted in listOf(false, true)) for (lostFocus in listOf(false, true)) for (pinned in listOf(false, true)) {
            assertEquals(
                "accepted=$accepted lostFocus=$lostFocus pinned=$pinned",
                accepted && !lostFocus && !pinned,
                shouldHintAboutPin(accepted, lostFocus, pinned)
            )
        }
    }

    @Test fun silentlyDroppedRequestShowsTheHintAndOpensAppInfo() {
        tapRow { true }
        assertFalse("The launcher still has time to answer", hintShown())
        waitForAnswer()
        compose.onNodeWithText(text(R.string.settings_pin_no_icon_hint)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.settings_open_app_info)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertFalse(hintShown())
        val opened = shadowOf(context).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:${context.packageName}", opened.dataString)
    }

    @Test fun launcherDialogClosedQuicklyGivesNoHint() {
        tapRow { true }
        window.isWindowFocused = false
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        window.isWindowFocused = true
        waitForAnswer()
        assertFalse(hintShown())
    }

    @Test fun shortcutPinnedWithoutADialogGivesNoHint() {
        // Robolectric's launcher pins at once.
        tapRow(HomeScreenPins::pinScanShortcut)
        assertTrue(HomeScreenPins.isScanShortcutPinned(context))
        waitForAnswer()
        assertFalse(hintShown())
    }

    @Test fun refusedRequestKeepsItsMessageAndGetsNoHint() {
        tapRow { false }
        assertEquals(text(R.string.settings_pin_not_accepted), ShadowToast.getTextOfLatestToast())
        waitForAnswer()
        assertFalse(hintShown())
    }
}
