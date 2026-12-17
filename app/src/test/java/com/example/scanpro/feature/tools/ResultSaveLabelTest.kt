package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfToolResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** E09: the result's export button says "Save to device" (the file is already kept), and fits at 360 dp with 2x font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ResultSaveLabelTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun theExportButtonSaysSaveToDeviceAndFits() {
        val file = File(context.cacheDir, "label_result.pdf").apply { writeText("%PDF-1.4") }
        val result = PdfToolResult(outputFile = file, pageCount = 1, originalSizeBytes = 0, outputSizeBytes = file.length(), message = "")
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme { ResultDialog(result, onDismiss = {}, onView = {}, onSaveAs = {}) }
            }
        }
        rule.onNodeWithTag("result-more").performScrollTo().performClick()
        val label = context.getString(R.string.tools_results_save)
        val button = rule.onNode(hasText(label) and hasClickAction(), useUnmergedTree = false)
        button.performScrollTo()
        val bounds = button.fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        assertTrue("button $bounds runs off a 360 dp screen", bounds.left >= 0f && bounds.right <= 360f * density + 1f)
        assertTrue("button $bounds too short to tap", bounds.height >= 47.5f * density)
        assertEquals(0, rule.onAllNodesWithText(context.getString(R.string.common_save)).fetchSemanticsNodes().size)
    }
}
