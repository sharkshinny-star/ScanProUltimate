package com.example.scanpro.ui

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** DOC-1: the first-run Continue button grows with the text size instead of clipping its label. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class LanguagePickerLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val label get() = ApplicationProvider.getApplicationContext<Application>().getString(R.string.common_continue)

    private fun render(fontScale: Float) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { LanguagePickerScreen(initial = "en", onChosen = {}) }
            }
        }
        compose.waitForIdle()
    }

    private fun heights(): Pair<Float, Float> {
        val d = compose.density.density
        val button = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.height / d
        val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height / d
        return button to text
    }

    @Test fun continueButtonGrowsToHoldItsLabelAtDoubleTextSize() {
        render(2f)
        val (button, text) = heights()
        assertTrue("button $button dp at least 52", button >= 51.5f)
        // One label line is about 37.3 dp at double size; a clipped label is squeezed to 36 dp.
        assertTrue("label $text dp is a whole line, not clipped", text >= 37f)
        assertTrue("button $button dp is taller than 52", button > 52.5f)
        assertTrue("button $button dp holds label $text dp plus 16 dp padding", button >= text + 16f - 0.5f)
    }

    @Test fun continueButtonStaysFiftyTwoDpAtNormalTextSize() {
        render(1f)
        assertEquals(52f, heights().first, 0.5f)
    }

    /** first-run-permissions-4: TalkBack heading navigation finds the title of the first screen a new user sees. */
    @Test fun titleIsAHeading() {
        render(1f)
        val title = ApplicationProvider.getApplicationContext<Application>().getString(R.string.language_picker_title)
        compose.onNodeWithText(title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    /** Owner's request, 2026-12-27: the language comes first, and a tap answers in the language tapped. */
    @Test fun aTapOnALanguageSaysTheTitleAndContinueInIt() {
        render(1f)
        val app = ApplicationProvider.getApplicationContext<Application>()
        for ((tag, name) in com.example.scanpro.core.text.AppLocale.SUPPORTED) {
            compose.onNodeWithText(name).performScrollTo().performClick()
            compose.waitForIdle()
            val words = app.createConfigurationContext(
                android.content.res.Configuration(app.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(tag)) }
            )
            compose.onNodeWithText(words.getString(R.string.language_picker_title)).assertExists()
            val button = compose.onNodeWithText(words.getString(R.string.common_continue)).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag: Continue $button on the screen", button.bottom <= 800f * compose.density.density + 1)
        }
    }
}
