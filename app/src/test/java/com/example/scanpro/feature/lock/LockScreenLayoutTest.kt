package com.example.scanpro.feature.lock

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The lock screen has no footer line since the owner's request of 2026-12-10 ("Private by design" removed, F546):
 * the brand mark, title, message and Unlock button stay, on screen at normal and at 200% text on a small phone.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class LockScreenLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun show(fontScale: Float) {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    LockScreen(onUnlock = {}, snackbarHostState = SnackbarHostState())
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
    }

    @Test
    fun noFooterAndTheUnlockButtonIsOnScreen() {
        show(1f)
        compose.onNodeWithText("Private by design").assertDoesNotExist()
        compose.onNodeWithText("Document Scanner-PDF Converter is locked").assertIsDisplayed()
        val button = compose.onNodeWithText("Unlock", useUnmergedTree = true).getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        assertTrue("Unlock button below the screen: $button", button.bottom <= root.bottom)
    }

    @Test
    fun atTheLargestTextTheScreenStillHasNoFooter() {
        show(2f)
        compose.onNodeWithText("Private by design").assertDoesNotExist()
        compose.onNodeWithText("Document Scanner-PDF Converter is locked").assertExists()
        compose.onNodeWithText("Unlock", useUnmergedTree = true).assertExists()
    }
}
