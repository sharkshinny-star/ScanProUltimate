package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.CAMERA_DETECT_MODE_TAG
import com.example.scanpro.scanner.ui.CAMERA_DONE_TAG
import com.example.scanpro.scanner.ui.CameraDonePill
import com.example.scanpro.scanner.ui.DetectModeChip
import com.example.scanpro.scanner.ui.REVIEW_ACTION_CROP_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_DELETE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_FILTERS_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_RETAKE_TAG
import com.example.scanpro.scanner.ui.REVIEW_ACTION_ROTATE_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_APPLY_ALL_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_CANCEL_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_DONE_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_NEXT_PAGE_TAG
import com.example.scanpro.scanner.ui.REVIEW_EDITOR_PREVIOUS_TAG
import com.example.scanpro.scanner.ui.REVIEW_FOLDER_CELL_TAG
import com.example.scanpro.scanner.ui.REVIEW_MENU_REORDER_TAG
import com.example.scanpro.scanner.ui.REVIEW_NAME_FIELD_TAG
import com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG
import com.example.scanpro.scanner.ui.REVIEW_PAGE_TITLE_TAG
import com.example.scanpro.scanner.ui.REVIEW_PANEL_DONE_TAG
import com.example.scanpro.scanner.ui.REVIEW_REDO_TAG
import com.example.scanpro.scanner.ui.REVIEW_REORDER_ROW_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_PAGER_TAG
import com.example.scanpro.scanner.ui.REVIEW_SCOPE_THIS_TAG
import com.example.scanpro.scanner.ui.REVIEW_SUMMARY_LINE_TAG
import com.example.scanpro.scanner.ui.REVIEW_UNDO_TAG
import com.example.scanpro.scanner.ui.SCAN_TIP_GOT_IT_TAG
import com.example.scanpro.scanner.ui.SCAN_TIP_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import com.example.scanpro.scanner.ui.ScanTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Scan journey UX pass (2026-12-19), on the real review screen at 360 x 640, at 100 % and 200 % text, in English and
 * Tamil, with no OpenCV: the summary line and Save on the main review, the first-time tips, the editor's pager, Undo and
 * Redo, "This page | All pages" and its Cancel / Done foot, the Reorder row with pictures, and the Save step with the
 * name typed in place above the folder. Sizes and on-screen bounds are asserted; plus the camera's Done and Auto/Manual
 * controls in the slots the camera gives them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanJourneyUxLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val adjustments = mutableStateMapOf<String, PageAdjustments>()
    private val filters = mutableStateMapOf<String, PageFilter>()
    private var index by mutableIntStateOf(0)
    private var name by mutableStateOf("")
    private var saved = 0

    private fun photo(name: String): Uri {
        val file = folder.newFile("$name.jpg")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun show(pageCount: Int = 3) {
        val pages = (0 until pageCount).map { photo("p$it") }
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanReviewScreen(
                    pages = remember { mutableStateListOf(*pages.toTypedArray()) },
                    quads = remember { mutableStateMapOf<String, CropQuad>().apply { pages.forEach { put(it.toString(), CropQuad.DEFAULT) } } },
                    filters = filters,
                    adjustments = adjustments,
                    defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                    index = index, processing = false, onIndexChange = { index = it }, onAdd = {}, onBack = {}, onDone = { saved++ }, onRetake = {},
                    name = name, suggestedName = "Receipt Blue Bottle Coffee 2026-12-19", onNameChange = { name = it },
                    folder = "Work", folders = listOf("Work"), onFolderChange = {},
                    saveAsImages = false, onSaveAsImagesChange = {}
                )
            }
        }
        compose.waitForReviewPage()
    }

    private fun bounds(tag: String) = compose.onNode(hasTestTag(tag), useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun root() = compose.onRoot().getUnclippedBoundsInRoot()
    private fun DpRect.h() = bottom - top
    private fun DpRect.w() = right - left
    private fun assertOnScreen(what: String, b: DpRect, r: DpRect = root()) =
        assertTrue("$what $b outside $r", b.left >= r.left - 0.5.dp && b.right <= r.right + 0.5.dp && b.top >= r.top - 0.5.dp && b.bottom <= r.bottom + 0.5.dp)
    private fun assertInWidth(what: String, b: DpRect) = assertTrue("$what $b wider than the screen", b.left >= root().left - 0.5.dp && b.right <= root().right + 0.5.dp)
    private fun tap(tag: String) { compose.onNode(hasTestTag(tag), useUnmergedTree = true).performClick(); compose.waitForIdle() }

    /** A tip sits in the upper half of the page area, whole, with a 48 dp "Got it"; one tap and it is gone. */
    private fun assertTipThenDismiss(another: Boolean = false) {
        compose.waitUntil(5_000) { exists(SCAN_TIP_TAG) }
        val page = bounds(REVIEW_PAGE_AREA_TAG)
        val tip = bounds(SCAN_TIP_TAG)
        assertOnScreen("tip", tip, page)
        assertTrue("tip $tip keeps clear of the page centre of $page", tip.bottom <= page.top + page.h() * 0.5f + 1.dp || page.h() < 260.dp)
        assertTrue("tip is at most 360 dp wide", tip.w() <= 360.dp)
        val gotIt = bounds(SCAN_TIP_GOT_IT_TAG)
        assertTrue("Got it $gotIt is a 48 dp target inside the tip", gotIt.h() >= 48.dp && gotIt.right <= tip.right + 0.5.dp)
        tap(SCAN_TIP_GOT_IT_TAG)
        // The strip has two tips, one at a time: the second takes the first one's place.
        assertEquals(another, exists(SCAN_TIP_TAG))
    }

    private fun checkTheJourney() {
        show()
        val root = root()

        // ---- main review: the page title, the actions in their new order, the summary line and Save
        assertTipThenDismiss(another = true) // "Hold a page and drag it to change the order."
        assertTipThenDismiss() // "Swipe a page up to remove it."
        val title = bounds(REVIEW_PAGE_TITLE_TAG)
        assertOnScreen("page title", title)
        assertTrue("page title $title is in the 48 dp bar", title.bottom <= root.top + 48.dp + 0.5.dp)
        val order = listOf(REVIEW_ACTION_RETAKE_TAG, REVIEW_ACTION_CROP_TAG, REVIEW_ACTION_FILTERS_TAG, REVIEW_ACTION_ROTATE_TAG, REVIEW_ACTION_DELETE_TAG).map { bounds(it) }
        order.zipWithNext().forEach { (a, b) -> assertTrue("actions in order, no overlap: $a then $b", a.right <= b.left + 0.5.dp) }
        order.forEach { assertTrue("action $it is a 48 dp target", it.w() >= 48.dp && it.h() >= 48.dp); assertInWidth("action", it) }
        assertTrue("Delete stands apart from Rotate", order[4].left - order[3].right >= 10.dp)
        val line = bounds(REVIEW_SUMMARY_LINE_TAG)
        val save = bounds(REVIEW_SAVE_BUTTON_TAG)
        assertOnScreen("summary line", line)
        assertOnScreen("Save", save)
        assertTrue("summary line $line is a 48 dp target above Save $save", line.h() >= 48.dp && line.bottom <= save.top + 0.5.dp)
        assertTrue("Save is a 48 dp target", save.h() >= 48.dp)
        // The line says the whole name (no ellipsis: it wraps), the folder and the format.
        compose.onNode(hasTestTag(REVIEW_SUMMARY_LINE_TAG)).assert(
            hasText("Receipt Blue Bottle Coffee 2026-12-19 · Work · ${app.getString(R.string.scan_save_format_pdf)}")
        )

        // ---- Filters editor
        tap(REVIEW_ACTION_FILTERS_TAG)
        compose.waitUntil(10_000) { exists(com.example.scanpro.scanner.ui.REVIEW_SIDE_BRIGHTNESS_TAG) }
        assertTipThenDismiss(another = true) // F1010: "Pinch to zoom"
        assertTipThenDismiss() // "Hold Original to compare. Double-tap a slider to reset it."
        listOf(REVIEW_EDITOR_PREVIOUS_TAG, REVIEW_EDITOR_NEXT_PAGE_TAG, REVIEW_UNDO_TAG, REVIEW_REDO_TAG).forEach { tag ->
            val b = bounds(tag)
            assertEquals("$tag width", 48f, b.w().value, 0.5f)
            assertEquals("$tag height", 48f, b.h().value, 0.5f)
            assertOnScreen(tag, b)
        }
        assertOnScreen("editor page title", bounds(REVIEW_PAGE_TITLE_TAG))
        // The pager turns the page without leaving the editor.
        tap(REVIEW_EDITOR_NEXT_PAGE_TAG)
        assertEquals(1, index)
        assertTrue(exists(REVIEW_EDITOR_DONE_TAG))
        tap(REVIEW_EDITOR_PREVIOUS_TAG)
        assertEquals(0, index)
        val one = bounds(REVIEW_SCOPE_THIS_TAG); val all = bounds(REVIEW_EDITOR_APPLY_ALL_TAG)
        assertTrue("scope halves $one $all are 48 dp tall, side by side", one.h() >= 48.dp && all.h() >= 48.dp && one.right <= all.left + 0.5.dp)
        assertInWidth("This page", one); assertInWidth("All pages", all)
        val cancel = bounds(REVIEW_EDITOR_CANCEL_TAG); val done = bounds(REVIEW_EDITOR_DONE_TAG)
        assertOnScreen("Cancel", cancel); assertOnScreen("Done", done)
        assertTrue("Cancel $cancel left of Done $done, both 48 dp", cancel.right <= done.left && cancel.h() >= 48.dp && done.h() >= 48.dp)
        assertFalse("no Save in the editor", exists(REVIEW_SAVE_BUTTON_TAG))
        // Cancel takes a change back, says so, and Undo on the message brings it back.
        compose.onAllNodes(hasTestTag("filter_tile"), useUnmergedTree = true)[1].performClick()
        compose.waitForIdle()
        assertEquals(1, filters.size)
        tap(REVIEW_EDITOR_CANCEL_TAG)
        assertEquals(0, filters.size)
        compose.onNode(hasText(app.getString(R.string.scan_review_changes_discarded))).assertExists()
        compose.onNode(hasText(app.getString(R.string.common_undo)) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals(1, filters.size)

        // ---- Reorder: one row of pictures with their arrows, Done alone (no Save while it is open)
        compose.onNode(hasContentDescription(app.getString(R.string.scan_review_more))).performClick()
        compose.waitForIdle()
        tap(REVIEW_MENU_REORDER_TAG)
        assertTrue(exists(REVIEW_REORDER_ROW_TAG))
        assertFalse("Save is hidden while reordering", exists(REVIEW_SAVE_BUTTON_TAG))
        val earlier = compose.onAllNodes(hasContentDescription(app.getString(R.string.scan_review_move_earlier)) and hasClickAction())
        val later = compose.onAllNodes(hasContentDescription(app.getString(R.string.scan_review_move_later)) and hasClickAction())
        assertTrue(earlier.fetchSemanticsNodes().isNotEmpty())
        listOf(earlier[0], later[0]).forEach { arrow ->
            val b = arrow.getUnclippedBoundsInRoot()
            assertEquals(48f, b.w().value, 0.5f); assertEquals(48f, b.h().value, 0.5f)
        }
        assertTrue("first page cannot move earlier", SemanticsProperties.Disabled in earlier[0].fetchSemanticsNode().config)
        assertInWidth("Done", bounds(REVIEW_PANEL_DONE_TAG))
        tap(REVIEW_PANEL_DONE_TAG)
        assertTrue(exists(REVIEW_SAVE_BUTTON_TAG))

        // ---- Save step: the name typed in place over the folder, each the full width; the preview keeps a real size
        tap(REVIEW_SUMMARY_LINE_TAG)
        val nameField = bounds(REVIEW_NAME_FIELD_TAG); val folderCell = bounds(REVIEW_FOLDER_CELL_TAG)
        assertInWidth("name", nameField); assertInWidth("folder", folderCell)
        assertTrue("name $nameField over folder $folderCell", nameField.bottom <= folderCell.top + 0.5.dp)
        assertTrue("both nearly the full width", nameField.w() >= root.w() - 40.dp && folderCell.w() >= root.w() - 40.dp)
        assertTrue("48 dp targets", nameField.h() >= 48.dp && folderCell.h() >= 48.dp)
        val pager = bounds(REVIEW_SAVE_PAGER_TAG)
        assertTrue("the Save step's preview is $pager", pager.h() >= 190.dp && pager.w() >= root.w() - 1.dp)
        assertOnScreen("Save on the Save step", bounds(REVIEW_SAVE_BUTTON_TAG))
        // Save saves, from here and (in one tap) from the main review.
        tap(REVIEW_SAVE_BUTTON_TAG)
        assertEquals(1, saved)
    }

    @Test fun theJourneyAt360x640() = checkTheJourney()

    @Test @Config(fontScale = 2.0f) fun theJourneyAt200PercentText() = checkTheJourney()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi") fun theJourneyInTamil() = checkTheJourney()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2.0f) fun theJourneyInTamilAt200PercentText() = checkTheJourney()

    @Test
    fun saveOnTheMainReviewSavesStraightAwayWithTheShownName() {
        show(pageCount = 1)
        tap(REVIEW_SAVE_BUTTON_TAG)
        assertEquals("one tap on the main review saves", 1, saved)
        assertEquals("the automatic name is left to the caller (blank = the name shown)", "", name)
    }

    @Test
    fun aTipShowsOnceEver() {
        // Starts from "never seen", whatever ran before in this process, and waits for the tip (it is shown from an effect).
        com.example.scanpro.data.FirstRunHints.reset(app)
        show()
        compose.waitUntil(5_000) { exists(SCAN_TIP_TAG) }
        compose.waitForIdle()
        assertTrue(exists(SCAN_TIP_TAG))
        assertFalse("remembered the moment it appears", com.example.scanpro.data.FirstRunHints.isUnseen(app, com.example.scanpro.scanner.ui.SCAN_TIP_REORDER))
        assertTrue("the editor's own tip is still due", com.example.scanpro.data.FirstRunHints.isUnseen(app, com.example.scanpro.scanner.ui.SCAN_TIP_EDITOR))
    }

    // ---- the camera's controls, in the room the camera gives them --------------------------------------------------

    private fun checkCameraControls() {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Column {
                    // The bottom bar's right-hand slot is 104 dp wide.
                    Box(Modifier.width(104.dp).testTag("done_slot")) {
                        CameraDonePill(count = 12, onClick = {}, enabled = true, color = androidx.compose.ui.graphics.Color(0xFF3DDC97))
                    }
                    // The top bar may leave as little as 72 dp between Close and the other buttons on a 360 dp phone.
                    Box(Modifier.width(72.dp).testTag("mode_slot")) { DetectModeChip(auto = false, onLabel = "On", offLabel = "Off", onClick = {}) }
                    Box(Modifier.width(300.dp).testTag("tip_slot")) { ScanTip(app.getString(R.string.scan_tip_camera_pages), com.example.scanpro.core.designsystem.HandMove.TAP, onDismiss = {}) }
                }
            }
        }
        compose.waitForIdle()
        val done = bounds(CAMERA_DONE_TAG); val doneSlot = bounds("done_slot")
        assertTrue("Done $done inside its 104 dp slot, 48 dp tall", done.w() <= 104.dp + 0.5.dp && done.h() >= 48.dp && done.right <= doneSlot.right + 0.5.dp)
        // The word is there for everyone, not only for screen readers, with the count.
        compose.onNode(hasText(app.getString(R.string.common_done)), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("12"), useUnmergedTree = true).assertExists()
        val mode = bounds(CAMERA_DETECT_MODE_TAG); val modeSlot = bounds("mode_slot")
        assertEquals("Auto/Manual is 48 dp tall", 48f, mode.h().value, 0.5f)
        assertTrue("Auto/Manual $mode inside its 72 dp slot", mode.w() <= 72.dp + 0.5.dp && mode.right <= modeSlot.right + 0.5.dp)
        val tip = bounds(SCAN_TIP_TAG)
        assertTrue("camera tip $tip inside its 300 dp slot", tip.w() <= 300.dp + 0.5.dp && bounds(SCAN_TIP_GOT_IT_TAG).h() >= 48.dp)
    }

    @Test fun cameraDoneAndModeControlsKeepTheirSlots() = checkCameraControls()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xhdpi", fontScale = 2.0f) fun cameraDoneAndModeControlsKeepTheirSlotsInTamilAt200Percent() = checkCameraControls()
}
