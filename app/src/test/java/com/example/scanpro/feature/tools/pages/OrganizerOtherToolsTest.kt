package com.example.scanpro.feature.tools.pages

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
@Config(sdk = [29], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi", shadows = [FivePagePdfRenderer::class])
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
     * R230 (d): the whole organiser, not only its top bar, on a PDF of five pages that cannot be drawn here. "Rotate all
     * pages" turns them, which is an unapplied edit.
     */
    private fun showOrganizer(closed: () -> Unit = {}, saveThen: (String) -> Unit = {}, modes: ((String) -> Unit)? = null, opened: (String) -> Unit = {}) {
        val five = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "five.pdf").apply { writeText("%PDF-1.4") }
        rule.setContent {
            MaterialTheme {
                PdfPageOrganizerSheet(
                    uri = Uri.fromFile(five),
                    mode = "organize",
                    onClose = closed,
                    onApply = { _, _, _ -> },
                    onOpenTool = opened,
                    onModeChange = modes,
                    onSaveThen = saveThen
                )
            }
        }
        // The pages are read on a background thread; Save is enabled once they are in.
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(ORGANIZER_CARD_TAG)).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The bar's More, not the one on each page's card. */
    private fun openMenu() = rule.onNode(
        hasContentDescription(text(R.string.common_more)) and hasClickAction() and hasAnyAncestor(hasTestTag(ORGANIZER_CARD_TAG)).not()
    ).performClick()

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

    private fun saveInTheQuestion() {
        assertTrue(discardDialogShown())
        rule.onNode(hasTestTag("decision_save")).performClick()
        rule.waitForIdle()
        assertEquals(false, discardDialogShown())
    }

    @Test
    fun saveBeforeAnotherToolRemembersThatTool() {
        val next = mutableListOf<String>()
        showOrganizer(saveThen = { next += it })
        makeAnEdit()
        openMenu()
        rule.onNode(hasText("Remove blank pages") and hasClickAction()).performClick()
        rule.waitForIdle()
        saveInTheQuestion()
        assertEquals(listOf("blank_pages"), next)
    }

    @Test
    fun saveBeforeAnotherModeRemembersThatMode() {
        val next = mutableListOf<String>()
        showOrganizer(saveThen = { next += it }, modes = {})
        makeAnEdit()
        rule.onAllNodes(hasText(text(R.string.doc_extract)) and hasClickAction())[0].performClick()
        rule.waitForIdle()
        saveInTheQuestion()
        assertEquals(listOf("extract"), next)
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
