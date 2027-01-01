package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.convert.PdfAExportPage
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** PDF/A export (N6): the options page on a phone-sized screen says what changes, that it is not validated, and runs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class PdfAExportPageTest {
    @get:Rule val rule = createComposeRule()

    private fun SemanticsNodeInteraction.assertOnScreen() {
        val bounds = fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().last().boundsInRoot
        assertTrue("$bounds outside $root", bounds.top >= root.top && bounds.bottom <= root.bottom && bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("$bounds has no size", bounds.width > 0f && bounds.height > 0f)
    }

    @Test
    fun pageSaysWhatChangesAndRuns() {
        var confirmed = false
        rule.setContent { MaterialTheme { PdfAExportPage(fileName = "Minutes 2026.pdf", onDismiss = {}, onConfirm = { confirmed = true }) } }
        listOf("PDF/A for archiving", "Minutes 2026.pdf", "What the copy changes", "Make PDF/A copy").forEach { rule.onNodeWithText(it).assertOnScreen() }
        rule.onNodeWithText("Made for PDF/A-2b, not validated.", substring = true).assertOnScreen()
        // The action bar's button is a single line of fixed height.
        val button = rule.onNodeWithText("Make PDF/A copy").fetchSemanticsNode().boundsInRoot
        assertTrue("button height ${button.height / rule.density.density}", button.height / rule.density.density <= 52.5f)
        rule.onNodeWithText("Make PDF/A copy").performClick()
        assertTrue(confirmed)
    }
}
