package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI-3 for the shared SaveSheet (plan A3): a 360 x 640 dp phone, text at 100 % and 200 %, English and Tamil, with
 * Replace, the folder chip, the form row and an extra row all shown and the name field focused. Every card and
 * button is at least 48 dp tall and inside the screen's width, the field stays inside it, and Save can be reached.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class SaveSheetLayoutTest(private val fontScale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} lang={1}")
        fun params() = listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(scale, it) } }
    }

    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = RuntimeEnvironment.setQualifiers("$language-w360dp-h640dp-xxhdpi")

    private fun show(request: (SaveRequest) -> Unit = {}) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    SaveSheetContent(
                        family = "layout_test",
                        suggestedName = "Quarterly invoice for the Bengaluru office marked up",
                        canReplace = true,
                        onSave = request,
                        folders = listOf("Receipts", "Work"),
                        initialFolder = "Work",
                        formOptions = true,
                        notes = listOf(app.getString(R.string.save_sheet_new_body)),
                        extraContent = { Text("Extra row") }
                    )
                }
            }
        }
    }

    private fun SemanticsNode.dp() = rule.density.density.let { d ->
        Triple(positionInRoot.x / d, (positionInRoot.x + size.width) / d, size.height / d)
    }

    private fun assertFits(tag: String, minHeight: Float = 47.5f, scroll: Boolean = true) {
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
        val (left, right, height) = (if (scroll) node.performScrollTo() else node).fetchSemanticsNode().dp()
        assertTrue("$tag height $height dp", height >= minHeight)
        assertTrue("$tag inside width: $left..$right", left >= -0.5f && right <= 360.5f)
    }

    private fun assertSavePinned() {
        val bounds = rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("Save is whole on screen: ${bounds.top / d}..${bounds.bottom / d}", bounds.height / d >= 51.5f && bounds.bottom / d <= 640.5f)
    }

    @Test fun everyPartFitsAndSaveIsReachableWithTheFieldFocused() {
        var saved: SaveRequest? = null
        show { saved = it }
        // Save is pinned under the scrolling choices: whole and on screen before and after any scrolling.
        assertSavePinned()
        rule.onNodeWithTag("file-name-field").performScrollTo().performClick()
        rule.waitForIdle()
        assertFits(SAVE_SHEET_NEW_TAG)
        assertFits("file-name-field")
        val field = rule.onNodeWithTag("file-name-field").fetchSemanticsNode().dp()
        assertTrue("the name field is bounded: ${field.third} dp", field.third < 400f)
        assertFits(SAVE_SHEET_FOLDER_TAG)
        assertFits(SAVE_SHEET_REPLACE_TAG)
        assertFits(SAVE_SHEET_SAVE_TAG, scroll = false)
        assertSavePinned()
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.runOnIdle {
            assertEquals(SaveTarget.NEW_FILE, saved?.target)
            assertEquals("Work", saved?.folder)
            assertEquals(FormSaveMode.KEEP_FILLABLE, saved?.formMode)
        }
    }

    @Test fun replaceHidesTheNameAndSavesOverTheOriginal() {
        var saved: SaveRequest? = null
        show { saved = it }
        rule.onNodeWithTag(SAVE_SHEET_REPLACE_TAG).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("file-name-field")).fetchSemanticsNodes().size)
        assertFits(SAVE_SHEET_REPLACE_TAG)
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.runOnIdle { assertEquals(SaveTarget.REPLACE_ORIGINAL, saved?.target) }
    }
}
