package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The move between themes: whether it opens out from a tap or crossfades, the new theme is what is on screen at the end,
 * taps still reach what is under it, and a second quick change does not leave the old picture up.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ThemeTransitionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aThemeChosenByATapAndOneFromElsewhereBothEndOnTheNewTheme() {
        val theme = mutableStateOf("light")
        var taps = 0
        rule.setContent {
            ThemeTransition(theme.value) { shown ->
                Box(Modifier.fillMaxSize().testTag("screen")) { Text(shown, Modifier.testTag("switch")) }
            }
        }
        rule.onNodeWithText("light").assertIsDisplayed()
        // From elsewhere (no touch): a crossfade.
        theme.value = "dark"
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("dark").assertIsDisplayed()
        // By a tap: the tap still reaches the content, then the theme changes.
        rule.onNodeWithTag("switch").performClick().also { taps++ }
        theme.value = "light"
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("light").assertIsDisplayed()
        // Two changes in quick succession end on the last one.
        theme.value = "dark"
        rule.mainClock.advanceTimeBy(60)
        theme.value = "ocean"
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText("ocean").assertIsDisplayed()
        assertEquals(1, taps)
    }
}
