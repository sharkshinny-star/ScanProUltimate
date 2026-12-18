package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.sign.SignTextFields
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Add text dialog's body at 360 dp and 2x font: every font chip, "Match PDF" first, stays on screen (none cut off). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SignTextFieldsLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val density get() = ApplicationProvider.getApplicationContext<Application>().resources.displayMetrics.density

    @Test fun everyFontChipFitsInsideTheScreenAtTwiceTheFontSize() {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme {
                    var match by androidx.compose.runtime.remember { mutableStateOf(true) }
                    SignTextFields(
                        "12 Jan 2026", {}, Color.Black, {}, Typeface.DEFAULT, {}, match, { match = it }, true, Typeface.SERIF,
                        fonts = listOf("Sans" to Typeface.DEFAULT, "Serif" to Typeface.SERIF, "Mono" to Typeface.MONOSPACE, "Bold" to Typeface.DEFAULT_BOLD)
                    )
                }
            }
        }
        rule.waitForIdle()
        for (label in listOf("Match PDF", "Sans", "Serif", "Mono", "Bold")) {
            val box = rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            assertTrue("$label $box leaves the 360 dp screen", box.left >= 0f && box.right <= 360f * density + 1f)
        }
        val first = rule.onNodeWithText("Match PDF").fetchSemanticsNode().boundsInRoot
        val sans = rule.onNodeWithText("Sans").fetchSemanticsNode().boundsInRoot
        assertTrue("Match PDF is the first chip", first.top < sans.top || first.left < sans.left)
    }
}
