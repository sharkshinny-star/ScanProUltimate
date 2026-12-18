package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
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

/** MERGE-TOOLS-2: the organiser's menu opens Remove blank pages and Crop pages on the same PDF. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class OrganizerOtherToolsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun menuOpensBlankPagesAndCropPagesByToolId() {
        val opened = mutableListOf<String>()
        var menuOpen = true
        rule.setContent {
            MaterialTheme {
                OrganizerTopBar(
                    title = "Organise pages",
                    onClose = {},
                    canUndo = false,
                    onUndo = {},
                    menuEnabled = true,
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    menu = { OrganizerOtherToolItems { opened += it } },
                    saveLabel = "Save (3)",
                    saveEnabled = true,
                    onSave = {}
                )
            }
        }
        rule.onNode(hasText("Remove blank pages") and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
        rule.onNode(hasText("Crop PDF pages") and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("blank_pages", "crop_pdf"), opened)
    }

    @Test
    fun otherToolsAreToolIdsTheToolsScreenOpens() {
        assertEquals(listOf("blank_pages", "crop_pdf"), ORGANIZER_OTHER_TOOLS.map { it.first })
    }

    private fun text(@StringRes id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    /**
     * R230 (d): the whole organiser, not only its top bar. PdfRenderer does not run here, so the PDF is a file that is
     * not there: the sheet shows its open error and enables its menu, and "Rotate all pages" still records an Undo
     * step, which is an unapplied edit.
     */
    private fun showOrganizer(closed: () -> Unit = {}, opened: (String) -> Unit = {}) {
        val missing = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "no-such-dir/missing.pdf")
        rule.setContent {
            MaterialTheme {
                PdfPageOrganizerSheet(
                    uri = Uri.fromFile(missing),
                    mode = "organize",
                    onClose = closed,
                    onApply = { _, _, _ -> },
                    onOpenTool = opened
                )
            }
        }
        // The open fails on a background thread; the menu is enabled once it has.
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasContentDescription(text(R.string.common_more)) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openMenu() = rule.onNode(hasContentDescription(text(R.string.common_more)) and hasClickAction()).performClick()

    private fun makeAnEdit() {
        openMenu()
        rule.onNode(hasText(text(R.string.tools_organizer_rotate_all)) and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    private fun discardDialogShown(): Boolean =
        rule.onAllNodes(hasText(text(R.string.doc_discard_edits_title))).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun closeAfterAnEditAsksAndKeepEditingStaysWhileDiscardCloses() {
        var closes = 0
        showOrganizer(closed = { closes++ })
        makeAnEdit()

        rule.onNode(hasContentDescription(text(R.string.common_close)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertTrue(discardDialogShown())
        rule.onNode(hasText(text(R.string.tools_form_keep_editing)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(false, discardDialogShown())
        assertEquals(0, closes)

        rule.onNode(hasContentDescription(text(R.string.common_close)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertTrue(discardDialogShown())
        rule.onNode(hasText(text(R.string.decision_discard_changes)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    fun closeWithNoEditClosesWithoutAsking() {
        var closes = 0
        showOrganizer(closed = { closes++ })
        rule.onNode(hasContentDescription(text(R.string.common_close)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(false, discardDialogShown())
        assertEquals(1, closes)
    }

    @Test
    fun anotherToolWithNoEditOpensStraightAway() {
        val opened = mutableListOf<String>()
        showOrganizer(opened = { opened += it })
        openMenu()
        rule.onNode(hasText(text(R.string.tools_card_blank_pages)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(false, discardDialogShown())
        assertEquals(listOf("blank_pages"), opened)
    }

    @Test
    fun anotherToolAfterAnEditAsksFirstAndOpensItOnDiscard() {
        val opened = mutableListOf<String>()
        showOrganizer(opened = { opened += it })
        makeAnEdit()
        openMenu()
        rule.onNode(hasText(text(R.string.tools_card_crop_pdf)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertTrue(discardDialogShown())
        assertEquals(emptyList<String>(), opened)
        // Keep editing stays in the organiser and opens nothing.
        rule.onNode(hasText(text(R.string.tools_form_keep_editing)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), opened)

        openMenu()
        rule.onNode(hasText(text(R.string.tools_card_crop_pdf)) and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNode(hasText(text(R.string.decision_discard_changes)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(listOf("crop_pdf"), opened)
    }
}
