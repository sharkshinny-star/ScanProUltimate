package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.target
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** E11: a finished run offers "Same settings on another PDF" when it can be repeated, as a full tap target. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultRepeatButtonTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun result(): PdfToolResult {
        val file = File(context.cacheDir, "repeat_result.txt").apply { writeText("done") }
        return PdfToolResult(outputFile = file, pageCount = 0, originalSizeBytes = 0, outputSizeBytes = file.length(), message = "")
    }

    @Test fun aRepeatableRunOffersTheSameSettingsOnAnotherPdf() {
        var repeated = 0
        rule.setContent { MaterialTheme { ResultDialog(result(), onDismiss = {}, onView = {}, onSaveAs = {}, onRepeat = { repeated++ }) } }
        rule.onNodeWithTag("result-more").performScrollTo().performClick()
        val button = rule.onNode(hasText("Same settings on another PDF") and hasClickAction())
        button.performScrollTo().assertIsDisplayed()
        val height = button.fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("button $height dp", height >= 47.5f)
        button.performClick()
        assertEquals(1, repeated)
    }

    @Test fun aRunThatCannotBeRepeatedOffersNothing() {
        rule.setContent { MaterialTheme { ResultDialog(result(), onDismiss = {}, onView = {}, onSaveAs = {}) } }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(hasText("Same settings on another PDF")).fetchSemanticsNodes().size)
    }
}
