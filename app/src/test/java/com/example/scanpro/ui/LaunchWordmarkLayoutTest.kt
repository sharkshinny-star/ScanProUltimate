package com.example.scanpro.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The launch wordmark is the app name from resources (ScanAnyTime, 11 letters at 40 sp). It must stay on one line,
 * wholly on screen, on a small phone, a tablet and with the largest system font size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w320dp-h640dp-xhdpi")
class LaunchWordmarkLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun checkWordmark(fontScale: Float) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ScanProTheme { LaunchIntro(dark = false, onReveal = {}, onFinished = {}) }
            }
        }
        compose.mainClock.advanceTimeBy(1_200)
        val name = ApplicationProvider.getApplicationContext<Application>().getString(R.string.app_name)
        assertEquals("ScanAnyTime", name)
        val node = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode()
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width
        val bounds = node.boundsInRoot
        assertTrue("starts on screen: ${bounds.left}", bounds.left >= 0f)
        assertTrue("ends on screen: ${bounds.right} of $rootWidth", bounds.right <= rootWidth + 0.5f)
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()
        assertEquals("one line", 1, layout.lineCount)
        assertFalse("nothing cut off", layout.hasVisualOverflow)
    }

    @Test fun fitsASmallPhoneAtNormalFontSize() = checkWordmark(1f)

    @Test fun fitsASmallPhoneAtTheLargestFontSize() = checkWordmark(2f)

    @Test
    @Config(qualifiers = "w800dp-h1280dp-mdpi")
    fun fitsATablet() = checkWordmark(1f)
}
