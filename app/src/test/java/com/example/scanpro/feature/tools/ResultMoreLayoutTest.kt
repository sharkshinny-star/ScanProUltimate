package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfToolResult
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The result dialog keeps Open and Share as its two main actions and puts the rest under "More", which unfolds in
 * place. On a 320 dp phone at twice the text size everything stays inside the width and is reachable by scrolling.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp-xxhdpi")
class ResultMoreLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun zipResult(): PdfToolResult {
        val zip = File(context.cacheDir, "more_images.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            listOf("page_1.jpg", "page_2.jpg").forEach { out.putNextEntry(ZipEntry(it)); out.write(byteArrayOf(1)); out.closeEntry() }
        }
        return PdfToolResult(outputFile = zip, pageCount = 2, originalSizeBytes = 0, outputSizeBytes = zip.length(), message = "")
    }

    private fun render() {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                MaterialTheme {
                    ResultDialog(zipResult(), onDismiss = {}, onView = {}, onSaveAs = {}, onRepeat = {}, offerSaveToPhotos = true, gallerySupported = true)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun assertFits(node: androidx.compose.ui.test.SemanticsNodeInteraction, what: String) {
        val b = node.fetchSemanticsNode().boundsInRoot
        val d = rule.density.density
        assertTrue("$what runs outside 320 dp: ${b.left / d}..${b.right / d}", b.left >= 0f && b.right / d <= 320.5f)
        assertTrue("$what is ${b.height / d} dp tall", b.height / d >= 47.5f)
    }

    @Test fun shareOpenAndSaveAreOutAndTheRestWaitsUnderMore() {
        render()
        assertEquals(0, rule.onAllNodes(hasTestTag("result-save-to-photos")).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText(context.getString(R.string.tools_result_repeat)).fetchSemanticsNodes().size)
        assertFits(rule.onNodeWithTag("result-open").performScrollTo(), "Open")
        assertFits(rule.onNodeWithTag("result-share").performScrollTo(), "Share")
        assertFits(rule.onNodeWithTag("result-save").performScrollTo(), "Save to device")
        assertFits(rule.onNodeWithTag("result-more").performScrollTo(), "More")
    }

    @Test fun moreUnfoldsInPlaceAndEveryActionFitsAndScrollsIntoView() {
        render()
        rule.onNodeWithTag("result-more").performScrollTo().performClick()
        rule.waitForIdle()
        assertFits(rule.onNode(hasText(context.getString(R.string.tools_results_save)) and hasClickAction()).performScrollTo(), "Save to device")
        assertFits(rule.onNodeWithTag("result-save-to-photos").performScrollTo(), "Save to Photos")
        assertFits(rule.onNode(hasText(context.getString(R.string.tools_result_share_zip)) and hasClickAction()).performScrollTo(), "Share as zip")
        assertFits(rule.onNode(hasText(context.getString(R.string.tools_result_repeat)) and hasClickAction()).performScrollTo(), "Repeat")
        // Still there: the main ones did not move away.
        assertFits(rule.onNodeWithTag("result-open"), "Open")
    }

    @Test fun noMoreWhereThereIsNothingMore() {
        val pdf = File(context.cacheDir, "plain.pdf").apply { writeBytes(byteArrayOf(1)) }
        rule.setContent {
            MaterialTheme { ResultDialog(PdfToolResult(outputFile = pdf, pageCount = 1, originalSizeBytes = 0, outputSizeBytes = 1, message = ""), onDismiss = {}, onView = {}, onSaveAs = {}) }
        }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(hasTestTag("result-more")).fetchSemanticsNodes().size)
        assertFits(rule.onNodeWithTag("result-done"), "Done")
    }
}
