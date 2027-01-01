package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.feature.tools.sign.SignFonts
import com.example.scanpro.feature.tools.sign.SignTextBody
import com.example.scanpro.feature.tools.sign.needsSystemFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI-3: the typed-signature body at 360x640, font scale 1 and 2: four font cards, each with the typed name, all inside the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class SignTextDialogTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun check(text: String, scale: Float) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                MaterialTheme { SignTextBody(text, {}, Color.Black, {}, SignFonts.first().id, {}, false, {}, false, false, {}) }
            }
        }
        rule.waitForIdle()
        for (font in SignFonts) {
            val box = rule.onNodeWithText(font.name).fetchSemanticsNode().boundsInRoot
            assertTrue("${font.name} $box leaves the 360 dp screen", box.left >= 0f && box.right <= 360f * 3f + 1f)
        }
        // The field, the preview and four cards each show the typed name.
        assertEquals(6, rule.onAllNodesWithText(text).fetchSemanticsNodes().size)
        rule.onNodeWithText(ctx.getString(R.string.sign_type_save)).assertExists()
    }

    @Test fun cardsRenderAtNormalFontEnglish() = check("Asha Rao", 1f)
    @Test fun cardsRenderAtDoubleFontEnglish() = check("Asha Rao", 2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi")
    fun cardsRenderInTamilAtDoubleFont() {
        check("ஆஷா", 2f)
        rule.onNodeWithText(ctx.getString(R.string.sign_type_script_note)).assertIsDisplayed()
    }

    @Test fun aLongTextIsNotCutInTheMiddleOfAnEmoji() {
        var typed = ""
        rule.setContent { MaterialTheme { SignTextBody("", { typed = it }, Color.Black, {}, SignFonts.first().id, {}, false, {}, false, false, {}) } }
        rule.onNode(hasSetTextAction()).performTextInput("x".repeat(79) + "\uD83D\uDE00" + "y")
        assertEquals("x".repeat(79), typed)
    }

    @Test fun indianScriptsFallBackToTheSystemFont() {
        assertTrue(needsSystemFont("आशा") && needsSystemFont("ஆஷா") && needsSystemFont("ആശ") && needsSystemFont("ಆಶಾ") && needsSystemFont("ఆశా"))
        assertFalse(needsSystemFont("Asha Rao 12 Jan"))
    }
}
