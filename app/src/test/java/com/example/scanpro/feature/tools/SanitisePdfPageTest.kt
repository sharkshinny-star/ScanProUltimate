package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.convert.SanitisePdfContent
import com.example.scanpro.feature.tools.convert.SanitiseScan
import com.example.scanpro.feature.tools.edit.kind
import com.example.scanpro.feature.tools.pages.actions
import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Remove hidden data (N7): the checklist with its counts on a phone-sized screen, and what the action is given. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SanitisePdfPageTest {
    @get:Rule val rule = createComposeRule()
    private val uri = Uri.parse("file:///nowhere/report.pdf")

    private fun SemanticsNodeInteraction.assertOnScreen() {
        val bounds = fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().last().boundsInRoot
        assertTrue("$bounds outside $root", bounds.top >= root.top && bounds.bottom <= root.bottom && bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("$bounds has no size", bounds.width > 0f && bounds.height > 0f)
    }

    private fun action() = rule.onNode(hasText("Remove hidden data") and hasClickAction())
    private fun row(title: String) = rule.onNode(isToggleable() and hasText(title, substring = true))

    private val findings = PdfSanitiseTools.Findings(
        counts = mapOf(Category.METADATA to 3, Category.ATTACHMENTS to 1, Category.COMMENTS to 2, Category.LINKS to 1),
        earlierVersions = 2,
        pageCount = 4
    )

    @Test
    fun countsAreListedAndTheTickedKindsReachTheAction() {
        var chosen: Set<Category>? = null
        rule.setContent { MaterialTheme { SanitisePdfContent(uri, SanitiseScan.Found(findings), onDismiss = {}, onConfirm = { chosen = it }) } }
        rule.waitForIdle()
        rule.onNodeWithText("Document details and metadata").assertOnScreen()
        rule.onNodeWithText("3 found").assertOnScreen()
        action().assertOnScreen()
        action().assertIsEnabled()
        row("Document details and metadata").assertIsOn()
        // Comments are found but left unticked until chosen; scripts were not found, so their row is off and greyed.
        row("Comments and mark-up").performScrollTo().assertIsOff()
        row("Scripts and launch actions").performScrollTo().assertIsOff()
        row("Scripts and launch actions").assertIsNotEnabled()
        // Each row keeps to its content: a box, two short lines and the count.
        val rowHeight = row("Attached files").fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("row height $rowHeight", rowHeight in 48f..140f)
        row("Comments and mark-up").performClick()
        row("Attached files").performScrollTo().performClick()
        rule.onNodeWithText("2 earlier versions are saved", substring = true).performScrollTo().assertOnScreen()
        action().performClick()
        assertEquals(setOf(Category.METADATA, Category.COMMENTS), chosen)
    }

    @Test
    fun hintSaysInvisibleOcrTextStaysAndRedactRemovesIt() {
        rule.setContent { MaterialTheme { SanitisePdfContent(uri, SanitiseScan.Found(findings), onDismiss = {}, onConfirm = {}) } }
        rule.waitForIdle()
        rule.onNodeWithText("Invisible text from text recognition", substring = true).performScrollTo().assertOnScreen()
        rule.onNodeWithText("Use Redact", substring = true).assertExists()
    }

    @Test
    fun nothingFoundTurnsTheActionOff() {
        rule.setContent {
            MaterialTheme {
                SanitisePdfContent(uri, SanitiseScan.Found(PdfSanitiseTools.Findings(emptyMap(), 0, 1)), onDismiss = {}, onConfirm = {})
            }
        }
        rule.waitForIdle()
        action().assertIsNotEnabled()
        rule.onNodeWithText("Tick at least one kind of data that was found.").assertOnScreen()
    }

    @Test
    fun aFailedScanSaysWhyAndReadingShowsProgress() {
        rule.setContent { MaterialTheme { SanitisePdfContent(uri, SanitiseScan.Failed("This PDF could not be checked"), onDismiss = {}, onConfirm = {}) } }
        rule.waitForIdle()
        action().assertIsNotEnabled()
        assertTrue(rule.onAllNodes(hasText("This PDF could not be checked")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun whileReadingTheActionWaits() {
        rule.setContent { MaterialTheme { SanitisePdfContent(uri, SanitiseScan.Reading, onDismiss = {}, onConfirm = {}) } }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Looking for hidden data…").assertOnScreen()
        action().assertIsNotEnabled()
    }
}
