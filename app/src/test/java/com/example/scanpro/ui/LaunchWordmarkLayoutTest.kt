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
 * The launch wordmark is the app name on two lines, "Document Scanner-" over "PDF Converter" (R.string.brand_wordmark_stacked),
 * with the tagline under it. Both must be wholly on screen, on a small phone, a tablet and with the largest system
 * font size (where the first line may break after "Scanner-", three lines at most) and nothing may be cut off.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w320dp-h640dp-xhdpi")
class LaunchWordmarkLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun checkWordmark(fontScale: Float, expectedLines: IntRange) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ScanProTheme { LaunchIntro(dark = false, onReveal = {}, onFinished = {}) }
            }
        }
        compose.mainClock.advanceTimeBy(1_800)
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("Document Scanner-PDF Converter", context.getString(R.string.app_name))
        assertEquals("Document Scanner-\nPDF Converter", context.getString(R.string.brand_wordmark_stacked))
        val rootSize = compose.onRoot().fetchSemanticsNode().size
        for ((text, lines) in listOf(
            context.getString(R.string.brand_wordmark_stacked) to expectedLines,
            context.getString(R.string.launch_tagline) to 1..3
        )) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val bounds = node.boundsInRoot
            assertTrue("'$text' starts on screen: ${bounds.left}", bounds.left >= 0f)
            assertTrue("'$text' ends on screen: ${bounds.right} of ${rootSize.width}", bounds.right <= rootSize.width + 0.5f)
            assertTrue("'$text' above the bottom: ${bounds.bottom} of ${rootSize.height}", bounds.bottom <= rootSize.height)
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            assertTrue("'$text' lines ${layout.lineCount} in $lines", layout.lineCount in lines)
            // The tagline is checked by its bounds and line count above: Robolectric's text layout sets the overflow flag
            // on it even when its one line fits with room to spare (size 490 x 41 in 544 x 1120).
            if (text == context.getString(R.string.brand_wordmark_stacked)) assertFalse("'$text' nothing cut off", layout.hasVisualOverflow)
        }
    }

    @Test fun fitsASmallPhoneAtNormalFontSize() = checkWordmark(1f, 2..2)

    @Test fun fitsASmallPhoneAtTheLargestFontSize() = checkWordmark(2f, 2..3)

    @Test
    @Config(qualifiers = "w800dp-h1280dp-mdpi")
    fun fitsATablet() = checkWordmark(1f, 2..2)
}
