package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W4-C (U35): the Edit PDF workspace on a 360 x 800 dp phone at 100 % and 200 % text and in Tamil. The formatting panel is
 * one toolbar row of a fixed 48 dp (font, size, bold, italic, underline, colour, alignment) that scrolls sideways and
 * never grows with the text; the rest of the formatting folds under a chevron; there is one colour entry (the "A"
 * button; none in the floating bar or the actions sheet); the tabs are Text, Insert, Page and Changes; and the title is
 * the file's name without ".pdf".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EditPdfToolbarLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Application>().getString(id)
    private fun dp(px: Float) = px / compose.density.density
    private fun heightDp(node: SemanticsNodeInteraction) = dp(node.fetchSemanticsNode().boundsInRoot.height)

    private fun show(fontScale: Float, selected: Boolean = true, sheet: EditorSheet? = null, name: String = "Quarterly Report.pdf") {
        var edit by mutableStateOf(PdfTextEditor.Edit(0, 6, "Line", bold = true, italic = false, size = 18f, wrap = false))
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme {
                    EditPdfWorkspace(
                        EditorState(
                            fileName = name, edits = listOf(edit), canUndo = false, canRedo = false, pageIndex = 0, pageCount = 1,
                            page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                            boxes = listOf(PageBox(target, 48f, 100f, 300f, 120f, changed = false)),
                            selected = if (selected) target else null, current = if (selected) edit else null, originalColour = 0x1E2A4A,
                            sheet = sheet, before = mapOf(target to "Line"), suggestedName = "a edited"
                        ),
                        EditorCalls(onChange = { change -> edit = change(edit) })
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun check(fontScale: Float) {
        show(fontScale)
        // The toolbar row is one bounded row.
        val row = compose.onNodeWithTag("edit_toolbar_row")
        assertEquals("toolbar row height at x$fontScale", 48f, heightDp(row), 0.6f)
        val rowBounds = row.fetchSemanticsNode().boundsInRoot
        assertTrue("toolbar row leaves the width", dp(rowBounds.left) >= 0f && dp(rowBounds.right) <= 360.5f)
        // Bold, italic, underline and colour are on screen without scrolling, each a 48 dp target, whatever the text size;
        // size, font and alignment are a swipe away and just as tall.
        val chevronLeft = compose.onNodeWithTag("edit_toolbar_more").fetchSemanticsNode().boundsInRoot.left
        listOf(R.string.tools_edit_bold, R.string.tools_edit_italic, R.string.tools_edit_underline, R.string.tools_edit_colour).forEach { id ->
            val node = compose.onNodeWithContentDescription(text(id))
            assertEquals("${text(id)} height at x$fontScale", 48f, heightDp(node), 0.6f)
            assertTrue("${text(id)} is cut off", node.fetchSemanticsNode().boundsInRoot.right <= chevronLeft + 0.5f)
        }
        listOf(R.string.tools_edit_align_left, R.string.tools_edit_align_centre, R.string.tools_edit_align_right, R.string.tools_edit_align_justify).forEach { id ->
            val node = compose.onNodeWithContentDescription(text(id))
            node.performScrollTo()
            assertEquals("${text(id)} height at x$fontScale", 48f, heightDp(node), 0.6f)
        }
        compose.onNodeWithTag("edit_toolbar_more").assertIsDisplayed()
        assertEquals(48f, heightDp(compose.onNodeWithTag("edit_toolbar_more")), 0.6f)
        // Plain tab names (the third, once "Page", is "Layout": it holds paragraph, lists and position); none of the old Word ones.
        listOf(R.string.r5_edit_tab_text, R.string.tools_edit_tab_insert, R.string.r5_edit_tab_page, R.string.r5_edit_tab_changes)
            .forEach { id -> assertEquals(text(id), 1, compose.onAllNodesWithText(text(id)).fetchSemanticsNodes().size) }
        listOf(R.string.tools_edit_tab_home, R.string.tools_edit_tab_review).forEach { id ->
            assertEquals("old tab name ${text(id)} is gone", 0, compose.onAllNodesWithText(text(id)).fetchSemanticsNodes().size)
        }
        // The panel (tabs and one row) stays a modest share of the 800 dp screen, and the page keeps the rest.
        val tabs = compose.onNodeWithTag("edit_panel_tabs").fetchSemanticsNode().boundsInRoot
        val more = compose.onNodeWithTag("edit_toolbar_more").fetchSemanticsNode().boundsInRoot
        val panelHeight = dp(more.bottom - tabs.top)
        assertTrue("panel is $panelHeight dp tall at x$fontScale", panelHeight <= if (fontScale > 1f) 150f else 130f)
    }

    @Test fun toolbarIsOneBounded48dpRow() = check(1f)
    @Test fun toolbarIsOneBounded48dpRowAtDoubleText() = check(2f)
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun toolbarIsOneBoundedRowInTamil() = check(1f)
    @Config(qualifiers = "ta-w360dp-h800dp-xxhdpi") @Test fun toolbarIsOneBoundedRowInTamilAtDoubleText() = check(2f)

    @Test fun theColourButtonIsTheOnlyColourEntry() {
        val colour = text(R.string.tools_edit_colour)
        fun entries() = compose.onAllNodesWithText(colour).fetchSemanticsNodes().size + compose.onAllNodesWithContentDescription(colour).fetchSemanticsNodes().size
        show(1f)
        assertEquals("one colour entry on the workspace", 1, entries())
        compose.onNodeWithTag("edit_colour_button").assertIsDisplayed()
    }

    @Test fun theActionsSheetHasNoSecondColourEntry() {
        show(1f, sheet = EditorSheet.ACTIONS)
        val colour = text(R.string.tools_edit_colour)
        assertEquals(0, compose.onAllNodesWithText(colour).fetchSemanticsNodes().size)
    }

    @Test fun theRestOfTheFormattingFoldsUnderTheChevron() {
        show(1f)
        val wrapping = text(R.string.tools_edit_wrapping)
        assertEquals("folded at first", 0, compose.onAllNodesWithText(wrapping).fetchSemanticsNodes().size)
        compose.onNodeWithTag("edit_toolbar_more").performClick()
        compose.waitForIdle()
        assertEquals("open after the chevron", 1, compose.onAllNodesWithText(wrapping).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription(text(R.string.tools_edit_strike)).assertIsDisplayed()
    }

    /** R0: the format panel is hidden until something is selected; the hint comes once, as a snackbar. */
    @Test fun withNothingSelectedThePanelIsHiddenAndTheHintComesAsASnackbar() {
        // Held still, so the snackbar is not timed out while the test waits.
        compose.mainClock.autoAdvance = false
        show(1f, selected = false)
        assertEquals(0, compose.onAllNodesWithTag("edit_toolbar_row").fetchSemanticsNodes().size)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(text(R.string.edit_r0_hint), substring = true).assertExists()
    }

    /** R0: one compact bar: the page counter replaces the title row. */
    @Test fun theBarShowsThePageCounterNotTheName() {
        show(1f, name = "Quarterly Report.pdf")
        compose.onNodeWithTag("edit_page_counter").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Quarterly Report", substring = true).fetchSemanticsNodes().size)
    }
}
