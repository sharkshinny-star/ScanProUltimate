package com.example.scanpro.feature.tools.convert

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** #11: the Translate language picker keeps a bounded size on a phone, lists the languages by name, and selects one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class TranslateTargetMenuLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun buttonIsBoundedAndTheMenuOffersTheIndianLanguages() {
        var selected by mutableStateOf("en")
        rule.setContent { MaterialTheme { Column { TranslateTargetMenu(selected, onSelect = { selected = it }) } } }
        val density = rule.density.density
        val button = rule.onNodeWithContentDescription("Translate to English").fetchSemanticsNode().boundsInRoot
        assertTrue("height ${button.height / density}", button.height / density in 30f..80f)
        assertTrue("width ${button.width / density}", button.width / density <= 360f)

        rule.onNodeWithContentDescription("Translate to English").performClick()
        rule.onNodeWithText("Tamil").assertExists()
        rule.onNodeWithText("Telugu").performClick()
        rule.waitForIdle()
        assertEquals("te", selected)
        rule.onNodeWithContentDescription("Translate to Telugu").assertExists()
    }
}
