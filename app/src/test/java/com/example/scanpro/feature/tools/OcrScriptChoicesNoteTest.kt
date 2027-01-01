package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.example.scanpro.model.OcrScript
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The OCR script pickers of the tools (Make searchable, Image to text, form fill, add text) say, as Settings does, that
 * Tamil, Telugu, Kannada and Malayalam are not yet recognised; the note stays inside the phone's width at 200 % text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OcrScriptChoicesNoteTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theScriptPickerNamesTheMissingScriptsAndFitsAtLargeText() {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OcrScriptChoices(selected = OcrScript.LATIN, onSelect = {})
                    }
                }
            }
        }
        val note = rule.onNodeWithText("Tamil, Telugu, Kannada and Malayalam are not yet recognised", substring = true)
        note.assertExists()
        val bounds = note.fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("note width ${bounds.width / d}", bounds.width / d in 20f..411f)
        assertTrue("note height ${bounds.height / d}", bounds.height / d > 10f)
    }
}
