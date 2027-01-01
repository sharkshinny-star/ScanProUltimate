package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UX audit 2026-12-19, item 5: in the Edit PDF text editor on a 360 x 640 dp phone (normal and 200 % text, English and
 * Tamil) Save is a button with the word on it, not a bare tick; the first-time tip is a line under the page with
 * "Got it" that is shown until it is dismissed once and never again; the size control is whole on screen, minus and
 * plus both; and the floating bar goes to the side of the selection where it covers least.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class EditPdfSaveTipAndSizeLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)
    private var saved = 0

    private fun show(fontScale: Float, selected: Boolean = true) {
        val edit = PdfTextEditor.Edit(0, 6, "Line", bold = true, italic = false, size = 18f, wrap = false)
        val target = EditTarget(0, 6, 0)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme {
                    EditPdfWorkspace(
                        EditorState(
                            fileName = "a.pdf", edits = listOf(edit), canUndo = false, canRedo = false, pageIndex = 0, pageCount = 1,
                            page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), pageSize = 595f to 842f,
                            boxes = listOf(PageBox(target, 48f, 100f, 300f, 120f, changed = false)),
                            selected = if (selected) target else null, current = if (selected) edit else null, originalColour = 0x1E2A4A,
                            before = mapOf(target to "Line"), suggestedName = "a edited"
                        ),
                        EditorCalls(onDone = { saved++ })
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun check(fontScale: Float) {
        show(fontScale)
        // Save: the word, a 48 dp target, wholly inside the 56 dp bar and the screen.
        val save = compose.onNodeWithTag("edit_compact_save").assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithText(text(R.string.common_save)).assertIsDisplayed()
        assertTrue("save ${save.bottom - save.top} tall", save.bottom - save.top >= 48.dp && save.bottom - save.top <= 56.5.dp)
        assertTrue("save $save on screen", save.right <= 360.5.dp && save.left >= 0.dp && save.top >= 0.dp)
        compose.onNodeWithTag("edit_compact_save").performClick()
        assertEquals(1, saved)

        // The size control and the font are a row of their own, 48 dp tall, with minus and plus both on screen.
        val sizeRow = compose.onNodeWithTag("edit_size_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals("size row height at x$fontScale", 48f, (sizeRow.bottom - sizeRow.top).value, 0.6f)
        assertTrue("size row $sizeRow on screen", sizeRow.left >= 0.dp && sizeRow.right <= 360.5.dp && sizeRow.bottom <= 640.5.dp)
        listOf(R.string.tools_edit_smaller, R.string.tools_edit_larger).forEach { label ->
            val b = compose.onNodeWithContentDescription(text(label)).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("${text(label)} $b whole on screen", b.left >= sizeRow.left - 1.dp && b.right <= sizeRow.right + 1.dp)
            assertTrue("${text(label)} is a 48 dp target", b.right - b.left >= 47.5.dp && b.bottom - b.top >= 47.5.dp)
        }

        // The tip: a line between the page and the panel, never over the page, with a 48 dp "Got it".
        val tip = compose.onNodeWithTag("edit_tip_line").assertIsDisplayed().getUnclippedBoundsInRoot()
        val page = compose.onNodeWithTag("edit_page_area").getUnclippedBoundsInRoot()
        val gotIt = compose.onNodeWithTag("edit_tip_got_it").getUnclippedBoundsInRoot()
        assertTrue("tip $tip under the page area $page", tip.top >= page.bottom - 0.5.dp)
        assertTrue("tip on screen", tip.left >= 0.dp && tip.right <= 360.5.dp && tip.bottom <= 640.5.dp)
        assertTrue("got it ${gotIt.bottom - gotIt.top} tall", gotIt.bottom - gotIt.top >= 48.dp && gotIt.right <= 360.5.dp)
        // The page keeps room of its own.
        assertTrue("page area ${page.bottom - page.top} tall at x$fontScale", page.bottom - page.top >= 120.dp)
        compose.onNodeWithTag("edit_tip_got_it").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag("edit_tip_line").assertCountEquals(0)
        assertTrue(EditTipMemory.seen(app))
    }

    @Test fun english() = check(1f)

    @Test fun englishAt200PercentText() = check(2f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil() = check(1f)

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamilAt200PercentText() = check(2f)

    @Test fun theTipIsNotShownAgainOnceDismissed() {
        assertFalse(EditTipMemory.seen(app))
        EditTipMemory.markSeen(app)
        show(1f, selected = false)
        compose.onAllNodesWithTag("edit_tip_line").assertCountEquals(0)
    }

    @Test fun theFloatingBarGoesWhereItCoversLeast() {
        // Selection at 300..340 on a 1000 px page; the bar is 200 x 80 at x = 50, 10 px from the selection.
        val textAbove = listOf(Rect(40f, 220f, 400f, 280f))
        val textBelow = listOf(Rect(40f, 360f, 400f, 420f))
        // Text above and nothing below: under the selection.
        assertEquals(350f, floatingActionsTop(300f, 340f, 50f, 200f, 80f, 10f, 1000f, textAbove), 0.01f)
        // Text below and nothing above: over it.
        assertEquals(210f, floatingActionsTop(300f, 340f, 50f, 200f, 80f, 10f, 1000f, textBelow), 0.01f)
        // Equally free: above, as before.
        assertEquals(210f, floatingActionsTop(300f, 340f, 50f, 200f, 80f, 10f, 1000f, emptyList()), 0.01f)
        // No room above: below, whatever is there.
        assertEquals(60f, floatingActionsTop(10f, 50f, 50f, 200f, 80f, 10f, 1000f, textBelow), 0.01f)
        // No room below: above.
        assertEquals(850f, floatingActionsTop(940f, 990f, 50f, 200f, 80f, 10f, 1000f, textAbove), 0.01f)
        // Never over the selection itself while a side has room.
        listOf(textAbove, textBelow, emptyList()).forEach { others ->
            val y = floatingActionsTop(300f, 340f, 50f, 200f, 80f, 10f, 1000f, others)
            assertTrue(y + 80f <= 300f || y >= 340f)
        }
    }
}
