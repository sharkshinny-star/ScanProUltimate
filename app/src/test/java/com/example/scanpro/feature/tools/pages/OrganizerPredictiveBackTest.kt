package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Predictive back: the back gesture with unapplied organiser edits still asks before closing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OrganizerPredictiveBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    /** Back on the review step goes back to the pages; only the next one asks about the edits. */
    @Test
    @Config(shadows = [FivePagePdfRenderer::class])
    fun backOnTheReviewStepReturnsToThePages() {
        var closes = 0
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(app.cacheDir, "five.pdf").apply { writeText("%PDF-1.4") }
        rule.setContent {
            MaterialTheme { PdfPageOrganizerSheet(uri = Uri.fromFile(file), mode = "organize", onClose = { closes++ }, onApply = { _, _, _ -> }, onOpenTool = null) }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(ORGANIZER_SAVE_BUTTON_TAG) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasContentDescription(text(R.string.common_more)) and hasClickAction() and hasNoCard()).performClick()
        rule.onNode(hasText(text(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNode(hasTestTag(ORGANIZER_SAVE_BUTTON_TAG)).performClick()
        rule.waitForIdle()
        assertTrue("the review has no pages bar", rule.onAllNodes(hasTestTag(ORGANIZER_SAVE_BAR_TAG)).fetchSemanticsNodes().isEmpty())
        back()
        assertEquals("Back from the review asks nothing", false, asking())
        assertTrue("the pages are back", rule.onAllNodes(hasTestTag(ORGANIZER_SAVE_BAR_TAG)).fetchSemanticsNodes().isNotEmpty())
        back()
        assertTrue(asking())
        assertEquals(0, closes)
    }

    /** The bar's More, not the one on each page's card. */
    private fun hasNoCard() = androidx.compose.ui.test.hasAnyAncestor(hasTestTag(ORGANIZER_CARD_TAG)).not()

    private fun show(closed: () -> Unit) {
        // Real pages: the question is asked for pages that changed, not for steps in the Undo history.
        val five = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "five.pdf").apply { writeText("%PDF-1.4") }
        rule.setContent {
            MaterialTheme { PdfPageOrganizerSheet(uri = Uri.fromFile(five), mode = "organize", onClose = closed, onApply = { _, _, _ -> }, onOpenTool = null) }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(ORGANIZER_SAVE_BUTTON_TAG) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun asking() = rule.onAllNodes(hasText(text(R.string.doc_discard_edits_title))).fetchSemanticsNodes().isNotEmpty()

    @Test
    @Config(shadows = [FivePagePdfRenderer::class])
    fun backWithUnsavedEditsAsksAndDoesNotClose() {
        var closes = 0
        show { closes++ }
        rule.onNode(hasContentDescription(text(R.string.common_more)) and hasClickAction() and hasNoCard()).performClick()
        rule.onNode(hasText(text(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
        rule.waitForIdle()
        back()
        assertTrue(asking())
        assertEquals(0, closes)
        rule.onNode(hasText(text(R.string.decision_discard_changes)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    @Config(shadows = [FivePagePdfRenderer::class])
    fun backWithNoEditsClosesWithoutAsking() {
        var closes = 0
        show { closes++ }
        back()
        assertEquals(false, asking())
    }
}

/** PdfRenderer has no native part here: a PDF of five pages, none of which can be drawn. */
@org.robolectric.annotation.Implements(android.graphics.pdf.PdfRenderer::class)
class FivePagePdfRenderer {
    // Android 15's renderer reads the file while it is made, which cannot run here.
    @org.robolectric.annotation.Implementation
    @Suppress("FunctionName", "UNUSED_PARAMETER")
    fun __constructor__(file: android.os.ParcelFileDescriptor) = Unit

    @org.robolectric.annotation.Implementation
    fun getPageCount(): Int = 5

    @org.robolectric.annotation.Implementation
    @Suppress("UNUSED_PARAMETER")
    fun openPage(index: Int): android.graphics.pdf.PdfRenderer.Page = error("no page can be drawn here")

    @org.robolectric.annotation.Implementation
    fun close() = Unit
}
